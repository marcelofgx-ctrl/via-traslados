import os,json,urllib.request,re,sys
from datetime import datetime,timezone
from pathlib import Path
DB='dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'
CUTOFF='2026-11-29 13:10:06'
assert os.environ.get('GITHUB_RUN_ATTEMPT')=='1','One-shot operation; reruns forbidden'
base='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/'+DB
headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'}
def call(path='',payload=None):
 req=urllib.request.Request(base+path,data=json.dumps(payload).encode() if payload is not None else None,headers=headers)
 with urllib.request.urlopen(req,timeout=45) as r: j=json.load(r)
 assert j['success'], 'D1 API operation failed'
 return j['result']
def query(sql,params=()):
 r=call('/query',{'sql':sql,'params':list(params)})[0]
 assert r['success'],'SQL failed'
 return r
def rows(sql,params=()):return query(sql,params)['results']
def count(t):return rows('SELECT COUNT(*) AS n FROM "'+t+'"')[0]['n']
def ident(s):assert re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]*',s);return s
meta=call();assert meta['name']=='via-traslados-db' and meta['uuid']==DB,'Wrong database'
tables=[ident(r['name']) for r in rows("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE '_cf_%'")]
assert 'bookings' in tables
related=set()
for t in tables:
 if t=='bookings':continue
 fks=rows('PRAGMA foreign_key_list("'+t+'")')
 direct=[f for f in fks if f['table']=='bookings']
 columns=rows('PRAGMA table_info("'+t+'")')
 if direct:
  assert all(f['on_delete'].upper()=='CASCADE' and f['from']=='booking_id' and f['to']=='id' for f in direct), 'Unexpected FK: '+t
  related.add(t)
 elif any(c['name']=='booking_id' for c in columns):
  raise RuntimeError('Unreviewed booking relation: '+t)
expected={'booking_events','driver_assignments','booking_dispatch_releases','booking_quotes','booking_commission_ledger','booking_routes'}
assert expected<=related, 'Missing expected tables'
assert not rows('PRAGMA foreign_key_check'), 'Pre-existing FK violations'
assert not rows("SELECT 1 FROM bookings WHERE datetime(created_at) IS NULL LIMIT 1"), 'Unrecognized creation timestamp'
protected=[t for t in ['customers','staff_users','driver_vehicle_profiles','driver_identity_profiles','driver_commercial_profiles','service_settings','customer_sessions','staff_sessions','admin_audit'] if t in tables]
before={t:count(t) for t in sorted(related|{'bookings'})}
protected_before={t:count(t) for t in protected}
eligible=rows('SELECT status, COUNT(*) AS n FROM bookings WHERE datetime(created_at)<=? GROUP BY status',(CUTOFF,))
newer=rows('SELECT COUNT(*) AS n FROM bookings WHERE datetime(created_at)>?',(CUTOFF,))[0]['n']
bookmark=call('/time_travel/bookmark')['bookmark'];assert bookmark
report={'database':meta['name'],'cutoff_utc':CUTOFF,'bookmark_before':bookmark,'before':before,'eligible_by_status':eligible,'newer_before':newer,'protected_before':protected_before}
Path('purge-report.json').write_text(json.dumps(report,indent=2))
print(json.dumps(report),flush=True)
result=query('DELETE FROM bookings WHERE datetime(created_at)<=?',(CUTOFF,))
remaining=rows('SELECT COUNT(*) AS n FROM bookings WHERE datetime(created_at)<=?',(CUTOFF,))[0]['n']
after={t:count(t) for t in sorted(related|{'bookings'})}
protected_after={t:count(t) for t in protected}
violations=rows('PRAGMA foreign_key_check')
report.update({'remaining_old_bookings':remaining,'after':after,'protected_after':protected_after,'foreign_key_violations':len(violations),'deleted_direct':result.get('meta',{}).get('changes')})
Path('purge-report.json').write_text(json.dumps(report,indent=2))
print(json.dumps(report),flush=True)
assert remaining==0 and not violations,'Post-delete verification failed'
print('PURGE_VERIFIED',flush=True)
