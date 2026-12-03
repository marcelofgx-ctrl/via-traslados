import sqlite3,pathlib
db=sqlite3.connect(':memory:')
db.executescript("""
CREATE TABLE bookings(id TEXT PRIMARY KEY,trip_date TEXT,trip_time TEXT,status TEXT,price_uyu INTEGER,updated_at TEXT);
CREATE TABLE booking_quotes(booking_id TEXT PRIMARY KEY,expected_schedule_revision INTEGER NOT NULL DEFAULT 0);
CREATE TABLE driver_assignments(booking_id TEXT PRIMARY KEY);
INSERT INTO bookings VALUES('VIA-TEST','2026-12-04','09:00','requested',NULL,'');
""")
db.executescript(pathlib.Path('backend/migrations/014_booking_schedule_changes.sql').read_text())
db.execute("UPDATE bookings SET trip_time='10:30' WHERE id='VIA-TEST'")
rev,old,new=db.execute('SELECT id,old_time,new_time FROM booking_schedule_changes').fetchone()
assert (old,new)==('09:00','10:30')
for stale in (0,rev+1):
 try:db.execute("INSERT INTO booking_quotes VALUES('VIA-TEST',?)",(stale,));raise AssertionError('stale quote allowed')
 except sqlite3.IntegrityError as e:assert 'VIA_QUOTE_SCHEDULE_CHANGED' in str(e)
db.execute("INSERT INTO booking_quotes VALUES('VIA-TEST',?)",(rev,))
assert db.execute('SELECT COUNT(*) FROM booking_quotes').fetchone()[0]==1
print('SCHEDULE_REVISION_ATOMIC_OK')
