CREATE TABLE vouch_request (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id      UUID NOT NULL REFERENCES tontine_group(id),
    voucher_id    UUID NOT NULL REFERENCES member(id),
    requested_by  UUID NOT NULL REFERENCES member(id),
    status        VARCHAR(12) NOT NULL DEFAULT 'pending'
                  CHECK (status IN ('pending', 'accepted', 'declined', 'cancelled')),
    created_at    TIMESTAMP NOT NULL DEFAULT now(),
    decided_at    TIMESTAMP
);

-- One open request per group
CREATE UNIQUE INDEX uq_vouch_one_pending ON vouch_request (group_id) WHERE status = 'pending';
CREATE INDEX idx_vouch_voucher ON vouch_request (voucher_id, status);
