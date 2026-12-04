import os,pathlib,runpy,json,subprocess,urllib.request,urllib.error,time,shutil
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];M=m['M'];v=M['version'];cf=M['cf'];A=m['API'];W=m['WEB']
old='64eba61d-62e6-42a3-9fad-f269a1739aab';web='803bc9c7-9e3e-4932-b430-6c52e606f9d0'
assert v(A)==old and v(W)==web and P['latest_uploaded_version'](A)==old
b=m['contract'](A,old);rt=m['meta'](A,old)['resources']['script_runtime']
assert b['VIA_TRAFFIC_CAPTURE']['text']=='true'
db=[]
for name,x in b.items():
 if x['type']!='d1':continue
 assert name in ('DB','POI_CACHE','TRAFFIC_DB')
 d={'binding':name,'database_name':{'DB':'via-traslados-db','POI_CACHE':'via-poi-cache-prod','TRAFFIC_DB':'via-traffic-prod'}[name],'database_id':x.get('id') or x.get('database_id')}
 if name=='TRAFFIC_DB':d['jurisdiction']='eu'
 db.append(d)
source=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
assert all(x in source for x in ('VIA_TRAFFIC_CAPTURE','TRAFFIC_BUDGET','/api/admin/traffic/'))
out=pathlib.Path(os.environ['RUNNER_TEMP'])/'via-api-112';out.mkdir()
shutil.copytree(root/'backend',out/'backend')
(out/'api.mjs').write_text(m['split'](source,'__viaGroupedBase112')+"\nimport {wrapGroupedTraffic} from './backend/traffic-groups.mjs';\nexport default wrapGroupedTraffic(__viaGroupedBase112);\n")
cfg={'name':A,'main':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db,'vars':{n:x['text'] for n,x in b.items() if x['type']=='plain_text'},'ratelimits':[{'name':'TRAFFIC_BUDGET','namespace_id':'11020261204','simple':{'limit':30,'period':60}}]}
(out/'wrangler.jsonc').write_text(json.dumps(cfg))
subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
p=subprocess.run(['npx','--yes','wrangler@4.160.1','versions','upload','--keep-vars','--config',str(out/'wrangler.jsonc')],cwd=out,capture_output=True,timeout=180)
assert p.returncode==0,'Upload failed'
t=P['latest_uploaded_version'](A);assert t!=old and m['contract'](A,t)==b
for k in ('compatibility_date','compatibility_flags'):assert m['meta'](A,t)['resources']['script_runtime'].get(k)==rt.get(k)
def smoke(host):
 for path,status in [('/api/health',200),('/api/public/status',200),('/api/app/version',200),('/api/operator/requests',401),('/api/staff/driver-profile',401),('/api/admin/team',403),('/api/admin/traffic/summary',403),('/api/admin/traffic/activity',403),('/api/admin/traffic/groups',403),('/api/admin/traffic/history',403)]:
  req=urllib.request.Request(host+path,headers={'User-Agent':'Via-V381-ReadOnly-Smoke/1','Cache-Control':'no-cache'})
  try:
   with urllib.request.urlopen(req,timeout=20) as res:assert res.status==status,path
  except urllib.error.HTTPError as e:assert e.code==status,(path,e.code)
def retry(host):
 for i in range(6):
  try:smoke(host);return
  except Exception:
   if i==5:raise
   time.sleep(5)
def promote(target,expected):
 assert v(A)==expected and v(W)==web
 cf(A,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}]})
 for _ in range(15):
  if v(A)==target:return
  time.sleep(2)
 raise RuntimeError('Deployment not confirmed')
retry('https://'+t[:8]+'-via-traslados-api.marcelof-gx.workers.dev')
try:
 promote(t,old);retry('https://via-traslados-api.marcelof-gx.workers.dev')
 print('GROUPED_API_ACTIVE',t,'ROLLBACK',old,flush=True)
except Exception:
 if v(A)==t:promote(old,t)
 raise
