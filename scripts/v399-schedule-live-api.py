#!/usr/bin/env python3
"""V39.9 commercial preview only: preserve exact active API, bindings, and rollback."""
import pathlib,os,runpy,json,sys,urllib.request,urllib.error,time,subprocess,shutil
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
out=pathlib.Path('/tmp/via-v399-schedule-api');out.mkdir(exist_ok=True)
state=out/'state.json'
tools=runpy.run_path('scripts/via-resilience-api-build.py')
P=tools['P'];M=tools['M'];cf=M['cf'];version=M['version']
API='via-traslados-api';WEB='via-traslados-web-prod'
DB='dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'
def contract(v):return tools['contract'](API,v)
def meta(v):return tools['meta'](API,v)
def baseline(s):
 assert version(API)==s['previous'] and version(WEB)==s['web'],'Concurrent production change; stop'
def read_schema():
 required={
 'service_settings':{'setting_key','setting_value','updated_at','updated_by'},
 'staff_users':{'id','email','display_name','password_salt','password_hash','status','role','approved_at'},
 'staff_sessions':{'staff_id','revoked_at'},'staff_refresh_tokens':{'staff_id','revoked_at'},
 'staff_contacts':{'staff_id','phone','email_verified_at'},
 'staff_email_codes':{'staff_id'},'staff_password_resets':{'staff_id'},
 'driver_vehicle_profiles':{'staff_id'},'driver_commercial_profiles':{'staff_id'},
 'driver_identity_profiles':{'staff_id','review_state','reviewed_by','reviewed_at','review_note','review_action'},
 'driver_vehicle_prefill':{'staff_id'},'driver_operational_overrides':{'staff_id'},
 'driver_assignments':{'driver_id','booking_id'},'booking_quotes':{'driver_id','booking_id'},
 'bookings':{'id','status'},'booking_commission_ledger':{'driver_id','payment_status'},
 'admin_audit':{'actor_id','action','target','detail'}}
 url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/'+DB+'/query'
 for table,columns in required.items():
  req=urllib.request.Request(url,data=json.dumps({'sql':'PRAGMA table_info('+table+')'}).encode(),headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'},method='POST')
  with urllib.request.urlopen(req,timeout=25) as r:j=json.load(r)
  assert j['success'] and columns.issubset({c['name'] for c in j['result'][0]['results']}),'Required existing schema missing: '+table
def http(base,path,status,method='GET'):
 body=b'{}' if method in ('POST','PATCH') else None
 req=urllib.request.Request(base+path,data=body,headers={'Content-Type':'application/json','Cache-Control':'no-cache','User-Agent':'Via-V381-ReadOnly-Smoke/1'},method=method)
 try:
  with urllib.request.urlopen(req,timeout=20) as r:code=r.status;data=json.load(r)
 except urllib.error.HTTPError as e:code=e.code;data=json.load(e)
 assert code==status,(path,code,status)
 return data
def smoke(base,new):
 assert http(base,'/api/health',200).get('ok') is True
 assert isinstance(http(base,'/api/public/status',200).get('enabled'),bool)
 http(base,'/api/operator/requests',401)
 http(base,'/api/staff/driver-profile',401)
 http(base,'/api/admin/drivers',403)
 payload=http(base,'/api/app/version',200);assert 'release' in payload
 http(base,'/api/admin/app-versions',403)
 http(base,'/api/app/version/report',401,'POST')
 http(base,'/api/admin/drivers/00000000-0000-4000-8000-000000000000/lifecycle',403,'PATCH')
 if new:
  http(base,'/api/requests/VIA-00000000-000/schedule',404,'PATCH')
  http(base,'/api/admin/new-request-alerts',403)
  http(base,'/api/admin/new-request-alerts/00000000-0000-4000-8000-000000000000',403,'PATCH')
  http(base,'/api/admin/commercial-mail/status',403)
  http(base,'/api/admin/commercial-mail/preview',403,'POST')
  http(base,'/api/admin/commercial-mail/authorize',403,'POST')
  http(base,'/api/admin/commercial-mail/send',403,'POST')
def retry(fn):
 for attempt in range(5):
  try:return fn()
  except Exception:
   if attempt==4:raise
   time.sleep(3)
def migrate_schedule():
 # Additive and idempotent. The legacy quote API remains protected by the trigger.
 url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/'+DB+'/query'
 def query(sql):
  req=urllib.request.Request(url,data=json.dumps({'sql':sql}).encode(),headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'},method='POST')
  with urllib.request.urlopen(req,timeout=30) as r:j=json.load(r)
  assert j['success'] and all(x.get('success') for x in j['result'])
  return j['result'][0]['results']
 cols={c['name'] for c in query('PRAGMA table_info(booking_quotes)')}
 if 'expected_schedule_revision' not in cols:query('ALTER TABLE booking_quotes ADD COLUMN expected_schedule_revision INTEGER NOT NULL DEFAULT 0')
 sql=(root/'backend/migrations/014_booking_schedule_changes.sql').read_text()
 for statement in [sql[:sql.index('CREATE INDEX')],sql[sql.index('CREATE INDEX'):sql.index('CREATE TRIGGER')],sql[sql.index('CREATE TRIGGER'):sql.index('CREATE TRIGGER IF NOT EXISTS via_quote_schedule_revision')],sql[sql.index('CREATE TRIGGER IF NOT EXISTS via_quote_schedule_revision'):]]:
  query(statement.strip())
 print('SCHEDULE_SCHEMA_ADDITIVE_OK',flush=True)
def prepare():
 s={'previous':version(API),'web':version(WEB)}
 baseline(s);assert P['latest_uploaded_version'](API)==s['previous'],'Latest uploaded API differs from active; stop'
 smoke('https://via-traslados-api.marcelof-gx.workers.dev',False)
 b=contract(s['previous']);assert b.get('DB',{}).get('type')=='d1' and (b['DB'].get('id') or b['DB'].get('database_id'))==DB
 assert b.get('GMAIL_CLIENT_SECRET',{}).get('type')=='secret_text','Gmail secret is not protected'
 assert all(b.get(k,{}).get('type')=='plain_text' for k in ('GMAIL_CLIENT_ID','GMAIL_REDIRECT_URI','GMAIL_SENDER_EMAIL')),'Gmail bindings missing'
 assert 'GMAIL_TOKEN_KEY' in b,'Existing Gmail binding must be preserved'
 assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values()),'Unexpected binding type; do not change runtime'
 databases=[]
 for name,binding in b.items():
  if binding.get('type')!='d1':continue
  assert name in ('DB','POI_CACHE'),'Unexpected D1 binding'
  databases.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':binding.get('id') or binding.get('database_id')})
 read_schema()
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ['/api/health','/api/operator/requests','/api/staff/driver-profile','viaPoiHandle','/api/admin/app-versions']) and '/api/admin/commercial-mail/' in code,'Unexpected live source'
 assert 'booking_id,driver_id,price_uyu,commission_bps' in code and 'END FROM staff_users u' in code,'Live quote SQL contract changed'
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 (out/'api.mjs').write_text(tools['split'](code,'__viaV399Base')+'\n'+(root/'backend/v399-live-schedule.mjs').read_text())
 subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 rt=meta(s['previous'])['resources']['script_runtime']
 cfg={'name':API,'main':'./api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':databases}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg))
 baseline(s);assert P['latest_uploaded_version'](API)==s['previous']
 state.write_text(json.dumps(s));migrate_schedule();print('V39.9 exact active source and additive schedule schema verified; no booking rows modified',flush=True)
