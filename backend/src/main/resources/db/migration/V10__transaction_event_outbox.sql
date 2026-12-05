CREATE TABLE transaction_event_outbox (
    event_id UUID PRIMARY KEY,
    sequence_number BIGINT GENERATED ALWAYS AS IDENTITY,
    transaction_id UUID NOT NULL,
    payload TEXT NOT NULL,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    attempts INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX idx_transaction_event_outbox_ready
    ON transaction_event_outbox (next_attempt_at, sequence_number);

CREATE INDEX idx_transaction_event_outbox_sequence
    ON transaction_event_outbox (transaction_id, sequence_number);
