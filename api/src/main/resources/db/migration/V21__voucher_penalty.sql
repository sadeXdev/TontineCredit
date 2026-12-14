-- Widen the allowed penalty kinds. The old CHECK has an unknown name, so find it by content.
DO $$
DECLARE c text;
BEGIN
    SELECT conname INTO c FROM pg_constraint
     WHERE conrelid = 'score_penalty'::regclass AND contype = 'c'
       AND pg_get_constraintdef(oid) LIKE '%treasurer_fraud%';
    IF c IS NOT NULL THEN
        EXECUTE format('ALTER TABLE score_penalty DROP CONSTRAINT %I', c);
    END IF;
END $$;

ALTER TABLE score_penalty ADD CONSTRAINT chk_score_penalty_kind
    CHECK (kind IN ('treasurer_fraud', 'recipient_fraud', 'voucher_fraud'));
