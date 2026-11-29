ALTER TABLE sessions ADD COLUMN impersonator_session_id INTEGER REFERENCES sessions(id) ON DELETE CASCADE;
ALTER TABLE sessions ADD COLUMN impersonation_expires_at INTEGER;
CREATE INDEX sessions_impersonator_session ON sessions(impersonator_session_id);
