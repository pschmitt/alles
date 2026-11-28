CREATE TABLE location_requests (
    id TEXT PRIMARY KEY,
    requester TEXT NOT NULL,
    recipient TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'shared', 'declined')),
    latitude REAL,
    longitude REAL,
    accuracy REAL
);
CREATE INDEX location_requests_recipient ON location_requests (recipient, expires_at);
CREATE INDEX location_requests_requester ON location_requests (requester, expires_at);
CREATE UNIQUE INDEX location_requests_pending ON location_requests (requester, recipient)
    WHERE status = 'pending';
