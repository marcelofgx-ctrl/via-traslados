import sqlite3,pathlib
db=sqlite3.connect(':memory:')
db.executescript("CREATE TABLE bookings(id TEXT PRIMARY KEY,status TEXT); CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT);")
db.executescript(pathlib.Path('backend/migrations/013_trip_notices.sql').read_text())
db.execute("INSERT INTO bookings VALUES('VIA-QA','confirmed')")
db.execute("UPDATE bookings SET status='en_route' WHERE id='VIA-QA'")
assert db.execute('SELECT count(*) FROM via_trip_notice_outbox').fetchone()[0]==0
db.execute("UPDATE service_settings SET setting_value='1'")
db.execute("UPDATE bookings SET status='confirmed' WHERE id='VIA-QA'")
db.execute("UPDATE bookings SET status='en_route' WHERE id='VIA-QA'")
db.execute("UPDATE bookings SET status='en_route' WHERE id='VIA-QA'")
db.execute("UPDATE bookings SET status='arrived' WHERE id='VIA-QA'")
assert db.execute('SELECT kind FROM via_trip_notice_outbox ORDER BY kind').fetchall()==[('arrived',),('en_route',)]
print('SQLite trigger and dedup OK')
