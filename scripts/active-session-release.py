"""Owner-guarded API-only active staff session release. No live test bookings, DDL, WEB or APK writes."""
import hashlib,json,os,pathlib,runpy,subprocess,sys,time,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
package=pathlib.Path(sys.argv[1]);package.mkdir(parents=True,exist_ok=False)
p=runpy.run_path(str(root/'scripts/apk-publish.py'))
WEB,API,ORIGIN=p['WEB'],p['API'],p['ORIGIN']
web='c0db32bf-5b79-408d-a893-57401058af81'
old='543a927f-608f-475c-98d6-57f1073a2e91'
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
source=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
baseline=package/'baseline.mjs';baseline.write_text(source)
candidate=package/'candidate.mjs'
subprocess.run(['node',str(root/'scripts/active-session-build.cjs'),str(baseline),str(candidate)],check=True,cwd=root,env={k:v for k,v in os.environ.items() if not k.startswith('CLOUDFLARE_')})
subprocess.run(['node',str(root/'tests/active-session.mjs'),str(candidate)],check=True,cwd=root,env={k:v for k,v in os.environ.items() if not k.startswith('CLOUDFLARE_')})
ddl=p['sql']("SELECT name,sql FROM sqlite_master WHERE type='table' AND name='booking_locations'")
assert len(ddl)==1
location=package/'locations.json';location.write_text(json.dumps(ddl[0]))
subprocess.run(['node',str(root/'tests/guest-lifecycle-api-exact.mjs'),str(baseline),str(candidate),str(location),'gmail'],check=True,cwd=root,env={k:v for k,v in os.environ.items() if not k.startswith('CLOUDFLARE_')})
guard(old);assert latest(API)==old
metadata={'main_module':'index.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'bindings':[{'name':k,'type':'inherit'} for k in bound],'annotations':{'workers/message':'Refresh active staff sessions only on validated foreground use'}}
for k in ['usage_model','limits','placement','observability']:
 if rt.get(k) is not None:metadata[k]=rt[k]
typ,body=p['multipart']([('metadata',None,'application/json',json.dumps(metadata).encode()),('index.mjs','index.mjs','application/javascript+module',candidate.read_bytes())])
new=provider(p['worker_path'](API)+'/versions?bindings_inherit=strict',body,content_type=typ)['id']
assert bindings(version(API,new))==bound and version(API,new)['resources']['script_runtime']==rt
retry(lambda:smoke(new));guard(old);assert latest(API)==new
state={'activeSessionQA':True,'existingGmailQueue':True,'syntheticHotelTest':True,'languageTests':True,'previousApi':old,'candidateApi':new,'webVersion':web,'originVersion':origin,'generalCode':4230,'founderCode':4232,'activated':False,'syntheticLifecycleVerified':True}
(package/'deployment.json').write_text(json.dumps(state,indent=2))
try:
 p['promote'](API,old,new);retry(smoke);guard(new)
 state['activated']=True;state['trafficPercent']=100;(package/'deployment.json').write_text(json.dumps(state,indent=2))
 print('STAFF_SESSION_API_PRODUCTION_VERIFIED',json.dumps(state),flush=True)
except BaseException:
 if active(API)==new:p['promote'](API,new,old)
 print('STAFF_SESSION_API_ROLLED_BACK',active(API),flush=True);raise
