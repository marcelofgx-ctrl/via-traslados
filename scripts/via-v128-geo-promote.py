import json,os,urllib.request,urllib.error,time
base='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'
token=os.environ['CLOUDFLARE_API_TOKEN']; api='via-traslados-api'; web='via-traslados-web-prod'
previous='3f1e9125-64e9-4ca7-83d3-092a59428e43'; target='70d04e05-ca15-45b3-b6b2-73fa0bfe5fbc'
def call(path,body=None):
 req=urllib.request.Request(base+path,data=json.dumps(body).encode() if body is not None else None,headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'})
 try:
  with urllib.request.urlopen(req,timeout=40) as r:j=json.load(r)
 except urllib.error.HTTPError as e:raise RuntimeError('Cloudflare HTTP '+str(e.code)) from None
 assert j['success'];return j['result']
def active(name):
 d=call(name+'/deployments'); rows=d['deployments'] if isinstance(d,dict) else d;v=rows[0]['versions'];assert len(v)==1 and v[0]['percentage']==100;return v[0]['version_id']
def resources(v):
 return call(api+'/versions/'+v)['resources']
def bindings(r):
 b=r['bindings'];return sorted([dict(x,name=k) for k,x in b.items()] if isinstance(b,dict) else b,key=lambda x:x['name'])
def smoke(host,path,expected,method='GET'):
 req=urllib.request.Request(host+path,data=b'{}' if method=='PATCH' else None,headers={'Content-Type':'application/json','Cache-Control':'no-cache','User-Agent':'Via-Geo-Deployment/1'},method=method)
 try:
  with urllib.request.urlopen(req,timeout=25) as r:status=r.status;data=json.load(r)
 except urllib.error.HTTPError as e:status=e.code;data=json.load(e)
 assert status==expected,(path,status,expected)
 return data
live='https://via-traslados-api.marcelof-gx.workers.dev'
preview='https://'+target[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
assert active(api)==previous,'Production changed; abort'
web_before=active(web);schedules=call(api+'/schedules')
old,new=resources(previous),resources(target)
assert bindings(old)==bindings(new),'Binding mismatch'
assert all(old['script_runtime'].get(k)==new['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
def baseline(host):
 assert smoke(host,'/api/health',200).get('ok') is True
 smoke(host,'/api/app/version',200)
 smoke(host,'/api/operator/requests',401)
 smoke(host,'/api/admin/team',403)
def geo(host):
 smoke(host,'/api/admin/traffic/geo',403)
 smoke(host,'/api/admin/traffic/geo',403,'PATCH')
baseline(live);baseline(preview);geo(preview)
assert active(api)==previous and active(web)==web_before and call(api+'/schedules')==schedules
def promote(v,expected):
 assert active(api)==expected
 call(api+'/deployments',{'strategy':'percentage','versions':[{'version_id':v,'percentage':100}],'annotations':{'workers/message':'V1.2.8 geo read endpoint; preserved bindings; no WAF policy changes'}})
 for _ in range(15):
  if active(api)==v:return
  time.sleep(2)
 raise RuntimeError('Deployment not converged')
try:
 promote(target,previous)
 for i in range(4):
  try:baseline(live);geo(live);break
  except Exception:
   if i==3:raise
   time.sleep(4)
 assert active(api)==target and active(web)==web_before and call(api+'/schedules')==schedules
 print('GEO_BACKEND_ACTIVE',target,'ROLLBACK',previous,'NO_WAF_CHANGES')
except Exception:
 if active(api)==target:
  promote(previous,target);baseline(live);print('GEO_BACKEND_ROLLBACK_VERIFIED',previous)
 raise
