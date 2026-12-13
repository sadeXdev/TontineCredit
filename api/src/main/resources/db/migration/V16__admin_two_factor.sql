ALTER TABLE admin ADD COLUMN totp_secret     VARCHAR(255);          -- encrypted, never plain
ALTER TABLE admin ADD COLUMN totp_enabled_at TIMESTAMP;
ALTER TABLE admin ADD COLUMN totp_last_step  BIGINT NOT NULL DEFAULT 0;   -- anti-replay

-- A secret exists exactly when 2FA is enrolled
ALTER TABLE admin ADD CONSTRAINT chk_totp_consistent
    CHECK ((totp_secret IS NULL) = (totp_enabled_at IS NULL));

CREATE TABLE admin_recovery_code (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    admin_id    UUID NOT NULL REFERENCES admin(id),
    code_hash   VARCHAR(64) NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT now(),
    used_at     TIMESTAMP,
    UNIQUE (admin_id, code_hash)
);

CREATE INDEX idx_recovery_admin ON admin_recovery_code(admin_id) WHERE used_at IS NULL;