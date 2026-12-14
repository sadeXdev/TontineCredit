CREATE TABLE announcement (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id      UUID NOT NULL REFERENCES tontine_group(id),
    author_id     UUID NOT NULL REFERENCES member(id),
    title         VARCHAR(120) NOT NULL,
    body          VARCHAR(2000) NOT NULL,
    created_at    TIMESTAMP NOT NULL DEFAULT now(),
    retracted_at  TIMESTAMP,
    retracted_by  UUID REFERENCES member(id)
);

CREATE INDEX idx_announcement_group ON announcement (group_id, created_at DESC);

-- Append-only: the only allowed change is retracting once. Nothing is ever deleted.
CREATE OR REPLACE FUNCTION announcement_guard() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'announcements cannot be deleted';
    END IF;
    IF OLD.retracted_at IS NOT NULL
       OR NEW.retracted_at IS NULL
       OR NEW.title <> OLD.title OR NEW.body <> OLD.body
       OR NEW.group_id <> OLD.group_id OR NEW.author_id <> OLD.author_id
       OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'announcements can only be retracted, once';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_announcement_guard
    BEFORE UPDATE OR DELETE ON announcement
    FOR EACH ROW EXECUTE FUNCTION announcement_guard();