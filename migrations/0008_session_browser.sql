-- Keep the browser family for the device picker. The raw User-Agent is discarded.
ALTER TABLE sessions ADD COLUMN browser TEXT;
