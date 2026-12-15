"""Inspect only the currently served API. Install only the reviewed insertion, with rollback on failure."""
import hashlib, json, re, runpy

app = runpy.run_path('scripts/apk-publish.py')
api = app['API']
active = app['active'](api)
files = app['files_on_worker'](api,active)
app['require'](set(files) <= {'index.mjs','metadata'}, 'Unknown API module set')
src = files['index.mjs'].decode()
print('API at 100%',active,hashlib.sha256(files['index.mjs']).hexdigest())
print('route count',src.count('/api/admin/commercial-contacts'),'setting count',src.count('commercial_contacts_v1'))
print('General',json.loads(app['setting']('driver_app_active'))['code'])
print('Reserved rows',app['sql']("SELECT COUNT(*) AS n FROM service_settings WHERE setting_key IN ('driver_app_candidate:4216','driver_app_candidate:4217','driver_app_release:4216','driver_app_release:4217')"))
print('Contacts configured',bool(app['setting']('commercial_contacts_v1')))
for method in ('GET','PATCH'):
    status=app['probe'](app['live_url'](api),'api/admin/commercial-contacts',method)[0]
    print('Anonymous',method,status)
    app['require'](status in (401,403),'Expected authentication')
app['require'](active==app['active'](api),'Concurrent deployment')

import os, subprocess, tempfile
from pathlib import Path
require = app['require']
baseline = '3f42c2c7-67be-405b-b40e-97c7a3809c51'
require(active == baseline and hashlib.sha256(files['index.mjs']).hexdigest() == 'f0c2fb17f1bd51eef1b46e825a953d84acd1a33f699d84b7de0f8007d2e8a93c','Active bundle changed')
require('/api/admin/commercial-contacts' not in src and 'commercial_contacts_v1' not in src, 'Already implemented')
handlers=list(re.finditer(r'async function (staffRoutes\d*)\(([\w, ]+)\)',src))
require(len(handlers)==18 and src.count('await '+handlers[-1][1]+'(req, env, path, send, err2)')==1, 'Unexpected active dispatcher')
begin=handlers[-1].start()
staff=src[begin:src.index('\n}',begin)]
anchor=re.search(r"""if \(path === ["']/api/admin/team["'] && req.method === ["']GET["']\)""", staff)
require(anchor and 'function founderAuthorized(' in staff[:anchor.start()] and 'const actor =' in staff[:anchor.start()], 'Unrecognized staff handler')
pos=begin+anchor.start()
code=Path('backend/staff.js').read_text()
block=code[code.index(" if(path==='/api/admin/commercial-contacts')"):code.index(" if(path==='/api/admin/team-directory'")].replace('return err(', 'return '+handlers[-1][2].split(', ')[-1]+'(')
limit=re.search(r'await (bodyLimit\d*)\(req',staff)
if limit:block=block.replace('await bodyLimit(req)', 'await '+limit[1]+'(req)')
target=src[:pos]+block+src[pos:]
require(target.replace(block,'',1)==src and target.count(block)==1, 'Non-local change')
print('Candidate digest',hashlib.sha256(target.encode()).hexdigest())
with tempfile.TemporaryDirectory() as work:
    module=Path(work,'index.mjs')
    module.write_text(target)
    for cmd in (['node','--check',str(module)],['node','tests/commercial-contacts.mjs',str(module)]):
        result=subprocess.run(cmd,env={'PATH':os.environ['PATH']},capture_output=True,text=True)
        if result.returncode:
            print('QA diagnostics', [line[:140] for line in result.stderr.splitlines() if re.match(r'^(AssertionError|Error|SyntaxError|TypeError|ReferenceError|    at |[a-z]+ (GET|PATCH|POST))',line)][:10])
            raise RuntimeError('Combined API failed synthetic check')
        print(result.stdout.strip())

# Freeze both ends of the single insertion. No uploads for unrelated bundle revisions.
digest=hashlib.sha256(target.encode()).hexdigest()
require(digest=='a52aec2081152070a1e00ff81fd6f8d16412c21f717e297852d4dd8eb37a2932','Candidate differs from synthetic QA')
before=app['version'](api,baseline)
bindings=app['binding_map'](before)
runtime=before['resources']['script_runtime']
require(bindings['DB']['type']=='d1' and bindings['VIA_PRIVATE_APKS']['service']==app['ORIGIN'],'Unexpected services')
metadata={'main_module':'index.mjs','compatibility_date':runtime['compatibility_date'],
          'compatibility_flags':runtime.get('compatibility_flags') or [],
          'bindings':[{'name':key,'type':'inherit'} for key in bindings],
          'annotations':{'workers/message':'Commercial contacts 1.4.24; previous '+baseline}}
for key in ['usage_model','limits','placement','observability']:
    if runtime.get(key) is not None: metadata[key]=runtime[key]
def verify(host):
    app['check_gateway'](host)
    for route in ['commercial-contacts','team-directory','app-versions']:
        require(app['probe'](host,'api/admin/'+route)[0]==403, 'Missing admin guard')
    require(app['probe'](host,'api/admin/commercial-contacts','PATCH')[0]==403, 'Missing write guard')
general=app['setting']('driver_app_active')
verify(app['live_url'](api))
require(app['active'](api)==app['latest'](api)==baseline,'Concurrent change')
new=app['staged_version'](api,metadata,{'index.mjs':('application/javascript+module',target.encode())})
print('Staged',new)
after=app['version'](api,new)
require(app['binding_map'](after)==bindings and after['resources']['script_runtime']==runtime,'Changed configuration')
require(app['files_on_worker'](api,baseline,new)['index.mjs']==target.encode(),'Unexpected staged code')
verify(app['live_url'](api,new))
require(app['latest'](api)==new and app['active'](api)==baseline and app['setting']('driver_app_active')==general,'Concurrent change')
try:
    app['promote'](api,baseline,new)
    verify(app['live_url'](api))
    require(app['files_on_worker'](api,new)['index.mjs']==target.encode(),'Active content differs')
    require(app['setting']('driver_app_active')==general,'General changed')
    print('CONTACTS_LIVE_OK',new,'100%',digest,'previous',baseline)
except Exception:
    if app['active'](api)==new: app['promote'](api,new,baseline)
    raise
