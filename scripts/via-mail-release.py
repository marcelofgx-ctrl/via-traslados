"""Owner-guarded API-only Gmail bridge release. No live test bookings, DDL, WEB or APK writes."""
import hashlib,json,os,pathlib,runpy,subprocess,sys,time,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
package=pathlib.Path(sys.argv[1]);package.mkdir(parents=True,exist_ok=False)
p=runpy.run_path(str(root/'scripts/apk-publish.py'))
WEB,API,ORIGIN=p['WEB'],p['API'],p['ORIGIN']
web='c0db32bf-5b79-408d-a893-57401058af81'
old='409d3dae-580b-47d6-b2d8-4690eca664a9'
origin=p['active'](ORIGIN)
active,latest,version,bindings,provider=p['active'],p['latest'],p['version'],p['binding_map'],p['provider']
keys=['driver_app_active','driver_app_founder_offer','passenger_access_policy','trip_status_gmail']
snapshot={k:p['setting'](k) for k in keys}
assert json.loads(snapshot['driver_app_active'])['code']==4230
assert json.loads(snapshot['driver_app_founder_offer'])['code']==4232
def guard(api):
 assert active(API)==api and active(WEB)==web and active(ORIGIN)==origin
 assert {k:p['setting'](k) for k in keys}==snapshot,'Concurrent catalog/policy change'
def smoke(vid=None):
 host=p['live_url'](API,vid).rstrip('/')
 for path in ['/api/health','/api/public/passenger-access']:
  req=urllib.request.Request(host+path,headers={'Origin':'https://viatraslados.com','Cache-Control':'no-cache','User-Agent':'Via-Guest-Lifecycle-Release/1'})
  with urllib.request.urlopen(req,timeout=20) as res:
   assert res.status==200
   j=json.load(res)
   if path.endswith('health'):assert j['ok']
   else:assert isinstance(j['guestAllowed'],bool)
def retry(fn):
 for i in range(6):
  try:return fn()
  except Exception as exc:
   if i==5:raise
   print('Verification retry',i+1,type(exc).__name__,flush=True);time.sleep(5)
guard(old);assert latest(API)==old;smoke()
meta=version(API,old);bound=bindings(meta);rt=meta['resources']['script_runtime']
assert bound['VIA_GUEST_INTAKE_READY']['text']=='1'
assert all(k in bound for k in ('GMAIL_CLIENT_ID','GMAIL_CLIENT_SECRET','GMAIL_SENDER_EMAIL','GMAIL_TOKEN_KEY'))
sql=p['sql']
# Read only aggregate states and a pseudonymous match. No delivery, credentials or recipient fields.
trip=next((r['id'] for r in sql("SELECT id FROM bookings ORDER BY rowid DESC LIMIT 150") if hashlib.sha256(r['id'].upper().encode()).hexdigest()=='3ca7e72eb6eb04e36fa2012b816add04473e4c4fa168cfcedf1a2fc651fa79de'),None)
report={'enabled':snapshot['trip_status_gmail']=='1'}
report['states']=sql("""SELECT state,count(*) AS n, count(provider_id) AS acknowledged FROM trip_status_mail WHERE state IN ('pending','sending','accepted','uncertain','failed','skipped') AND audience='passenger' GROUP BY state""")
report['lastAccepted']=sql("""SELECT CAST((unixepoch()-max(claimed_at))/86400 AS INT) AS daysAgo FROM trip_status_mail WHERE state='accepted' AND provider_id IS NOT NULL""")
if trip:
 report['test']=sql("""SELECT kind,state,attempts,provider_id IS NOT NULL AS acknowledged FROM trip_status_mail WHERE booking_id=? AND audience='passenger' AND kind IN ('requested','quoted','accepted','confirmed') AND state IN ('pending','sending','accepted','uncertain','failed','skipped') ORDER BY id LIMIT 8""",[trip])
 report['phone']=sql("""SELECT CASE WHEN phone GLOB '09*' THEN 'local09' WHEN phone GLOB '9*' THEN 'local9' WHEN phone GLOB '*59809*' THEN 'prefixWithZero' WHEN phone GLOB '*5989*' THEN 'countryMobile' ELSE 'other' END AS format FROM bookings WHERE id=?""",[trip])
report['triggers']=sql("""SELECT count(*) n FROM sqlite_master WHERE type='trigger' AND tbl_name='bookings' AND lower(sql) LIKE '%trip_status_mail%'""")[0]['n']
(package/'mail-summary.json').write_text(json.dumps(report))
assert report['enabled'] and report['triggers']>=2, 'Disabled switch or unexpected queue schema; inspect report before changing settings'
assert sql("SELECT count(*) n FROM sqlite_master WHERE type='table' AND name='via_passenger_receipts'")[0]['n']==0
source=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
baseline=package/'baseline.mjs';baseline.write_text(source)
candidate=package/'candidate.mjs'
subprocess.run(['node',str(root/'scripts/via-mail-bridge.cjs'),str(baseline),str(candidate)],check=True,cwd=root,env={k:v for k,v in os.environ.items() if not k.startswith('CLOUDFLARE_')})
ddl=p['sql']("SELECT name,sql FROM sqlite_master WHERE type='table' AND name='booking_locations'")
assert len(ddl)==1
location=package/'locations.json';location.write_text(json.dumps(ddl[0]))
subprocess.run(['node',str(root/'tests/guest-lifecycle-api-exact.mjs'),str(baseline),str(candidate),str(location),'gmail'],check=True,cwd=root,env={k:v for k,v in os.environ.items() if not k.startswith('CLOUDFLARE_')})
guard(old);assert latest(API)==old
metadata={'main_module':'index.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'bindings':[{'name':k,'type':'inherit'} for k in bound],'annotations':{'workers/message':'Gmail authorization feedback, four existing passenger events and optional WhatsApp'}}
for k in ['usage_model','limits','placement','observability']:
 if rt.get(k) is not None:metadata[k]=rt[k]
typ,body=p['multipart']([('metadata',None,'application/json',json.dumps(metadata).encode()),('index.mjs','index.mjs','application/javascript+module',candidate.read_bytes())])
new=provider(p['worker_path'](API)+'/versions?bindings_inherit=strict',body,content_type=typ)['id']
assert bindings(version(API,new))==bound and version(API,new)['resources']['script_runtime']==rt
retry(lambda:smoke(new));guard(old);assert latest(API)==new
state={'existingGmailQueue':True,'syntheticHotelTest':True,'languageTests':True,'previousApi':old,'candidateApi':new,'webVersion':web,'originVersion':origin,'generalCode':4230,'founderCode':4232,'activated':False,'syntheticLifecycleVerified':True}
(package/'deployment.json').write_text(json.dumps(state,indent=2))
try:
 p['promote'](API,old,new);retry(smoke);guard(new)
 state['activated']=True;state['trafficPercent']=100;(package/'deployment.json').write_text(json.dumps(state,indent=2))
 print('GMAIL_BRIDGE_API_PRODUCTION_VERIFIED',json.dumps(state),flush=True)
except BaseException:
 if active(API)==new:p['promote'](API,new,old)
 print('GMAIL_BRIDGE_API_ROLLED_BACK',active(API),flush=True);raise
