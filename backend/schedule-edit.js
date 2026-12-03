import {customerSession} from './customer-auth.js';
import {identity,webEnabled} from './staff.js';
import {allowedOriginsFor} from './origins.js';
import {requestAlertAllowed} from './new-request-alerts.js';
const idRE=/^[A-Z0-9-]{12,100}$/;
const own=async(req,env,id)=>{
 const account=await customerSession(req,env);
 if(account)return {sql:'email=?',value:account.email};
 const token=req.headers.get('X-Booking-Token')||'';
 if(!token||token.length>200)return null;
 const hash=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(token)))).map(x=>x.toString(16).padStart(2,'0')).join('');
 return {sql:'access_token_hash=?',value:hash};
};
const revisionSQL="COALESCE((SELECT MAX(id) FROM booking_schedule_changes WHERE booking_id=bookings.id),0)";
const editableSQL="status='requested' AND price_uyu IS NULL AND NOT EXISTS(SELECT 1 FROM booking_quotes WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM driver_assignments WHERE booking_id=bookings.id)";
const latestSQL="SELECT id,booking_id,old_date,old_time,new_date,new_time,changed_at FROM booking_schedule_changes WHERE booking_id=? ORDER BY id DESC LIMIT 1";
export function validSchedule(date,time,now=Date.now()){
 if(typeof date!=='string'||typeof time!=='string'||!/^\d{4}-\d{2}-\d{2}$/.test(date)||!/^([01]\d|2[0-3]):[0-5]\d$/.test(time))return false;
 const calendar=new Date(date+'T12:00:00Z');if(!Number.isFinite(calendar.getTime())||calendar.toISOString().slice(0,10)!==date)return false;
 const t=Date.parse(date+'T'+time+':00-03:00');
 return Number.isFinite(t)&&t>now&&t<=now+366*86400000;
}
function headers(req,env,path){const origin=req.headers.get('Origin'),allowed=allowedOriginsFor(env,path);return {'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,PATCH,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization,X-Booking-Token','Vary':'Origin'}}
export async function scheduleRoute(req,env,path,id){
 const h=headers(req,env,path),send=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:h});
 if(req.headers.get('Origin')&&h['Access-Control-Allow-Origin']==='null')return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers:h});
 if(req.method!=='PATCH'||!idRE.test(id))return send({error:'Ruta inválida'},404);
 if(!await webEnabled(env))return send({error:'Servicio temporalmente fuera de servicio'},503);
 const auth=await own(req,env,id);if(!auth)return send({error:'Reserva no encontrada o no autorizada'},404);
 let p;try{const raw=await req.text();if(raw.length>1200)throw Error();p=JSON.parse(raw);if(!p||!Number.isSafeInteger(p.scheduleRevision)||p.scheduleRevision<0||!validSchedule(p.date,p.time))throw Error()}catch{return send({error:'Elegí una fecha y hora futura válida'},400)}
 const row=await env.DB.prepare("SELECT id,trip_date,trip_time,("+editableSQL+") AS editable,"+revisionSQL+" AS revision FROM bookings WHERE id=? AND "+auth.sql).bind(id,auth.value).first();
 if(!row)return send({error:'Reserva no encontrada o no autorizada'},404);
 if(!row.editable||Number(row.revision)!==p.scheduleRevision)return send({error:'La reserva cambió o ya fue cotizada. Actualizá su estado.'},409);
 if(row.trip_date===p.date&&row.trip_time===p.time)return send({id,date:p.date,time:p.time,scheduleRevision:p.scheduleRevision,unchanged:true});
 const changed=await env.DB.prepare("UPDATE bookings SET trip_date=?,trip_time=?,updated_at=datetime('now') WHERE id=? AND "+auth.sql+" AND "+editableSQL+" AND "+revisionSQL+"=? RETURNING id,trip_date,trip_time").bind(p.date,p.time,id,auth.value,p.scheduleRevision).first();
 if(!changed)return send({error:'La reserva cambió o ya fue cotizada. Actualizá su estado.'},409);
 return send({id,date:changed.trip_date,time:changed.trip_time,changed:true});
}
function jsonLike(response,data){const h=new Headers(response.headers);h.delete('content-length');h.delete('content-encoding');h.set('Cache-Control','no-store');return new Response(JSON.stringify(data),{status:response.status,headers:h})}
export async function annotatePassenger(req,env,response,id){
 if(response.status!==200)return response;
 const data=await response.clone().json();if(data?.id!==id)return response;
 const auth=await own(req,env,id);if(!auth)return response;
 const row=await env.DB.prepare("SELECT trip_date,trip_time,("+editableSQL+") AS editable,"+revisionSQL+" AS revision FROM bookings WHERE id=? AND "+auth.sql).bind(id,auth.value).first();
 if(!row)return response;
 return jsonLike(response,{...data,date:row.trip_date,time:row.trip_time,canReschedule:!!row.editable,scheduleRevision:Number(row.revision||0)});
}
export async function annotateDrivers(req,env,response){
 if(response.status!==200)return response;
 const data=await response.clone().json();if(!Array.isArray(data))return response;
 const actor=await identity(req,env);if(!actor||actor.master)return response;
 const ids=data.filter(r=>r?.status==='requested'&&idRE.test(r.id)).map(r=>r.id);
 if(!ids.length)return response;
 const revisions=new Map();
 for(let start=0;start<ids.length;start+=50){
  const group=ids.slice(start,start+50),marks=group.map(()=>'?').join(',');
  const rows=await env.DB.prepare("SELECT c.* FROM booking_schedule_changes c JOIN (SELECT booking_id,MAX(id) AS id FROM booking_schedule_changes WHERE booking_id IN ("+marks+") GROUP BY booking_id) latest ON latest.id=c.id").bind(...group).all();
  for(const c of rows.results||[])revisions.set(c.booking_id,c);
 }
 if(!revisions.size)return response;
 let policy={enabled:true,resumeAt:0};try{const row=await env.DB.prepare("SELECT setting_value FROM service_settings WHERE setting_key=?").bind('new_request_alerts:'+actor.id).first();const v=JSON.parse(row?.setting_value||'null');policy={enabled:v?.enabled!==false,resumeAt:Number(v?.resumeAt)||0}}catch{policy={enabled:false,resumeAt:0}}
 for(const r of data){const c=revisions.get(r.id);if(!c)continue;r.date=c.new_date;r.time=c.new_time;r.scheduleRevision=c.id;r.scheduleChange={oldDate:c.old_date,oldTime:c.old_time,newDate:c.new_date,newTime:c.new_time,changedAt:c.changed_at};r.newRequestAlertAllowed=requestAlertAllowed(policy,c.changed_at);}
 return jsonLike(response,data);
}
// Inject revision into the existing, already authorized atomic quote INSERT.
// The independent D1 trigger rejects stale or legacy writes even after API rollback.
export function guardQuoteDB(db,revision){
 return new Proxy(db,{get(target,key){
  if(key==='prepare')return sql=>{
   if(!/^\s*INSERT\s+INTO\s+booking_quotes\s*\(/i.test(sql))return target.prepare(sql);
   const columns='(booking_id,driver_id,price_uyu,commission_bps)',select='END FROM staff_users u';
   if(!sql.includes(columns)||!sql.includes(select))throw Error('VIA_QUOTE_SQL_CONTRACT');
   const patched=sql.replace(columns,'(booking_id,driver_id,price_uyu,commission_bps,expected_schedule_revision)').replace(select,'END,? FROM staff_users u');
   return {bind(...args){if(args.length!==3)throw Error('VIA_QUOTE_BIND_CONTRACT');return target.prepare(patched).bind(args[0],args[1],revision,args[2]);}};
  };
  const v=Reflect.get(target,key,target);return typeof v==='function'?v.bind(target):v;
 }});
}
