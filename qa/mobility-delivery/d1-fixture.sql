-- Synthetic tables only. This is not a migration or a private schema.
CREATE TABLE fixture_staff (
  id TEXT PRIMARY KEY, role TEXT NOT NULL, approved INTEGER NOT NULL,
  verified INTEGER NOT NULL, is_master INTEGER NOT NULL
) WITHOUT ROWID;
CREATE TABLE fixture_staff_session (
  id TEXT PRIMARY KEY, staff_id TEXT NOT NULL, expires_at INTEGER NOT NULL,
  revoked INTEGER NOT NULL
) WITHOUT ROWID;
CREATE TABLE fixture_customer_session (
  id TEXT PRIMARY KEY, customer_id TEXT NOT NULL, expires_at INTEGER NOT NULL,
  revoked INTEGER NOT NULL
) WITHOUT ROWID;
CREATE TABLE fixture_booking (
  id TEXT PRIMARY KEY, driver_id TEXT
) WITHOUT ROWID;
CREATE TABLE fixture_intent (
  request_id TEXT PRIMARY KEY, customer_id TEXT NOT NULL, booking_id TEXT NOT NULL,
  status TEXT NOT NULL, service_type TEXT NOT NULL
) WITHOUT ROWID;
CREATE TABLE fixture_mobility_outbox (
  booking_id TEXT NOT NULL, kind TEXT NOT NULL, created_at INTEGER NOT NULL,
  PRIMARY KEY (booking_id, kind)
) WITHOUT ROWID;
CREATE TABLE fixture_mobility_event_ack (
  recipient_key TEXT NOT NULL, booking_id TEXT NOT NULL, kind TEXT NOT NULL,
  acknowledged_at INTEGER NOT NULL,
  PRIMARY KEY (recipient_key, booking_id, kind)
) WITHOUT ROWID;
