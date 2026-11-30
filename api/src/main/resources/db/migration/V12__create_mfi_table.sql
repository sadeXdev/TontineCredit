CREATE TABLE mfi (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_name  VARCHAR(150) NOT NULL,
    license_number    VARCHAR(80)  NOT NULL UNIQUE,
    contact_name      VARCHAR(150) NOT NULL,
    email             VARCHAR(255) NOT NULL UNIQUE,
    phone_number      VARCHAR(30)  NOT NULL,
    password_hash     VARCHAR(100) NOT NULL,
    status            VARCHAR(10)  NOT NULL DEFAULT 'pending'
                      CHECK (status IN ('pending', 'approved', 'rejected', 'suspended')),
    decided_by        UUID REFERENCES admin(id),
    decided_at        TIMESTAMP,
    decision_note     TEXT,
    created_at        TIMESTAMP NOT NULL DEFAULT now(),
    last_login_at     TIMESTAMP,

    -- The database refuses a decision without who, when and why
    CONSTRAINT chk_mfi_decided CHECK (
        status = 'pending'
        OR (decided_by IS NOT NULL AND decided_at IS NOT NULL AND decision_note IS NOT NULL)
    )
);

CREATE INDEX idx_mfi_status ON mfi(status, created_at);

-- Standing consent: the member allows partner MFIs to view the score. OFF by default.
ALTER TABLE member ADD COLUMN lender_consent    BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE member ADD COLUMN lender_consent_at TIMESTAMP;