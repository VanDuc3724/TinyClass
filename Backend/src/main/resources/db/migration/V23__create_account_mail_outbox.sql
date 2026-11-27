CREATE TABLE account_mail_outbox (
    auth_token_id UUID PRIMARY KEY REFERENCES auth_tokens(id) ON DELETE CASCADE,
    payload BYTEA NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX account_mail_outbox_due ON account_mail_outbox(next_attempt_at, auth_token_id);
