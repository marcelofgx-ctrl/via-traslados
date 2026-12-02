import os,pathlib,runpy,json,subprocess,sys,shutil,secrets,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path(str(root/'scripts/via-eta-balanced.py'))
version=m['version'];contract=m['contract'];meta=m['meta'];P=m['P'];promote=m['promote']
API=m['API'];WEB=m['WEB'];out=pathlib.Path('/tmp/via-booking-mail');out.mkdir(exist_ok=True)
state=out/'state.json'
commercial=runpy.run_path(str(root/'scripts/v386-commercial.py'))
base='https://via-traslados-api.marcelof-gx.workers.dev'
def guard(s):assert version(API)==s['previous'] and version(WEB)==s['web'] and commercial['schedules']()==s['schedules'],'Concurrent production change'
def smoke(url):
 commercial['smoke'](url,True)
 return commercial['http'](url,'/api/app/version',200)
def prepare():
 s={'previous':version(API),'web':version(WEB),'schedules':commercial['schedules'](),'active':smoke(base)}
 assert P['latest_uploaded_version'](API)==s['previous'],'Active source differs from latest upload'
 guard(s)
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ['/api/admin/app-versions','/api/app/version','via-route-preview:traffic-v3:'])
 helper=runpy.run_path('scripts/via-resilience-api-build.py')
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 (out/'api.mjs').write_text(helper['split'](code,'__viaStatusBase')+'\n'+"import {drainBookingMail as drainViaStatusMail} from './backend/booking-status-mail.js';\nexport default {...__viaStatusBase,async fetch(req,env,ctx){\n const res=await __viaStatusBase.fetch.call(__viaStatusBase,req,env,ctx);\n if(res.ok&&['POST','PATCH','PUT','DELETE'].includes(req.method)&&new URL(req.url).hostname==='via-traslados-api.marcelof-gx.workers.dev')ctx.waitUntil(drainViaStatusMail(env));\n return res;\n},async scheduled(event,env,ctx){\n ctx.waitUntil(drainViaStatusMail(env));\n if(__viaStatusBase.scheduled)await __viaStatusBase.scheduled.call(__viaStatusBase,event,env,ctx);\n}};")
 subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 b=contract(s['previous']);rt=meta(s['previous'])['resources']['script_runtime'];db=[]
 assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values())
 for name,x in b.items():
  if x['type']=='d1':
   assert name in ('DB','POI_CACHE')
   db.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':x.get('id') or x.get('database_id')})
 cfg={'name':API,'main':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg));state.write_text(json.dumps(s));guard(s)
def activate():
 s=json.loads(state.read_text());guard(s)
 v=sys.argv[2];assert v==P['latest_uploaded_version'](API);assert v!=s['previous'] and contract(v)==contract(s['previous'])
 assert all(meta(v)['resources']['script_runtime'].get(k)==meta(s['previous'])['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 preview='https://'+v[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 assert smoke(preview)==s['active']
 commercial['http'](preview,'/api/admin/requests/VIA-TEST/assignment-options',403)
 commercial['http'](preview,'/api/admin/requests/VIA-TEST/assign',403,'POST')
 guard(s)
 try:
  promote(v,s['previous']);assert smoke(base)==s['active']
  assert version(API)==v and version(WEB)==s['web'] and commercial['schedules']()==s['schedules']
  assert commercial['query']("SELECT count(*) AS n FROM commercial_gmail_token WHERE sender='via.traslados.uy@gmail.com'")[0]['results'][0]['n']==1
  if not s['schedules']:commercial['set_schedules'](['*/5 * * * *'])
  commercial['query']("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES('trip_status_gmail','1',unixepoch(),'system') ON CONFLICT(setting_key) DO UPDATE SET setting_value='1',updated_at=unixepoch()")
  assert commercial['query']("SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail'")[0]['results'][0]['setting_value']=='1'
  print('TRIP_STATUS_MAIL_ACTIVE',v,'ROLLBACK',s['previous'],flush=True)
 except Exception:
  commercial['query']("UPDATE service_settings SET setting_value='0' WHERE setting_key='trip_status_gmail'")
  if not s['schedules'] and commercial['schedules']()==['*/5 * * * *']:commercial['set_schedules']([])
  if version(API)==v:promote(s['previous'],v)
  raise
if __name__=='__main__':{'prepare':prepare,'activate':activate}[sys.argv[1]]()
