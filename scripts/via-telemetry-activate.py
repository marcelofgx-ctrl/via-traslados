import runpy,time,urllib.request,urllib.error,subprocess,os,json,pathlib,base64
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];M=m['M'];v=M['version'];cf=M['cf'];A=m['API'];W=m['WEB']
olda='0decacec-93e2-4fd6-be34-9f6cd4ee1b4c';oldw='7222de1c-1f3a-4a65-92ea-955edad835db'
a=P['latest_uploaded_version'](A);w=P['latest_uploaded_version'](W)
assert v(A)==olda and v(W)==oldw and a!=olda and w!=oldw
for worker,old,target in ((A,olda,a),(W,oldw,w)):
 x=m['contract'](worker,target);y=m['contract'](worker,old)
 assert x['VIA_TRAFFIC_CAPTURE']['text']=='true' and y['VIA_TRAFFIC_CAPTURE']['text']=='false'
 assert {k:z for k,z in x.items() if k!='VIA_TRAFFIC_CAPTURE'}=={k:z for k,z in y.items() if k!='VIA_TRAFFIC_CAPTURE'}
account='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']
uid='1cdec3de-5faf-4b24-9b30-81830d748d65'
def call(path,data=None):
 req=urllib.request.Request(account+path,data=None if data is None else json.dumps(data).encode(),headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'})
 with urllib.request.urlopen(req,timeout=25) as res:j=json.load(res)
 assert j['success'];return j['result']
def sql(q,p=[]):
 r=call('/d1/database/'+uid+'/query',{'sql':q,'params':p})
 assert all(x['success'] for x in r);return r[0].get('results',[])
assert call('/d1/database/'+uid)['name']=='via-traffic-prod'
meta={x['key']:x['value'] for x in sql("SELECT key,value FROM traffic_meta WHERE key IN ('purge_last_run','purge_backlog','capture_since')")}
assert 0<=time.time()-meta.get('purge_last_run',0)<=7200 and meta.get('purge_backlog')==0,'Retention unavailable'
assert not meta.get('capture_since') and sql('SELECT COUNT(*) n FROM traffic_events')[0]['n']==0,'Unexpected prior capture'
def promote(worker,target,expected):
 assert v(worker)==expected,'Concurrent deployment'
 cf(worker,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}]})
 for _ in range(15):
  if v(worker)==target:return
  time.sleep(2)
 raise RuntimeError('Deployment not confirmed')
def smoke():
 root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
 subprocess.run(['node',str(root/'tests/via-telemetry-live-browser.mjs')],check=True,timeout=70)
 for path,status in [('/api/health',200),('/api/public/status',200),('/api/app/version',200),('/api/admin/traffic/summary',403),('/api/admin/traffic/activity',403),('/api/admin/team',403),('/api/operator/requests',401),('/api/staff/driver-profile',401)]:
  req=urllib.request.Request('https://via-traslados-api.marcelof-gx.workers.dev'+path,headers={'User-Agent':'Via-V381-ReadOnly-Smoke/1','Cache-Control':'no-cache'})
  try:
   with urllib.request.urlopen(req,timeout=20) as res:assert res.status==status,path
  except urllib.error.HTTPError as e:assert e.code==status,(path,e.code)
 started=int(time.time())-180
 for i in range(12):
  rows=sql("SELECT COUNT(*) n FROM traffic_events WHERE ts>=? AND kind='page' AND source='web' AND length(ip_key)=64 AND length(ip_cipher)>30 AND instr(ip_cipher,'.')>0 AND length(country)=2",[started])
  if rows[0]['n']>0:return
  time.sleep(2)
 raise RuntimeError('No encrypted event observed')
try:
 # Set coverage marker before enabling either source; only touch dedicated telemetry DB.
 sql("INSERT INTO traffic_meta(key,value) VALUES('capture_since',?)",[int(time.time())])
 promote(A,a,olda);promote(W,w,oldw)
 for i in range(3):
  try:smoke();break
  except Exception:
   if i==2:raise
   time.sleep(5)
 assert v(A)==a and v(W)==w
 print('LIVE_TELEMETRY_CAPTURE_VERIFIED_ENCRYPTED_EVENT',a,w,'ROLLBACK',olda,oldw,flush=True)
except Exception:
 for worker,old,target in ((W,oldw,w),(A,olda,a)):
  if v(worker)==target:promote(worker,old,target)
 # Do not erase genuine observations collected while active; retention remains in force.
 if sql('SELECT COUNT(*) n FROM traffic_events')[0]['n']==0:sql("DELETE FROM traffic_meta WHERE key='capture_since'")
 print('CAPTURE_DISABLED_ROLLBACK',v(A),v(W),flush=True)
 raise
