-- Additive notification outbox. Disabled by default. No real mail in QA.
CREATE TABLE IF NOT EXISTS via_trip_notice_outbox (
 id TEXT PRIMARY KEY, booking_id TEXT NOT NULL, kind TEXT NOT NULL CHECK(kind IN ('en_route','arrived','reminder')),
 driver_id TEXT, due_at INTEGER NOT NULL, expires_at INTEGER NOT NULL,
 state TEXT NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','sending','accepted','failed','skipped','uncertain')),
 claimed_at INTEGER, provider_id TEXT, error_code TEXT
);
CREATE INDEX IF NOT EXISTS via_trip_notice_due ON via_trip_notice_outbox(state,due_at,expires_at);
INSERT OR IGNORE INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES ('via_trip_notices_enabled','0',unixepoch(),'system');
CREATE TRIGGER IF NOT EXISTS via_pickup_notice_outbox AFTER UPDATE OF status ON bookings
WHEN ((OLD.status='confirmed' AND NEW.status='en_route') OR (OLD.status='en_route' AND NEW.status='arrived'))
 AND (SELECT setting_value FROM service_settings WHERE setting_key='via_trip_notices_enabled')='1'
BEGIN
 INSERT OR IGNORE INTO via_trip_notice_outbox(id,booking_id,kind,due_at,expires_at)
 VALUES(NEW.id||':'||NEW.status,NEW.id,NEW.status,unixepoch(),unixepoch()+1800);
END;
