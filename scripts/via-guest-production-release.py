"""Publish the reviewed guest web/API pair, preserving the default registered mode."""
import base64,concurrent.futures,hashlib,json,os,pathlib,runpy,subprocess,sys,time,urllib.parse,urllib.request,urllib.error
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
work=pathlib.Path(sys.argv[1]);package=pathlib.Path(sys.argv[2]);approved=pathlib.Path(sys.argv[3])
os.chdir(work)
m=runpy.run_path('scripts/via-resilience-api-build.py')
P,R,H=m['P'],m['M'],m['H']; WEB,API=m['WEB'],m['API']
p=runpy.run_path(str(root/'scripts/apk-publish.py'))
provider,active,latest,version,bindings,sql=p['provider'],p['active'],p['latest'],p['version'],p['binding_map'],p['sql']
oldapi='a8e70135-04e2-40dc-917e-2bbe1158724d';oldweb='5cea6598-356e-4515-9991-dcd2e88d11e6'
digest=lambda b:hashlib.sha256(b).hexdigest()
report=json.loads((package/'release-inventory.json').read_text())
assert report==json.loads(approved.read_text()),'Candidate web inventory differs from reviewed QA'
assert report['apiVersion']==oldapi and report['webVersion']==oldweb
assert active(API)==latest(API)==oldapi and active(WEB)==latest(WEB)==oldweb
def secure():
 rows=sql('SELECT setting_value FROM service_settings WHERE setting_key=?',['passenger_access_policy'])
 assert len(rows)<=1 and (not rows or json.loads(rows[0]['setting_value'])=='registered'),'Guest mode is not safely disabled'
 return rows
initialpolicy=secure()
general=p['setting']('driver_app_active');offer=p['setting']('driver_app_founder_offer')
assert json.loads(offer)['code']==4222
assert json.loads(general)['code']==json.loads(offer)['activeCode']
source=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
assert digest(source.encode())=='bdce7ce5015579672d6d6a8ce3a90f944af64a6593289cbaad561d602ab6e1ae'
(package/'baseline-api.mjs').write_text(source)
subprocess.run(['node',str(root/'scripts/via-guest-api-candidate.cjs'),str(package/'baseline-api.mjs'),str(package/'candidate-api.mjs'),digest(source.encode())],check=True,cwd=root)
newcode=(package/'candidate-api.mjs').read_bytes()
assert digest(newcode)=='deff31506bf3144c0de6a2b380d643c0139499c33468ea2f8f8fc331f1a57e62','API candidate differs from reviewed QA'
websource=R['O']['get_live_worker_source']()
assert all(s in websource for s in ['VIA_TRAFFIC_CAPTURE','TRAFFIC_BUDGET','env.ASSETS.fetch(request)'])
(package/'web.mjs').write_text(websource)
oldmeta={n:version(n,v) for n,v in [(API,oldapi),(WEB,oldweb)]}
bapi=bindings(oldmeta[API]);bweb=bindings(oldmeta[WEB])
assert 'VIA_GUEST_INTAKE_READY' not in bapi
assert {'DB','PUBLIC_ORIGIN','TURNSTILE_SECRET_KEY','OTP_PEPPER','VIA_PRIVATE_APKS'}<=set(bapi)
assert bapi['PUBLIC_ORIGIN'].get('text')=='https://viatraslados.com'
assert {'ASSETS','VIA_POI_API','POI_CACHE','TRAFFIC_DB','TRAFFIC_BUDGET'}<=set(bweb)
def meta(n,main,mark):
 rt=oldmeta[n]['resources']['script_runtime']
 r={'main_module':main,'compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'bindings':[{'name':key,'type':'inherit'} for key in bindings(oldmeta[n])],'annotations':{'workers/message':mark}}
 for k in ['usage_model','limits','placement','observability']:
  if rt.get(k) is not None:r[k]=rt[k]
 return r
def stage(n,metadata,filename,data):
 parts=[('metadata',None,'application/json',json.dumps(metadata).encode()),(filename,filename,'application/javascript+module',data)]
 mime,body=p['multipart'](parts)
 result=provider(p['worker_path'](n)+'/versions?bindings_inherit=strict',body,content_type=mime)
 return result['id']
def verify_meta(n,vid,extra=False):
 v=version(n,vid);before=bindings(oldmeta[n]);after=bindings(v)
 if extra:
  r=after.pop('VIA_GUEST_INTAKE_READY',None);assert r and r['type']=='plain_text' and r.get('text')=='1'
 assert before==after,'Binding drift '+n
 assert oldmeta[n]['resources']['script_runtime']==v['resources']['script_runtime'],'Runtime drift '+n
def guard(a,w):
 assert active(API)==a and active(WEB)==w
 assert p['setting']('driver_app_active')==general and p['setting']('driver_app_founder_offer')==offer
 assert secure()==initialpolicy
def retry(fn):
 for i in range(7):
  try:return fn()
  except Exception:
   if i==6:raise
   time.sleep(5)
def fetch(url,method='GET',body=None,origin=False):
 headers={'User-Agent':'Via-Passenger-Release-Verification/1','Cache-Control':'no-cache'}
 if origin:headers['Origin']='https://viatraslados.com'
 if body is not None:headers['Content-Type']='application/json'
 req=urllib.request.Request(url,headers=headers,data=json.dumps(body).encode() if body is not None else None,method=method)
 try:
  with urllib.request.urlopen(req,timeout=25) as r:return r.status,r.read()
 except urllib.error.HTTPError as e:return e.code,e.read()
def smoke(host):
 for path,status in [('/api/health',200),('/api/public/status',200),('/api/app/version',401),('/api/operator/requests',401),('/api/admin/passenger-access',403)]:
  code,_=fetch(host+path);assert code==status,(path,code)
 code,body=fetch(host+'/api/public/passenger-access',origin=True)
 assert code==200 and json.loads(body)=={'guestAllowed':False},'Registered default not enforced'
 code,_=fetch(host+'/api/requests/guest','POST',{},True);assert code in (403,503),'Guest entry is not closed'
 code,_=fetch(host+'/api/admin/passenger-access','PATCH',{'mode':'guest_uy'},True);assert code==403,'Unauthenticated setting write accepted'
def verify_web(host,expected,reference=None):
 def one(n):
  url=host+'/'+urllib.parse.quote(n,safe='/')
  data=P['get'](url)[0]
  if n.endswith('.html'):
   data=R['O']['sanitize_html'](data)
   if digest(data)!=expected[n] and reference:
    ref=R['O']['sanitize_html'](P['get'](reference+'/'+urllib.parse.quote(n,safe='/'))[0])
    assert digest(ref)==expected[n] and H['html_tokens'](data)==H['html_tokens'](ref),n
    return
  assert digest(data)==expected[n],n
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(one,expected))
def url(n,v=None):return p['live_url'](n,v).rstrip('/')
# Upload assets using existing static asset API, preserving every approved byte.
candidate=package/'candidate'
manifest={};byhash={}
for n,sha in report['after'].items():
 blob=(candidate/n).read_bytes();assert digest(blob)==sha
 key=sha[:32]
 if key in byhash:assert pathlib.Path(n).suffix==pathlib.Path(byhash[key]).suffix,'Asset MIME ambiguity'
 byhash[key]=n;manifest['/'+n]={'hash':key,'size':len(blob)}
