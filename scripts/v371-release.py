import runpy,pathlib,json,sys,time,os,urllib.request,urllib.error,subprocess,sqlite3
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];API=m['API'];WEB=m['WEB'];v=R['version'];cf=R['cf']
A='29b3a115-46bc-46d9-b23f-ef7510c67a91';W='a5f9d8f9-9606-432e-80a2-45b0d4f55732';out=pathlib.Path('v371');state=out/'state.json'
def query(sql):
 url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/dfc6a732-4817-4c49-8f2b-16ecaff3ecc0/query'
 req=urllib.request.Request(url,data=json.dumps({'sql':sql}).encode(),headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'})
 with urllib.request.urlopen(req,timeout=25) as r:j=json.load(r)
 assert j['success'] and all(x['success'] for x in j['result']);return j['result']
def guard():assert v(API)==A and v(WEB)==W
def prepare():
 guard();assert P['latest_uploaded_version'](API)==A
 s=runpy.run_path('v371-api-source.py')['active_source']();assert '/api/staff/driver-profile' in s
 s=m['split'](s,'__via371Base');(out/'api.mjs').write_text(s+'\n'+pathlib.Path('v371-addon.js').read_text())
 subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 rt=m['meta'](API,A)['resources']['script_runtime'];c={'name':API,'main':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':[{'binding':'DB','database_name':'via-traslados-db','database_id':'dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'}]}
 (out/'wrangler.jsonc').write_text(json.dumps(c));guard()
def promote(t,old):
 assert v(API)==old
 cf(API,'/deployments',{'strategy':'percentage','versions':[{'version_id':t,'percentage':100}]})
 for _ in range(15):
  if v(API)==t:return
  time.sleep(2)
 raise AssertionError('activation')
def check(path,status):
 req=urllib.request.Request('https://via-traslados-api.marcelof-gx.workers.dev'+path,headers={'User-Agent':'ViaTraslados-ReleaseCheck/37.1','Accept':'application/json'})
 try:
  with urllib.request.urlopen(req,timeout=20) as r:assert r.status==status;data=json.load(r)
 except urllib.error.HTTPError as e:assert e.code==status,(path,e.code);data=json.load(e)
 if path=='/api/health':assert data['ok']
def activate():
 guard();t=P['latest_uploaded_version'](API);assert t!=A and m['contract'](API,t)==m['contract'](API,A)
 check('/api/health',200)
 sql=(out/'backend/migrations/010_operational_gate.sql').read_text();query(sql)
 state.write_text(json.dumps({'candidate':t}))
 promote(t,A)
 for p,s in [('/api/health',200),('/api/staff/driver-profile',401),('/api/admin/driver-profiles',401),('/api/operator/requests',401)]:
  for i in range(5):
   try:check(p,s);break
   except Exception:
    if i==4:raise
    time.sleep(2)
 # Atomically enforce the same rule at DB level, including concurrent old requests.
 sql=(out/'backend/migrations/011_operational_enforcement.sql').read_text()
 for stmt in sql.splitlines():
  if stmt.strip():assert stmt.startswith('CREATE TRIGGER IF NOT EXISTS via_v371_');query(stmt)
 print('V371 API and DB guards active',t,flush=True)
def rollback():
 if not state.exists():return
 t=json.loads(state.read_text())['candidate']
 if v(API)==t:
  for n in ['booking_quotes','assignment_insert','assignment_update']:query('DROP TRIGGER IF EXISTS via_v371_'+n)
  promote(A,t)
 print('V371 rollback verified',flush=True)
{'prepare':prepare,'activate':activate,'rollback':rollback}[sys.argv[1]]()
