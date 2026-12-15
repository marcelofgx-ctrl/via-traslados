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

# Measure byte-identical data literals in the deployed composition. No script content in logs.
import gzip
from collections import Counter
for pattern in [r'[a-zA-Z0-9+/=]{3000,}',r"""["'][a-zA-Z0-9+/=]{3000,}["']""",r"""["']data:image/[a-z]+;base64,[a-zA-Z0-9+/=]{3000,}["']"""]:
    counts=Counter(re.findall(pattern,target))
    print('Literal inventory',len(counts),sorted([(len(k),n) for k,n in counts.items()],reverse=True)[:12])
print('Compressed sizes by level',[(n,len(gzip.compress(target.encode(),compresslevel=n))) for n in (1,5,6,9)])
print('Placement mode',app['provider'](app['worker_path'](api)+'/settings').get('placement',{}).get('mode'))
print('Active unchanged',app['active'](api)==baseline)
