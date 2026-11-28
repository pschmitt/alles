-- Timestamps are Unix milliseconds.

CREATE TABLE users (
    username TEXT PRIMARY KEY NOT NULL,
    subject TEXT NOT NULL UNIQUE,
    email TEXT,
    created_at INTEGER NOT NULL,
    last_login_at INTEGER NOT NULL
);

-- One per signed-in device. Only the SHA-256 of the bearer token is stored.
CREATE TABLE sessions (
    id INTEGER PRIMARY KEY,
    username TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
    token_hash BLOB NOT NULL UNIQUE,
    device_name TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    last_seen_at INTEGER NOT NULL
);
CREATE INDEX sessions_username ON sessions(username);

CREATE TABLE push_subscriptions (
    id INTEGER PRIMARY KEY,
    session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
    username TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
    endpoint TEXT NOT NULL UNIQUE,
    p256dh BLOB NOT NULL,
    auth BLOB NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX push_subscriptions_username ON push_subscriptions(username);

CREATE TABLE vapid_key (
    singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
    private_key BLOB NOT NULL,
    created_at INTEGER NOT NULL
);

-- The app's offline outbox lands here. The client-generated id makes a
-- retried upload idempotent: the stored outcome is returned again.
CREATE TABLE actions (
    id TEXT PRIMARY KEY NOT NULL,
    username TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
    kind TEXT NOT NULL,
    params TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('done', 'failed')),
    error TEXT,
    created_at INTEGER NOT NULL,
    processed_at INTEGER NOT NULL
);
CREATE INDEX actions_username ON actions(username, processed_at);

CREATE TABLE conversations (
    id TEXT PRIMARY KEY NOT NULL,
    username TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
    title TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);
CREATE INDEX conversations_username ON conversations(username, updated_at);

CREATE TABLE messages (
    id TEXT PRIMARY KEY NOT NULL,
    conversation_id TEXT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    role TEXT NOT NULL CHECK (role IN ('user', 'assistant')),
    content TEXT NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX messages_conversation ON messages(conversation_id, created_at);
