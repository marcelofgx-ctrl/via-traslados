"""Exercise the exact server review predicate against synthetic in-memory SQLite."""
import sqlite3, re, json
from pathlib import Path
source=Path('backend/operational-v121.js').read_text()
sql=json.loads(re.search(r'export const reviewSQL=("(?:[^"\\]|\\.)*");',source).group(1))
db=sqlite3.connect(':memory:')
db.execute('CREATE TABLE bookings(id TEXT,status TEXT,trip_date TEXT,trip_time TEXT)')
rows=[
 ('past-request','requested','2000-01-01','09:30'),
 ('past-quote','quoted','2000-01-01','10:00'),
 ('past-accepted','accepted','2000-01-01','10:00'),
 ('past-confirmed','confirmed','2000-01-01','10:00'),
 ('future-accepted','accepted','2099-01-01','10:00'),
 ('future-confirmed','confirmed','2099-01-01','10:00'),
 ('active','in_progress','2000-01-01','10:00'),
 ('complete','completed','2000-01-01','10:00'),
 ('cancelled','cancelled','2000-01-01','10:00'),
 ('malformed','confirmed','2099-02-30','10:00'),
 ('null-date','accepted',None,'10:00'),
 ('bad-hour','quoted','2099-01-01','25:00')]
db.executemany('INSERT INTO bookings VALUES(?,?,?,?)',rows)
actual={i for (i,) in db.execute('SELECT b.id FROM bookings b WHERE '+sql)}
assert actual=={'past-request','past-quote','past-accepted','past-confirmed','malformed','null-date','bad-hour'},actual
assert list(db.execute('SELECT * FROM bookings'))==rows
print('SERVER_REVIEW_SQL_BOUNDARIES_AND_NO_MUTATION_OK')
