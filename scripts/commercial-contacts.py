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
# The generated bundle contains repeated copies of the same static HTML template.
# Only deduplicate identical, top-level, immutable string initializers. No transpilation.
import gzip
from collections import Counter
pattern=re.compile(r"""^(?:var|const|let) (previewTemplate[0-9]*) = ([^\n]+);$""",re.M)
copies=list(pattern.finditer(target))
print('Template sizes',[(c[1],len(c[2]),ord(c[2][0])) for c in copies])
print('HTML anchor count',target.count('<!doctype html>'))
if not copies:
    print('Static template types',re.findall(r'^(?:var|let|const) (\w+) = [^\n]{100000,};$',target,re.M)[:25])
require(len(copies)>=2,'No duplicate preview template')
literal,count=Counter(c[2] for c in copies).most_common(1)[0]
require(count>=2 and len(literal)>180000 and literal[0] in ['"',"'","`"] and literal[0]==literal[-1] and '${' not in literal,'Only exact static literals')
require(not re.search(r"(?<!\\)"+literal[0],literal[1:-1]),'Not a single literal')
shared='__viaCommercialHtml1424'
require(shared not in target and target.count(literal)==count,'Ambiguous template')
header='const '+shared+' = '+literal+';\n'
compact=header+target.replace(literal,shared)
require(compact[len(header):].replace(shared,literal)==target,'Byte reversal mismatch')
print('Exact copies',count,'compact sha256',hashlib.sha256(compact.encode()).hexdigest(),'compressed',len(gzip.compress(compact.encode(),compresslevel=1)))
target=compact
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
digest=hashlib.sha256(target.encode()).hexdigest()
require(digest=='bdce7ce5015579672d6d6a8ce3a90f944af64a6593289cbaad561d602ab6e1ae','Expected tested compact bytes')
require(active==baseline and app['latest'](api)==new and app['active'](api)==baseline,'Active or preview changed')
def carry(name,b):
    typ=b['type']
    if typ in ('secret_text','plain_text'): return {'name':name,'type':'inherit'}
    if typ=='d1':
        result={'name':name,'type':typ,'id':b.get('id') or b['database_id']}
        if b.get('jurisdiction'): result['jurisdiction']=b['jurisdiction']
        elif name=='TRAFFIC_DB': result['jurisdiction']='eu'
        return result
    if typ=='service':
        return {key:b[key] for key in ('name','type','service','entrypoint','environment') if b.get(key)}
    if typ=='ratelimit':
        return {key:b[key] for key in ('name','type','namespace_id','simple')}
    raise RuntimeError('Unknown binding type: '+typ)
print('Runtime keys',sorted(runtime),'binding types',[b['type'] for b in bindings.values()])
metadata={'main_module':'index.mjs','compatibility_date':runtime['compatibility_date'],
          'compatibility_flags':runtime.get('compatibility_flags') or [],
          'bindings':[carry(k,b) for k,b in bindings.items()],
          'annotations':{'workers/message':'Commercial contacts 1.4.24; previous '+baseline}}
for key in ['usage_model','limits','placement','observability']:
    if runtime.get(key) is not None: metadata[key]=runtime[key]
require(app['active'](api)==baseline and app['latest'](api)==new,'Concurrent version')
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
