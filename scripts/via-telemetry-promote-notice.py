import runpy,time,urllib.request,urllib.error,json
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];M=m['M'];v=M['version'];cf=M['cf'];A=m['API'];W=m['WEB']
olda='5372666a-5cf6-4472-b11f-852aac1952aa';oldw='5279c224-adf7-4c7c-9b88-3ff6301adbdb'
a=P['latest_uploaded_version'](A);w=P['latest_uploaded_version'](W)
assert v(A)==olda and v(W)==oldw and a!=olda and w!=oldw
for worker,old,target in ((A,olda,a),(W,oldw,w)):
 x=m['contract'](worker,target);y=m['contract'](worker,old)
 assert x['VIA_TRAFFIC_CAPTURE']['text']=='false'
 assert set(x)-set(y)=={'TRAFFIC_DB','TRAFFIC_BUDGET','VIA_TRAFFIC_HMAC_KEY','VIA_TRAFFIC_AES_KEY'}
 assert {k:z for k,z in x.items() if k in y}==y
def promote(worker,target,expected):
 assert v(worker)==expected,'Concurrent deployment'
 cf(worker,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}]})
 for _ in range(15):
  if v(worker)==target:return
  time.sleep(2)
 raise RuntimeError('Deployment not confirmed')
def smoke():
 host='https://viatraslados.com'
 for path,marker in [('/','V1.1.0'),('/mis-reservas','Privacidad y seguridad'),('/reserva','Privacidad y seguridad'),('/privacidad-seguridad.html','Información técnica prevista'),('/via-traffic-view.js','/api/via-traffic-view')]:
  body=P['get'](host+path)[0];assert marker.encode() in body,path
 for path,status in [('/api/health',200),('/api/public/status',200),('/api/app/version',200),('/api/admin/traffic/summary',403),('/api/admin/traffic/activity',403),('/api/admin/team',403),('/api/operator/requests',401),('/api/staff/driver-profile',401)]:
  req=urllib.request.Request('https://via-traslados-api.marcelof-gx.workers.dev'+path,headers={'User-Agent':'Via-V381-ReadOnly-Smoke/1','Cache-Control':'no-cache'})
  try:
   with urllib.request.urlopen(req,timeout=20) as res:assert res.status==status,path
  except urllib.error.HTTPError as e:assert e.code==status,(path,e.code)
 # Exercise public technical signal with capture OFF; never insert real visitor data.
 req=urllib.request.Request(host+'/api/via-traffic-view',method='POST',headers={'Origin':host,'Sec-Fetch-Site':'same-origin','X-Via-Page':'inicio'})
 with urllib.request.urlopen(req,timeout=20) as res:assert res.status==204
try:
 promote(W,w,oldw)
 promote(A,a,olda)
 for i in range(6):
  try:smoke();break
  except Exception:
   if i==5:raise
   time.sleep(5)
 print('PRIVACY_NOTICE_LIVE_TELEMETRY_READY_CAPTURE_OFF',a,w,'ROLLBACK',olda,oldw,flush=True)
except Exception:
 for worker,old,target in ((A,olda,a),(W,oldw,w)):
  if v(worker)==target:promote(worker,old,target)
 raise
