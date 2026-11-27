ALTER TABLE storage_connections ADD COLUMN google_account_id VARCHAR(255);
CREATE UNIQUE INDEX drive_storage_teacher ON storage_connections(teacher_id) WHERE provider = 'GOOGLE_DRIVE';

CREATE TABLE drive_oauth_attempts (
    teacher_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    session_hash CHAR(64) NOT NULL,
    state_hash CHAR(64) NOT NULL,
    verifier VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ
);

ALTER TABLE files ADD COLUMN storage_cleanup_at TIMESTAMPTZ;
CREATE INDEX failed_file_cleanup ON files(updated_at) WHERE status = 'FAILED' AND storage_cleanup_at IS NULL;
