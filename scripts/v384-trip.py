#!/usr/bin/env python3
"""V38.2 commercial Gmail: preserve exact active API, bindings, and rollback."""
import pathlib,os,runpy,json,sys,urllib.request,urllib.error,time,subprocess,shutil,secrets
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
out=pathlib.Path('/tmp/via-v384trip-api');out.mkdir(exist_ok=True)
state=out/'state.json'
tools=runpy.run_path('scripts/via-resilience-api-build.py')
P=tools['P'];M=tools['M'];cf=M['cf'];version=M['version']
API='via-traslados-api';WEB='via-traslados-web-prod'
DB='dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'
PATTERN='viatraslados.com/oauth/gmail/callback*'
NEW={'GMAIL_TOKEN_KEY','GMAIL_OAUTH_ENABLED','GMAIL_COMMERCIAL_SEND_ENABLED'}
def contract(v):return tools['contract'](API,v)
def meta(v):return tools['meta'](API,v)
def same_contract(new,old):
 b=contract(new);previous=contract(old)
 assert {k:v for k,v in b.items() if k not in NEW}==previous,'Existing bindings changed'
 assert set(b)==set(previous)|NEW,'Unexpected new bindings'
 assert b['GMAIL_TOKEN_KEY']['type']=='secret_text'
 assert all(b[k]['type']=='plain_text' for k in NEW-{'GMAIL_TOKEN_KEY'})
 return True
def cfreq(path,method='GET',body=None):
 req=urllib.request.Request('https://api.cloudflare.com/client/v4'+path,data=None if body is None else json.dumps(body).encode(),headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'},method=method)
 with urllib.request.urlopen(req,timeout=30) as r:j=json.load(r)
 assert j.get('success') is True,'Cloudflare operation failed'
 return j['result']
def route_preflight():
 zones=cfreq('/zones?name=viatraslados.com&account.id='+os.environ['CLOUDFLARE_ACCOUNT_ID'])
 assert len(zones)==1 and zones[0]['name']=='viatraslados.com' and zones[0]['account']['id']==os.environ['CLOUDFLARE_ACCOUNT_ID'],'Zone not verified'
 zone=zones[0]['id']
 routes=cfreq('/zones/'+zone+'/workers/routes')
 for r in routes:
  if r['pattern'].replace('https://','').replace('http://','')==PATTERN:
   assert r.get('script')==API,'Existing callback route belongs to another worker'
   return zone,r['id']
 return zone,None
def schema_add():
 # Only new, isolated tables and indexes; never modify bookings or staff records.
 sql=(root/'backend/migrations/012_commercial_gmail.sql').read_text()
 for statement in sql.split(';'):
  if not statement.strip():continue
  result=cfreq('/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/'+DB+'/query','POST',{'sql':statement+';'})
  assert all(r.get('success',True) for r in result)
def callback_smoke():
 req=urllib.request.Request('https://viatraslados.com/oauth/gmail/callback?state=invalid',headers={'Cache-Control':'no-cache','User-Agent':'Via-V382-Safe-Callback/1'})
 try:
  with urllib.request.urlopen(req,timeout=20) as r:code=r.status;body=r.read();headers=r.headers
 except urllib.error.HTTPError as e:code=e.code;body=e.read();headers=e.headers
 assert code==400 and b'No se complet' in body and headers.get('Cache-Control')=='no-store','Callback route not verified'


CRON='*/5 * * * *'
SCHEDULE_PATH='/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'+API+'/schedules'
D1_PATH='/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/'+DB+'/query'
def query(sql):
 result=cfreq(D1_PATH,'POST',{'sql':sql});assert all(x.get('success',True) for x in result);return result

def schedules():
 r=cfreq(SCHEDULE_PATH);return sorted(x['cron'] for x in r['schedules'])
def set_schedules(values):
 cfreq(SCHEDULE_PATH,'PUT',[{'cron':v} for v in sorted(set(values))]);assert schedules()==sorted(set(values))
def notice_schema():
 sql=(root/'backend/migrations/013_trip_notices.sql').read_text();before,trigger=sql.split('CREATE TRIGGER IF NOT EXISTS',1)
 for statement in before.split(';'):
  if statement.strip():query(statement+';')
 query('CREATE TRIGGER IF NOT EXISTS'+trigger)
 row=query("SELECT setting_value FROM service_settings WHERE setting_key='via_trip_notices_enabled'")[0]['results'];assert row==[{'setting_value':'0'}],'Notice already enabled; stop to avoid changing existing service'
 assert {'id','kind','state','expires_at'}.issubset({c['name'] for c in query('PRAGMA table_info(via_trip_notice_outbox)')[0]['results']})
def toggle_notice(on):
 query("UPDATE service_settings SET setting_value='"+('1' if on else '0')+"',updated_at=unixepoch(),updated_by='system' WHERE setting_key='via_trip_notices_enabled'")
 assert query("SELECT setting_value FROM service_settings WHERE setting_key='via_trip_notices_enabled'")[0]['results']==[{'setting_value':'1' if on else '0'}]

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
 req=urllib.request.Request(base+path,data=body,headers={'Content-Type':'application/json','Cache-Control':'no-cache','User-Agent':'Via-V382-ReadOnly-Smoke/1'},method=method)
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
  http(base,'/api/admin/commercial-mail/status',403)
  http(base,'/api/admin/commercial-mail/preview',403,'POST')
  http(base,'/api/admin/commercial-mail/authorize',403,'POST')
  http(base,'/api/admin/commercial-mail/send',403,'POST')
  http(base,'/api/admin/commercial-mail/draft',403,'POST')
def retry(fn):
 for attempt in range(5):
  try:return fn()
  except Exception:
   if attempt==4:raise
   time.sleep(3)
def prepare():
 s={'previous':version(API),'web':version(WEB),'schedules':schedules()}
 baseline(s);assert P['latest_uploaded_version'](API)==s['previous']
 smoke('https://via-traslados-api.marcelof-gx.workers.dev',True)
 b=contract(s['previous'])
 assert b.get('DB',{}).get('type')=='d1' and (b['DB'].get('id') or b['DB'].get('database_id'))==DB
 assert b.get('GMAIL_CLIENT_SECRET',{}).get('type')=='secret_text' and b.get('GMAIL_TOKEN_KEY',{}).get('type')=='secret_text'
 assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values())
 databases=[]
 for name,binding in b.items():
  if binding.get('type')!='d1':continue
  assert name in ('DB','POI_CACHE')
  databases.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':binding.get('id') or binding.get('database_id')})
 read_schema()
 assert b.get('RESEND_API_KEY',{}).get('type')=='secret_text' and 'RESEND_FROM' in b
 notice_schema()
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ['/api/health','/api/operator/requests','/api/admin/app-versions','/api/admin/commercial-mail/'])
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 (out/'api.mjs').write_text(tools['split'](code,'__viaV384TripBase')+'\n'+(root/'backend/v384-trip-addon.mjs').read_text())
 subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 rt=meta(s['previous'])['resources']['script_runtime']
 cfg={'name':API,'main':'./api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':databases}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg))
 baseline(s);state.write_text(json.dumps(s))
 print('Existing bindings preserved; isolated outbox created disabled; no secrets changed')
