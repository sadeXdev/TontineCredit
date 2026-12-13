-- A newly created admin gets a temporary password and must change it at first login
ALTER TABLE admin ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;