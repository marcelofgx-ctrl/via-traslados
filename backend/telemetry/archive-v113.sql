-- Dedicated via-traffic-prod only. No raw IPs, HMACs, ciphertext, request paths or account identifiers.
-- Existing hourly retention job remains unchanged. Each eligible deletion archives a coarse daily aggregate
-- in the same SQLite transaction, so failed deletion cannot double-count. No change to the seven-day raw TTL.
CREATE TABLE IF NOT EXISTS traffic_archive_daily (
 utc_day INTEGER NOT NULL,
 country TEXT NOT NULL,
 events INTEGER NOT NULL DEFAULT 0,
 pages INTEGER NOT NULL DEFAULT 0,
 errors INTEGER NOT NULL DEFAULT 0,
 errors404 INTEGER NOT NULL DEFAULT 0,
 auth_errors INTEGER NOT NULL DEFAULT 0,
 errors429 INTEGER NOT NULL DEFAULT 0,
 errors5xx INTEGER NOT NULL DEFAULT 0,
 PRIMARY KEY (utc_day,country)
);
CREATE TRIGGER IF NOT EXISTS traffic_archive_expired_v113
BEFORE DELETE ON traffic_events
WHEN OLD.ts < unixepoch() - 604800
BEGIN
 INSERT INTO traffic_archive_daily(utc_day,country,events,pages,errors,errors404,auth_errors,errors429,errors5xx)
 VALUES(CAST(OLD.ts/86400 AS INTEGER),CASE WHEN OLD.country GLOB '[A-Z][A-Z]' THEN OLD.country ELSE 'XX' END,1,
 OLD.kind='page',OLD.kind='error',OLD.status=404,OLD.status IN (401,403),OLD.status=429,OLD.status>=500)
 ON CONFLICT(utc_day,country) DO UPDATE SET
 events=events+excluded.events,pages=pages+excluded.pages,errors=errors+excluded.errors,
 errors404=errors404+excluded.errors404,auth_errors=auth_errors+excluded.auth_errors,
 errors429=errors429+excluded.errors429,errors5xx=errors5xx+excluded.errors5xx;
END;
