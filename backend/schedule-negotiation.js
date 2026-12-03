import {customerSession} from './customer-auth.js';
import {identity,webEnabled} from './staff.js';
import {allowedOriginsFor} from './origins.js';
import {validSchedule} from './schedule-edit.js';
const active="('pending_driver','pending_passenger')";
const eligible="('quoted','accepted','confirmed')";
const idRE=/^[A-Z0-9-]{12,100}$/;
const now=()=>Math.floor(Date.now()/1000);
function responseHeaders(req,env,path){const origin=req.headers.get('Origin');return {'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowedOriginsFor(env,path).includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization,X-Booking-Token','Vary':'Origin'}}
async function ownership(req,env){const account=await customerSession(req,env);if(account)return {sql:'b.email=?',value:account.email};const token=req.headers.get('X-Booking-Token')||'';if(!token||token.length>200)return null;const hash=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(token))),x=>x.toString(16).padStart(2,'0')).join('');return {sql:'b.access_token_hash=?',value:hash}}
const base="SELECT b.id,b.status,b.trip_date,b.trip_time,b.price_uyu,a.driver_id,q.driver_id AS quote_driver,q.price_uyu AS quote_price FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN booking_quotes q ON q.booking_id=b.id WHERE b.id=?";
const visible=n=>n?{id:n.id,revision:n.revision,state:n.state,original:{date:n.old_date,time:n.old_time,price:n.old_price,status:n.original_status},requested:{date:n.requested_date,time:n.requested_time},alternative:n.counter_date?{date:n.counter_date,time:n.counter_time,price:n.counter_price,note:n.counter_note}:null,note:n.note,expiresAt:n.expires_at,updatedAt:n.updated_at}:null;
const validAmount=x=>Number.isSafeInteger(x)&&x>=1&&x<=10000000;
const validNote=x=>x==null||typeof x==='string'&&x.length<=400;
const eligibleRow=b=>b&&['quoted','accepted','confirmed'].includes(b.status)&&!!b.driver_id&&b.quote_driver===b.driver_id&&validAmount(b.price_uyu)&&b.quote_price===b.price_uyu&&Date.parse(b.trip_date+'T'+b.trip_time+':00-03:00')>Date.now();
async function latest(env,id){return env.DB.prepare('SELECT * FROM booking_schedule_negotiations WHERE booking_id=? ORDER BY id DESC LIMIT 1').bind(id).first()}
async function expire(env,id){await env.DB.prepare("UPDATE booking_schedule_negotiations SET state='expired',revision=revision+1,decision_by='system',updated_at=unixepoch() WHERE booking_id=? AND state IN "+active+" AND expires_at<=unixepoch()").bind(id).run()}
export async function negotiationRoute(req,env,path,id,driver=false){
 const h=responseHeaders(req,env,path),send=(x,status=200)=>new Response(JSON.stringify(x),{status,headers:h});
 if(req.headers.get('Origin')&&h['Access-Control-Allow-Origin']==='null')return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers:h});
 if(!idRE.test(id)||!['GET','POST'].includes(req.method))return send({error:'Ruta inválida'},404);
 if(!await webEnabled(env)&&!driver)return send({error:'Servicio temporalmente fuera de servicio'},503);
 let actor,auth;
 if(driver){actor=await identity(req,env);if(!actor||actor.master||actor.status!=='approved'||!['admin','driver'].includes(actor.role))return send({error:'Acceso no autorizado'},403);auth={sql:'a.driver_id=?',value:actor.id}}
 else{auth=await ownership(req,env);if(!auth)return send({error:'Reserva no encontrada o no autorizada'},404)}
 const b=await env.DB.prepare(base+' AND '+auth.sql).bind(id,auth.value).first();
 if(!b)return send({error:'Reserva no encontrada o no autorizada'},404);
 await expire(env,id);
 const n=await latest(env,id);
 if(req.method==='GET')return send({canRequest:!driver&&eligibleRow(b)&&!['pending_driver','pending_passenger'].includes(n?.state),negotiation:visible(n)});
 let p;try{const raw=await req.text();if(raw.length>2400)throw Error();p=JSON.parse(raw);if(!p||!validNote(p.note))throw Error()}catch{return send({error:'Datos inválidos'},400)}
 if(!eligibleRow(b))return send({error:'La reserva ya no admite modificaciones.'},409);
 if(!driver&&p.action==='request'){
  if(!validSchedule(p.date,p.time)||p.date===b.trip_date&&p.time===b.trip_time)return send({error:'Elegí una fecha u hora futura diferente.'},400);
  if(['pending_driver','pending_passenger'].includes(n?.state))return send({error:'Ya existe una solicitud pendiente.'},409);
  // The original booking is preserved; the new request is bound to its exact current state and assigned quote.
  const deadline=Math.min(Math.floor(Date.parse(b.trip_date+'T'+b.trip_time+':00-03:00')/1000),Math.floor(Date.parse(p.date+'T'+p.time+':00-03:00')/1000));
  try{
   const r=await env.DB.prepare("INSERT INTO booking_schedule_negotiations(booking_id,driver_id,original_status,old_date,old_time,old_price,requested_date,requested_time,note,expires_at) SELECT b.id,a.driver_id,b.status,b.trip_date,b.trip_time,b.price_uyu,?,?,?,? FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id JOIN booking_quotes q ON q.booking_id=b.id WHERE b.id=? AND "+auth.sql+" AND b.status=? AND b.trip_date=? AND b.trip_time=? AND b.price_uyu=? AND a.driver_id=? AND q.driver_id=a.driver_id AND q.price_uyu=b.price_uyu AND ?>unixepoch() RETURNING *").bind(p.date,p.time,p.note||'',deadline,id,auth.value,b.status,b.trip_date,b.trip_time,b.price_uyu,b.driver_id,deadline).first();
   return r?send({negotiation:visible(r)},201):send({error:'La reserva cambió; actualizá el estado.'},409)
  }catch{return send({error:'No se pudo crear el cambio; actualizá la reserva.'},409)}
 }
 if(!n||n.id!==p.id||n.revision!==p.revision||!Number.isSafeInteger(p.revision))return send({error:'La solicitud cambió; actualizá la reserva.'},409);
 let state,date=null,time=null,price=null,note='',deadline=n.expires_at;
 if(driver&&n.state==='pending_driver'){
  if(p.action==='accept')state='approved';
  else if(p.action==='reject')state='rejected';
  else if(p.action==='counter'){
   if(!validSchedule(p.date,p.time)||!validAmount(p.price))return send({error:'Fecha, hora o importe inválidos.'},400);
   if(p.date===n.requested_date&&p.time===n.requested_time&&p.price===n.old_price)return send({error:'Para aceptar la solicitud sin cambios, usá Aceptar.'},400);
   state='pending_passenger';date=p.date;time=p.time;price=p.price;note=p.note||'';
   deadline=Math.min(Math.floor(Date.parse(n.old_date+'T'+n.old_time+':00-03:00')/1000),Math.floor(Date.parse(date+'T'+time+':00-03:00')/1000));
  }
 }else if(!driver&&n.state==='pending_passenger'){if(p.action==='accept')state='approved';else if(p.action==='reject')state='rejected';else if(p.action==='withdraw')state='withdrawn'}
 else if(!driver&&n.state==='pending_driver'&&p.action==='withdraw')state='withdrawn';
 if(!state)return send({error:'Acción no permitida para este estado.'},409);
 const who=driver?actor.id:'passenger';
 try{
  const q="UPDATE booking_schedule_negotiations SET state=?,revision=revision+1,decision_by=?,updated_at=unixepoch(),counter_date=COALESCE(?,counter_date),counter_time=COALESCE(?,counter_time),counter_price=COALESCE(?,counter_price),counter_note=CASE WHEN ?='pending_passenger' THEN ? ELSE counter_note END,expires_at=? WHERE id=? AND booking_id=? AND revision=? AND state=? AND expires_at>unixepoch() AND EXISTS(SELECT 1 FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=booking_schedule_negotiations.booking_id AND "+auth.sql+" AND a.driver_id=booking_schedule_negotiations.driver_id) RETURNING *";
  const result=await env.DB.prepare(q).bind(state,who,date,time,price,state,note,deadline,n.id,id,p.revision,n.state,auth.value).first();
  return result?send({negotiation:visible(result)}):send({error:'La solicitud cambió o venció.'},409)
 }catch(e){return send({error:String(e?.message).includes('VIA_CHANGE_OVERLAP')?'El conductor tiene otro traslado en ese horario. Proponé una alternativa.':'La reserva cambió o el horario ya no está disponible.'},409)}
}

