package com.finstack.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Repository
public class TransactionOutbox {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public TransactionOutbox(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(TransactionEvent event) {
        try {
            jdbc.update("""
                    INSERT INTO transaction_event_outbox (event_id, transaction_id, payload)
                    VALUES (?, ?, ?)
                    """, event.eventId(), event.transactionId(), json.writeValueAsString(event));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize transaction event", exception);
        }
    }

    Optional<PendingEvent> lockNextReady() {
        return jdbc.query("""
                SELECT event_id, transaction_id, payload, attempts
                FROM transaction_event_outbox pending
                WHERE next_attempt_at <= CURRENT_TIMESTAMP
                  AND NOT EXISTS (
                      SELECT 1 FROM transaction_event_outbox earlier
                      WHERE earlier.transaction_id = pending.transaction_id
                        AND earlier.sequence_number < pending.sequence_number
                  )
                ORDER BY next_attempt_at, sequence_number
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (row, index) -> new PendingEvent(
                row.getObject("event_id", UUID.class), row.getObject("transaction_id", UUID.class),
                row.getString("payload"), row.getInt("attempts"))).stream().findFirst();
    }

    TransactionEvent deserialize(PendingEvent pending) throws JsonProcessingException {
        return json.readerFor(TransactionEvent.class)
                .without(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
                .readValue(pending.payload());
    }

    void acknowledge(UUID eventId) {
        jdbc.update("DELETE FROM transaction_event_outbox WHERE event_id = ?", eventId);
    }

    void defer(PendingEvent pending) {
        long delaySeconds = Math.min(300, 1L << Math.min(pending.attempts(), 9));
        jdbc.update("""
                UPDATE transaction_event_outbox
                SET attempts = attempts + 1, next_attempt_at = clock_timestamp() + (? * INTERVAL '1 second')
                WHERE event_id = ?
                """, delaySeconds, pending.eventId());
    }

    record PendingEvent(UUID eventId, UUID transactionId, String payload, int attempts) {
    }
}
