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
# The original staging request passed the preview but the provider could not promote it.
# Explicitly carry through structured bindings. Secret and plain text values always remain at Cloudflare.
require(active==baseline,'Already active')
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
# Contingency for repeated POST /deployments 10013. Same module and typed configuration as preview.
import urllib.request, urllib.error
block=Path('backend/staff.js').read_text().split(" if(path==='/api/admin/team-directory'")[0]
block=block[block.index(" if(path==='/api/admin/commercial-contacts')"):].replace('return err(', 'return err2(').replace('await bodyLimit(req)','await bodyLimit22222222222222222(req)')
prior=target.replace(block,'',1)
require(hashlib.sha256(prior.encode()).hexdigest()=='f0c2fb17f1bd51eef1b46e825a953d84acd1a33f699d84b7de0f8007d2e8a93c','Recovery bytes differ')
def apply_exact(code,expected,latest,reason):
    config=dict(metadata,annotations={'workers/message':reason},bindings_inherit='strict')
    mime,payload=app['multipart']([('metadata',None,'application/json',json.dumps(config).encode()),
        ('index.mjs','index.mjs','application/javascript+module',code.encode())])
    url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'+api+'?bindings_inherit=strict'
    request=urllib.request.Request(url,method='PUT',headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':mime},data=payload)
    require(app['latest'](api)==latest and app['active'](api)==expected,'Concurrent change')
    try:
        with urllib.request.urlopen(request,timeout=120) as response:
            require(json.load(response)['success'],'Upload rejected')
    except urllib.error.HTTPError as error:
        print('Cloudflare PUT',error.code,'codes',[item.get('code') for item in json.load(error).get('errors',[])])
        raise
    for _ in range(12):
        vid=app['active'](api)
        if vid!=expected:return vid
        time.sleep(3)
    raise RuntimeError('No traffic change')
try:
    vid=apply_exact(target,baseline,new,'Commercial contacts 1.4.24 verified bundle')
    print('Active version after exact upload',vid)
    live=app['version'](api,vid)
    require(app['binding_map'](live)==bindings and live['resources']['script_runtime']==runtime,'Active settings differ')
    require(app['files_on_worker'](api,vid)['index.mjs']==target.encode(),'Active content differs')
    verify(app['live_url'](api))
    require(app['setting']('driver_app_active')==general,'General changed')
    print('CONTACTS_LIVE_OK',vid,'100%',digest,'previous',baseline)
except Exception:
    vid=app['active'](api)
    print('Reconciled version',vid)
    if vid!=baseline and app['latest'](api)==vid and app['files_on_worker'](api,vid)['index.mjs']==target.encode():
        try: app['promote'](api,vid,baseline)
        except Exception:
            if app['active'](api)==vid:
                apply_exact(prior,vid,vid,'Restore previous API 3f42c2c7')
        verify(app['live_url'](api))
    raise
