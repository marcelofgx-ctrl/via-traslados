"""Guarded web-only visual update. Exact active WEB, no API/APK/D1 writes."""
import base64, concurrent.futures, hashlib, json, mimetypes, os, pathlib, runpy, subprocess, sys, time, urllib.parse, urllib.request, urllib.error
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
work,package,approved=map(pathlib.Path,sys.argv[1:4])
os.chdir(work)
m=runpy.run_path('scripts/via-resilience-api-build.py')
P,R,H=m['P'],m['M'],m['H']
p=runpy.run_path(str(root/'scripts/apk-publish.py'))
WEB,API,ORIGIN=p['WEB'],p['API'],p['ORIGIN']
old='22910b3d-1ab6-427b-8075-ad67d77376f6'
api='934c8ce6-6faf-4905-a7c9-8ea4d246e425'
baseline_web='5cea6598-356e-4515-9991-dcd2e88d11e6'
active,latest,version,bindings,provider=p['active'],p['latest'],p['version'],p['binding_map'],p['provider']
report=json.loads(approved.read_text())
assert report['apiVersion']=='fbc18300-5ea7-4ce0-bb76-a322c42f769e' and report['webVersion']==baseline_web
assert report['modified']==['app.js','store.js','sw.js'] and len(report['after'])==82
assert active(API)==latest(API)==api and active(WEB)==latest(WEB)==old
# Previous release proof, run 50212267985, sets these three served asset digests.
report['after'].update({'app.js':'b31d2ff5e4fe8563cd32b76fd473e8692866bfc90afe21a80d812e5ae254436a','store.js':'3ddfb5b868989ff67180353b86f4dd489ead69bfd975a887c2a61fd728e639c0','sw.js':'97838135f93b02e1e3ff3d2fe18ee579884ec8fc33c57d65f49c1412f3f081f8'})
package.mkdir(parents=True,exist_ok=False)
initial_latest=latest(WEB)
origin=active(ORIGIN)
setting_keys=['driver_app_active','driver_app_founder_offer','passenger_access_policy']
snapshot={key:p['setting'](key) for key in setting_keys}
assert json.loads(snapshot['driver_app_active'])['code']==4220
assert json.loads(snapshot['driver_app_founder_offer'])['code']==4224
assert bindings(version(API,api))['VIA_GUEST_INTAKE_READY']['text']=='1'
def guard(web,api_expected=api):
 assert active(API)==api_expected and active(ORIGIN)==origin and active(WEB)==web
 assert {key:p['setting'](key) for key in setting_keys}==snapshot,'Settings changed concurrently; abort'
digest=lambda b:hashlib.sha256(b).hexdigest()
def mime_for(n):
 ext=pathlib.Path(n).suffix.lower()
 override={'.html':'text/html','.js':'application/javascript','.mjs':'application/javascript','.css':'text/css','.json':'application/json','.webmanifest':'application/manifest+json','.svg':'image/svg+xml','.woff':'font/woff','.woff2':'font/woff2','.ico':'image/x-icon'}
 return override.get(ext) or mimetypes.guess_type(n)[0] or 'application/octet-stream'
def retrieve(url):
 req=urllib.request.Request(url,headers={'Cache-Control':'no-cache','User-Agent':'Via-Web-Release/2','Accept-Encoding':'identity'})
 with urllib.request.urlopen(req,timeout=35) as res:
  return res.status,res.headers,res.read()
def verify_one(host,n,expected,reference=None):
 url=host+'/'+urllib.parse.quote(n,safe='/')
 status,head,data=retrieve(url)
 assert status==200,n
 actual=head.get('Content-Type','').split(';')[0].strip().lower()
 want=mime_for(n)
 if want!='application/octet-stream':
  accepted={want}
  if want=='application/javascript':accepted.add('text/javascript')
  if want=='image/x-icon':accepted.add('image/vnd.microsoft.icon')
  if want=='application/manifest+json':accepted.add('application/json')
  assert actual in accepted,(n,actual,want)
 assert 'attachment' not in head.get('Content-Disposition','').lower(),n
 if n.endswith('.html'):
  data=R['O']['sanitize_html'](data)
  if digest(data)!=expected and reference:
   ref=R['O']['sanitize_html'](retrieve(reference+'/'+urllib.parse.quote(n,safe='/'))[2])
   assert digest(ref)==expected and H['html_tokens'](data)==H['html_tokens'](ref),n
   return
 assert digest(data)==expected,n
