package com.finstack.event;

import com.finstack.account.AccountType;
import com.finstack.account.FinancialAccount;
import com.finstack.fraud.FraudDetectionService;
import com.finstack.transaction.Transaction;
import com.finstack.transaction.TransactionStatus;
import com.finstack.transaction.TransactionType;
import com.finstack.user.User;
import com.finstack.user.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.argThat;

class TransactionEventPublisherTest {
    @Test
    void usesLocalFraudAssessmentFallbackWhenKafkaIsDisabled() {
        TransactionOutbox outbox = mock(TransactionOutbox.class);
        FraudDetectionService fraudDetectionService = mock(FraudDetectionService.class);
        TransactionEventPublisher publisher = new TransactionEventPublisher(
                new KafkaProperties(false, "finstack.transaction.events", "finstack.fraud.results", false), outbox, fraudDetectionService
        );

        publisher.record(transaction(), TransactionEventType.TRANSACTION_CREATED);

        verify(fraudDetectionService).assess(org.mockito.ArgumentMatchers.any(TransactionEvent.class));
    }

    @Test
    void queuesTheTransactionEventWhenKafkaIsEnabled() {
        TransactionOutbox outbox = mock(TransactionOutbox.class);
        FraudDetectionService fraudDetection = mock(FraudDetectionService.class);
        var publisher = new TransactionEventPublisher(
                new KafkaProperties(true, "finstack.transaction.events", "finstack.fraud.results", false), outbox, fraudDetection);
        Transaction transaction = transaction();

        publisher.record(transaction, TransactionEventType.TRANSACTION_CREATED);

        verify(outbox).enqueue(argThat(event -> event.transactionId().equals(transaction.getId())
                && event.eventType() == TransactionEventType.TRANSACTION_CREATED));
        verifyNoInteractions(fraudDetection);
    }

    private Transaction transaction() {
        User user = new User("Ada", "Lovelace", "ada@example.com", "hash", UserStatus.ACTIVE);
        FinancialAccount account = new FinancialAccount(user, "Main", AccountType.BANK_ACCOUNT, null, "INR", BigDecimal.ZERO, null);
        Transaction transaction = new Transaction(account, null, TransactionType.EXPENSE, BigDecimal.TEN,
                "Merchant", null, null, OffsetDateTime.now(), TransactionStatus.COMPLETED, null);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(transaction, "id", UUID.randomUUID());
        return transaction;
    }
}
