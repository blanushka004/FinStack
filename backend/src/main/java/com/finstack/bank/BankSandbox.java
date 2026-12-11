package com.finstack.bank;

import com.finstack.account.FinancialAccount;
import com.finstack.account.FinancialAccountRepository;
import com.finstack.budget.BudgetEvaluationService;
import com.finstack.event.TransactionEventPublisher;
import com.finstack.event.TransactionEventType;
import com.finstack.transaction.Transaction;
import com.finstack.transaction.TransactionRepository;
import com.finstack.transaction.TransactionStatus;
import com.finstack.transaction.TransactionType;
import com.finstack.transaction.dto.TransactionResponse;
import com.finstack.user.UserRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "app.bank.sandbox-enabled", havingValue = "true")
public class BankSandbox {
    private static final BigDecimal PURCHASE_AMOUNT = new BigDecimal("1200.00");
    private final JdbcTemplate jdbc;
    private final FinancialAccountRepository accounts;
    private final TransactionRepository transactions;
    private final UserRepository users;
    private final BudgetEvaluationService budgets;
    private final TransactionEventPublisher events;

    public BankSandbox(JdbcTemplate jdbc, FinancialAccountRepository accounts, TransactionRepository transactions,
                       UserRepository users, BudgetEvaluationService budgets, TransactionEventPublisher events) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.transactions = transactions;
        this.users = users;
        this.budgets = budgets;
        this.events = events;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot snapshot(String email) {
        UUID owner = owner(email);
        return connection(owner).map(connection -> {
            List<PurchaseSync> purchases = jdbc.query("""
                    SELECT transaction_id, retry_at FROM bank_sandbox_purchases WHERE user_id = ?
                    ORDER BY posts_at DESC, request_id DESC LIMIT 1
                    """, (row, number) -> new PurchaseSync(row.getObject(1, UUID.class),
                    row.getObject(2, OffsetDateTime.class)), owner);
            var purchase = purchases.stream().findFirst();
            TransactionResponse latest = purchase.map(PurchaseSync::transactionId).flatMap(transactions::findById)
                    .map(TransactionResponse::from).orElse(null);
            var balance = jdbc.queryForObject("""
                    SELECT a.current_balance, COALESCE(SUM(t.amount), 0)
                    FROM financial_accounts a
                    LEFT JOIN transactions t ON t.account_id = a.id AND t.status = 'PENDING'
                    WHERE a.id = ? GROUP BY a.current_balance
                    """, (row, number) -> new Balance(row.getBigDecimal(1), row.getBigDecimal(2)),
                    connection.accountId());
            return new Snapshot(connection.accountId(), connection.syncedAt(), latest,
                    purchase.map(PurchaseSync::retryAt).orElse(null), balance.posted(), balance.pending());
        }).orElse(new Snapshot(null, null, null, null, null, null));
    }

    @Transactional
    public void connect(String email) {
        UUID owner = owner(email);
        // Serialize connection creation without leaving an orphaned account on retries.
        var user = users.findByIdForUpdate(owner).orElseThrow();
        if (connection(owner).isPresent()) {
            return;
        }
        FinancialAccount account = accounts.saveAndFlush(FinancialAccount.bankSandbox(user));
        jdbc.update("INSERT INTO bank_sandbox_connections VALUES (?, ?, clock_timestamp())", owner, account.getId());
    }

