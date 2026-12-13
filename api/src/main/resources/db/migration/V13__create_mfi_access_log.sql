CREATE TABLE mfi_access_log (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mfi_id          UUID NOT NULL REFERENCES mfi(id),
    member_id       UUID NOT NULL REFERENCES member(id),
    access_path     VARCHAR(10) NOT NULL CHECK (access_path IN ('consent', 'code')),
    purpose         VARCHAR(30) NOT NULL
                    CHECK (purpose IN ('personal_loan', 'business_loan', 'agricultural_loan', 'other')),
    loan_reference  VARCHAR(60) NOT NULL,
    score_visible   BOOLEAN NOT NULL,
    score_shown     INTEGER,
    created_at      TIMESTAMP NOT NULL DEFAULT now(),

    -- A score is recorded exactly when the lender was allowed to see it
    CONSTRAINT chk_shown_matches_visible CHECK (
        (score_visible AND score_shown IS NOT NULL)
        OR (NOT score_visible AND score_shown IS NULL)
    )
);

CREATE INDEX idx_access_member ON mfi_access_log(member_id, created_at DESC);
CREATE INDEX idx_access_mfi    ON mfi_access_log(mfi_id, created_at DESC);

-- Append-only: nobody can edit or erase who viewed a score
CREATE FUNCTION prevent_access_log_modification() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'mfi_access_log is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_access_log_no_update_delete
    BEFORE UPDATE OR DELETE ON mfi_access_log
    FOR EACH ROW EXECUTE FUNCTION prevent_access_log_modification();

CREATE TRIGGER trg_access_log_no_truncate
    BEFORE TRUNCATE ON mfi_access_log
    FOR EACH STATEMENT EXECUTE FUNCTION prevent_access_log_modification();