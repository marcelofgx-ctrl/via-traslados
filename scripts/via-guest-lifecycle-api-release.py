"""Owner-guarded API-only guest lifecycle share release. No WEB/D1/APK writes."""
import hashlib,json,os,pathlib,runpy,subprocess,sys,time,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
package=pathlib.Path(sys.argv[1]);package.mkdir(parents=True,exist_ok=False)
p=runpy.run_path(str(root/'scripts/apk-publish.py'))
WEB,API,ORIGIN=p['WEB'],p['API'],p['ORIGIN']
web='87c776cf-fa2a-4cd9-8248-07bedff68886'
old='5214f1ae-7824-46be-95fe-0554174f62f2'
origin=p['active'](ORIGIN)
active,latest,version,bindings,provider=p['active'],p['latest'],p['version'],p['binding_map'],p['provider']
keys=['driver_app_active','driver_app_founder_offer','passenger_access_policy']
snapshot={k:p['setting'](k) for k in keys}
assert json.loads(snapshot['driver_app_active'])['code']==4226
assert json.loads(snapshot['driver_app_founder_offer'])['code']==4226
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
source=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
baseline=package/'baseline.mjs';baseline.write_text(source)
candidate=package/'candidate.mjs'
subprocess.run(['python3',str(root/'scripts/via-guest-lifecycle-api-patch.py'),str(baseline),str(candidate)],check=True,cwd=root)
ddl=p['sql']("SELECT name,sql FROM sqlite_master WHERE type='table' AND name='booking_locations'")
assert len(ddl)==1
location=package/'locations.json';location.write_text(json.dumps(ddl[0]))
subprocess.run(['node',str(root/'tests/guest-lifecycle-api-exact.mjs'),str(baseline),str(candidate),str(location)],check=True,cwd=root)
guard(old);assert latest(API)==old
metadata={'main_module':'index.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'bindings':[{'name':k,'type':'inherit'} for k in bound],'annotations':{'workers/message':'Optional guest status cards; preserve scoped quote capability'}}
for k in ['usage_model','limits','placement','observability']:
 if rt.get(k) is not None:metadata[k]=rt[k]
typ,body=p['multipart']([('metadata',None,'application/json',json.dumps(metadata).encode()),('index.mjs','index.mjs','application/javascript+module',candidate.read_bytes())])
new=provider(p['worker_path'](API)+'/versions?bindings_inherit=strict',body,content_type=typ)['id']
assert bindings(version(API,new))==bound and version(API,new)['resources']['script_runtime']==rt
retry(lambda:smoke(new));guard(old);assert latest(API)==new
state={'previousApi':old,'candidateApi':new,'webVersion':web,'originVersion':origin,'generalCode':4226,'founderCode':4226,'activated':False,'syntheticLifecycleVerified':True}
(package/'deployment.json').write_text(json.dumps(state,indent=2))
try:
 p['promote'](API,old,new);retry(smoke);guard(new)
 state['activated']=True;(package/'deployment.json').write_text(json.dumps(state,indent=2))
 print('GUEST_LIFECYCLE_API_PRODUCTION_VERIFIED',json.dumps(state),flush=True)
except BaseException:
 if active(API)==new:p['promote'](API,new,old)
 print('GUEST_LIFECYCLE_API_ROLLED_BACK',active(API),flush=True);raise
