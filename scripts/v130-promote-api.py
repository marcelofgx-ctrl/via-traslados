"""Promote the exact verified version. Roll back the Worker only on failed postchecks."""
import os,json,urllib.request,urllib.error,time
account=os.environ['CLOUDFLARE_ACCOUNT_ID'];token=os.environ['CLOUDFLARE_API_TOKEN']
base='https://api.cloudflare.com/client/v4/accounts/'+account
scripts=base+'/workers/scripts/'
api='via-traslados-api';web='via-traslados-web-prod'
old='53ca43e1-6d99-4051-b7a5-56cc70ee60d1'
target='158ce5b8-7b61-40e7-8ce1-3c419f68b4c7'
public='https://via-traslados-api.marcelof-gx.workers.dev'
def call(url,data=None):
 req=urllib.request.Request(url,data=None if data is None else json.dumps(data).encode(),headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'})
 try:
  with urllib.request.urlopen(req,timeout=45) as r:j=json.load(r)
 except urllib.error.HTTPError as e:
  raise RuntimeError('Cloudflare API HTTP '+str(e.code)) from None
 assert j['success'],'Cloudflare API failed'
 return j['result']
def active(name):
 rows=call(scripts+name+'/deployments');rows=rows['deployments'] if isinstance(rows,dict) else rows
 vs=rows[0]['versions'];assert len(vs)==1 and vs[0]['percentage']==100
 return vs[0]['version_id']
def contract(version):
 r=call(scripts+api+'/versions/'+version)['resources']
 return {k:v for k,v in r.items() if k!='script'}
def apk_release():
 q=call(base+'/d1/database/dfc6a732-4817-4c49-8f2b-16ecaff3ecc0/query',{'sql':"SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active'"})
 assert q[0]['success'];return q[0]['results']
def read(path):
 req=urllib.request.Request(public+path,headers={'User-Agent':'Via-Deployment-Check/1.0','Cache-Control':'no-cache'})
 try:
  with urllib.request.urlopen(req,timeout=20) as r:return r.status,json.load(r)
 except urllib.error.HTTPError as e:
  return e.code,json.load(e)
def deploy(vid):
 call(scripts+api+'/deployments',{'strategy':'percentage','versions':[{'version_id':vid,'percentage':100}]})
 print('DEPLOYMENT_REQUESTED',vid)
def public_contract():
 for path in ('/api/health','/api/public/status','/api/app/version'):
  code,data=read(path)
  assert code==200 and isinstance(data,dict),path+' unavailable'
  print('PUBLIC_ROUTE_OK',path,code)
def protected_contract():
 for path,expected in [('/api/staff/trip-preparation',401),('/api/staff/reservation-timeline/QA-NO-RECORD',401),('/api/admin/reservation-center',403),('/api/admin/operational-roster',403),('/api/admin/traffic/geo',403),('/api/operator/requests',401)]:
  code,data=read(path)
  assert code==expected and isinstance(data,dict) and data.get('error'),path+' unexpected status '+str(code)
  print('PROTECTED_ROUTE_OK',path,code)
assert active(api)==old,'Active version changed; no deployment'
assert contract(target)==contract(old),'Configuration differs; no deployment'
web_before=active(web);cron_before=call(scripts+api+'/schedules');apk_before=apk_release()
public_contract()
assert active(api)==old
try:
 deploy(target)
 success=False
 for attempt in range(12):
  try:
   assert active(api)==target
   public_contract();protected_contract()
   assert active(web)==web_before and call(scripts+api+'/schedules')==cron_before and apk_release()==apk_before
   success=True;break
  except Exception as e:
   print('POSTCHECK_RETRY',attempt+1,type(e).__name__,str(e)[:140]);time.sleep(5)
 assert success,'Postdeployment verification failed'
except Exception:
 if active(api)==target:
  deploy(old)
  assert active(api)==old,'Rollback requires manual verification'
  print('WORKER_ROLLBACK_CONFIRMED',old)
 raise
print('PRODUCTION_INTEGRATION_VERIFIED',target)
print('WEB_CRONS_APK_DISTRIBUTION_UNCHANGED')
