import pathlib,sys,runpy,json,hashlib,urllib.request,urllib.error,time
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P'];R=m['M'];api=m['API'];web=m['WEB'];version=R['version']
old='1ebe32d6-c59a-4400-8722-23a72b6f8e14';w='5cea6598-356e-4515-9991-dcd2e88d11e6'
out=pathlib.Path(sys.argv[2])
def guard():assert version(api)==old and version(web)==w,'Concurrent production change'
def prepare():
 guard()
 assert P['latest_uploaded_version'](api)==old
 assert hashlib.sha256((out/'index.mjs').read_bytes()).hexdigest()=='7f81794998bbf4814627238b5091c4f6def2b66bb63feb0022496dbd82466b7a'
 b=m['contract'](api,old);runtime=m['meta'](api,old)['resources']['script_runtime']
 cfg={'name':api,'main':'index.mjs','compatibility_date':runtime['compatibility_date'],'compatibility_flags':runtime.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'no_bundle':True}
 vars={};d1=[];limits=[]
 for name,val in b.items():
  typ=val.get('type')
  if typ=='secret_text':continue
  if typ=='plain_text':vars[name]=val['text'];continue
  if typ=='d1':
   known={'DB':('via-traslados-db','dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'),'TRAFFIC_DB':('via-traffic-prod','1cdec3de-5faf-4b24-9b30-81830d748d65')}
   assert name in known and (val.get('id') or val.get('database_id'))==known[name][1]
   item={'binding':name,'database_name':known[name][0],'database_id':known[name][1]}
   if val.get('jurisdiction'):item['jurisdiction']=val['jurisdiction']
   elif name=='TRAFFIC_DB':item['jurisdiction']='eu'
   d1.append(item);continue
  if typ=='ratelimit':
   assert name=='TRAFFIC_BUDGET'
   print('RATELIMIT_CONTRACT_FIELDS',sorted(val.keys()))
   assert 'namespace_id' in val and isinstance(val.get('simple'),dict),'Rate limit metadata incomplete'
   assert set(val['simple'])=={'limit','period'}
   limits.append({'name':name,'namespace_id':str(val['namespace_id']),'simple':val['simple']});continue
  raise AssertionError('Unsupported binding type; no upload: '+name+' '+str(typ))
 assert any(x['binding']=='DB' for x in d1)
 cfg['d1_databases']=d1
 if limits:cfg['ratelimits']=limits
 if vars:cfg['vars']=vars
 (out/'wrangler.jsonc').write_text(json.dumps(cfg))
 print('STAGE_BINDING_TYPES',sorted((k,v['type']) for k,v in b.items()))
 guard()
def request(base,path,method='GET',payload=None):
 data=json.dumps(payload).encode() if payload is not None else None
 req=urllib.request.Request(base+path,data=data,method=method,headers={'Content-Type':'application/json','Origin':'https://viatraslados.com','User-Agent':'Via-Release-QA/1.0'})
 try:
  with urllib.request.urlopen(req,timeout=30) as r:return r.status,r.read(),dict(r.headers)
 except urllib.error.HTTPError as e:return e.code,e.read(),dict(e.headers)
def probes(base):
 # Only unauthenticated, read-only requests, synthetic nonexistent ID. Never create production data.
 result={}
 for path in ['/api/health','/api/operator/requests','/api/customer/bookings','/api/admin/reservation-center','/api/admin/reservation-center/VIA-QA-NONEXISTENT','/api/staff/reservation-timeline/VIA-QA-NONEXISTENT','/api/requests/VIA-QA-NONEXISTENT']:
  status,body,headers=request(base,path)
  assert status<500 and (status==200 if path=='/api/health' else status in (401,403,404)),(path,status)
  result[path]=status
 return result
def verify():
 guard()
 new=P['latest_uploaded_version'](api);assert new!=old
 assert m['contract'](api,new)==m['contract'](api,old),'Binding contract mismatch'
 for k in ('compatibility_date','compatibility_flags'):
  assert m['meta'](api,new)['resources']['script_runtime'].get(k)==m['meta'](api,old)['resources']['script_runtime'].get(k)
 live='https://via-traslados-api.marcelof-gx.workers.dev';preview='https://'+new[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 expected=probes(live)
 for i in range(8):
  try:
   assert probes(preview)==expected
   break
  except Exception:
   if i==7:raise
   time.sleep(8)
 guard()
 state={'active':old,'candidate':new,'web':w,'source_sha256':'7f81794998bbf4814627238b5091c4f6def2b66bb63feb0022496dbd82466b7a','probes':expected}
 (out/'candidate.json').write_text(json.dumps(state,indent=2));print('SOFT_DELETE_INACTIVE_CANDIDATE_VERIFIED',new,'API_ACTIVE_UNCHANGED',old)
def promote():
 state=json.loads((out/'candidate.json').read_text())
 new='67b086cb-707d-4c3d-b5aa-2d60b623ffb6'
 assert state['active']==old and state['candidate']==new and state['web']==w
 assert state['source_sha256']=='7f81794998bbf4814627238b5091c4f6def2b66bb63feb0022496dbd82466b7a'
 guard()
 assert P['latest_uploaded_version'](api)==new
 assert m['contract'](api,new)==m['contract'](api,old)
 for k in ('compatibility_date','compatibility_flags'):
  assert m['meta'](api,new)['resources']['script_runtime'].get(k)==m['meta'](api,old)['resources']['script_runtime'].get(k)
 live='https://via-traslados-api.marcelof-gx.workers.dev'
 preview='https://'+new[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 expected=state['probes']
 assert probes(live)==expected and probes(preview)==expected
 def switch(target,current):
  assert version(api)==current and version(web)==w
  R['cf'](api,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}]})
  for i in range(8):
   if version(api)==target and version(web)==w:return
   time.sleep(5)
  raise AssertionError('Deployment version verification failed')
 guard()
 try:
  switch(new,old)
  for i in range(8):
   try:
    assert probes(live)==expected and version(api)==new and version(web)==w
    break
   except Exception:
    if i==7:raise
    time.sleep(8)
  print('SOFT_DELETE_API_PRODUCTION_VERIFIED',new,'ROLLBACK',old,'WEB_UNCHANGED',w)
 except Exception:
  if version(api)==new:
   switch(old,new)
   assert probes(live)==expected
   print('SOFT_DELETE_API_ROLLBACK_VERIFIED',old)
  raise
{'prepare':prepare,'verify':verify,'promote':promote}[sys.argv[1]]()
