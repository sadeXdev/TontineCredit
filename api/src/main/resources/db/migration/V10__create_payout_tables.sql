CREATE TABLE pot_distribution (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    cycle_id                UUID NOT NULL UNIQUE REFERENCES cycle(id),   -- one payout per cycle
    recipient_id            UUID NOT NULL REFERENCES member(id),
    recorded_by             UUID NOT NULL REFERENCES member(id),
    amount                  NUMERIC(14,2) NOT NULL CHECK (amount > 0),   -- really handed over
    expected_amount         NUMERIC(14,2) NOT NULL,                      -- full pot
    confirmed_collected     NUMERIC(14,2) NOT NULL,                      -- confirmed by the payers
    distribution_date       DATE NOT NULL,
    recorded_at             TIMESTAMP NOT NULL DEFAULT now(),
    status                  VARCHAR(20) NOT NULL DEFAULT 'awaiting_recipient'
                            CHECK (status IN ('awaiting_recipient', 'awaiting_quorum',
                                              'completed', 'disputed')),
    recipient_confirmed     BOOLEAN NOT NULL DEFAULT FALSE,
    recipient_confirmed_at  TIMESTAMP,
    recipient_comment       TEXT,
    quorum_required         INTEGER NOT NULL CHECK (quorum_required >= 1),
    quorum_eligible         INTEGER NOT NULL CHECK (quorum_eligible >= 1),
    quorum_deadline         TIMESTAMP,
    quorum_reached          BOOLEAN NOT NULL DEFAULT FALSE,
    completed_at            TIMESTAMP,

    -- The recipient speaks first: no quorum without the recipient's confirmation
    CONSTRAINT chk_recipient_first CHECK (
        status NOT IN ('awaiting_quorum', 'completed') OR recipient_confirmed
    ),
    CONSTRAINT chk_completed_complete CHECK (
        status <> 'completed'
        OR (recipient_confirmed AND quorum_reached AND completed_at IS NOT NULL)
    ),
    -- Nobody records their own payout
    CONSTRAINT chk_recipient_not_recorder CHECK (recipient_id <> recorded_by)
);

CREATE INDEX idx_distribution_status    ON pot_distribution(status);
CREATE INDEX idx_distribution_recipient ON pot_distribution(recipient_id, status);

CREATE TABLE distribution_confirmation (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    distribution_id  UUID NOT NULL REFERENCES pot_distribution(id),
    member_id        UUID NOT NULL REFERENCES member(id),
    response         VARCHAR(10) NOT NULL CHECK (response IN ('confirmed', 'disputed')),
    comment          TEXT,
    submitted_at     TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (distribution_id, member_id),
    CONSTRAINT chk_dispute_has_reason CHECK (response <> 'disputed' OR comment IS NOT NULL)
);

-- A payout is never deleted, and a completed payout never changes
CREATE FUNCTION protect_distribution() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'pot_distribution rows cannot be deleted';
    END IF;
    IF OLD.status = 'completed' THEN
        RAISE EXCEPTION 'a completed pot_distribution cannot be modified';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_distribution_protect
    BEFORE UPDATE OR DELETE ON pot_distribution
    FOR EACH ROW EXECUTE FUNCTION protect_distribution();

-- Confirmations are append-only: a response can never be changed or withdrawn
CREATE FUNCTION protect_confirmation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'distribution_confirmation is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_confirmation_protect
    BEFORE UPDATE OR DELETE ON distribution_confirmation
    FOR EACH ROW EXECUTE FUNCTION protect_confirmation();