export async function annotateNegotiations(req,env,res,kind,id=null){
 if(res.status!==200)return res;
 const payload=await res.clone().json(),list=Array.isArray(payload)?payload:[payload];
 let auth;
 if(kind==='driver'){
  const actor=await identity(req,env);if(!actor||actor.master||actor.status!=='approved')return res;
  auth={sql:'a.driver_id=?',value:actor.id}
 }else{
  auth=await ownership(req,env);if(!auth)return res;
 }
 const ids=list.map(x=>x?.id).filter(x=>typeof x==='string'&&idRE.test(x));
 if(!ids.length)return res;
 const rows=new Map();
 for(let i=0;i<ids.length;i+=40){
  const group=ids.slice(i,i+40),marks=group.map(()=>'?').join(',');
  const q="SELECT n.*,b.status AS current_status,b.trip_date AS current_date,b.trip_time AS current_time,b.price_uyu AS current_price FROM booking_schedule_negotiations n JOIN bookings b ON b.id=n.booking_id LEFT JOIN driver_assignments a ON a.booking_id=b.id WHERE "+auth.sql+" AND n.booking_id IN ("+marks+") AND n.id=(SELECT MAX(id) FROM booking_schedule_negotiations WHERE booking_id=n.booking_id)";
  const data=await env.DB.prepare(q).bind(auth.value,...group).all();
  for(const n of data.results||[])rows.set(n.booking_id,n);
 }
 for(const item of list){
  const n=rows.get(item?.id);if(!n)continue;
  const v=visible(n);
  if(['pending_driver','pending_passenger'].includes(v.state)&&n.expires_at<=now())v.state='expired';
  item.scheduleNegotiation=v;
 }
 const headers=new Headers(res.headers);headers.delete('content-length');headers.delete('content-encoding');headers.set('Cache-Control','no-store');
 return new Response(JSON.stringify(payload),{status:res.status,headers});
}
