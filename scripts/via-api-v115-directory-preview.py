#!/usr/bin/env python3
"""Upload an inactive additive version with strict binding inheritance; no activation."""
import os,pathlib,runpy,json,urllib.request,urllib.error,time,uuid
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
os.chdir('/tmp/via-v115-api-tools')
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P'];v=m['M']['version'];API=m['API'];WEB=m['WEB']
before={n:v(n) for n in (API,WEB)}
assert P['latest_uploaded_version'](API)==before[API],'Concurrent or inactive API candidate present'
b=m['contract'](API,before[API]);rt=m['meta'](API,before[API])['resources']['script_runtime']
assert b.get('DB',{}).get('type')=='d1'
assert b.get('TRAFFIC_DB',{}).get('type')=='d1' and b.get('TRAFFIC_BUDGET',{}).get('type')=='ratelimit'
assert b.get('GMAIL_CLIENT_SECRET',{}).get('type')=='secret_text'
code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
assert all(x in code for x in ['/api/health','/api/operator/requests','/api/admin/app-versions','/api/admin/team'])
assert '/api/admin/team-directory' not in code,'Directory already present'
source=m['split'](code,'__viaV115ApiBase')+"\n"+(root/'backend/team-directory-live-adapter.mjs').read_text().replace('export function wrapTeamDirectory','function wrapTeamDirectory')+"\nexport default wrapTeamDirectory(__viaV115ApiBase);\n"
# Use a separate scope to avoid lexical identifier collisions with the deployed bundle.
adapter=(root/'backend/team-directory-live-adapter.mjs').read_text().replace('export function wrapTeamDirectory','function wrapTeamDirectory')
source=m['split'](code,'__viaV115ApiBase')+"\nconst __viaDirectoryWrap=(()=>{\n"+adapter+"\nreturn wrapTeamDirectory;})();\nexport default __viaDirectoryWrap(__viaV115ApiBase);\n"
import tempfile,subprocess
with tempfile.TemporaryDirectory() as tmp:
 f=pathlib.Path(tmp)/'api.mjs';f.write_text(source)
 assert subprocess.run(['node','--check',str(f)],capture_output=True).returncode==0,'Combined source invalid'
assert all(v(n)==before[n] for n in (API,WEB)) and P['latest_uploaded_version'](API)==before[API],'Concurrent production change'
metadata={'main_module':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'bindings':[{'type':'inherit','name':name,'version_id':'latest'} for name in sorted(b)],'annotations':{'workers/message':'Via 1.1.5 read-only admin directory, inactive candidate'}}
boundary='Via'+uuid.uuid4().hex
def part(name,data,ctype,filename=None):
 return ('--'+boundary+'\r\nContent-Disposition: form-data; name="'+name+'"'+('; filename="'+filename+'"' if filename else '')+'\r\nContent-Type: '+ctype+'\r\n\r\n').encode()+data+b'\r\n'
body=part('metadata',json.dumps(metadata).encode(),'application/json')+part('api.mjs',source.encode(),'application/javascript+module','api.mjs')+('--'+boundary+'--\r\n').encode()
url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'+API+'/versions?bindings_inherit=strict'
req=urllib.request.Request(url,data=body,method='POST',headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'multipart/form-data; boundary='+boundary,'Accept':'application/json'})
try:
 with urllib.request.urlopen(req,timeout=90) as response: result=json.load(response)
except urllib.error.HTTPError as e:
 try: codes=[x.get('code') for x in json.load(e).get('errors',[])]
 except Exception: codes=[]
 raise RuntimeError('Inactive upload rejected: HTTP '+str(e.code)+' codes '+str(codes)) from None
assert result.get('success') is True,'Upload rejected'
target=result['result']['id']
assert target!=before[API] and P['latest_uploaded_version'](API)==target
assert m['contract'](API,target)==b,'Binding contract differs; never activate'
newrt=m['meta'](API,target)['resources']['script_runtime']
assert all(newrt.get(k)==rt.get(k) for k in ('compatibility_date','compatibility_flags')),'Runtime differs'
assert all(v(n)==before[n] for n in (API,WEB)),'Production changed'
preview='https://'+target[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
def get(base,path,want):
 req=urllib.request.Request(base+path,headers={'Accept':'application/json','Cache-Control':'no-cache'})
 try:
  with urllib.request.urlopen(req,timeout=15) as response: actual=response.status; data=response.read()
 except urllib.error.HTTPError as e: actual=e.code;data=e.read()
 assert actual==want,(path,actual,want)
 return json.loads(data)
def smoke(base):
 assert get(base,'/api/health',200).get('ok') is True
 assert isinstance(get(base,'/api/public/status',200).get('enabled'),bool)
 assert 'release' in get(base,'/api/app/version',200)
 for path,status in [('/api/operator/requests',401),('/api/admin/team',403),('/api/admin/team-directory',403),('/api/admin/app-versions',403),('/api/admin/traffic/summary',403),('/api/admin/commercial-mail/status',403)]:get(base,path,status)
for attempt in range(5):
 try:smoke(preview);break
 except Exception:
  if attempt==4:raise
  time.sleep(3)
assert all(v(n)==before[n] for n in (API,WEB))
print('API_V115_INACTIVE_VERIFIED',target,'ROLLBACK',before[API], 'WEB',before[WEB], 'BINDINGS',len(b),flush=True)