    @Transactional
    public TransactionResponse simulatePurchase(String email, UUID requestId) {
        UUID owner = owner(email);
        Connection connection = connection(owner).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Connect the sandbox account first."));
        FinancialAccount account = accounts.findByIdAndUserIdForUpdate(connection.accountId(), owner).orElseThrow();
        Optional<UUID> existing = jdbc.query("""
                SELECT transaction_id FROM bank_sandbox_purchases WHERE user_id = ? AND request_id = ?
                """, (row, number) -> row.getObject(1, UUID.class), owner, requestId).stream().findFirst();
        if (existing.isPresent()) {
            return TransactionResponse.from(transactions.findById(existing.get()).orElseThrow());
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Transaction transaction = transactions.saveAndFlush(new Transaction(account, null, TransactionType.EXPENSE,
                PURCHASE_AMOUNT, "Sandbox card purchase", "Simulated bank activity", null, now,
                TransactionStatus.PENDING, requestId.toString()));
        jdbc.update("""
                INSERT INTO bank_sandbox_purchases (user_id, request_id, transaction_id, posts_at)
                VALUES (?, ?, ?, clock_timestamp() + INTERVAL '6 seconds')
                """, owner, requestId, transaction.getId());
        touch(owner);
        events.record(transaction, TransactionEventType.TRANSACTION_CREATED);
        return TransactionResponse.from(transaction);
    }

    List<DuePurchase> duePurchases() {
        return jdbc.query("""
                SELECT user_id, request_id FROM bank_sandbox_purchases
                WHERE NOT posted AND COALESCE(retry_at, posts_at) <= CURRENT_TIMESTAMP
                ORDER BY COALESCE(retry_at, posts_at), posts_at LIMIT 20
                """, (row, number) -> new DuePurchase(row.getObject(1, UUID.class), row.getObject(2, UUID.class)));
    }

    @Transactional
    public void postIfDue(DuePurchase due) {
        Optional<UUID> transactionId = jdbc.query("""
                SELECT transaction_id FROM bank_sandbox_purchases
                WHERE user_id = ? AND request_id = ? AND NOT posted AND COALESCE(retry_at, posts_at) <= CURRENT_TIMESTAMP
                FOR UPDATE SKIP LOCKED
                """, (row, number) -> row.getObject(1, UUID.class), due.owner(), due.requestId())
                .stream().findFirst();
        if (transactionId.isEmpty()) {
            return;
        }
        Transaction transaction = transactions.findById(transactionId.get()).orElseThrow();
        FinancialAccount account = accounts.findByIdAndUserIdForUpdate(transaction.getAccount().getId(), due.owner())
                .orElseThrow();
        transaction.markBankPurchasePosted();
        account.applyBalanceDelta(transaction.getAmount().negate());
        budgets.evaluate(account.getUser(), transaction.getTransactionTime());
        events.record(transaction, TransactionEventType.TRANSACTION_UPDATED);
        jdbc.update("UPDATE bank_sandbox_purchases SET posted = TRUE, retry_at = NULL WHERE user_id = ? AND request_id = ?",
                due.owner(), due.requestId());
        touch(due.owner());
    }

    // The posting transaction has already rolled back. Persist retry timing independently.
    public void defer(DuePurchase due) {
        jdbc.update("""
                UPDATE bank_sandbox_purchases
                SET failed_attempts = LEAST(failed_attempts + 1, 10),
                    retry_at = clock_timestamp() + LEAST(300, (2 << failed_attempts)) * INTERVAL '1 second'
                WHERE user_id = ? AND request_id = ? AND NOT posted
                  AND COALESCE(retry_at, posts_at) <= CURRENT_TIMESTAMP
                """, due.owner(), due.requestId());
    }

    private void touch(UUID owner) {
        jdbc.update("UPDATE bank_sandbox_connections SET synced_at = clock_timestamp() WHERE user_id = ?", owner);
    }

    private Optional<Connection> connection(UUID owner) {
        return jdbc.query("SELECT account_id, synced_at FROM bank_sandbox_connections WHERE user_id = ?",
                (row, number) -> new Connection(row.getObject(1, UUID.class), row.getObject(2, OffsetDateTime.class)),
                owner).stream().findFirst();
    }

    private UUID owner(String email) {
        return users.findIdByNormalizedEmail(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    record DuePurchase(UUID owner, UUID requestId) {}
    private record Connection(UUID accountId, OffsetDateTime syncedAt) {}
    private record PurchaseSync(UUID transactionId, OffsetDateTime retryAt) {}
    private record Balance(BigDecimal posted, BigDecimal pending) {}
    public record Snapshot(UUID accountId, OffsetDateTime lastSyncedAt, TransactionResponse latest,
                           OffsetDateTime retryAt, BigDecimal postedBalance, BigDecimal pendingDebits) {}
}
