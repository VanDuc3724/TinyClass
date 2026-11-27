CREATE TABLE child_privacy_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    guardian_link_id UUID NOT NULL REFERENCES student_guardians(id),
    notice_version VARCHAR(32) NOT NULL,
    decision VARCHAR(12) NOT NULL CHECK (decision IN ('ACCEPTED', 'WITHDRAWN')),
    age_source VARCHAR(24) NOT NULL CHECK (age_source IN ('PROFILE', 'GUARDIAN_DECLARATION')),
    child_consent_required BOOLEAN NOT NULL,
    child_confirmed BOOLEAN NOT NULL,
    photos_allowed BOOLEAN NOT NULL,
    videos_allowed BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CHECK (decision <> 'ACCEPTED' OR child_consent_required = child_confirmed),
    CHECK (decision <> 'WITHDRAWN' OR NOT (child_confirmed OR photos_allowed OR videos_allowed))
);
CREATE INDEX child_privacy_latest ON child_privacy_events(guardian_link_id, created_at DESC, id DESC);

CREATE TABLE child_deletion_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    guardian_link_id UUID NOT NULL REFERENCES student_guardians(id),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    resolved_at TIMESTAMPTZ,
    resolution VARCHAR(16) CHECK (resolution IN ('COMPLETED', 'DECLINED')),
    response TEXT CHECK (length(response) <= 1000),
    CHECK ((resolution IS NULL) = (resolved_at IS NULL)),
    CHECK ((resolution IS NULL) = (response IS NULL))
);
CREATE UNIQUE INDEX child_deletion_one_pending ON child_deletion_requests(guardian_link_id) WHERE resolved_at IS NULL;
