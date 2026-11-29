-- Members: treasurer warnings and ban live on the member, across all groups
ALTER TABLE member ADD COLUMN treasurer_warnings INTEGER NOT NULL DEFAULT 0;
ALTER TABLE member ADD COLUMN treasurer_banned BOOLEAN NOT NULL DEFAULT FALSE;

-- A payout can now be voided (and re-recorded) after a dispute
ALTER TABLE pot_distribution DROP CONSTRAINT pot_distribution_cycle_id_key;
CREATE UNIQUE INDEX uq_active_payout_per_cycle
    ON pot_distribution(cycle_id) WHERE status <> 'voided';

ALTER TABLE pot_distribution DROP CONSTRAINT pot_distribution_status_check;
ALTER TABLE pot_distribution ADD CONSTRAINT pot_distribution_status_check
    CHECK (status IN ('awaiting_recipient', 'awaiting_quorum', 'completed', 'disputed', 'voided'));

-- Disputes
CREATE TABLE dispute (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    distribution_id  UUID NOT NULL UNIQUE REFERENCES pot_distribution(id),
    opened_by        UUID REFERENCES member(id),            -- NULL = opened by the system (deadline)
    reason           TEXT NOT NULL,
    opened_at        TIMESTAMP NOT NULL DEFAULT now(),
    status           VARCHAR(10) NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'resolved')),
    resolution_type  VARCHAR(20)
                     CHECK (resolution_type IN ('treasurer_error', 'treasurer_fraud',
                                                'recipient_fraud', 'unresolved')),
    resolution_note  TEXT,
    resolved_by      UUID REFERENCES admin(id),
    resolved_at      TIMESTAMP,
    CONSTRAINT chk_resolved_complete CHECK (
        status = 'open'
        OR (resolution_type IS NOT NULL AND resolution_note IS NOT NULL
            AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL)
    )
);

CREATE INDEX idx_dispute_status ON dispute(status, opened_at);

CREATE TABLE dispute_statement (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dispute_id    UUID NOT NULL REFERENCES dispute(id),
    member_id     UUID NOT NULL REFERENCES member(id),
    statement     TEXT NOT NULL CHECK (length(statement) >= 10),
    submitted_at  TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (dispute_id, member_id)
);

CREATE TABLE score_penalty (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id   UUID NOT NULL REFERENCES member(id),
    percent     INTEGER NOT NULL CHECK (percent BETWEEN 1 AND 100),
    kind        VARCHAR(20) NOT NULL CHECK (kind IN ('treasurer_fraud', 'recipient_fraud')),
    dispute_id  UUID NOT NULL REFERENCES dispute(id),
    created_at  TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_penalty_member ON score_penalty(member_id);

-- A resolved dispute is frozen, and no dispute is ever deleted
CREATE FUNCTION protect_dispute() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'dispute rows cannot be deleted';
    END IF;
    IF OLD.status = 'resolved' THEN
        RAISE EXCEPTION 'a resolved dispute cannot be modified';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_dispute_protect
    BEFORE UPDATE OR DELETE ON dispute
    FOR EACH ROW EXECUTE FUNCTION protect_dispute();

-- Statements and penalties are append-only
CREATE FUNCTION protect_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_statement_protect
    BEFORE UPDATE OR DELETE ON dispute_statement
    FOR EACH ROW EXECUTE FUNCTION protect_append_only();

CREATE TRIGGER trg_penalty_protect
    BEFORE UPDATE OR DELETE ON score_penalty
    FOR EACH ROW EXECUTE FUNCTION protect_append_only();