def verify():
 s=json.loads(state.read_text());baseline(s)
 target=P['latest_uploaded_version'](API);assert target!=s['previous']
 assert contract(target)==contract(s['previous']),'Binding contract changed'
 assert all(meta(target)['resources']['script_runtime'].get(k)==meta(s['previous'])['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 preview='https://'+target[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 retry(lambda:smoke(preview,True));baseline(s)
 s['candidate']=target;state.write_text(json.dumps(s));print('V39.9 preview and permissions verified; production API unchanged',flush=True)
def promote(target,expected):
 assert version(API)==expected,'Concurrent API change'
 cf(API,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}],'annotations':{'workers/message':'V39.9 commercial preview / rollback'}})
 for _ in range(15):
  if version(API)==target:return
  time.sleep(2)
 raise AssertionError('Activation did not converge')
def activate():
 s=json.loads(state.read_text());baseline(s)
 assert P['latest_uploaded_version'](API)==s['candidate'] and contract(s['candidate'])==contract(s['previous'])
 promote(s['candidate'],s['previous'])
 retry(lambda:smoke('https://via-traslados-api.marcelof-gx.workers.dev',True))
 assert version(API)==s['candidate'] and version(WEB)==s['web']
 print('V39.9 API active; WEB unchanged; no production data mutations',flush=True)
def rollback():
 if not state.exists():return
 s=json.loads(state.read_text())
 if s.get('candidate') and version(API)==s['candidate']:
  promote(s['previous'],s['candidate']);retry(lambda:smoke('https://via-traslados-api.marcelof-gx.workers.dev',False))
  print('V39.9 API rollback verified',flush=True)
if __name__=='__main__':{'prepare':prepare,'verify':verify,'activate':activate,'rollback':rollback}[sys.argv[1]]()
