"""Validate the live trigger definitions and exercise quotes on an in-memory schema copy."""
import json
import os
from pathlib import Path
import re
import runpy
import sqlite3
import sys
import urllib.request

db_id = 'dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'
api = 'https://api.cloudflare.com/client/v4/accounts/' + os.environ['CLOUDFLARE_ACCOUNT_ID'] + '/d1/database/' + db_id + '/query'
def select(sql):
    assert sql.startswith('SELECT ')
    req = urllib.request.Request(api, data=json.dumps({'sql':sql}).encode(),
        headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'})
    with urllib.request.urlopen(req, timeout=40) as res:
        result = json.load(res)
    assert result['success'] and result['result'][0]['success']
    return result['result'][0]['results']

schema = select("SELECT type,name,sql FROM sqlite_schema WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' AND name NOT LIKE '\\_%' ESCAPE '\\' ORDER BY CASE type WHEN 'table' THEN 0 WHEN 'index' THEN 1 WHEN 'view' THEN 2 ELSE 3 END,rowid")
migration = Path('backend/migrations/014_admin_driving.sql').read_text()
original = Path('backend/migrations/011_operational_enforcement.sql').read_text()
def canon(s):
    return re.sub(r'\s+', ' ', s.strip().removesuffix(';').replace('IF NOT EXISTS ', '')).strip()
expected = migration if sys.argv[1]=='verify' else original
for stmt in expected.splitlines():
    if stmt.startswith('CREATE TRIGGER'):
        name = stmt.split('IF NOT EXISTS ')[1].split()[0]
        assert canon(next(x['sql'] for x in schema if x['name']==name))==canon(stmt), name+' schema mismatch'
db = sqlite3.connect(':memory:')
db.execute('PRAGMA foreign_keys=ON')
for row in schema:
    db.execute(row['sql'])
db.execute("INSERT INTO staff_users(id,email,display_name,password_salt,password_hash,iterations,role,status) VALUES('operator','a@example.invalid','Operador','salt','hash',100000,'admin','approved')")
db.execute("INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES('operator','090000000',1000)")
db.execute("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash) VALUES('VIA-EXAMPLE','Prueba','099','p@example.invalid','Origen','Destino','2026-12-03','10:00',1,1,'hash')")
def quote():
    db.execute("INSERT INTO booking_quotes(booking_id,driver_id,price_uyu,commission_bps) VALUES('VIA-EXAMPLE','operator',1320,0)")
if sys.argv[1]=='prepare':
    try: quote()
    except sqlite3.IntegrityError as e: assert 'VIA_PROFILE_NOT_ENABLED' in str(e), str(e)
    else: raise AssertionError('Baseline unexpectedly accepted')
    db.executescript(migration)
quote()
assert db.execute("SELECT b.status,b.price_uyu,a.driver_id,q.commission_bps FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id JOIN booking_quotes q ON q.booking_id=b.id").fetchone()==('quoted',1320,'operator',0)
db.execute("UPDATE staff_users SET role='driver' WHERE id='operator'")
try: db.execute("UPDATE driver_assignments SET driver_id='missing' WHERE booking_id='VIA-EXAMPLE'")
except sqlite3.IntegrityError as e: assert 'VIA_PROFILE_NOT_ENABLED' in str(e)
else: raise AssertionError('Ineligible reassignment accepted')
print('VERIFIED_SYNTHETIC_QUOTE_AND_ASSIGNMENT', sys.argv[1])
print('REQUEST_STATE',select("SELECT b.status,EXISTS(SELECT 1 FROM booking_quotes q WHERE q.booking_id=b.id) AS quoted FROM bookings b WHERE b.id='VIA-E18F33F7-8AA'"))
Path('/tmp/via-admin-wrangler.json').write_text(json.dumps({'name':'via-traslados-api','d1_databases':[{'binding':'DB','database_name':'via-traslados-db','database_id':db_id}]}))
