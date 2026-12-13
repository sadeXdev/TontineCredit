CREATE TABLE score_report (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id            UUID NOT NULL REFERENCES member(id),
    token_hash           VARCHAR(64) NOT NULL UNIQUE,      -- the secret link is never stored
    snapshot_score       INTEGER NOT NULL CHECK (snapshot_score BETWEEN 300 AND 850),
    snapshot_band        VARCHAR(20) NOT NULL,
    snapshot_confidence  VARCHAR(10) NOT NULL,
    snapshot_cycles      INTEGER NOT NULL,
    issued_at            TIMESTAMP NOT NULL DEFAULT now(),
    expires_at           TIMESTAMP NOT NULL,
    revoked_at           TIMESTAMP,
    view_count           INTEGER NOT NULL DEFAULT 0,
    last_viewed_at       TIMESTAMP,
    CONSTRAINT chk_report_expiry CHECK (expires_at > issued_at)
);

CREATE INDEX idx_report_member ON score_report(member_id, issued_at DESC);

-- What is printed can never change afterwards. Only three things may move:
-- the view counter, the last-viewed time, and a one-time revocation.
CREATE FUNCTION protect_score_report() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'score_report rows cannot be deleted';
    END IF;
    IF NEW.member_id <> OLD.member_id
       OR NEW.token_hash <> OLD.token_hash
       OR NEW.snapshot_score <> OLD.snapshot_score
       OR NEW.snapshot_band <> OLD.snapshot_band
       OR NEW.snapshot_confidence <> OLD.snapshot_confidence
       OR NEW.snapshot_cycles <> OLD.snapshot_cycles
       OR NEW.issued_at <> OLD.issued_at
       OR NEW.expires_at <> OLD.expires_at THEN
        RAISE EXCEPTION 'a printed report cannot be changed';
    END IF;
    IF OLD.revoked_at IS NOT NULL AND NEW.revoked_at IS DISTINCT FROM OLD.revoked_at THEN
        RAISE EXCEPTION 'a revoked report stays revoked';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_score_report_protect
    BEFORE UPDATE OR DELETE ON score_report
    FOR EACH ROW EXECUTE FUNCTION protect_score_report();