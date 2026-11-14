CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE member (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    national_id         VARCHAR(255) NOT NULL,
    national_id_hash    VARCHAR(64)  NOT NULL UNIQUE,
    phone_number        VARCHAR(255) NOT NULL,
    phone_hash          VARCHAR(64)  NOT NULL UNIQUE,
    password_hash       VARCHAR(100) NOT NULL,
    full_name           VARCHAR(150) NOT NULL,
    date_of_birth       DATE,
    region              VARCHAR(100),
    device_fingerprint  VARCHAR(128),
    device_type         VARCHAR(20)  NOT NULL DEFAULT 'personal'
                        CHECK (device_type IN ('personal', 'shared', 'suspicious')),
    credit_score        NUMERIC(6,2) NOT NULL DEFAULT 0,
    score_updated_at    TIMESTAMP,
    is_flagged          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_member_phone_hash       ON member(phone_hash);
CREATE INDEX idx_member_national_id_hash ON member(national_id_hash);