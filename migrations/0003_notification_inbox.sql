CREATE TABLE notifications (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
    payload TEXT NOT NULL,
    expires_at INTEGER NOT NULL
);
CREATE INDEX notifications_user_cursor ON notifications (username, id);
CREATE INDEX notifications_expiry ON notifications (expires_at);
