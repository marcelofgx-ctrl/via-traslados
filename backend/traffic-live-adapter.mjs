// Additive wrapper for the actual live bundle; never deploy an older backend snapshot.
import {trafficRoutes} from './traffic.js';
import {withTraffic,purgeTraffic} from './traffic-capture.js';
const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const error=(message,status)=>json({error:message},status);
export function wrapTrafficApi(base){
 const captured=withTraffic(base,'api');
 return {...base,async fetch(req,env,ctx){
 const url=new URL(req.url);
 if(!url.pathname.startsWith('/api/admin/traffic/'))return captured.fetch(req,env,ctx);
 // Reuse the production team's server-side authorization exactly; no master key fallback.
 const bearer=req.headers.get('Authorization')||'';
 if(!/^Bearer [a-f0-9]{64}$/i.test(bearer))return error('No disponible',403);
 let actor=null;
 try{
 const auth=await base.fetch(new Request(url.origin+'/api/admin/team',{headers:{Authorization:bearer,Accept:'application/json'}}),env,ctx);
 if(auth.status===200){const data=await auth.json();
 if(data.canManageRoles===true&&typeof data.founderId==='string'&&data.founderId.length>0&&data.founderId!=='master')actor={id:data.founderId};}
 }catch{return error('No disponible',403);}
 if(!actor)return error('No disponible',403);
 return trafficRoutes(req,env,url.pathname,json,error,true,{actor});
 },async scheduled(event,env,ctx){
 // Preserve any existing scheduled handler.
 if(typeof base.scheduled==='function')await base.scheduled(event,env,ctx);
 if(env.VIA_TRAFFIC_PURGE==='true')await purgeTraffic(env);
 }};
}
export function wrapTrafficWeb(base){return withTraffic(base,'web');}