def verify_site(host,reference=None):
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
  list(pool.map(lambda n:verify_one(host,n,report['after'][n],reference),report['after']))
 status,head,data=retrieve(host+'/')
 assert status==200 and 'text/html' in head.get('Content-Type','').lower() and 'attachment' not in head.get('Content-Disposition','').lower()
 assert b'<html' in data.lower() and b'start-booking' in data
def browser(host):
 subprocess.run(['node',str(root/'scripts/via-guest-live-browser.mjs'),host],check=True,cwd=root)
def retry(fn):
 for i in range(6):
  try:return fn()
  except Exception as exc:
   if i==5:raise
   print('Verification retry',i+1,type(exc).__name__,str(exc)[:180],flush=True)
   time.sleep(5)
def api_smoke(vid=None):
 host=p['live_url'](API,vid).rstrip('/')
 status,_,body=retrieve(host+'/api/health')
 assert status==200 and json.loads(body)['ok']
 req=urllib.request.Request(host+'/api/public/passenger-access',headers={'Origin':'https://viatraslados.com','Cache-Control':'no-cache','User-Agent':'Via-Passenger-Release-Verification/1'})
 try:
  with urllib.request.urlopen(req,timeout=20) as res:
   assert res.status==200 and isinstance(json.load(res).get('guestAllowed'),bool)
 except urllib.error.HTTPError as exc:
  print('PASSENGER_POLICY_SMOKE_HTTP',exc.code,exc.headers.get('Content-Type',''),exc.read(240).decode(errors='replace'),flush=True)
  raise
guard(old);api_smoke()
# Recover all current assets using the last reviewed exact inventory.
current_preview=p['live_url'](WEB,old).rstrip('/')
candidate=package/'candidate';candidate.mkdir()
original=package/'original';original.mkdir()
def recover(n):
 expected=report['after'][n]
 verify_one('https://viatraslados.com',n,expected,current_preview)
 data=retrieve(current_preview+'/'+urllib.parse.quote(n,safe='/'))[2]
 if n.endswith('.html'):data=R['O']['sanitize_html'](data)
 assert digest(data)==expected,n
 dest=candidate/n;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(data)
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(recover,report['after']))
# Apply only the approved visual function to the exact active application.
app=candidate/'app.js';before=app.read_bytes()
start=b' function showAccessChoice(){'
end=b' async function enterContactPolicy('
fragment=(root/'web/guest-access/identity.js').read_bytes()
assert before.count(start)==before.count(end)==fragment.count(start)==fragment.count(end)==1
a,b=before.index(start),before.index(end)
c,d=fragment.index(start),fragment.index(end)
after=before[:a]+fragment[c:d]+before[b:]
assert after[:a]==before[:a] and after[after.index(end):]==before[b:]
assert "'Elegí cómo querés viajar'".encode() in after
assert before!=after
# Match the browser QA artifact byte-for-byte: repository fragment has one additional trailing newline.
boundary=b' function changeStep(n){'
assert after.count(boundary)==1
after=after.replace(boundary,b'\n'+boundary,1)
assert digest(after)=='5e102bfedb6ccff6e004b7395326b60f94c8ea817c8b6eac5505b92e545d95b5'
app.write_bytes(after)
sw=candidate/'sw.js';data=sw.read_bytes()
oldcache=b'via-traslados-v1.2.1-guest-confirmation-premium'
assert data.count(oldcache)==1
sw.write_bytes(data.replace(oldcache,b'via-traslados-v1.2.1-guest-choice-premium-v2'))
for n in ['app.js','sw.js']:
 report['after'][n]=digest((candidate/n).read_bytes())
 subprocess.run(['node','--check',str(candidate/n)],check=True)
