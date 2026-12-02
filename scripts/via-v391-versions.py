import os,pathlib,runpy,json,subprocess,sys,shutil
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path(str(root/'scripts/via-eta-balanced.py'))
version=m['version'];contract=m['contract'];meta=m['meta'];P=m['P'];promote=m['promote']
API=m['API'];WEB=m['WEB'];out=pathlib.Path('/tmp/via-v391-versions');out.mkdir(exist_ok=True)
state=out/'state.json'
commercial=runpy.run_path(str(root/'scripts/v386-commercial.py'))
base='https://via-traslados-api.marcelof-gx.workers.dev'
def guard(s):assert version(API)==s['previous'] and version(WEB)==s['web'] and commercial['schedules']()==s['schedules'],'Concurrent production change'
def smoke(url):
 commercial['smoke'](url,True)
 return commercial['http'](url,'/api/app/version',200)
def prepare():
 s={'previous':version(API),'web':version(WEB),'schedules':commercial['schedules'](),'active':smoke(base)}
 guard(s)
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ['/api/admin/app-versions','/api/app/version','via-route-preview:traffic-v3:'])
 helper=runpy.run_path('scripts/via-resilience-api-build.py')
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 addon="""import {staffRoutes as version391StaffRoutes} from './backend/staff.js';
import {allowedOriginsFor as version391AllowedOrigins} from './backend/origins.js';
export default {...__viaVersion391Base,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(!['/api/app/version','/api/app/version/report','/api/admin/app-versions'].includes(path))return __viaVersion391Base.fetch.call(__viaVersion391Base,req,env,ctx);
 const origin=req.headers.get('Origin'),allowed=version391AllowedOrigins(env,path);
 const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,PATCH,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization,X-Operator-Key','Vary':'Origin'};
 const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
 if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
 try{return await version391StaffRoutes(req,env,path,send,(error,status=400)=>send({error},status))||send({error:'Ruta no disponible'},404)}
 catch(e){console.error('via-v391-versions',e?.name||'error');return send({error:'No se pudo completar la operación'},500)}
}};
"""
 (out/'api.mjs').write_text(helper['split'](code,'__viaVersion391Base')+'\n'+addon)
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
 v=P['latest_uploaded_version'](API);assert v!=s['previous'] and contract(v)==contract(s['previous'])
 assert all(meta(v)['resources']['script_runtime'].get(k)==meta(s['previous'])['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 preview='https://'+v[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 assert smoke(preview)==s['active']
 guard(s)
 try:
  promote(v,s['previous']);assert smoke(base)==s['active']
  assert version(API)==v and version(WEB)==s['web'] and commercial['schedules']()==s['schedules']
  print('V391_VERSION_API_ACTIVE',v,'ROLLBACK',s['previous'],flush=True)
 except Exception:
  if version(API)==v:promote(s['previous'],v)
  raise
if __name__=='__main__':{'prepare':prepare,'activate':activate}[sys.argv[1]]()
