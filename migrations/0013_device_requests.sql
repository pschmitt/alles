-- "Ask a phone": an admin asks a user's phone for one kind of status
-- (battery, network, sound, ...). The phone answers with a short list of
-- facts (JSON); like location requests, they expire after 15 minutes.
CREATE TABLE device_requests (
    id TEXT PRIMARY KEY,
    requester TEXT NOT NULL,
    recipient TEXT NOT NULL,
    property TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'shared', 'declined')),
    device TEXT,
    facts TEXT,
    answered_at INTEGER
);
CREATE INDEX device_requests_recipient ON device_requests (recipient, expires_at);
CREATE INDEX device_requests_requester ON device_requests (requester, expires_at);
CREATE UNIQUE INDEX device_requests_pending ON device_requests (requester, recipient, property)
    WHERE status = 'pending';
