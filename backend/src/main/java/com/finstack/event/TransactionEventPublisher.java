package com.finstack.event;

import com.finstack.fraud.FraudDetectionService;
import com.finstack.transaction.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
public class TransactionEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(TransactionEventPublisher.class);

    private final KafkaProperties properties;
    private final TransactionOutbox outbox;
    private final FraudDetectionService fraudDetectionService;

    public TransactionEventPublisher(
            KafkaProperties properties,
            TransactionOutbox outbox,
            FraudDetectionService fraudDetectionService
    ) {
        this.properties = properties;
        this.outbox = outbox;
        this.fraudDetectionService = fraudDetectionService;
    }

    public void record(Transaction transaction, TransactionEventType type) {
        TransactionEvent event = new TransactionEvent(
                UUID.randomUUID(), type, OffsetDateTime.now(ZoneOffset.UTC), transaction.getId(),
                transaction.getAccount().getUser().getId(), transaction.getAccount().getId(),
                transaction.getCategory() == null ? null : transaction.getCategory().getId(),
                transaction.getTransactionType(), transaction.getAmount(), transaction.getMerchant(),
                transaction.getTransactionTime(), transaction.getStatus()
        );
        if (properties.enabled() && (!properties.sandboxOnly() || transaction.getAccount().isBankManaged())) {
            outbox.enqueue(event);
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    assessLocally(event);
                }
            });
        } else {
            assessLocally(event);
        }
    }

    private void assessLocally(TransactionEvent event) {
        try {
            fraudDetectionService.assess(event);
        } catch (RuntimeException exception) {
            log.error("Local fallback fraud assessment failed for event {}", event.eventId(), exception);
        }
    }
}
