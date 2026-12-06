import json,os,pathlib,runpy,re,subprocess,tempfile,urllib.request,urllib.error,hashlib,uuid
root=pathlib.Path.cwd(); base='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'
api='via-traslados-api'; web='via-traslados-web-prod'
token=os.environ['CLOUDFLARE_API_TOKEN']
def call(path,body=None,ctype='application/json'):
 req=urllib.request.Request(base+path,data=body,headers={'Authorization':'Bearer '+token,'Content-Type':ctype})
 try:
  with urllib.request.urlopen(req,timeout=60) as r:j=json.load(r)
 except urllib.error.HTTPError as e:raise RuntimeError('Cloudflare HTTP '+str(e.code)) from None
 assert j['success'],'Cloudflare request failed';return j['result']
def active(name):
 d=call(name+'/deployments');rows=d['deployments'] if isinstance(d,dict) else d;v=rows[0]['versions'];assert len(v)==1 and v[0]['percentage']==100;return v[0]['version_id']
def latest():
 r=call(api+'/versions');return (r['items'] if isinstance(r,dict) else r)[0]['id']
def bindings(meta):
 b=meta['resources']['bindings'];return [dict(v,name=k) for k,v in b.items()] if isinstance(b,dict) else b
def contract(meta):
 return sorted(bindings(meta),key=lambda x:x['name'])
prev=active(api);webprev=active(web);schedules=call(api+'/schedules');assert latest()==prev,'Latest uploaded version differs from deployed version'
meta=call(api+'/versions/'+prev);b=bindings(meta);runtime=meta['resources']['script_runtime'];assert {'DB','TRAFFIC_DB','TRAFFIC_BUDGET'}.issubset({x['name'] for x in b})
source=runpy.run_path('scripts/v371-api-source.py')['active_source']()
assert all(x in source for x in ['/api/health','/api/operator/requests','/api/admin/team','/api/admin/traffic/','/api/app/version'])
assert len(re.findall(r'\bexport\s+default\b',source))==1
assert '__viaGeo128Base' not in source
source=re.sub(r'\bexport\s+default\b','const __viaGeo128Base =',source,count=1)
geo=(root/'backend/traffic-geo.js').read_text().replace('export function ','function ').replace('export async function ','async function ')
traffic=(root/'backend/traffic.js').read_text()
range_source=traffic[traffic.index('const periods='):traffic.index('function finite(')].replace('export function ','function ')
addon="""
return {...base,async fetch(req,env,ctx){
 const url=new URL(req.url);
 if(url.pathname!=='/api/admin/traffic/geo')return base.fetch.call(base,req,env,ctx);
 const send=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
 const err=(message,status)=>send({error:message},status);
 const bearer=req.headers.get('Authorization')||'';
 if(!/^Bearer [a-f0-9]{64}$/i.test(bearer))return err('No disponible',403);
 let actor=null;
 try{
  const auth=await base.fetch.call(base,new Request(url.origin+'/api/admin/team',{headers:{Authorization:bearer,Accept:'application/json'}}),env,ctx);
  if(auth.status===200){const data=await auth.json();if(data.canManageRoles===true&&typeof data.founderId==='string'&&data.founderId.length>0&&data.founderId!=='master')actor={id:data.founderId};}
 }catch{return err('No disponible',403);}
 if(!actor)return err('No disponible',403);
 if(env.VIA_TRAFFIC_ENABLED!=='true')return err('Módulo no disponible',503);
 const range=trafficRange(url.searchParams.get('period')||'24h');
 if(!range||[...url.searchParams.keys()].some(k=>k!=='period'))return err('Período inválido',400);
 return geoRoutes(req,env,url.pathname,range,send,err,actor);
}};
"""
# Scoped helper avoids collisions with the existing production bundle.
# trafficRange shares two names with traffic-geo, so only include its required declarations.
range_source=re.sub(r'const host=.*?;\n','',range_source,count=1)
range_source=re.sub(r'const missing=.*?;\n','',range_source,count=1)
range_source=range_source.replace('const iso=','const isoTime=').replace('from:iso(','from:isoTime(').replace('to:iso(','to:isoTime(')
candidate=source+'\n;export default ((base)=>{\n'+geo+'\n'+range_source+'\n'+addon+'\n})(__viaGeo128Base);\n'
with tempfile.TemporaryDirectory() as d:
 p=pathlib.Path(d)/'index.mjs';p.write_text(candidate);result=subprocess.run(['node','--check',str(p)],capture_output=True);assert result.returncode==0,'Live additive wrapper syntax check failed'
 assert active(api)==prev and active(web)==webprev and latest()==prev and call(api+'/schedules')==schedules
 # Strict binding inheritance preserves all resources, including rate limiting and secrets, without printing values.
 metadata={'main_module':'index.mjs','bindings':[{'name':x['name'],'type':'inherit'} for x in b],'compatibility_date':runtime['compatibility_date'],'compatibility_flags':runtime.get('compatibility_flags') or [],'annotations':{'workers/message':'V1.2.8 geo endpoint preview; no activation'}}
 boundary=uuid.uuid4().hex
 def part(name,data,mime,filename=None):
  disp='Content-Disposition: form-data; name="'+name+'"'+('; filename="'+filename+'"' if filename else '')
  return ('--'+boundary+'\r\n'+disp+'\r\nContent-Type: '+mime+'\r\n\r\n').encode()+data+b'\r\n'
 body=part('metadata',json.dumps(metadata).encode(),'application/json')+part('index.mjs',candidate.encode(),'application/javascript+module','index.mjs')+('--'+boundary+'--\r\n').encode()
 v=call(api+'/versions?bindings_inherit=strict',body,'multipart/form-data; boundary='+boundary)['id']
 new=call(api+'/versions/'+v);assert contract(new)==contract(meta),'Binding contract changed; do not activate'
 assert all(new['resources']['script_runtime'].get(k)==runtime.get(k) for k in ('compatibility_date','compatibility_flags'))
 def smoke(baseurl,path,status,method='GET'):
  q=urllib.request.Request(baseurl+path,data=b'{}' if method=='PATCH' else None,headers={'Content-Type':'application/json','User-Agent':'Via-Geo-Preview/1'},method=method)
  try:
   with urllib.request.urlopen(q,timeout=25) as r:code=r.status;data=json.load(r)
  except urllib.error.HTTPError as e:code=e.code;data=json.load(e)
  assert code==status,(path,code,status)
  return data
 preview='https://'+v[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 assert smoke(preview,'/api/health',200).get('ok') is True
 smoke(preview,'/api/app/version',200)
 smoke(preview,'/api/admin/traffic/geo',403);smoke(preview,'/api/admin/traffic/geo',403,'PATCH')
 assert active(api)==prev and active(web)==webprev and call(api+'/schedules')==schedules
 print('GEO_PREVIEW_VERIFIED',v,'ACTIVE_UNCHANGED',prev)
