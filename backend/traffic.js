import {technicalTraffic} from './traffic-capture.js';
import {geoRoutes} from './traffic-geo.js';
// Read-only first slice. No production deployment, secrets or writes.
const periods=new Set(['1h','today','24h','7d','30d']);
const host='viatraslados.com';
const iso=n=>new Date(n).toISOString().replace(/\.\d{3}Z$/,'Z');
const missing=(reason)=>({state:'unavailable',reason});
export function trafficRange(period,now=Date.now()){
 if(!periods.has(period))return null;
 const midnight=()=>{const local=new Intl.DateTimeFormat('en-CA',{timeZone:'America/Montevideo',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(now);
 const part=t=>local.find(p=>p.type===t).value;
 return Date.parse(part('year')+'-'+part('month')+'-'+part('day')+'T00:00:00-03:00');};
 const durations={'1h':3600000,'24h':86400000,'7d':604800000,'30d':2592000000};
 return {period,from:iso(period==='today'?midnight():now-durations[period]),to:iso(now)};
}
function finite(v){return typeof v==='number'&&Number.isFinite(v)&&v>=0?v:null;}
async function gql(env,node,filter,selection,fetcher){
 if(!env.VIA_TRAFFIC_READ_TOKEN||!env.VIA_TRAFFIC_ACCOUNT_ID)return {state:'unavailable',reason:'source_not_configured'};
 const query='query Traffic($tag: string){viewer{accounts(filter:{accountTag:$tag}){'+node+'(limit:100,filter:'+filter+'){'+selection+'}}}}';
 try{
 const res=await fetcher('https://api.cloudflare.com/client/v4/graphql',{method:'POST',headers:{Authorization:'Bearer '+env.VIA_TRAFFIC_READ_TOKEN,'Content-Type':'application/json'},body:JSON.stringify({query,variables:{tag:env.VIA_TRAFFIC_ACCOUNT_ID}}),signal:AbortSignal.timeout(8000)});
 if(!res.ok)return missing(res.status===403?'source_denied':'source_error');
 const j=await res.json();const rows=j?.data?.viewer?.accounts?.[0]?.[node];
 if(j.errors?.length||!Array.isArray(rows))return missing('source_error');
 return {state:rows.length?'available':'empty',rows};
 }catch{return missing('source_error');}
}
function summed(rows,field){let total=0;for(const row of rows){const value=finite(field==='count'?row.count:row.sum?.[field]);if(value===null)return null;total+=value;}return total;}
const cache=new Map(),pending=new Map();
async function loadSummary(env,range,fetcher){
 const filter='datetime_geq:'+JSON.stringify(range.from)+',datetime_leq:'+JSON.stringify(range.to);
 const [rum,web,api,countries]=await Promise.all([
 gql(env,'rumPageloadEventsAdaptiveGroups','{'+filter+',requestHost:'+JSON.stringify(host)+'}','count sum{visits}',fetcher),
 ...['via-traslados-web-prod','via-traslados-api'].map(script=>gql(env,'workersInvocationsAdaptive','{'+filter+',scriptName:'+JSON.stringify(script)+'}','sum{requests errors}',fetcher)),
 gql(env,'rumPageloadEventsAdaptiveGroups','{'+filter+',requestHost:'+JSON.stringify(host)+'}','count sum{visits} dimensions{countryName}',fetcher)]);
 const commercial=rum.rows?{state:rum.state,visits:summed(rum.rows,'visits'),pageviews:summed(rum.rows,'count'),source:'cloudflare_rum',estimated:true,uniqueVisitors:null,sessions:null,returning:null}:rum;
 const metric=x=>x.rows?{state:x.state,requests:summed(x.rows,'requests'),errors:summed(x.rows,'errors'),source:'cloudflare_workers',estimated:true}:x;
 const geo=countries.rows?{state:countries.state,estimated:true,limited:countries.rows.length>=100,items:countries.rows.map(x=>({country:/^[A-Z]{2}$/.test(x.dimensions?.countryName||'')?x.dimensions.countryName:'XX',visits:finite(x.sum?.visits)})).sort((a,b)=>(b.visits??-1)-(a.visits??-1))}:countries;
 let ip={state:'not_collected',unique:null};try{ip=await technicalTraffic(new Request('https://internal.invalid/api/admin/traffic/summary'),env,'/api/admin/traffic/summary',range,null,Math.floor(Date.parse(range.to)/1000));}catch{ip=missing('capture_unavailable');}
 return {countries:geo,range,updatedAt:new Date().toISOString(),commercial,technical:{web:metric(web),api:metric(api)},security:{state:'not_collected',blocked:null,alerts:null},ip,mode:'observation'};
}
export async function trafficRoutes(req,env,path,send,err,authorized,{fetcher=fetch,now=Date.now(),actor=null}={}){
 if(!authorized)return err('No disponible',403);
 if(env.VIA_TRAFFIC_ENABLED!=='true')return err('Módulo no disponible',503);
 if(path==='/api/admin/traffic/geo'){
 const u=new URL(req.url),range=trafficRange(u.searchParams.get('period')||'24h',now);
 if(!range||[...u.searchParams.keys()].some(k=>k!=='period'))return err('Período inválido',400);
 try{return await geoRoutes(req,env,path,range,send,err,authorized,{actor,fetcher,now})}catch{return err('Estadísticas geográficas no disponibles',503);}
 }
 const technical=['activity','ip-detail','security'].some(x=>path==='/api/admin/traffic/'+x);
 if(!technical&&(req.method!=='GET'||path!=='/api/admin/traffic/summary'))return err('No disponible',404);
 const url=new URL(req.url);const range=trafficRange(url.searchParams.get('period')||'24h',now);
 if(!range||[...url.searchParams.keys()].some(k=>k!=='period'&&!(path.endsWith('/activity')&&k==='page')))return err('Período inválido',400);
 if(technical){try{return send(await technicalTraffic(req,env,path,range,actor,Math.floor(now/1000)));}catch(e){return err(e.message==='invalid_filter'?'Datos inválidos':'Estadísticas no disponibles',e.message==='invalid_filter'?400:503);}}
 // Isolate-local cache only; no public cache and no secret in response.
 const key=range.period;const cached=cache.get(key);
 if(cached&&now-cached.at<60000&&fetcher===fetch)return send(cached.value);
 if(fetcher!==fetch)return send(await loadSummary(env,range,fetcher));
 if(!pending.has(key)){pending.set(key,loadSummary(env,range,fetcher).then(value=>{cache.set(key,{at:now,value});return value;}).finally(()=>pending.delete(key)));}
 return send(await pending.get(key));
}
