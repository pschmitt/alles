-- Announcements an admin puts on people's Home: for everyone, one user or
-- one of a user's devices, at a level (info, warning, critical). The admin
-- clears them; each user can dismiss one for themselves.
CREATE TABLE announcements (
    id TEXT PRIMARY KEY,
    author TEXT NOT NULL,
    -- NULL: everyone.
    recipient TEXT,
    -- One of the recipient's devices (notification device ID); NULL: all.
    device_id TEXT,
    level TEXT NOT NULL CHECK (level IN ('info', 'warning', 'critical')),
    title TEXT NOT NULL DEFAULT '',
    message TEXT NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX announcements_recipient ON announcements (recipient);
CREATE TABLE announcement_dismissals (
    announcement_id TEXT NOT NULL REFERENCES announcements (id) ON DELETE CASCADE,
    username TEXT NOT NULL,
    dismissed_at INTEGER NOT NULL,
    PRIMARY KEY (announcement_id, username)
);
