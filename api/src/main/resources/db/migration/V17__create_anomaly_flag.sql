CREATE TABLE anomaly_flag (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    kind          VARCHAR(30) NOT NULL
                  CHECK (kind IN ('MANY_GROUPS_FAST', 'SYNCHRONIZED_GROUP', 'SHARED_DEVICE',
                                  'TREASURER_DISPUTES', 'LOOKUP_BURST')),
    subject_type  VARCHAR(10) NOT NULL CHECK (subject_type IN ('member', 'group', 'mfi')),
    subject_id    UUID NOT NULL,
    reason        TEXT NOT NULL,
    status        VARCHAR(10) NOT NULL DEFAULT 'open'
                  CHECK (status IN ('open', 'dismissed', 'confirmed')),
    created_at    TIMESTAMP NOT NULL DEFAULT now(),
    reviewed_by   UUID REFERENCES admin(id),
    reviewed_at   TIMESTAMP,
    review_note   TEXT,

    -- A reviewed flag says who, when and why
    CONSTRAINT chk_flag_reviewed CHECK (
        status = 'open'
        OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND review_note IS NOT NULL)
    ),
    -- Each kind concerns one type of subject
    CONSTRAINT chk_flag_subject CHECK (
        (kind IN ('MANY_GROUPS_FAST', 'SHARED_DEVICE', 'TREASURER_DISPUTES') AND subject_type = 'member')
        OR (kind = 'SYNCHRONIZED_GROUP' AND subject_type = 'group')
        OR (kind = 'LOOKUP_BURST' AND subject_type = 'mfi')
    )
);

-- At most one open flag per kind and subject
CREATE UNIQUE INDEX uq_open_flag ON anomaly_flag(kind, subject_id) WHERE status = 'open';
CREATE INDEX idx_flag_status  ON anomaly_flag(status, created_at);
CREATE INDEX idx_flag_subject ON anomaly_flag(kind, subject_id, created_at);

-- Never deleted; a reviewed flag is frozen; what was observed never changes
CREATE FUNCTION protect_anomaly_flag() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'anomaly_flag rows cannot be deleted';
    END IF;
    IF OLD.status <> 'open' THEN
        RAISE EXCEPTION 'a reviewed flag cannot be modified';
    END IF;
    IF NEW.kind <> OLD.kind OR NEW.subject_type <> OLD.subject_type
       OR NEW.subject_id <> OLD.subject_id OR NEW.reason <> OLD.reason
       OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'what a flag observed cannot be changed';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_anomaly_flag_protect
    BEFORE UPDATE OR DELETE ON anomaly_flag
    FOR EACH ROW EXECUTE FUNCTION protect_anomaly_flag();