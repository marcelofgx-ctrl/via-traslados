"""Inspect only the currently served API. Install only the reviewed insertion, with rollback on failure."""
import hashlib, json, re, runpy

app = runpy.run_path('scripts/apk-publish.py')
api = app['API']
require=app['require']
baseline='3f42c2c7-67be-405b-b40e-97c7a3809c51'
new='c886554b-9d1e-4826-8042-cd12adebdd98'
active=app['active'](api)
print('Active and staged',active,app['latest'](api))
require(active in (new,baseline) and app['latest'](api)==new,'API changed')
files=app['files_on_worker'](api,active,new)
require(set(files) <= {'index.mjs','metadata'},'Unexpected files')
target=files['index.mjs'].decode()
require(target.count('/api/admin/commercial-contacts')==1,'Unexpected route count')
import os, subprocess, tempfile, time
from pathlib import Path
digest=hashlib.sha256(target.encode()).hexdigest()
require(digest=='a52aec2081152070a1e00ff81fd6f8d16412c21f717e297852d4dd8eb37a2932','Candidate differs from synthetic QA')
before=app['version'](api,baseline)
bindings=app['binding_map'](before)
runtime=before['resources']['script_runtime']
require(bindings['DB']['type']=='d1' and bindings['VIA_PRIVATE_APKS']['service']==app['ORIGIN'],'Unexpected services')
def verify(host):
    app['check_gateway'](host)
    for route in ['commercial-contacts','team-directory','app-versions']:
        require(app['probe'](host,'api/admin/'+route)[0]==403, 'Missing admin guard')
    require(app['probe'](host,'api/admin/commercial-contacts','PATCH')[0]==403, 'Missing write guard')
general=app['setting']('driver_app_active')
verify(app['live_url'](api))
after=app['version'](api,new)
require(app['binding_map'](after)==bindings and after['resources']['script_runtime']==runtime,'Changed configuration')
with tempfile.TemporaryDirectory() as work:
    module=Path(work,'index.mjs')
    module.write_text(target)
    for cmd in (['node','--check',str(module)],['node','tests/commercial-contacts.mjs',str(module)]):
        result=subprocess.run(cmd,env={'PATH':os.environ['PATH']},capture_output=True,text=True)
        if result.returncode:
            print('QA diagnostics', [line[:140] for line in result.stderr.splitlines() if re.match(r'^(AssertionError|Error|SyntaxError|TypeError|ReferenceError|    at |[a-z]+ (GET|PATCH|POST))',line)][:10])
            raise RuntimeError('Combined API failed synthetic check')
        print(result.stdout.strip())

verify(app['live_url'](api,new))
require(app['latest'](api)==new and app['active'](api)==active and app['setting']('driver_app_active')==general,'Concurrent change')

# Diagnose provisioning independently of the APK build, without accessing customer data.
import gzip, urllib.request, urllib.error
from collections import Counter
print('Compressed module',len(gzip.compress(target.encode())))
print('Binding types',dict(Counter(v['type'] for v in bindings.values())))
for key,binding in bindings.items():
    if binding['type']=='d1':
        db=app['provider']('/d1/database/'+(binding.get('id') or binding['database_id']))
        print('D1 metadata',key,db.get('version'),db.get('jurisdiction'))
    if binding['type']=='service':
        service=binding['service']
        deployed=app['active'](service)
        parts=app['files_on_worker'](service,deployed)
        require(service==app['ORIGIN'] and b'export class PrivateDownloads extends WorkerEntrypoint' in parts['worker.mjs'],'Missing entrypoint')
        print('Existing service target verified',deployed)
print('Latest version identity verified',new)
print('Script settings keys',sorted(app['provider'](app['worker_path'](api)+'/settings')))
print('Current version',app['active'](api))
if active!=new:
    require(active==baseline and app['latest'](api)==new and app['active'](api)==baseline,'Concurrent change')
    url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'+api+'/deployments'
    request=urllib.request.Request(url,headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json','User-Agent':'Via-Release-QA/1.0'},
        data=json.dumps({'strategy':'percentage','versions':[{'version_id':new,'percentage':100}]}).encode())
    try:
        with urllib.request.urlopen(request,timeout=90) as resp:require(json.load(resp)['success'],'Activation rejected')
    except urllib.error.HTTPError as e:
        print('Activation status',e.code,'ray', e.headers.get('cf-ray'),'date',e.headers.get('date'),'errors',[item.get('code') for item in json.load(e).get('errors',[])])
        print('Verified active after failure',app['active'](api))
        raise
try:
    for _ in range(12):
        if app['active'](api)==new: break
        time.sleep(3)
    verify(app['live_url'](api))
    require(app['files_on_worker'](api,new)['index.mjs']==target.encode(),'Active content differs')
    require(app['setting']('driver_app_active')==general,'General changed')
    print('CONTACTS_LIVE_OK',new,'100%',digest,'previous',baseline)
except Exception:
    if app['active'](api)==new and active==baseline:app['promote'](api,new,baseline)
    raise
