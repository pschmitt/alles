-- "Ask a phone" takes over location requests (location is one more
-- property, with coordinates) and can target one device instead of all of a
-- user's phones. Pending location requests expire within 15 minutes anyway.
ALTER TABLE device_requests ADD COLUMN device_id TEXT;
ALTER TABLE device_requests ADD COLUMN latitude REAL;
ALTER TABLE device_requests ADD COLUMN longitude REAL;
ALTER TABLE device_requests ADD COLUMN accuracy REAL;
DROP INDEX device_requests_pending;
CREATE UNIQUE INDEX device_requests_pending
    ON device_requests (requester, recipient, property, IFNULL(device_id, ''))
    WHERE status = 'pending';
DROP TABLE location_requests;
