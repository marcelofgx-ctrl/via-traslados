import sqlite3,pathlib
db=sqlite3.connect(':memory:')
db.executescript(pathlib.Path('backend/telemetry/schema.sql').read_text())
db.execute("INSERT INTO traffic_meta VALUES ('capture_since',100)")
for i in range(20):
 db.execute("INSERT INTO traffic_events(ts,ip_key,ip_cipher,country,route,method,status,kind,source) VALUES(?,?,?,?,?,?,?,?,?)",(600+i,'a'*64,'synthetic','UY','ruta_otra','GET',404,'error','web'))
rows=db.execute("SELECT ip_key,CAST(ts/300 AS INTEGER) bucket,COUNT(*) requests,SUM(status=404) errors404,SUM(status IN (401,403)) authErrors,SUM(status=429) errors429 FROM traffic_events WHERE ts BETWEEN ? AND ? AND kind='error' AND status<500 GROUP BY ip_key,bucket HAVING errors404>=15 OR authErrors>=10 OR errors429>=10 ORDER BY bucket DESC LIMIT 50",(100,900)).fetchall()
assert rows==[('a'*64,2,20,20,0,0)], rows
db.execute("INSERT INTO traffic_reviews VALUES (?,?,?,?)",('a'*64+':2','reviewed','synthetic-actor',900))
assert db.execute("SELECT status FROM traffic_reviews").fetchone()[0]=='reviewed'
db.execute("DELETE FROM traffic_events WHERE rowid IN (SELECT rowid FROM traffic_events WHERE ts<? LIMIT 500)",(1000,))
assert db.execute("SELECT count(*) FROM traffic_events").fetchone()[0]==0
print('TELEMETRY_SCHEMA_SQL_OK')
