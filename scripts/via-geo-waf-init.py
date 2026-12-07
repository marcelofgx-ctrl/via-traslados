import os,json,urllib.request,urllib.error,re
token=os.environ.get('VIA_GEO_WAF_TOKEN','')
assert token,'Missing repository secret VIA_GEO_WAF_TOKEN'
base='https://api.cloudflare.com/client/v4'
def cf(path,method='GET',body=None,missing=False):
 req=urllib.request.Request(base+path,data=json.dumps(body).encode() if body is not None else None,method=method,headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'})
 try:
  with urllib.request.urlopen(req,timeout=30) as res:j=json.load(res)
 except urllib.error.HTTPError as e:
  if missing and e.code==404:return None
  raise RuntimeError('Cloudflare HTTP '+str(e.code)) from None
 assert j.get('success'),'Cloudflare request unsuccessful'
 return j['result']
zones=cf('/zones?name=viatraslados.com')
assert len(zones)==1 and zones[0]['name']=='viatraslados.com'
z=zones[0]['id'];assert re.fullmatch('[a-f0-9]{32}',z)
print('GEO_ZONE_READ_OK',zones[0].get('plan',{}).get('name','unknown'))
prefix='/zones/'+z+'/rulesets';phase='/phases/http_request_firewall_custom/entrypoint'
current=cf(prefix+phase,missing=True)
existing=current.get('rules',[]) if current else []
specs=[('via_geo_block_v1','block'),('via_geo_challenge_v1','managed_challenge')]
expression='(http.host in {"viatraslados.com" "www.viatraslados.com"}) and ip.src.country in {"XX"}'
def signature(rule):
 return {k:rule.get(k) for k in ('id','ref','action','expression','enabled','action_parameters','description','logging')}
prior=[signature(r) for r in existing if r.get('ref') not in dict(specs)]
missing=[]
for ref,action in specs:
 matches=[r for r in existing if r.get('ref')==ref]
 assert len(matches)<=1,'Duplicate dedicated rule'
 if matches:
  r=matches[0];assert r['action']==action and r['expression']==expression and r['enabled'] is False,'Existing dedicated policy is not empty; stop without changing it'
 else:missing.append({'ref':ref,'action':action,'expression':expression,'enabled':False,'description':'Via Traslados geographic '+action})
print('WAF_READ_OK',len(existing),'RULES_REQUIRED',len(missing))
assert len(existing)+len(missing)<=5,'Insufficient rule slots under conservative five-rule limit'
if missing:
 if current is None:
  cf(prefix,'POST',{'name':'Via Traslados custom firewall rules','kind':'zone','phase':'http_request_firewall_custom','rules':missing})
 else:
  for rule in missing:
   cf(prefix+'/'+current['id']+'/rules','POST',rule)
after=cf(prefix+phase)
assert [signature(r) for r in after['rules'] if r.get('ref') not in dict(specs)]==prior,'Unrelated rules changed'
for ref,action in specs:
 matches=[r for r in after['rules'] if r.get('ref')==ref]
 assert len(matches)==1 and matches[0]['action']==action and matches[0]['expression']==expression and matches[0]['enabled'] is False
print('GEO_RULES_READY_DISABLED',len(after['rules']),'NO_COUNTRY_BLOCKED')
