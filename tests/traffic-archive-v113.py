import sqlite3,pathlib,time
db=sqlite3.connect(':memory:')
db.executescript(pathlib.Path('backend/telemetry/schema.sql').read_text())
migration=pathlib.Path('backend/telemetry/archive-v113.sql').read_text()
db.executescript(migration);db.executescript(migration)
now=int(time.time());old=now-8*86400
def event(ts,country,status,kind):
 db.execute("INSERT INTO traffic_events(ts,ip_key,ip_cipher,country,route,method,status,kind,source) VALUES(?,?,?,?,?,?,?,?,?)",(ts,'a'*64,'synthetic',country,'ruta_otra','GET',status,kind,'web'))
for _ in range(18):event(old,'JP',404,'error')
event(old,'UY',204,'page')
event(now,'UY',204,'page')
db.commit()
delete="DELETE FROM traffic_events WHERE rowid IN (SELECT rowid FROM traffic_events WHERE ts < ? ORDER BY ts LIMIT 500)"
db.execute(delete,(now-7*86400,))
assert db.execute("SELECT SUM(events) FROM traffic_archive_daily").fetchone()[0]==19
db.rollback()
assert db.execute("SELECT COUNT(*) FROM traffic_events").fetchone()[0]==20
assert db.execute("SELECT COUNT(*) FROM traffic_archive_daily").fetchone()[0]==0
db.execute(delete,(now-7*86400,));db.commit()
db.execute(delete,(now-7*86400,));db.commit()
assert db.execute("SELECT country,events,pages,errors,errors404 FROM traffic_archive_daily ORDER BY country").fetchall()==[('JP',18,0,18,18),('UY',1,1,0,0)]
assert db.execute("SELECT COUNT(*) FROM traffic_events").fetchone()[0]==1
assert db.execute("SELECT SUM(accepted) FROM traffic_daily_budget").fetchone()[0]==20
db.execute("DELETE FROM traffic_events WHERE ts>=?",(now,))
assert db.execute("SELECT SUM(events) FROM traffic_archive_daily").fetchone()[0]==19
cols={r[1] for r in db.execute("PRAGMA table_info(traffic_archive_daily)")}
assert not cols.intersection({'ip_key','ip_cipher','actor','ts','route','id'})
print('ARCHIVE_ATOMIC_ROLLBACK_IDEMPOTENCE_AND_PRIVACY_OK')
