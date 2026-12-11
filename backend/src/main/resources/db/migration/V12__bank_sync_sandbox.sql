ALTER TABLE financial_accounts ADD COLUMN bank_managed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE bank_sandbox_connections (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    account_id UUID NOT NULL UNIQUE REFERENCES financial_accounts(id) ON DELETE CASCADE,
    synced_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE bank_sandbox_purchases (
    user_id UUID NOT NULL REFERENCES bank_sandbox_connections(user_id) ON DELETE CASCADE,
    request_id UUID NOT NULL,
    transaction_id UUID NOT NULL UNIQUE REFERENCES transactions(id) ON DELETE CASCADE,
    posts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    posted BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (user_id, request_id)
);

CREATE INDEX idx_bank_sandbox_due ON bank_sandbox_purchases(posts_at) WHERE NOT posted;