print('EXACT_VISUAL_CANDIDATE',json.dumps({n:report['after'][n] for n in ('app.js','sw.js')}),flush=True)
source=R['O']['get_live_worker_source']()
assert all(s in source for s in ['VIA_TRAFFIC_CAPTURE','TRAFFIC_BUDGET','env.ASSETS.fetch(request)'])
oldmeta=version(WEB,old)
rt=oldmeta['resources']['script_runtime'];bound=bindings(oldmeta)
assert {'ASSETS','VIA_POI_API','POI_CACHE','TRAFFIC_DB','TRAFFIC_BUDGET'}<=set(bound)
assert bound==bindings(version(WEB,initial_latest))
manifest={};byhash={};candidate=package/'candidate'
for n,sha in report['after'].items():
 data=(candidate/n).read_bytes();assert digest(data)==sha
 mime=mime_for(n)
 # Domain-separated hash binds asset bytes and MIME. Never reuse the erroneous binary-only IDs.
 key=digest(b'via-static-mime-v2\0'+mime.encode()+b'\0'+data)[:32]
 if key in byhash:assert (candidate/byhash[key]).read_bytes()==data and mime_for(byhash[key])==mime
 byhash[key]=n;manifest['/'+n]={'hash':key,'size':len(data)}
guard(old);assert latest(WEB)==initial_latest
session=provider(p['worker_path'](WEB)+'/assets-upload-session',{'manifest':manifest})
jwt=session['jwt'];completed=jwt if not session.get('buckets') else None
for bucket in session.get('buckets',[]):
 parts=[]
 for key in bucket:
  n=byhash[key];data=(candidate/n).read_bytes();assert digest(data)==report['after'][n]
  parts.append((key,key,mime_for(n),base64.b64encode(data)))
 typ,body=p['multipart'](parts);res=provider('/workers/assets/upload?base64=true',body,content_type=typ,token=jwt)
 if res and res.get('jwt'):completed=res['jwt']
assert completed
meta={'main_module':'web.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'bindings':[{'name':k,'type':'inherit'} for k in bound if k!='ASSETS']+[{'name':'ASSETS','type':'assets'}],'annotations':{'workers/message':'Approved premium identity choice; web assets only'},'assets':{'jwt':completed,'config':{'run_worker_first':['/api/*']}}}
for key in ['usage_model','limits','placement','observability']:
 if rt.get(key) is not None:meta[key]=rt[key]
typ,body=p['multipart']([('metadata',None,'application/json',json.dumps(meta).encode()),('web.mjs','web.mjs','application/javascript+module',source.encode())])
guard(old)
new=provider(p['worker_path'](WEB)+'/versions?bindings_inherit=strict',body,content_type=typ)['id']
assert bindings(version(WEB,new))==bound and version(WEB,new)['resources']['script_runtime']==rt
preview=p['live_url'](WEB,new).rstrip('/')
retry(lambda:verify_site(preview))
browser(preview)
guard(old);assert latest(WEB)==new and latest(API)==api
state={'previousWeb':old,'candidateWeb':new,'apiVersion':api,'originVersion':origin,'generalCode':4220,'founderCode':4224,'assetCount':82,'modified':['app.js','sw.js'],'previewVerified':True,'activated':False}
(package/'deployment.json').write_text(json.dumps(state,indent=2))
try:
 p['promote'](WEB,old,new)
 retry(lambda:verify_site('https://viatraslados.com',preview))
 browser('https://viatraslados.com')
 api_smoke();guard(new)
 state['activated']=True
 (package/'deployment.json').write_text(json.dumps(state,indent=2))
 print('GUEST_CHOICE_PREMIUM_PRODUCTION_VERIFIED',json.dumps(state),flush=True)
except BaseException:
 if active(WEB)==new:p['promote'](WEB,new,old)
 assert active(API)==api
 print('GUEST_CHOICE_PREMIUM_ROLLED_BACK',active(WEB),flush=True)
 raise
