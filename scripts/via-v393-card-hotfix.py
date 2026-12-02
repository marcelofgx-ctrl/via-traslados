import os,pathlib,runpy,json,subprocess,sys,shutil,secrets,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path(str(root/'scripts/via-eta-balanced.py'))
version=m['version'];contract=m['contract'];meta=m['meta'];P=m['P'];promote=m['promote']
API=m['API'];WEB=m['WEB'];out=pathlib.Path('/tmp/via-v393-card-hotfix');out.mkdir(exist_ok=True)
state=out/'state.json'
commercial=runpy.run_path(str(root/'scripts/v386-commercial.py'))
base='https://via-traslados-api.marcelof-gx.workers.dev'
def guard(s):assert version(API)==s['previous'] and version(WEB)==s['web'] and commercial['schedules']()==s['schedules'],'Concurrent production change'
def smoke(url):
 commercial['smoke'](url,True)
 return commercial['http'](url,'/api/app/version',200)
def prepare():
 s={'previous':version(API),'web':version(WEB),'schedules':commercial['schedules'](),'active':smoke(base)}
 s['probe']=secrets.token_hex(32)
 guard(s)
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ['/api/admin/app-versions','/api/app/version','via-route-preview:traffic-v3:'])
 helper=runpy.run_path('scripts/via-resilience-api-build.py')
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 addon="""import {commercialPreview as hotfixPreview} from './backend/commercial-gmail.js';
import {commercialMessage as hotfixMessage} from './backend/commercial-cards.js';
import {buildCommercialMime as hotfixMime} from './backend/commercial-transport.js';
import {staffRoutes as card393StaffRoutes} from './backend/staff.js';
import {allowedOriginsFor as card393AllowedOrigins} from './backend/origins.js';
export default {...__viaCardHotfixBase,async fetch(req,env,ctx){
 const u=new URL(req.url),path=u.pathname;
 if(path==='/api/admin/commercial-mail/_via_card_preview_probe'&&/^[0-9a-f]{8}-via-traslados-api\\.marcelof-gx\\.workers\\.dev$/.test(u.hostname)&&req.headers.get('X-Via-Probe')==='__PROBE__'){
  try{const p=hotfixPreview({hotel:'Hotel QA',email:'probe@example.invalid'});const message=await hotfixMessage(p,env);const raw=hotfixMime(message);if(message.assets.filter(a=>a.mime==='application/pdf').length!==1||!message.assets.some(a=>a.mime==='application/pdf'&&a.filename==='contacto.pdf')||raw.length<6000000)throw Error('Unexpected MIME');return new Response('MIME_PREPARATION_OK',{headers:{'Cache-Control':'no-store'}})}catch(e){return new Response('MIME_PREPARATION_FAILED:'+e.name+':'+(e.message==='Institutional PDF unavailable'?'CARD_UNAVAILABLE':e.message==='Institutional PDF integrity mismatch'?'CARD_INTEGRITY':'MIME'),{status:500})}
 }
 if(path==='/api/admin/commercial-mail/_via_card_preview_probe')return new Response(null,{status:404});
 if(!path.startsWith('/api/admin/commercial-mail/'))return __viaCardHotfixBase.fetch.call(__viaCardHotfixBase,req,env,ctx);
 const origin=req.headers.get('Origin'),allowed=card393AllowedOrigins(env,path);
 const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,PATCH,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization,X-Operator-Key','Vary':'Origin'};
 const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
 if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
 try{return await card393StaffRoutes(req,env,path,send,(error,status=400)=>send({error},status))||send({error:'Ruta no disponible'},404)}
 catch(e){console.error('via-v393-card-hotfix',e?.name||'error');return send({error:'No se pudo completar la operación'},500)}
}};
"""
 # Active production bundles may already contain a previous card wrapper.
 # Allocate fresh identifiers for the new wrapper and all imported aliases.
 suffix=secrets.token_hex(8)
 aliases=['__viaCardHotfixBase','hotfixPreview','hotfixMessage','hotfixMime','card393StaffRoutes','card393AllowedOrigins']
 assert all(name+'_'+suffix not in code for name in aliases)
 for name in aliases: addon=addon.replace(name,name+'_'+suffix)
 (out/'api.mjs').write_text(helper['split'](code,'__viaCardHotfixBase_'+suffix)+'\n'+addon.replace('__PROBE__',s['probe']))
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
 req=urllib.request.Request(preview+'/api/admin/commercial-mail/_via_card_preview_probe',headers={'X-Via-Probe':s['probe'],'User-Agent':'Via-V382-ReadOnly-Smoke/1','Cache-Control':'no-cache','Content-Type':'application/json'})
 try:
  with urllib.request.urlopen(req,timeout=60) as response:assert response.read()==b'MIME_PREPARATION_OK'
 except urllib.error.HTTPError as e:
  body=e.read(1000).decode('utf-8','replace')
  print('MIME_PROBE_HTTP',e.code,body[:250] if body.startswith('MIME_PREPARATION_FAILED:') else 'Response not from MIME probe',flush=True)
  raise
 print('REAL_WORKER_D1_MIME_PREPARATION_OK_NO_SEND',flush=True)
 guard(s)
 try:
  promote(v,s['previous']);assert smoke(base)==s['active']
  assert version(API)==v and version(WEB)==s['web'] and commercial['schedules']()==s['schedules']
  print('V393_CARD_HOTFIX_ACTIVE',v,'ROLLBACK',s['previous'],flush=True)
 except Exception:
  if version(API)==v:promote(s['previous'],v)
  raise
if __name__=='__main__':{'prepare':prepare,'activate':activate}[sys.argv[1]]()
