#!/usr/bin/env python3
"""Upload inactive API version; verify preview. Never activate."""
import os,pathlib,runpy,json,subprocess,shutil,tempfile,urllib.request,urllib.error,time
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
os.chdir('/tmp/via-v110-api-tools')
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P'];v=m['M']['version'];API=m['API'];WEB=m['WEB']
before={n:v(n) for n in (API,WEB)}
assert P['latest_uploaded_version'](API)==before[API],'API source ambiguous'
b=m['contract'](API,before[API]);rt=m['meta'](API,before[API])['resources']['script_runtime']
assert b.get('DB',{}).get('type')=='d1'
assert b.get('GMAIL_CLIENT_SECRET',{}).get('type')=='secret_text'
assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values()),'Unexpected binding type'
db=[]
for name,x in b.items():
 if x['type']!='d1':continue
 assert name in ('DB','POI_CACHE'),'Unexpected database binding'
 db.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':x.get('id') or x.get('database_id')})
code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
assert all(x in code for x in ['/api/health','/api/operator/requests','/api/admin/app-versions','/api/admin/commercial-mail/','/api/admin/team']),'Missing live routes'
with tempfile.TemporaryDirectory() as tmp:
 out=pathlib.Path(tmp)
 shutil.copytree(root/'backend',out/'backend')
 (out/'api.mjs').write_text(m['split'](code,'__viaV110ApiBase')+"\nimport {wrapTrafficApi} from './backend/traffic-live-adapter.mjs';\nexport default wrapTrafficApi(__viaV110ApiBase);\n")
 cfg={'name':API,'main':'./api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db,'vars':{'VIA_TRAFFIC_ENABLED':'true','VIA_TRAFFIC_CAPTURE':'false','VIA_TRAFFIC_PURGE':'false'}}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg))
 assert subprocess.run(['node','--check',str(out/'api.mjs')],capture_output=True).returncode==0,'API syntax error'
 # No live source or credentials to logs; never upload.
 proc=subprocess.run(['npx','--yes','wrangler@4.160.1','deploy','--dry-run','--config',str(out/'wrangler.jsonc'),'--outdir',str(out/'dist')],cwd=out,capture_output=True,timeout=150)
 assert proc.returncode==0,'API dry-run bundle failed'
 assert any((out/'dist').iterdir()),'No bundle produced'
 assert all(v(n)==before[n] for n in (API,WEB)) and P['latest_uploaded_version'](API)==before[API],'Concurrent production change'
 secret=os.environ.pop('VIA_TRAFFIC_READ_TOKEN','')
 assert secret,'Read token absent'
 secrets=out/'analytics-secrets.json'
 fd=os.open(secrets,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
 with os.fdopen(fd,'w') as fp:json.dump({'VIA_TRAFFIC_READ_TOKEN':secret,'VIA_TRAFFIC_ACCOUNT_ID':os.environ['CLOUDFLARE_ACCOUNT_ID']},fp)
 del secret
 try:
  result=subprocess.run(['npx','--yes','wrangler@4.160.1','versions','upload','--keep-vars','--secrets-file',str(secrets),'--config',str(out/'wrangler.jsonc')],cwd=out,capture_output=True,timeout=180)
  assert result.returncode==0,'Inactive API upload failed; no output printed to protect credentials'
 finally:secrets.unlink(missing_ok=True)
 target=P['latest_uploaded_version'](API)
 assert target!=before[API],'No new candidate'
 after=m['contract'](API,target)
 added={'VIA_TRAFFIC_ENABLED','VIA_TRAFFIC_CAPTURE','VIA_TRAFFIC_PURGE','VIA_TRAFFIC_READ_TOKEN','VIA_TRAFFIC_ACCOUNT_ID'}
 assert {k:x for k,x in after.items() if k not in added}=={k:x for k,x in b.items() if k not in added},'Existing bindings changed'
 assert all(after.get(k,{}).get('type')=='secret_text' for k in ('VIA_TRAFFIC_READ_TOKEN','VIA_TRAFFIC_ACCOUNT_ID'))
 assert all(after.get(k,{}).get('type')=='plain_text' for k in ('VIA_TRAFFIC_ENABLED','VIA_TRAFFIC_CAPTURE','VIA_TRAFFIC_PURGE'))
 target_rt=m['meta'](API,target)['resources']['script_runtime']
 assert all(rt.get(k)==target_rt.get(k) for k in ('compatibility_date','compatibility_flags')),'Runtime changed'
 preview='https://'+target[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 def get(path,status):
  req=urllib.request.Request(preview+path,headers={'Accept':'application/json','Cache-Control':'no-cache'})
  try:
   with urllib.request.urlopen(req,timeout=20) as res:actual=res.status;body=res.read()
  except urllib.error.HTTPError as e:actual=e.code;body=e.read()
  assert actual==status,'Preview status mismatch: '+path+' '+str(actual)
  return json.loads(body)
 for attempt in range(5):
  try:
   assert get('/api/health',200).get('ok') is True
   assert isinstance(get('/api/public/status',200).get('enabled'),bool)
   assert 'release' in get('/api/app/version',200)
   for path,status in [('/api/operator/requests',401),('/api/staff/driver-profile',401),('/api/admin/app-versions',403),('/api/admin/traffic/summary',403)]:get(path,status)
   break
  except Exception:
   if attempt==4:raise
   time.sleep(3)
 assert all(v(n)==before[n] for n in (API,WEB)),'Production changed'
 print('API_V110_INACTIVE_CANDIDATE',target,'ROLLBACK',before[API],flush=True)

assert all(v(n)==before[n] for n in (API,WEB)),'Concurrent production change'
print('API_V110_PREVIEW_OK_NO_ACTIVATION')
