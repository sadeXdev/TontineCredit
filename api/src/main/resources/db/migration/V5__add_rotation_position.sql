-- Position of each member in the pot order (1 = receives first)
ALTER TABLE group_membership
    ADD COLUMN rotation_position INTEGER CHECK (rotation_position >= 1);

-- Two members of the same group can never share a position.
-- DEFERRABLE: the check happens at the end of the transaction, so the order
-- can be rewritten (and later, two members swapped) in a single operation.
ALTER TABLE group_membership
    ADD CONSTRAINT uq_group_rotation_position
    UNIQUE (group_id, rotation_position) DEFERRABLE INITIALLY DEFERRED;