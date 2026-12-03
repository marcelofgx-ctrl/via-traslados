CREATE TABLE IF NOT EXISTS booking_schedule_changes (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 booking_id TEXT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
 old_date TEXT NOT NULL, old_time TEXT NOT NULL, new_date TEXT NOT NULL, new_time TEXT NOT NULL,
 changed_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
);
CREATE INDEX IF NOT EXISTS booking_schedule_changes_latest ON booking_schedule_changes(booking_id,id DESC);
CREATE TRIGGER IF NOT EXISTS via_schedule_change_audit AFTER UPDATE OF trip_date,trip_time ON bookings
WHEN OLD.trip_date<>NEW.trip_date OR OLD.trip_time<>NEW.trip_time
BEGIN
 INSERT INTO booking_schedule_changes(booking_id,old_date,old_time,new_date,new_time) VALUES(NEW.id,OLD.trip_date,OLD.trip_time,NEW.trip_date,NEW.trip_time);
END;
CREATE TRIGGER IF NOT EXISTS via_quote_schedule_revision BEFORE INSERT ON booking_quotes
WHEN NEW.expected_schedule_revision<>COALESCE((SELECT MAX(id) FROM booking_schedule_changes WHERE booking_id=NEW.booking_id),0)
BEGIN
 SELECT RAISE(ABORT,'VIA_QUOTE_SCHEDULE_CHANGED');
END;
