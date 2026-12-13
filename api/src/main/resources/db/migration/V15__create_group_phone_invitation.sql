CREATE TABLE group_phone_invitation (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id      UUID NOT NULL REFERENCES tontine_group(id),
    phone_hash    VARCHAR(64)  NOT NULL,
    phone_number  VARCHAR(255) NOT NULL,                -- encrypted, like member phones
    invited_by    UUID NOT NULL REFERENCES member(id),
    status        VARCHAR(10)  NOT NULL DEFAULT 'waiting'
                  CHECK (status IN ('waiting', 'converted', 'cancelled', 'expired')),
    member_id     UUID REFERENCES member(id),           -- who registered, once converted
    created_at    TIMESTAMP NOT NULL DEFAULT now(),
    expires_at    TIMESTAMP NOT NULL,
    resolved_at   TIMESTAMP,

    CONSTRAINT chk_converted_has_member CHECK (status <> 'converted' OR member_id IS NOT NULL),
    CONSTRAINT chk_resolved_has_time CHECK (status = 'waiting' OR resolved_at IS NOT NULL),
    CONSTRAINT chk_invitation_expiry CHECK (expires_at > created_at)
);

-- One waiting invitation per phone and group
CREATE UNIQUE INDEX uq_waiting_phone_invitation
    ON group_phone_invitation(group_id, phone_hash) WHERE status = 'waiting';

CREATE INDEX idx_phone_invitation_phone ON group_phone_invitation(phone_hash) WHERE status = 'waiting';
CREATE INDEX idx_phone_invitation_group ON group_phone_invitation(group_id, status);