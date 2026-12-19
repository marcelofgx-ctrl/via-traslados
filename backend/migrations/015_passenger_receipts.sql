-- No triggers or backfill. Only successful operations on the new API can enqueue.
CREATE TABLE IF NOT EXISTS via_passenger_receipts (
 booking_id TEXT NOT NULL, kind TEXT NOT NULL CHECK(kind IN ('requested','quoted','accepted','confirmed')),
 state TEXT NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','sending','submitted','skipped','failed')),
 attempts INTEGER NOT NULL DEFAULT 0, due_at INTEGER NOT NULL DEFAULT (unixepoch()),
 created_at INTEGER NOT NULL DEFAULT (unixepoch()), result_code TEXT,
 PRIMARY KEY(booking_id,kind)
);
CREATE INDEX IF NOT EXISTS via_passenger_receipts_due ON via_passenger_receipts(state,due_at);
