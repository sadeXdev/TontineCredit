-- Manager: the creator by default. Added in three steps so it is safe
-- even if rows already exist.
ALTER TABLE tontine_group ADD COLUMN manager_id UUID REFERENCES member(id);
UPDATE tontine_group SET manager_id = created_by;
ALTER TABLE tontine_group ALTER COLUMN manager_id SET NOT NULL;

-- Secretary: picked later by the manager, from members who accepted
ALTER TABLE tontine_group ADD COLUMN secretary_id UUID REFERENCES member(id);

-- Treasurer is no longer the creator by default, so it starts empty
ALTER TABLE tontine_group ALTER COLUMN treasurer_id DROP NOT NULL;

-- Rule 1: the three roles can never be the same person
ALTER TABLE tontine_group ADD CONSTRAINT chk_roles_distinct CHECK (
    (treasurer_id IS NULL OR treasurer_id <> manager_id)
    AND (secretary_id IS NULL OR secretary_id <> manager_id)
    AND (treasurer_id IS NULL OR secretary_id IS NULL OR treasurer_id <> secretary_id)
);

-- Rule 2: an active group must have all three roles filled
ALTER TABLE tontine_group ADD CONSTRAINT chk_active_requires_roles CHECK (
    status <> 'active'
    OR (treasurer_id IS NOT NULL AND secretary_id IS NOT NULL)
);