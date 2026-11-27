ALTER TABLE game_recipients ADD COLUMN grant_status varchar(10) NOT NULL DEFAULT 'ACTIVE';

-- V21 already normalized the historical temporary revocations it could verify.
UPDATE game_recipients SET grant_status = 'REVOKED' WHERE revoked_at IS NOT NULL;

ALTER TABLE game_recipients ADD CONSTRAINT game_recipient_grant_status_check CHECK (
    (grant_status = 'ACTIVE' AND revoked_at IS NULL) OR
    (grant_status = 'REVOKED' AND revoked_at IS NOT NULL)
);

DROP INDEX game_recipients_child;
DROP INDEX game_recipients_enrollment;
CREATE INDEX game_recipients_child ON game_recipients (student_id, game_assignment_id) WHERE grant_status = 'ACTIVE';
CREATE INDEX game_recipients_enrollment ON game_recipients (source_enrollment_id) WHERE grant_status = 'ACTIVE';
