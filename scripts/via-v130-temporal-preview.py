import json,os,pathlib,runpy,re,subprocess,tempfile,urllib.request,urllib.error,hashlib,uuid
root=pathlib.Path.cwd(); base='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'
api='via-traslados-api'; web='via-traslados-web-prod'
token=os.environ['CLOUDFLARE_API_TOKEN']
def call(path,body=None,ctype='application/json'):
 req=urllib.request.Request(base+path,data=body,headers={'Authorization':'Bearer '+token,'Content-Type':ctype})
 try:
  with urllib.request.urlopen(req,timeout=60) as r:j=json.load(r)
 except urllib.error.HTTPError as e:raise RuntimeError('Cloudflare HTTP '+str(e.code)) from None
 assert j['success'],'Cloudflare request failed';return j['result']
def active(name):
 d=call(name+'/deployments');rows=d['deployments'] if isinstance(d,dict) else d;v=rows[0]['versions'];assert len(v)==1 and v[0]['percentage']==100;return v[0]['version_id']
def latest():
 r=call(api+'/versions');return (r['items'] if isinstance(r,dict) else r)[0]['id']
def bindings(meta):
 b=meta['resources']['bindings'];return [dict(v,name=k) for k,v in b.items()] if isinstance(b,dict) else b
def contract(meta):
 return sorted(bindings(meta),key=lambda x:x['name'])
prev=active(api);webprev=active(web);schedules=call(api+'/schedules');assert latest()==prev,'Latest uploaded version differs from deployed version'
meta=call(api+'/versions/'+prev);b=bindings(meta);runtime=meta['resources']['script_runtime'];assert {'DB','TRAFFIC_DB','TRAFFIC_BUDGET','VIA_GEO_WAF_TOKEN','VIA_GEO_ZONE_ID'}.issubset({x['name'] for x in b})
source=runpy.run_path('scripts/v371-api-source.py')['active_source']()
assert all(x in source for x in ['/api/health','/api/operator/requests','/api/admin/team','/api/admin/traffic/','/api/app/version'])
# Patch the actual deployed bundle, preserving all unrelated modules and current WAF bindings.
worker=(root/'backend/worker.js').read_text()
helper=worker[worker.index('const viaOperationalWindowSQL ='):worker.index('async function transition(')]
assert 'const viaOperationalWindowSQL' not in source
anchor='async function transition(env, id, from, to, actor, price) {'
assert source.count(anchor)==1
candidate=source.replace(anchor,helper+'\n'+anchor,1)
old='WHERE id=? AND status=? RETURNING id,status'
assert candidate.count(old)>=1
start=candidate.index(anchor);end=candidate.index('\n}',start)
section=candidate[start:end]
assert section.count(old)==1
section=section.replace(old,"WHERE id=? AND status=?${viaOperationalForward(from,to,actor)?' AND ('+viaOperationalWindowSQL+')':''} RETURNING id,status")
candidate=candidate[:start]+section+candidate[end:]
# Exact live operator route check; abort rather than patch a different route.
pattern=r'(?m)^([ \t]*)if \(!await transition\(env, id, row\.status, to, "operator", null\)\) return (err\w*)\("Reserva modificada", 409\);'
matches=list(re.finditer(pattern,candidate));assert len(matches)==1,'Unexpected operator transition call count'
m=matches[0];pre=m.group(1)+'if(viaOperationalForward(row.status,to,"operator")&&!await env.DB.prepare("SELECT id FROM bookings WHERE id=? AND ("+viaOperationalWindowSQL+")").bind(id).first())return '+m.group(2)+'("Fuera de la franja operativa. Revisá el horario de recogida o contactá a administración.",409);\n'
candidate=candidate[:m.start()]+pre+candidate[m.start():]
# Scoped administrative module uses the exact checked-in functions.
op=(root/'backend/operational-v121.js').read_text()
helper=op[op.index('// Forward operational transitions'):op.index('const transitions=')].replace('export function ','function ')
assert candidate.count('const transitions={requested:')==1
candidate=candidate.replace('const transitions={requested:',helper+'const transitions={requested:',1)
anchor="  if(!allowed.statuses.includes(p.status))return err('Cambio no permitido por el estado o los registros económicos',409);"
start=op.index(anchor);end=op.index('\n  const write=',start)
assert candidate.count(anchor)==1
candidate=candidate.replace(anchor,op[start:end],1)
print('LIVE_TEMPORAL_PATCH_EXACT')
with tempfile.TemporaryDirectory() as d:
 p=pathlib.Path(d)/'index.mjs';p.write_text(candidate);result=subprocess.run(['node','--check',str(p)],capture_output=True);assert result.returncode==0,'Live additive wrapper syntax check failed'
 assert active(api)==prev and active(web)==webprev and latest()==prev and call(api+'/schedules')==schedules
 # Strict binding inheritance preserves all resources, including rate limiting and secrets, without printing values.
 metadata={'main_module':'index.mjs','bindings':[{'name':x['name'],'type':'inherit'} for x in b],'compatibility_date':runtime['compatibility_date'],'compatibility_flags':runtime.get('compatibility_flags') or [],'annotations':{'workers/message':'V1.3.0 operational timing guard; staged only'}}
 boundary=uuid.uuid4().hex
 def part(name,data,mime,filename=None):
  disp='Content-Disposition: form-data; name="'+name+'"'+('; filename="'+filename+'"' if filename else '')
  return ('--'+boundary+'\r\n'+disp+'\r\nContent-Type: '+mime+'\r\n\r\n').encode()+data+b'\r\n'
 body=part('metadata',json.dumps(metadata).encode(),'application/json')+part('index.mjs',candidate.encode(),'application/javascript+module','index.mjs')+('--'+boundary+'--\r\n').encode()
 v=call(api+'/versions?bindings_inherit=strict',body,'multipart/form-data; boundary='+boundary)['id']
 print('STAGED_VERSION_ID',v)
 import time
 for attempt in range(12):
  try:new=call(api+'/versions/'+v);break
  except RuntimeError as e:
   if '404' not in str(e) or attempt==11:raise
   time.sleep(5)
 assert contract(new)==contract(meta),'Binding contract changed; do not activate'
 assert all(new['resources']['script_runtime'].get(k)==runtime.get(k) for k in ('compatibility_date','compatibility_flags'))
 def smoke(baseurl,path,status,method='GET'):
  q=urllib.request.Request(baseurl+path,data=b'{}' if method=='PATCH' else None,headers={'Content-Type':'application/json','User-Agent':'Via-Geo-Preview/1'},method=method)
  try:
   with urllib.request.urlopen(q,timeout=25) as r:code=r.status;data=json.load(r)
  except urllib.error.HTTPError as e:code=e.code;data=json.load(e)
  assert code==status,(path,code,status)
  return data
 preview='https://'+v[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 assert smoke(preview,'/api/health',200).get('ok') is True
 smoke(preview,'/api/app/version',200)
 smoke(preview,'/api/admin/traffic/geo',403);smoke(preview,'/api/admin/traffic/geo',403,'PATCH')
 assert active(api)==prev and active(web)==webprev and call(api+'/schedules')==schedules
 smoke(preview,'/api/operator/requests',401)
 smoke(preview,'/api/admin/reservation-center',403)
 print('TEMPORAL_PREVIEW_VERIFIED',v,'ACTIVE_UNCHANGED',prev)
