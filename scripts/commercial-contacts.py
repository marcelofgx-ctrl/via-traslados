"""Inspect only the currently served API. Install only the reviewed insertion, with rollback on failure."""
import hashlib, json, re, runpy

app = runpy.run_path('scripts/apk-publish.py')
api = app['API']
require=app['require']
baseline='3f42c2c7-67be-405b-b40e-97c7a3809c51'
new='7c9dbd6e-d4ee-46fe-b898-50fbff5c97a8'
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
try:
    for delay in (0,):
        time.sleep(delay)
        if app['active'](api)==new: break
        require(app['latest'](api)==new and app['active'](api)==baseline,'Version drift')
        try:
            import urllib.request, urllib.error
            url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'+api+'/deployments'
            request=urllib.request.Request(url,headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'},
                data=json.dumps({'strategy':'percentage','versions':[{'version_id':new,'percentage':100}], 'annotations':{'workers/message':'Commercial contacts 1.4.24'}}).encode())
            try:
                with urllib.request.urlopen(request,timeout=90) as resp:
                    require(json.load(resp)['success'],'Activation rejected')
            except urllib.error.HTTPError as e:
                for item in json.load(e).get('errors',[]):
                    summary=re.sub(r'[A-Za-z0-9_-]{26,}', '[redacted]', str(item.get('message','')).split('\n')[0])
                    print('Activation response',e.code,item.get('code'),summary[:260], 'source bytes',len(target.encode()))
                raise
            for _ in range(12):
                if app['active'](api)==new:break
                time.sleep(3)
            require(app['active'](api)==new,'Activation not confirmed')
            break
        except RuntimeError as err:
            if 'HTTP 500 ([10013])' not in str(err) or delay==30: raise
            print('Transient Cloudflare deployment error, rechecking both identities')
    verify(app['live_url'](api))
    require(app['files_on_worker'](api,new)['index.mjs']==target.encode(),'Active content differs')
    require(app['setting']('driver_app_active')==general,'General changed')
    print('CONTACTS_LIVE_OK',new,'100%',digest,'previous',baseline)
except Exception:
    if app['active'](api)==new: app['promote'](api,new,baseline)
    raise
