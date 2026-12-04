import sqlite3,pathlib,re
db=sqlite3.connect(':memory:')
db.executescript(pathlib.Path('backend/telemetry/schema.sql').read_text())
source=pathlib.Path('backend/traffic-groups.mjs').read_text()
g=re.search(r'GROUP_SQL=`(.*?)`',source,re.S)[1]
h=re.search(r'HISTORY_SQL=`(.*?)`',source,re.S)[1]
for ip,n in [('a'*64,35),('b'*64,12),('c'*64,60)]:
 for i in range(n):
  db.execute("INSERT INTO traffic_events(ts,ip_key,ip_cipher,country,route,method,status,kind,source) VALUES(?,?,?,?,?,?,?,?,?)",(600+i,ip,'synthetic','UY','inicio','GET',404 if ip[0]=='a' else 200,'error' if ip[0]=='a' else 'page','web'))
rows=db.execute(g,(0,900,0,900,0,900,0)).fetchall()
assert [r[1] for r in rows]==[60,35,12],rows
assert rows[1][-1]==1 and rows[0][-1]==0
first=db.execute(h,('c'*64,0,900,0)).fetchall()
second=db.execute(h,('c'*64,0,900,50)).fetchall()
assert len(first)==51 and len(second)==10 and first[50]==second[0] and first[0][1]>second[0][1]
print('GROUPED_IP_HISTORY_SQL_OK')
