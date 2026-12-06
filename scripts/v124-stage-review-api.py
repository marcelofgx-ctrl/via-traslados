"""Upload a verified candidate version without deploying it. Never log binding values."""
import os,json,urllib.request,urllib.error,uuid,pathlib,hashlib
base='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'
api='via-traslados-api';web='via-traslados-web-prod'
expected='b2274d69-0979-4b77-a2e9-fc1a5e94c5f7'
def call(path,method='GET',data=None,content_type=None):
 h={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN']}
 if content_type:h['Content-Type']=content_type
 req=urllib.request.Request(base+path,data=data,headers=h,method=method)
 try:
  with urllib.request.urlopen(req,timeout=120) as res:j=json.load(res)
 except urllib.error.HTTPError as e:
  try:codes=[x.get('code') for x in json.load(e).get('errors',[])]
  except Exception:codes=[]
  raise RuntimeError(f'Cloudflare HTTP {e.code}, error codes {codes}') from None
 assert j['success'],'Cloudflare request failed'
 return j['result']
def active(name):
 d=call(name+'/deployments');rows=d['deployments'] if isinstance(d,dict) else d
 versions=rows[0]['versions'];assert len(versions)==1 and versions[0]['percentage']==100
 return versions[0]['version_id']
def latest():
 d=call(api+'/versions');rows=d['items'] if isinstance(d,dict) else d
 return rows[0]['id']
def bindings(resources):
 rows=resources['bindings']
 return {x['name']:x for x in rows} if isinstance(rows,list) else {k:dict(v,name=k) for k,v in rows.items()}
def resource_contract(meta):
 r=meta['resources'];return {k:v for k,v in r.items() if k!='script'}
assert active(api)==expected and latest()==expected,'Active/latest diverged; stop without upload'
web_before=active(web);cron_before=call(api+'/schedules')
before=call(api+'/versions/'+expected);settings=call(api+'/settings')
binding_map=bindings(before['resources'])
assert {'DB','TRAFFIC_DB','TRAFFIC_BUDGET'}<=set(binding_map)
assert binding_map['DB']['type']=='d1' and binding_map['TRAFFIC_DB']['type']=='d1' and binding_map['TRAFFIC_BUDGET']['type']=='ratelimit'
assert all(x['type'] in {'d1','ratelimit','plain_text','secret_text'} for x in binding_map.values())
runtime=before['resources']['script_runtime']
assert runtime.get('compatibility_date')==settings.get('compatibility_date')
meta={'main_module':'worker.mjs','bindings':[{'type':'inherit','name':k} for k in sorted(binding_map)],'compatibility_date':runtime['compatibility_date'],'compatibility_flags':runtime.get('compatibility_flags') or [],'annotations':{'workers/message':'V1.2.4: review bucket; no automatic reservation state changes'}}
if settings.get('usage_model'):meta['usage_model']=settings['usage_model']
# Preserve runtime settings if present; refuse unexpected runtime fields rather than silently discard.
assert set(runtime)<= {'compatibility_date','compatibility_flags','usage_model','limits','placement'},'Unexpected runtime fields'
for key in ('limits','placement'):
 if runtime.get(key):meta[key]=runtime[key]
 if settings.get(key):meta[key]=settings[key]
source=pathlib.Path('/tmp/via-v121-candidate.mjs').read_bytes()
assert hashlib.sha256(source).hexdigest()=='d89b43bab498ba73952a8b36dc188bddf7773fe239a9d1a103bd4f347f2f9631','Candidate digest mismatch'
boundary='via-'+uuid.uuid4().hex
body=(f'--{boundary}\r\nContent-Disposition: form-data; name="metadata"\r\nContent-Type: application/json\r\n\r\n'.encode()+json.dumps(meta).encode()+f'\r\n--{boundary}\r\nContent-Disposition: form-data; name="worker.mjs"; filename="worker.mjs"\r\nContent-Type: application/javascript+module\r\n\r\n'.encode()+source+f'\r\n--{boundary}--\r\n'.encode())
assert active(api)==expected and latest()==expected
uploaded=call(api+'/versions?bindings_inherit=strict','POST',body,'multipart/form-data; boundary='+boundary)
vid=uploaded['id'];assert vid!=expected
print('STAGED_VERSION_ID',vid)
after=call(api+'/versions/'+vid)
assert bindings(after['resources'])==binding_map,'Binding metadata mismatch: do not deploy'
assert resource_contract(after)==resource_contract(before),'Version resource contract differs: do not deploy'
assert active(api)==expected and active(web)==web_before and call(api+'/schedules')==cron_before
print('STAGED_BINDINGS_RUNTIME_VERIFIED',len(binding_map),'SOURCE_SHA256',hashlib.sha256(source).hexdigest())
print('ACTIVE_API_WEB_CRONS_UNCHANGED',expected,web_before)
pathlib.Path('/tmp/via-staged-id').write_text(vid)
