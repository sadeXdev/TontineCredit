CREATE TABLE cycle_swap (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id            UUID NOT NULL REFERENCES tontine_group(id),
    cycle_a_id          UUID NOT NULL REFERENCES cycle(id),
    cycle_b_id          UUID NOT NULL REFERENCES cycle(id),
    member_a_id         UUID NOT NULL REFERENCES member(id),   -- beneficiary of cycle A at request time
    member_b_id         UUID NOT NULL REFERENCES member(id),   -- beneficiary of cycle B at request time
    requested_by        UUID NOT NULL REFERENCES member(id),
    reason              TEXT NOT NULL,
    member_a_response   VARCHAR(10) NOT NULL DEFAULT 'pending'
                        CHECK (member_a_response IN ('pending', 'accepted', 'declined')),
    member_b_response   VARCHAR(10) NOT NULL DEFAULT 'pending'
                        CHECK (member_b_response IN ('pending', 'accepted', 'declined')),
    status              VARCHAR(10) NOT NULL DEFAULT 'pending'
                        CHECK (status IN ('pending', 'applied', 'declined', 'cancelled')),
    created_at          TIMESTAMP NOT NULL DEFAULT now(),
    resolved_at         TIMESTAMP,

    CHECK (cycle_a_id <> cycle_b_id),
    CHECK (member_a_id <> member_b_id)
);

CREATE INDEX idx_swap_group ON cycle_swap(group_id, created_at DESC);

-- At most one pending request per cycle
CREATE UNIQUE INDEX uq_swap_pending_a ON cycle_swap(cycle_a_id) WHERE status = 'pending';
CREATE UNIQUE INDEX uq_swap_pending_b ON cycle_swap(cycle_b_id) WHERE status = 'pending';

-- A resolved swap can never be changed, and no swap can ever be deleted
CREATE FUNCTION protect_cycle_swap() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'cycle_swap rows cannot be deleted';
    END IF;
    IF OLD.status <> 'pending' THEN
        RAISE EXCEPTION 'a resolved cycle_swap cannot be modified';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_cycle_swap_protect
    BEFORE UPDATE OR DELETE ON cycle_swap
    FOR EACH ROW EXECUTE FUNCTION protect_cycle_swap();