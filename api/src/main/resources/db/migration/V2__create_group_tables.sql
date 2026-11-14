-- Admins (the first ones are created later; the table is needed now
-- because groups point to the admin who verified them)
CREATE TABLE admin (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name      VARCHAR(150) NOT NULL,
    email          VARCHAR(255) NOT NULL UNIQUE,
    phone_number   VARCHAR(30),
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL CHECK (role IN ('super_admin', 'admin')),
    scope          TEXT,
    is_active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_by     UUID REFERENCES admin(id),
    created_at     TIMESTAMP NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMP
);

-- Platform-wide settings (for example the admin group verification toggle)
CREATE TABLE platform_settings (
    key         VARCHAR(100) PRIMARY KEY,
    value       VARCHAR(255) NOT NULL,
    updated_by  UUID REFERENCES admin(id),
    updated_at  TIMESTAMP NOT NULL DEFAULT now()
);

INSERT INTO platform_settings (key, value)
VALUES ('admin_group_verification_enabled', 'true');

-- Tontine groups
CREATE TABLE tontine_group (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name                  VARCHAR(100) NOT NULL,
    created_by            UUID NOT NULL REFERENCES member(id),
    treasurer_id          UUID NOT NULL REFERENCES member(id),
    contribution_amount   NUMERIC(12,2) NOT NULL CHECK (contribution_amount > 0),
    frequency             VARCHAR(20) NOT NULL
                          CHECK (frequency IN ('weekly', 'biweekly', 'monthly')),
    max_members           INTEGER NOT NULL CHECK (max_members BETWEEN 3 AND 50),
    whatsapp_link         VARCHAR(255),
    vouching_type         VARCHAR(20)
                          CHECK (vouching_type IN ('organic', 'admin_verified')),
    voucher_id            UUID REFERENCES member(id),
    verified_by           UUID REFERENCES admin(id),
    verified_at           TIMESTAMP,
    compliance_rate       NUMERIC(5,2) NOT NULL DEFAULT 0,
    status                VARCHAR(20) NOT NULL DEFAULT 'pending'
                          CHECK (status IN ('pending', 'active', 'suspended', 'closed')),
    is_flagged            BOOLEAN NOT NULL DEFAULT FALSE,
    created_at            TIMESTAMP NOT NULL DEFAULT now(),

    -- The database itself refuses an active group without a valid vouching path
    CONSTRAINT chk_active_requires_vouching CHECK (
        status <> 'active'
        OR (vouching_type = 'organic' AND voucher_id IS NOT NULL)
        OR (vouching_type = 'admin_verified' AND verified_by IS NOT NULL)
    )
);

-- Who belongs to which group, and the state of each invitation
CREATE TABLE group_membership (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id                UUID NOT NULL REFERENCES tontine_group(id),
    member_id               UUID NOT NULL REFERENCES member(id),
    status                  VARCHAR(20) NOT NULL DEFAULT 'invited'
                            CHECK (status IN ('invited', 'accepted', 'declined', 'left')),
    invitation_sent_at      TIMESTAMP NOT NULL DEFAULT now(),
    invitation_accepted_at  TIMESTAMP,
    has_been_treasurer      BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (group_id, member_id)
);

CREATE INDEX idx_group_treasurer     ON tontine_group(treasurer_id);
CREATE INDEX idx_group_status        ON tontine_group(status);
CREATE INDEX idx_membership_member   ON group_membership(member_id, status);
CREATE INDEX idx_membership_group    ON group_membership(group_id, status);