guard(oldapi,oldweb)
session=provider(p['worker_path'](WEB)+'/assets-upload-session',{'manifest':manifest})
jwt=session['jwt'];completed=jwt if not session.get('buckets') else None
for bucket in session.get('buckets',[]):
 parts=[]
 for key in bucket:
  assert key in byhash
  blob=(candidate/byhash[key]).read_bytes();assert digest(blob)[:32]==key
  parts.append((key,key,'application/octet-stream',base64.b64encode(blob)))
 mime,body=p['multipart'](parts);res=provider('/workers/assets/upload?base64=true',body,content_type=mime,token=jwt)
 if res and res.get('jwt'):completed=res['jwt']
assert completed,'Incomplete web asset upload'
webmeta=meta(WEB,'web.mjs','Passenger access 1.4.27 web '+oldweb)
webmeta['bindings']=[b for b in webmeta['bindings'] if b['name']!='ASSETS']+[{'name':'ASSETS','type':'assets'}]
webmeta['assets']={'jwt':completed,'config':{'run_worker_first':['/api/*']}}
newweb=stage(WEB,webmeta,'web.mjs',websource.encode())
verify_meta(WEB,newweb);retry(lambda:verify_web(url(WEB,newweb),report['after']))
print('WEB_CANDIDATE_VERIFIED',newweb,flush=True)
guard(oldapi,oldweb)
apimeta=meta(API,'index.mjs','Passenger access 1.4.27 API '+oldapi)
apimeta['bindings'].append({'name':'VIA_GUEST_INTAKE_READY','type':'plain_text','text':'1'})
newapi=stage(API,apimeta,'index.mjs',newcode)
verify_meta(API,newapi,True);retry(lambda:smoke(url(API,newapi)))
print('API_CANDIDATE_VERIFIED',newapi,flush=True)
guard(oldapi,oldweb)
assert latest(API)==newapi and latest(WEB)==newweb
state={'oldApi':oldapi,'oldWeb':oldweb,'newApi':newapi,'newWeb':newweb,'registeredDefault':True,'founderCode':4222,'generalCode':json.loads(general)['code'],'activated':False}
(package/'deployment.json').write_text(json.dumps(state,indent=2))
try:
 p['promote'](WEB,oldweb,newweb)
 retry(lambda:verify_web('https://viatraslados.com',report['after'],url(WEB,newweb)))
 guard(oldapi,newweb)
 p['promote'](API,oldapi,newapi)
 retry(lambda:smoke(url(API)))
 guard(newapi,newweb)
 state['activated']=True;(package/'deployment.json').write_text(json.dumps(state,indent=2))
 print('PASSENGER_ACCESS_PRODUCTION_VERIFIED',json.dumps(state),flush=True)
except Exception:
 # Only revert versions owned by this run. Do not modify the access policy or other settings.
 if active(API)==newapi:p['promote'](API,newapi,oldapi)
 if active(WEB)==newweb:p['promote'](WEB,newweb,oldweb)
 print('PASSENGER_ACCESS_ROLLBACK',active(API),active(WEB),flush=True)
 raise
