-- One avatar per user, served at /avatars/<key> (unguessable, so images work
-- without a bearer token). An uploaded photo wins; otherwise the server
-- caches the user's Gravatar or Home Assistant person picture.
CREATE TABLE avatars (
    username TEXT PRIMARY KEY NOT NULL,
    key TEXT NOT NULL UNIQUE,
    uploaded BLOB,
    uploaded_type TEXT,
    cached BLOB,
    cached_type TEXT,
    -- 'gravatar', 'home_assistant' or 'none'
    cached_source TEXT,
    fetched_at INTEGER NOT NULL DEFAULT 0,
    version INTEGER NOT NULL DEFAULT 1
);
