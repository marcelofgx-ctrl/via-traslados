-- Additive, no existing rows mutated. Apply only after QA authorization.
CREATE TABLE IF NOT EXISTS booking_schedule_negotiations (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 booking_id TEXT NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
 driver_id TEXT NOT NULL REFERENCES staff_users(id),
 original_status TEXT NOT NULL CHECK(original_status IN ('quoted','accepted','confirmed')),
 old_date TEXT NOT NULL, old_time TEXT NOT NULL, old_price INTEGER NOT NULL CHECK(old_price>0),
 requested_date TEXT NOT NULL, requested_time TEXT NOT NULL,
 counter_date TEXT, counter_time TEXT, counter_price INTEGER CHECK(counter_price BETWEEN 1 AND 10000000),
 state TEXT NOT NULL DEFAULT 'pending_driver' CHECK(state IN ('pending_driver','pending_passenger','approved','rejected','withdrawn','expired')),
 revision INTEGER NOT NULL DEFAULT 0,
 note TEXT NOT NULL DEFAULT '', counter_note TEXT NOT NULL DEFAULT '',
 decision_by TEXT, created_at INTEGER NOT NULL DEFAULT(unixepoch()),
 updated_at INTEGER NOT NULL DEFAULT(unixepoch()),
 expires_at INTEGER NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS via_schedule_one_open
 ON booking_schedule_negotiations(booking_id)
 WHERE state IN ('pending_driver','pending_passenger');
CREATE INDEX IF NOT EXISTS via_schedule_negotiation_driver
 ON booking_schedule_negotiations(driver_id,state,updated_at);
CREATE TABLE IF NOT EXISTS booking_schedule_negotiation_events(
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 negotiation_id INTEGER NOT NULL REFERENCES booking_schedule_negotiations(id) ON DELETE CASCADE,
 state TEXT NOT NULL, revision INTEGER NOT NULL, actor TEXT NOT NULL,
 created_at INTEGER NOT NULL DEFAULT(unixepoch())
);
CREATE TRIGGER IF NOT EXISTS via_schedule_negotiation_created
 AFTER INSERT ON booking_schedule_negotiations
 BEGIN
 INSERT INTO booking_schedule_negotiation_events(negotiation_id,state,revision,actor)
 VALUES(NEW.id,NEW.state,NEW.revision,'passenger');
 END;
CREATE TRIGGER IF NOT EXISTS via_schedule_negotiation_transition
 BEFORE UPDATE ON booking_schedule_negotiations
 WHEN OLD.state<>NEW.state
 BEGIN
 SELECT RAISE(ABORT,'VIA_CHANGE_TRANSITION')
 WHERE NOT ((OLD.state='pending_driver' AND NEW.state IN ('pending_passenger','approved','rejected','withdrawn','expired'))
 OR (OLD.state='pending_passenger' AND NEW.state IN ('approved','rejected','withdrawn','expired')));
 SELECT RAISE(ABORT,'VIA_CHANGE_STALE')
 WHERE NEW.revision<>OLD.revision+1 OR
 (NEW.state IN ('pending_passenger','approved') AND
  (NEW.expires_at<=unixepoch() OR NOT EXISTS(
 SELECT 1 FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id
 JOIN booking_quotes q ON q.booking_id=b.id
 WHERE b.id=NEW.booking_id AND a.driver_id=NEW.driver_id AND q.driver_id=NEW.driver_id
 AND b.status=NEW.original_status AND b.trip_date=NEW.old_date
 AND b.trip_time=NEW.old_time AND b.price_uyu=NEW.old_price AND q.price_uyu=NEW.old_price)));
 SELECT RAISE(ABORT,'VIA_CHANGE_COUNTER')
 WHERE NEW.state='pending_passenger' AND
 (NEW.counter_date IS NULL OR NEW.counter_time IS NULL OR NEW.counter_price IS NULL OR
  unixepoch(NEW.counter_date||'T'||NEW.counter_time||':00-03:00') IS NULL OR
  unixepoch(NEW.counter_date||'T'||NEW.counter_time||':00-03:00')<=unixepoch());
 SELECT RAISE(ABORT,'VIA_CHANGE_PAST')
 WHERE NEW.state='approved' AND
 (unixepoch(COALESCE(NEW.counter_date,NEW.requested_date)||'T'||COALESCE(NEW.counter_time,NEW.requested_time)||':00-03:00') IS NULL OR
  unixepoch(COALESCE(NEW.counter_date,NEW.requested_date)||'T'||COALESCE(NEW.counter_time,NEW.requested_time)||':00-03:00')<=unixepoch());
 SELECT RAISE(ABORT,'VIA_CHANGE_OVERLAP')
 WHERE NEW.state='approved' AND EXISTS(
 SELECT 1 FROM bookings target
 JOIN driver_assignments a ON a.driver_id=NEW.driver_id
 JOIN bookings other ON other.id=a.booking_id
 LEFT JOIN booking_routes tr ON tr.booking_id=target.id
 LEFT JOIN booking_routes othr ON othr.booking_id=other.id
 WHERE target.id=NEW.booking_id AND other.id<>target.id
 AND other.status NOT IN ('cancelled','completed')
 AND unixepoch(other.trip_date||' '||other.trip_time) <
 unixepoch(COALESCE(NEW.counter_date,NEW.requested_date)||' '||COALESCE(NEW.counter_time,NEW.requested_time))
 +MAX(3600,COALESCE(tr.duration_s,0))+1800
 AND unixepoch(other.trip_date||' '||other.trip_time)+MAX(3600,COALESCE(othr.duration_s,0))+1800 >
 unixepoch(COALESCE(NEW.counter_date,NEW.requested_date)||' '||COALESCE(NEW.counter_time,NEW.requested_time)));
 END;
CREATE TRIGGER IF NOT EXISTS via_schedule_negotiation_commit
 AFTER UPDATE ON booking_schedule_negotiations
 WHEN OLD.state<>NEW.state
 BEGIN
 INSERT INTO booking_schedule_negotiation_events(negotiation_id,state,revision,actor)
 VALUES(NEW.id,NEW.state,NEW.revision,COALESCE(NEW.decision_by,'system'));
 UPDATE booking_quotes SET price_uyu=COALESCE(NEW.counter_price,NEW.old_price)
 WHERE booking_id=NEW.booking_id AND driver_id=NEW.driver_id AND NEW.state='approved';
 UPDATE bookings SET trip_date=COALESCE(NEW.counter_date,NEW.requested_date),
 trip_time=COALESCE(NEW.counter_time,NEW.requested_time),price_uyu=COALESCE(NEW.counter_price,NEW.old_price),
 updated_at=datetime('now')
 WHERE id=NEW.booking_id AND NEW.state='approved';
 END;
CREATE TRIGGER IF NOT EXISTS via_schedule_negotiation_invalidate_booking
 AFTER UPDATE OF status,trip_date,trip_time,price_uyu ON bookings
 WHEN OLD.status IS NOT NEW.status OR OLD.trip_date IS NOT NEW.trip_date OR OLD.trip_time IS NOT NEW.trip_time OR OLD.price_uyu IS NOT NEW.price_uyu
 BEGIN
 UPDATE booking_schedule_negotiations SET state='expired',revision=revision+1,decision_by='system',updated_at=unixepoch()
 WHERE booking_id=NEW.id AND state IN ('pending_driver','pending_passenger');
 END;
CREATE TRIGGER IF NOT EXISTS via_schedule_negotiation_invalidate_assignment
 AFTER UPDATE OF driver_id ON driver_assignments WHEN OLD.driver_id<>NEW.driver_id
 BEGIN
 UPDATE booking_schedule_negotiations SET state='expired',revision=revision+1,decision_by='system',updated_at=unixepoch()
 WHERE booking_id=NEW.booking_id AND state IN ('pending_driver','pending_passenger');
 END;
CREATE TRIGGER IF NOT EXISTS via_schedule_negotiation_removed_assignment
 AFTER DELETE ON driver_assignments
 BEGIN
 UPDATE booking_schedule_negotiations SET state='expired',revision=revision+1,decision_by='system',updated_at=unixepoch()
 WHERE booking_id=OLD.booking_id AND state IN ('pending_driver','pending_passenger');
 END;
