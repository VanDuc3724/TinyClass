CREATE TABLE parent_notification_preferences (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    email_enabled BOOLEAN NOT NULL,
    delivery_version BIGINT NOT NULL DEFAULT 0
);

ALTER TABLE account_mail_outbox ADD COLUMN id UUID;
UPDATE account_mail_outbox SET id = auth_token_id;
ALTER TABLE account_mail_outbox DROP CONSTRAINT account_mail_outbox_pkey;
ALTER TABLE account_mail_outbox
    ADD PRIMARY KEY (id),
    ALTER COLUMN auth_token_id DROP NOT NULL,
    ADD UNIQUE (auth_token_id),
    ADD COLUMN notification_id UUID UNIQUE REFERENCES notifications(id) ON DELETE CASCADE,
    ADD COLUMN notification_delivery_version BIGINT,
    ADD CONSTRAINT account_mail_outbox_source_check CHECK (
        num_nonnulls(auth_token_id, notification_id) = 1
        AND (notification_id IS NULL) = (notification_delivery_version IS NULL)
    );

DROP INDEX account_mail_outbox_due;
CREATE INDEX account_mail_outbox_due ON account_mail_outbox(next_attempt_at, id);
