package com.finstack.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true")
public class TransactionOutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(TransactionOutboxRelay.class);
    private static final int MAX_EVENTS_PER_POLL = 50;

    private final TransactionOutbox outbox;
    private final KafkaTemplate<String, TransactionEvent> kafka;
    private final KafkaProperties properties;
    private final TransactionTemplate transactions;

    public TransactionOutboxRelay(TransactionOutbox outbox, KafkaTemplate<String, TransactionEvent> kafka,
                                  KafkaProperties properties, TransactionTemplate transactions) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.properties = properties;
        this.transactions = transactions;
    }

    @Scheduled(fixedDelayString = "${app.kafka.outbox-poll-ms:1000}")
    public void publishReadyEvents() {
        for (int sent = 0; sent < MAX_EVENTS_PER_POLL; sent++) {
            boolean published = Boolean.TRUE.equals(transactions.execute(status ->
                    outbox.lockNextReady().map(this::publish).orElse(false)));
            if (!published) {
                return;
            }
        }
    }

    private boolean publish(TransactionOutbox.PendingEvent pending) {
        try {
            TransactionEvent event = outbox.deserialize(pending);
            kafka.send(properties.transactionTopic(), pending.transactionId().toString(), event)
                    .get(8, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (JsonProcessingException | ExecutionException | TimeoutException | RuntimeException exception) {
            outbox.defer(pending);
            log.warn("Kafka outbox event {} deferred after attempt {} ({})",
                    pending.eventId(), pending.attempts() + 1, exception.getClass().getSimpleName());
            return false;
        }
        outbox.acknowledge(pending.eventId());
        return true;
    }
}
