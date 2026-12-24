-- Proposal only: additive ACK storage against a synthetic outbox fixture.
-- Do not execute against D1 or reuse this fixture as a private schema export.
CREATE TABLE IF NOT EXISTS fixture_mobility_outbox (
  booking_id TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (
    kind IN ('requested', 'quoted', 'accepted', 'assigned', 'confirmed', 'cancelled')
  ),
  created_at INTEGER NOT NULL CHECK (created_at >= 0),
  PRIMARY KEY (booking_id, kind)
) WITHOUT ROWID;

INSERT INTO fixture_mobility_outbox (booking_id, kind, created_at) VALUES
  ('FIXTURE-BOOKING-001', 'requested', 1800000000),
  ('FIXTURE-BOOKING-001', 'assigned', 1800000001)
ON CONFLICT (booking_id, kind) DO NOTHING;

CREATE TABLE IF NOT EXISTS fixture_mobility_event_ack (
  recipient_key TEXT NOT NULL CHECK (length(recipient_key) = 46),
  booking_id TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (
    kind IN ('requested', 'quoted', 'accepted', 'assigned', 'confirmed', 'cancelled')
  ),
  acknowledged_at INTEGER NOT NULL CHECK (acknowledged_at >= 0),
  PRIMARY KEY (recipient_key, booking_id, kind)
) WITHOUT ROWID;
