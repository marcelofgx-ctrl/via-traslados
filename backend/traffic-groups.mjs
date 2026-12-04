import {trafficRange} from './traffic.js';
import {technicalTraffic} from './traffic-capture.js';
export const GROUP_SQL=`WITH grouped AS (
 SELECT ip_key,COUNT(*) requests,SUM(kind='page') pages,MIN(ts) firstSeen,MAX(ts) lastSeen
 FROM traffic_events WHERE ts BETWEEN ? AND ? GROUP BY ip_key
), alerts AS (
 SELECT ip_key FROM traffic_events WHERE ts BETWEEN ? AND ? AND kind='error' AND status<500
 GROUP BY ip_key,CAST(ts/300 AS INTEGER)
 HAVING SUM(status=404)>=15 OR SUM(status IN (401,403))>=10 OR SUM(status=429)>=10
)
SELECT g.*, (SELECT country FROM traffic_events e WHERE e.ip_key=g.ip_key AND e.ts BETWEEN ? AND ? ORDER BY e.ts DESC,e.id DESC LIMIT 1) country,
 EXISTS(SELECT 1 FROM alerts WHERE alerts.ip_key=g.ip_key) suspicious
FROM grouped g ORDER BY requests DESC,ip_key ASC LIMIT 26 OFFSET ?`;
export const HISTORY_SQL=`SELECT id,ts,country,route,method,status,kind,source FROM traffic_events WHERE ip_key=? AND ts BETWEEN ? AND ? ORDER BY ts DESC,id DESC LIMIT 51 OFFSET ?`;
const json=(data,status=200)=>Response.json(data,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const invalid=()=>json({error:'Datos inválidos'},400);
const integer=(s,min,max)=>/^[0-9]+$/.test(String(s))&&Number.isSafeInteger(Number(s))&&Number(s)>=min&&Number(s)<=max;
export function wrapGroupedTraffic(base){
 return {...base,async fetch(req,env,ctx){
  const u=new URL(req.url),p=u.pathname;
  if(!['/api/admin/traffic/groups','/api/admin/traffic/history'].includes(p))return base.fetch(req,env,ctx);
  const bearer=req.headers.get('Authorization')||'';
  if(!/^Bearer [a-f0-9]{64}$/i.test(bearer))return json({error:'No disponible'},403);
  let actor;
  try{const a=await base.fetch(new Request(u.origin+'/api/admin/team',{headers:{Authorization:bearer,Accept:'application/json'}}),env,ctx);
   if(a.status===200){const d=await a.json();if(d.canManageRoles===true&&typeof d.founderId==='string'&&d.founderId&&d.founderId!=='master')actor={id:d.founderId};}
  }catch{}
  if(!actor)return json({error:'No disponible'},403);
  if(env.VIA_TRAFFIC_ENABLED!=='true')return json({error:'Módulo no disponible'},503);
  if(env.VIA_TRAFFIC_CAPTURE!=='true'||!env.TRAFFIC_DB)return json({state:'not_collected'});
  try{
   const groups=p.endsWith('/groups'),now=Math.floor(Date.now()/1000),period=u.searchParams.get('period')||'24h';
   if(req.method!==(groups?'GET':'POST')||[...u.searchParams.keys()].some(k=>!['period','page','until'].includes(k)))return invalid();
   const page=u.searchParams.get('page')||'0',until=u.searchParams.get('until')||String(now);
   if(!integer(page,0,480)||!integer(until,now-7*86400,now))return invalid();
   const range=trafficRange(period,Number(until)*1000);if(!range)return invalid();
   const db=env.TRAFFIC_DB,meta=await db.prepare("SELECT value FROM traffic_meta WHERE key='capture_since'").first();
   if(!meta?.value)return json({state:'not_collected'});
   const from=Math.max(Math.floor(Date.parse(range.from)/1000),now-7*86400,Number(meta.value)),to=Number(until);
   const coverage={from:new Date(from*1000).toISOString(),partial:from>Math.floor(Date.parse(range.from)/1000),scope:'selected_requests_budget_limited'};
   const common={state:'available',until:to,coverage};
   if(groups){
    const {results=[]}=await db.prepare(GROUP_SQL).bind(from,to,from,to,from,to,Number(page)*25).all();
    return json({...common,items:results.slice(0,25),hasMore:results.length>25});
   }
   if(Number(req.headers.get('Content-Length')||0)>1024)return invalid();
   const body=await req.json(),key=body.ipKey;
   if(!/^[a-f0-9]{64}$/.test(key||'')||Object.keys(body).some(k=>!['ipKey','reveal','reason'].includes(k)))return invalid();
   if(body.reveal===true&&(body.reason!=='security_review'||Number(page)!==0))return invalid();
   const {results=[]}=await db.prepare(HISTORY_SQL).bind(key,from,to,Number(page)*50).all();
   let ip=null;
   if(body.reveal===true&&results.length){
    const revealReq=new Request(u.origin+'/api/admin/traffic/ip-detail',{method:'POST',body:JSON.stringify({ipKey:key,reveal:true,reason:'security_review'})});
    // Existing audited reveal implementation; exact same retained interval.
    const bounded={...range,from:new Date(from*1000).toISOString()};
    const d=await technicalTraffic(revealReq,env,'/api/admin/traffic/ip-detail',bounded,actor,now);
    ip=d.ip||null;
   }
   return json({...common,items:results.slice(0,50),hasMore:results.length>50,ip});
  }catch{return json({error:'Estadísticas no disponibles'},503);}
 }};
}
