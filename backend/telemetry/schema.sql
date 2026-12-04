-- Dedicated telemetry database ONLY. Never apply to reservations.
CREATE TABLE IF NOT EXISTS traffic_meta (key TEXT PRIMARY KEY, value INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS traffic_events (
 id INTEGER PRIMARY KEY, ts INTEGER NOT NULL, ip_key TEXT NOT NULL, ip_cipher TEXT NOT NULL,
 country TEXT NOT NULL, route TEXT NOT NULL, method TEXT NOT NULL, status INTEGER NOT NULL,
 kind TEXT NOT NULL, source TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS traffic_events_ts ON traffic_events(ts,id);
CREATE INDEX IF NOT EXISTS traffic_events_ip_ts ON traffic_events(ip_key,ts);
CREATE TABLE IF NOT EXISTS traffic_reviews (
 event_key TEXT PRIMARY KEY, status TEXT NOT NULL CHECK(status IN ('reviewed','watch','dismissed')),
 actor TEXT NOT NULL, ts INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS traffic_access_log (
 id INTEGER PRIMARY KEY, ts INTEGER NOT NULL, actor TEXT NOT NULL, ip_key TEXT NOT NULL,
 reason TEXT NOT NULL
);
