CREATE TABLE treasurer_vote (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id          UUID NOT NULL REFERENCES tontine_group(id),
    proposed_by       UUID NOT NULL REFERENCES member(id),
    old_treasurer_id  UUID NOT NULL REFERENCES member(id),
    new_treasurer_id  UUID NOT NULL REFERENCES member(id),
    reason            VARCHAR(500) NOT NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'open'
                      CHECK (status IN ('open', 'approved', 'rejected', 'cancelled', 'expired')),
    created_at        TIMESTAMP NOT NULL DEFAULT now(),
    closes_at         TIMESTAMP NOT NULL,
    resolved_at       TIMESTAMP
);

-- One open vote per group
CREATE UNIQUE INDEX uq_treasurer_vote_open ON treasurer_vote(group_id) WHERE status = 'open';

CREATE TABLE treasurer_vote_ballot (
    vote_id    UUID NOT NULL REFERENCES treasurer_vote(id),
    member_id  UUID NOT NULL REFERENCES member(id),
    approve    BOOLEAN NOT NULL,
    cast_at    TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (vote_id, member_id)
);
