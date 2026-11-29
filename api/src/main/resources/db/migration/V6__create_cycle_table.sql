CREATE TABLE cycle (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id        UUID NOT NULL REFERENCES tontine_group(id),
    round_number    INTEGER NOT NULL DEFAULT 1 CHECK (round_number >= 1),
    cycle_number    INTEGER NOT NULL CHECK (cycle_number >= 1),
    beneficiary_id  UUID NOT NULL REFERENCES member(id),
    due_date        DATE NOT NULL,
    pot_amount      NUMERIC(14,2) NOT NULL CHECK (pot_amount > 0),
    status          VARCHAR(20) NOT NULL DEFAULT 'upcoming'
                    CHECK (status IN ('upcoming', 'active', 'completed', 'disputed', 'locked')),
    created_at      TIMESTAMP NOT NULL DEFAULT now(),

    UNIQUE (group_id, cycle_number),

    -- Each member receives the pot exactly once per round.
    -- DEFERRABLE so that two beneficiaries can be swapped in one operation.
    CONSTRAINT uq_one_pot_per_round
        UNIQUE (group_id, round_number, beneficiary_id) DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX idx_cycle_group       ON cycle(group_id, cycle_number);
CREATE INDEX idx_cycle_beneficiary ON cycle(beneficiary_id);