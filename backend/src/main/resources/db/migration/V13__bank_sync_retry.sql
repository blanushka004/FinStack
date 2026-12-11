ALTER TABLE bank_sandbox_purchases
    ADD COLUMN retry_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN failed_attempts INTEGER NOT NULL DEFAULT 0 CHECK (failed_attempts BETWEEN 0 AND 10);

DROP INDEX idx_bank_sandbox_due;
CREATE INDEX idx_bank_sandbox_due
    ON bank_sandbox_purchases ((COALESCE(retry_at, posts_at)), posts_at) WHERE NOT posted;
