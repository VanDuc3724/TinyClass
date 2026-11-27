CREATE TABLE file_deletion_journal (
    file_id UUID PRIMARY KEY,
    storage_connection_id UUID NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    provider VARCHAR(20) NOT NULL CHECK (provider IN ('LOCAL', 'GOOGLE_DRIVE')),
    deleted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    remote_deleted_at TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    attempts BIGINT NOT NULL DEFAULT 0 CHECK (attempts >= 0)
);

CREATE INDEX file_deletion_journal_pending
    ON file_deletion_journal(next_attempt_at, file_id)
    WHERE provider = 'GOOGLE_DRIVE' AND remote_deleted_at IS NULL;
