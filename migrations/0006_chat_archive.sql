-- Archived Hermes conversations leave the list until unarchived (or a new
-- message brings them back).
ALTER TABLE conversations ADD COLUMN archived INTEGER NOT NULL DEFAULT 0;
