CREATE TABLE contribution (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    cycle_id             UUID NOT NULL REFERENCES cycle(id),
    member_id            UUID NOT NULL REFERENCES member(id),
    amount               NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    due_date             DATE NOT NULL,
    paid_date            DATE,
    status               VARCHAR(10) NOT NULL DEFAULT 'pending'
                         CHECK (status IN ('pending', 'on_time', 'late', 'missed')),
    recorded_by          UUID REFERENCES member(id),
    recorded_at          TIMESTAMP,
    member_confirmed     BOOLEAN NOT NULL DEFAULT FALSE,
    member_confirmed_at  TIMESTAMP,

    UNIQUE (cycle_id, member_id),

    -- A paid contribution must say when it was paid and who recorded it
    CONSTRAINT chk_paid_has_details CHECK (
        status NOT IN ('on_time', 'late')
        OR (paid_date IS NOT NULL AND recorded_by IS NOT NULL)
    ),
    -- Only a paid contribution can be confirmed
    CONSTRAINT chk_confirm_needs_payment CHECK (
        NOT member_confirmed OR status IN ('on_time', 'late')
    )
);

CREATE INDEX idx_contribution_cycle  ON contribution(cycle_id, member_id);
CREATE INDEX idx_contribution_status ON contribution(status, due_date);
CREATE INDEX idx_contribution_member ON contribution(member_id)
    WHERE member_confirmed = FALSE;

-- Rows for groups that were already activated before this migration
INSERT INTO contribution (cycle_id, member_id, amount, due_date)
SELECT c.id, gm.member_id, g.contribution_amount, c.due_date
FROM cycle c
JOIN tontine_group g ON g.id = c.group_id
JOIN group_membership gm ON gm.group_id = c.group_id AND gm.status = 'accepted';