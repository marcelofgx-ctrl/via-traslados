"""Inspect only the currently served API. No credentials, source or phone numbers in logs."""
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
for match in handlers:
    sig=match[1]
    body=src[match.start():src.index('\n}',match.start())]
    print('Handler',sig,match[2],re.findall(r'await (bodyLimit\d*|founderAuthorized\d*)\(',body)[:6],re.findall(r'await '+sig+r'\([\w, ]+\)',src)[:2])
print('Target count',src.count('/api/admin/team"'))
begin=handlers[-1].start()
staff=src[begin:src.index('\n}',begin)]
print('Routing anchors', [x.strip()[:96] for x in staff.splitlines() if 'function founderAuthorized' in x or 'const actor' in x or ('if (' in x and '/api/admin/team' in x)])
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