def verify():
 s=json.loads(state.read_text());baseline(s)
 target=P['latest_uploaded_version'](API);assert target!=s['previous']
 assert contract(target)==contract(s['previous'])
 assert all(meta(target)['resources']['script_runtime'].get(k)==meta(s['previous'])['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 preview='https://'+target[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 retry(lambda:smoke(preview,True));baseline(s)
 req=urllib.request.Request(preview+'/oauth/gmail/callback?state=invalid',headers={'User-Agent':'Via-V382-Safe-Callback/1','Cache-Control':'no-cache'})
 try:
  urllib.request.urlopen(req,timeout=20);raise AssertionError('Expected rejection')
 except urllib.error.HTTPError as e:assert e.code==400 and b'Referencia de diagn' in e.read()
 s['candidate']=target;state.write_text(json.dumps(s));print('V38.2 preview and permissions verified; production API unchanged',flush=True)
def promote(target,expected):
 assert version(API)==expected,'Concurrent API change'
 cf(API,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}],'annotations':{'workers/message':'V38.2 commercial preview / rollback'}})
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
 def check_callback():
  req=urllib.request.Request('https://viatraslados.com/oauth/gmail/callback?state=invalid',headers={'User-Agent':'Via-V382-Safe-Callback/1','Cache-Control':'no-cache'})
  try:
   urllib.request.urlopen(req,timeout=20);raise AssertionError('Expected rejection')
  except urllib.error.HTTPError as e:
   assert e.code==400 and b'Referencia de diagn' in e.read(),'Domain diagnostic not verified'
 retry(check_callback)
 assert schedules()==s['schedules'],'Concurrent schedule modification'
 desired=sorted(set(s['schedules']+[CRON]));s['desired']=desired;state.write_text(json.dumps(s))
 if desired!=s['schedules']:set_schedules(desired)
 assert version(API)==s['candidate'] and schedules()==desired
 toggle_notice(True)
 print('V38.4 API, commercial copy, transactional outbox and five-minute schedule active; no test email sent')

def rollback():
 if not state.exists():return
 s=json.loads(state.read_text())
 if s.get('candidate') and version(API)==s['candidate']:
  toggle_notice(False)
  if 'desired' in s and schedules()==s['desired'] and s['desired']!=s['schedules']:set_schedules(s['schedules'])
  promote(s['previous'],s['candidate']);retry(lambda:smoke('https://via-traslados-api.marcelof-gx.workers.dev',False))
  print('V38.2 API rollback verified',flush=True)
if __name__=='__main__':{'prepare':prepare,'verify':verify,'activate':activate,'rollback':rollback}[sys.argv[1]]()
