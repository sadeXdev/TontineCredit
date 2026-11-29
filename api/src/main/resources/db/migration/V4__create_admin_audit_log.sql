CREATE TABLE admin_audit_log (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    admin_id      UUID NOT NULL REFERENCES admin(id),
    action        VARCHAR(60) NOT NULL,
    target_type   VARCHAR(40),
    target_id     UUID,
    detail        TEXT,
    ip_address    VARCHAR(45),
    performed_at  TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_log_admin ON admin_audit_log(admin_id, performed_at);
CREATE INDEX idx_audit_log_time  ON admin_audit_log(performed_at DESC);

-- Append-only: the database refuses any change or deletion of existing rows
CREATE FUNCTION prevent_audit_modification() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'admin_audit_log is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_no_update_delete
    BEFORE UPDATE OR DELETE ON admin_audit_log
    FOR EACH ROW EXECUTE FUNCTION prevent_audit_modification();

CREATE TRIGGER trg_audit_no_truncate
    BEFORE TRUNCATE ON admin_audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION prevent_audit_modification();