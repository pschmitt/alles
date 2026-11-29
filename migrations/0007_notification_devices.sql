-- Public routing IDs are distinct from bearer tokens and survive upgrades.
ALTER TABLE sessions ADD COLUMN notification_device_id TEXT;
UPDATE sessions SET notification_device_id = lower(hex(randomblob(16)));
CREATE UNIQUE INDEX session_notification_device ON sessions(notification_device_id);
CREATE TRIGGER session_notification_device_insert
AFTER INSERT ON sessions WHEN NEW.notification_device_id IS NULL
BEGIN
    UPDATE sessions SET notification_device_id = lower(hex(randomblob(16))) WHERE id = NEW.id;
END;

-- NULL preserves delivery to every session of the recipient.
ALTER TABLE notifications ADD COLUMN device_id TEXT;
