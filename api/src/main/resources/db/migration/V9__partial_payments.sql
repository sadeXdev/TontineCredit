-- 1. Installments: one row per payment
CREATE TABLE contribution_payment (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    contribution_id      UUID NOT NULL REFERENCES contribution(id),
    amount               NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    paid_date            DATE NOT NULL,
    recorded_by          UUID NOT NULL REFERENCES member(id),
    recorded_at          TIMESTAMP NOT NULL DEFAULT now(),
    member_confirmed     BOOLEAN NOT NULL DEFAULT FALSE,
    member_confirmed_at  TIMESTAMP,
    voided               BOOLEAN NOT NULL DEFAULT FALSE,
    voided_at            TIMESTAMP,
    CONSTRAINT chk_payment_not_both CHECK (NOT (member_confirmed AND voided))
);

CREATE INDEX idx_payment_contribution ON contribution_payment(contribution_id);
CREATE INDEX idx_payment_unconfirmed  ON contribution_payment(contribution_id)
    WHERE member_confirmed = FALSE AND voided = FALSE;

-- 2. Move payments recorded before this migration (if any)
INSERT INTO contribution_payment
    (contribution_id, amount, paid_date, recorded_by, recorded_at, member_confirmed, member_confirmed_at)
SELECT id, amount, paid_date, recorded_by, COALESCE(recorded_at, now()),
       member_confirmed, member_confirmed_at
FROM contribution
WHERE status IN ('on_time', 'late');

-- 3. Reshape the contribution table
ALTER TABLE contribution DROP CONSTRAINT IF EXISTS chk_paid_has_details;
ALTER TABLE contribution DROP CONSTRAINT IF EXISTS chk_confirm_needs_payment;
ALTER TABLE contribution DROP CONSTRAINT IF EXISTS contribution_status_check;
DROP INDEX IF EXISTS idx_contribution_member;

ALTER TABLE contribution ADD COLUMN paid_amount NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE contribution ADD COLUMN completed_date DATE;

UPDATE contribution
SET paid_amount = amount, completed_date = paid_date
WHERE status IN ('on_time', 'late');

ALTER TABLE contribution
    DROP COLUMN paid_date,
    DROP COLUMN recorded_by,
    DROP COLUMN recorded_at,
    DROP COLUMN member_confirmed,
    DROP COLUMN member_confirmed_at;

ALTER TABLE contribution ADD CONSTRAINT contribution_status_check
    CHECK (status IN ('pending', 'partial', 'on_time', 'late', 'missed'));

-- The database refuses an overpayment
ALTER TABLE contribution ADD CONSTRAINT chk_paid_amount_range
    CHECK (paid_amount >= 0 AND paid_amount <= amount);

-- The status must always agree with the money paid
ALTER TABLE contribution ADD CONSTRAINT chk_status_matches_paid CHECK (
    (status IN ('pending', 'missed') AND paid_amount = 0)
    OR (status = 'partial' AND paid_amount > 0 AND paid_amount < amount)
    OR (status IN ('on_time', 'late') AND paid_amount = amount AND completed_date IS NOT NULL)
);

CREATE INDEX idx_contribution_member ON contribution(member_id);

-- 4. A recorded payment can never be edited or deleted. Only two things may change:
--    the member confirms it, or the recorder voids it (while unconfirmed).
CREATE FUNCTION protect_contribution_payment() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'contribution_payment rows cannot be deleted';
    END IF;
    IF NEW.contribution_id <> OLD.contribution_id
       OR NEW.amount <> OLD.amount
       OR NEW.paid_date <> OLD.paid_date
       OR NEW.recorded_by <> OLD.recorded_by THEN
        RAISE EXCEPTION 'a recorded payment cannot be changed';
    END IF;
    IF OLD.voided THEN
        RAISE EXCEPTION 'a voided payment cannot be changed';
    END IF;
    IF OLD.member_confirmed AND NOT NEW.member_confirmed THEN
        RAISE EXCEPTION 'a confirmation cannot be withdrawn';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_payment_protect
    BEFORE UPDATE OR DELETE ON contribution_payment
    FOR EACH ROW EXECUTE FUNCTION protect_contribution_payment();