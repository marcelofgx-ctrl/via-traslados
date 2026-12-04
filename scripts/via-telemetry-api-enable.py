import os,pathlib,runpy,json,subprocess,urllib.request,urllib.error,time
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P'];M=m['M'];v=M['version'];API=m['API'];WEB=m['WEB']
old='0decacec-93e2-4fd6-be34-9f6cd4ee1b4c';web='7222de1c-1f3a-4a65-92ea-955edad835db'
assert v(API)==old and v(WEB)==web and P['latest_uploaded_version'](API)=='0decacec-93e2-4fd6-be34-9f6cd4ee1b4c'
b=m['contract'](API,old);rt=m['meta'](API,old)['resources']['script_runtime']
db=[]
for name,x in b.items():
 if x['type']!='d1':continue
 if name=='TRAFFIC_DB':continue
 assert name in ('DB','POI_CACHE')
 db.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':x.get('id') or x.get('database_id')})
db.append({'binding':'TRAFFIC_DB','database_name':'via-traffic-prod','database_id':'1cdec3de-5faf-4b24-9b30-81830d748d65','jurisdiction':'eu'})
source=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
assert all(x in source for x in ('VIA_TRAFFIC_CAPTURE','TRAFFIC_BUDGET','/api/admin/traffic/'))
out=pathlib.Path(os.environ['RUNNER_TEMP'])/'via-api-capture';out.mkdir()
(out/'api.mjs').write_text(source)
cfg={'name':API,'main':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db,'vars':{'VIA_TRAFFIC_ENABLED':'true','VIA_TRAFFIC_CAPTURE':'true','VIA_TRAFFIC_PURGE':'false'},'ratelimits':[{'name':'TRAFFIC_BUDGET','namespace_id':'11020261204','simple':{'limit':30,'period':60}}]}
(out/'wrangler.jsonc').write_text(json.dumps(cfg))
assert subprocess.run(['node','--check',str(out/'api.mjs')],capture_output=True).returncode==0
proc=subprocess.run(['npx','--yes','wrangler@4.160.1','versions','upload','--keep-vars','--config',str(out/'wrangler.jsonc')],cwd=out,capture_output=True,timeout=180)
assert proc.returncode==0,'Inactive API upload failed'
t=P['latest_uploaded_version'](API);assert t!=old
a=m['contract'](API,t)
assert a['VIA_TRAFFIC_CAPTURE']['text']=='true' and b['VIA_TRAFFIC_CAPTURE']['text']=='false'
assert {k:x for k,x in a.items() if k!='VIA_TRAFFIC_CAPTURE'}=={k:x for k,x in b.items() if k!='VIA_TRAFFIC_CAPTURE'},'Unexpected API binding change'
assert all(a[k]['type']=='secret_text' for k in ('VIA_TRAFFIC_HMAC_KEY','VIA_TRAFFIC_AES_KEY'))
assert a['TRAFFIC_DB']['type']=='d1' and (a['TRAFFIC_DB'].get('id') or a['TRAFFIC_DB'].get('database_id'))=='1cdec3de-5faf-4b24-9b30-81830d748d65'
assert a['TRAFFIC_BUDGET']['type']=='ratelimit'
for k in ('compatibility_date','compatibility_flags'):assert m['meta'](API,t)['resources']['script_runtime'].get(k)==rt.get(k)
def smoke():
 base='https://'+t[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 for path,expected in [('/api/health',200),('/api/public/status',200),('/api/app/version',200),('/api/operator/requests',401),('/api/staff/driver-profile',401),('/api/admin/traffic/summary',403),('/api/admin/team',403)]:
  req=urllib.request.Request(base+path,headers={'Accept':'application/json','User-Agent':'Via-V381-ReadOnly-Smoke/1'})
  try:
   with urllib.request.urlopen(req,timeout=20) as res:status=res.status;data=json.load(res)
  except urllib.error.HTTPError as e:status=e.code;data=json.load(e)
  assert status==expected,(path,status,expected)
  if path=='/api/health':assert data.get('ok') is True
for attempt in range(6):
 try:smoke();break
 except Exception:
  if attempt==5:raise
  time.sleep(5)
assert v(API)==old and v(WEB)==web
print('API_CAPTURE_CANDIDATE_VALIDATED',t,'ROLLBACK',old,flush=True)
