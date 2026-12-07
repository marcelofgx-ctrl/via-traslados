import os,json,urllib.request,urllib.error,runpy,re,uuid,time
account=os.environ['CLOUDFLARE_ACCOUNT_ID']; worker_token=os.environ['CLOUDFLARE_API_TOKEN']; geo_token=os.environ['VIA_GEO_WAF_TOKEN']
api='via-traslados-api'; web='via-traslados-web-prod'
base='https://api.cloudflare.com/client/v4'
workers='/accounts/'+account+'/workers/scripts/'
def call(path,token=worker_token,body=None,method=None,ctype='application/json'):
 req=urllib.request.Request(base+path,data=body,method=method,headers={'Authorization':'Bearer '+token,'Content-Type':ctype})
 try:
  with urllib.request.urlopen(req,timeout=45) as res:j=json.load(res)
 except urllib.error.HTTPError as e:raise RuntimeError('Cloudflare HTTP '+str(e.code)+' for operation '+(method or 'GET')) from None
 assert j.get('success'),'Cloudflare operation unsuccessful'
 return j['result']
def w(path,**kw):return call(workers+api+path,**kw)
def active(name):
 d=call(workers+name+'/deployments'); rows=d['deployments'] if isinstance(d,dict) else d;v=rows[0]['versions'];assert len(v)==1 and v[0]['percentage']==100;return v[0]['version_id']
def latest():
 d=w('/versions');return (d['items'] if isinstance(d,dict) else d)[0]['id']
def resources(v):return w('/versions/'+v)['resources']
def bindings(r):
 b=r['bindings'];return sorted([dict(x,name=k) for k,x in b.items()] if isinstance(b,dict) else b,key=lambda x:x['name'])
def rules(zone):
 d=call('/zones/'+zone+'/rulesets/phases/http_request_firewall_custom/entrypoint',token=geo_token)
 expression='(http.host in {"viatraslados.com" "www.viatraslados.com"}) and ip.src.country in {"XX"}'
 for ref,action in [('via_geo_block_v1','block'),('via_geo_challenge_v1','managed_challenge')]:
  rr=[r for r in d['rules'] if r.get('ref')==ref]
  assert len(rr)==1 and rr[0]['action']==action and rr[0]['expression']==expression and rr[0]['enabled'] is False
 return d
zones=call('/zones?name=viatraslados.com',token=geo_token)
assert len(zones)==1 and zones[0]['name']=='viatraslados.com'
zone=zones[0]['id'];assert re.fullmatch('[a-f0-9]{32}',zone)
before_rules=rules(zone)
previous=active(api);assert previous=='70d04e05-ca15-45b3-b6b2-73fa0bfe5fbc','Unexpected active API; stop'
web_before=active(web);schedules=w('/schedules');assert latest()==previous,'Latest version differs from active; stop'
old=resources(previous); old_bindings=bindings(old);names={x['name'] for x in old_bindings}
assert not names.intersection({'VIA_GEO_ZONE_ID','VIA_GEO_WAF_TOKEN'})
assert {'DB','TRAFFIC_DB','TRAFFIC_BUDGET'}.issubset(names)
source=runpy.run_path('scripts/v371-api-source.py')['active_source']()
assert all(x in source for x in ['/api/admin/traffic/geo','VIA_GEO_WAF_TOKEN','VIA_GEO_ZONE_ID','/api/health','/api/admin/team'])
runtime=old['script_runtime']
metadata={'main_module':'index.mjs','bindings':[{'name':x['name'],'type':'inherit'} for x in old_bindings]+[{'name':'VIA_GEO_ZONE_ID','type':'plain_text','text':zone},{'name':'VIA_GEO_WAF_TOKEN','type':'secret_text','text':geo_token}],'compatibility_date':runtime['compatibility_date'],'compatibility_flags':runtime.get('compatibility_flags') or [],'annotations':{'workers/message':'Enable scoped geographic WAF backend bindings; preserve active code and other resources'}}
boundary=uuid.uuid4().hex
def part(name,data,mime,filename=None):
 disp='Content-Disposition: form-data; name="'+name+'"'+('; filename="'+filename+'"' if filename else '')
 return ('--'+boundary+'\r\n'+disp+'\r\nContent-Type: '+mime+'\r\n\r\n').encode()+data+b'\r\n'
body=part('metadata',json.dumps(metadata).encode(),'application/json')+part('index.mjs',source.encode(),'application/javascript+module','index.mjs')+('--'+boundary+'--\r\n').encode()
assert active(api)==previous and active(web)==web_before and latest()==previous and w('/schedules')==schedules
target=w('/versions?bindings_inherit=strict',body=body,method='POST',ctype='multipart/form-data; boundary='+boundary)['id']
new=resources(target);nb=bindings(new);added={x['name']:x for x in nb if x['name'] not in names}
assert [x for x in nb if x['name'] in names]==old_bindings,'Existing binding changed'
assert set(added)=={'VIA_GEO_ZONE_ID','VIA_GEO_WAF_TOKEN'}
assert added['VIA_GEO_ZONE_ID']['type']=='plain_text' and added['VIA_GEO_WAF_TOKEN']['type']=='secret_text'
assert all(new['script_runtime'].get(k)==runtime.get(k) for k in ('compatibility_date','compatibility_flags'))
print('GEO_BINDINGS_PREVIEW_OK',target,'EXISTING_BINDINGS_PRESERVED')
live='https://via-traslados-api.marcelof-gx.workers.dev'
preview='https://'+target[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
def smoke(host,path,expected,method='GET'):
 req=urllib.request.Request(host+path,data=b'{}' if method=='PATCH' else None,headers={'Content-Type':'application/json','Cache-Control':'no-cache','User-Agent':'Via-Geo-Bindings/1'},method=method)
 try:
  with urllib.request.urlopen(req,timeout=25) as res:status=res.status;data=json.load(res)
 except urllib.error.HTTPError as e:status=e.code;data=json.load(e)
 assert status==expected,(path,status,expected)
 return data
def check(host):
 assert smoke(host,'/api/health',200).get('ok') is True
 smoke(host,'/api/app/version',200);smoke(host,'/api/operator/requests',401);smoke(host,'/api/admin/team',403)
 smoke(host,'/api/admin/traffic/geo',403);smoke(host,'/api/admin/traffic/geo',403,'PATCH')
check(live);check(preview)
assert active(api)==previous and active(web)==web_before and w('/schedules')==schedules and rules(zone)==before_rules
def promote(v,expected):
 assert active(api)==expected
 w('/deployments',body=json.dumps({'strategy':'percentage','versions':[{'version_id':v,'percentage':100}],'annotations':{'workers/message':'Geographic WAF token bindings; controlled activation or rollback'}}).encode(),method='POST')
 for _ in range(15):
  if active(api)==v:return
  time.sleep(2)
 raise RuntimeError('Deployment not converged')
try:
 promote(target,previous)
 for i in range(4):
  try:check(live);break
  except Exception:
   if i==3:raise
   time.sleep(4)
 assert active(api)==target and active(web)==web_before and w('/schedules')==schedules and rules(zone)==before_rules
 print('GEO_WAF_BACKEND_ACTIVE',target,'ROLLBACK',previous,'NO_COUNTRY_BLOCKED')
except Exception:
 if active(api)==target:
  promote(previous,target);check(live);print('GEO_WAF_BACKEND_ROLLBACK_VERIFIED',previous)
 raise
