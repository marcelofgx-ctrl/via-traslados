CREATE TABLE IF NOT EXISTS trip_status_mail (
 id INTEGER PRIMARY KEY, booking_id TEXT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
 kind TEXT NOT NULL, audience TEXT NOT NULL CHECK(audience IN ('passenger','driver')), driver_id TEXT,
 price_uyu INTEGER, state TEXT NOT NULL DEFAULT 'pending', attempts INTEGER NOT NULL DEFAULT 0,
 due_at INTEGER NOT NULL DEFAULT(unixepoch()), claimed_at INTEGER, provider_id TEXT
);
CREATE INDEX IF NOT EXISTS trip_status_mail_queue ON trip_status_mail(state,due_at,id);
CREATE TRIGGER IF NOT EXISTS trip_status_mail_create AFTER INSERT ON bookings WHEN (SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail')='1'
BEGIN
 INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id,price_uyu) VALUES(NEW.id,NEW.status,'passenger',NULL,NEW.price_uyu);
 INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id,price_uyu) SELECT NEW.id,NEW.status,'driver',driver_id,NEW.price_uyu FROM driver_assignments WHERE booking_id=NEW.id;
END;
CREATE TRIGGER IF NOT EXISTS trip_status_mail_update AFTER UPDATE OF status ON bookings WHEN OLD.status<>NEW.status AND (SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail')='1'
BEGIN
 INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id,price_uyu) VALUES(NEW.id,NEW.status,'passenger',NULL,NEW.price_uyu);
 INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id,price_uyu) SELECT NEW.id,NEW.status,'driver',driver_id,NEW.price_uyu FROM driver_assignments WHERE booking_id=NEW.id;
END;
CREATE TRIGGER IF NOT EXISTS trip_mail_manual_assign AFTER INSERT ON driver_assignments WHEN (SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail')='1'
 AND NOT EXISTS(SELECT 1 FROM booking_quotes WHERE booking_id=NEW.booking_id AND driver_id=NEW.driver_id AND (SELECT status FROM bookings WHERE id=NEW.booking_id)='requested')
BEGIN
 INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id,price_uyu) SELECT id,'assigned','driver',NEW.driver_id,price_uyu FROM bookings WHERE id=NEW.booking_id;
END;
CREATE TRIGGER IF NOT EXISTS trip_mail_manual_reassign AFTER UPDATE OF driver_id ON driver_assignments WHEN OLD.driver_id<>NEW.driver_id AND (SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail')='1'
 AND NOT EXISTS(SELECT 1 FROM booking_quotes WHERE booking_id=NEW.booking_id AND driver_id=NEW.driver_id AND (SELECT status FROM bookings WHERE id=NEW.booking_id)='requested')
BEGIN
 INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id,price_uyu) SELECT id,'assigned','driver',NEW.driver_id,price_uyu FROM bookings WHERE id=NEW.booking_id;
END;
DROP TRIGGER IF EXISTS via_pickup_notice_outbox;
CREATE TRIGGER IF NOT EXISTS via_pickup_notice_outbox AFTER UPDATE OF status ON bookings
WHEN ((OLD.status='confirmed' AND NEW.status='en_route') OR (OLD.status='en_route' AND NEW.status='arrived'))
 AND (SELECT setting_value FROM service_settings WHERE setting_key='via_trip_notices_enabled')='1'
 AND COALESCE((SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail'),'0')<>'1'
BEGIN
 INSERT OR IGNORE INTO via_trip_notice_outbox(id,booking_id,kind,due_at,expires_at)
 VALUES(NEW.id||':'||NEW.status,NEW.id,NEW.status,unixepoch(),unixepoch()+1800);
END;
