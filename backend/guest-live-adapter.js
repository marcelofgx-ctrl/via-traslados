// Additive outer adapter for the existing deployed Worker. Never replace the
// original authentication, staff permissions, routes, cron or APK distribution.
import {adminAccess,publicAccess} from './passenger-access.js';
import {guestIntakeReady,guestRequest} from './passenger-guest.js';
import {quoteShareFor} from './guest-quote-share.js';
export {verifyGuestQuoteToken} from './guest-quote-share.js';
const validId=id=>typeof id==='string'&&/^VIA-[A-Z0-9-]{3,80}$/.test(id);
const JSON_HEADERS={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Referrer-Policy':'no-referrer'};
function allowedOrigin(req,env,staff){
 const origin=req.headers.get('Origin');
 if(!origin)return staff;
 return origin===env.PUBLIC_ORIGIN||(staff&&origin===env.OPERATOR_ORIGIN);
}
function reply(req,env,staff){
 const origin=req.headers.get('Origin');
 const cors={'Access-Control-Allow-Origin':origin&&allowedOrigin(req,env,staff)?origin:'null','Access-Control-Allow-Methods':staff?'GET,PATCH,OPTIONS':'GET,POST,OPTIONS','Access-Control-Allow-Headers':staff?'Content-Type,Authorization':'Content-Type','Vary':'Origin'};
 return (data,status=200)=>new Response(status===204?null:JSON.stringify(data),{status,headers:{...JSON_HEADERS,...cors}});
}
function internalGet(req,path){
 const url=new URL(req.url);url.pathname=path;url.search='';
 const headers=new Headers(req.headers);headers.delete('Content-Length');headers.delete('Content-Type');
 const r=new Request(url,{method:'GET',headers,cf:req.cf});
 // The production runtime carries trusted cf metadata in the Request init.
 // Standard Node Request used in isolated tests does not support cf.
 if(req.cf&&!r.cf){try{Object.defineProperty(r,'cf',{value:req.cf});}catch{}}
 return r;
}
async function founder(base,req,env,ctx){
 if(req.headers.has('X-Operator-Key')||!/^Bearer [a-f0-9]{64}$/i.test(req.headers.get('Authorization')||''))return null;
 try{
  const proof=await base.fetch(internalGet(req,'/api/admin/team'),env,ctx);
  if(proof.status!==200)return null;
  const data=await proof.json();
  if(data?.canManageRoles!==true||typeof data.founderId!=='string'||!/^[a-f0-9-]{36}$/i.test(data.founderId))return null;
  return {id:data.founderId,role:'admin',master:false};
 }catch{return null;}
}
async function serviceOpen(base,req,env,ctx){
 try{
  const res=await base.fetch(internalGet(req,'/api/public/status'),env,ctx);
  return res.status===200&&(await res.json())?.enabled===true;
 }catch{return false;}
}
function validateGuestTrip(p){
 if(!p||typeof p!=='object'||Array.isArray(p))throw Error('Datos incorrectos');
 const clean=(v,n)=>typeof v==='string'?v.trim().slice(0,n):'';
 const q={name:clean(p.name,100),phone:clean(p.phone,30),origin:clean(p.origin,200),destination:clean(p.destination,200),date:clean(p.date,10),time:clean(p.time,5),notes:clean(p.notes,500),passengers:Number(p.passengers),bags:Number(p.bags)};
 if(q.name.length<2||q.origin.length<4||q.destination.length<4||q.origin.toLowerCase()===q.destination.toLowerCase())throw Error('Datos incorrectos');
 if(!/^\d{4}-\d{2}-\d{2}$/.test(q.date)||!/^([01]\d|2[0-3]):[0-5]\d$/.test(q.time))throw Error('Fecha u hora incorrectas');
 const t=new Date(q.date+'T'+q.time+':00-03:00');
 if(!Number.isFinite(t.getTime()))throw Error('Fecha inválida');
 const d=new Date(q.date+'T12:00:00Z');
 if(!Number.isFinite(d.getTime())||d.toISOString().slice(0,10)!==q.date||t.getTime()<Date.now()||t.getTime()>Date.now()+366*864e5)throw Error('Fecha fuera de rango');
 if(!Number.isInteger(q.passengers)||q.passengers<1||q.passengers>8||!Number.isInteger(q.bags)||q.bags<0||q.bags>5)throw Error('Pasajeros o valijas inválidos');
 return q;
}
async function annotateGuest(res,env){
 if(res.status!==200||!res.headers.get('Content-Type')?.includes('application/json'))return res;
 try{
  const data=await res.clone().json();
  if(!Array.isArray(data))return res;
  // Do not unmask contacts. Mark only rows that the original operator
  // response already authorized to contain a real phone and empty email.
  const candidates=data.filter(row=>validId(row?.id)&&row.email===''&&typeof row.phone==='string'&&/^\+[1-9]\d{7,14}$/.test(row.phone));
  if(!candidates.length)return res;
  const confirmed=new Set();
  for(let i=0;i<candidates.length;i+=50){
   const ids=candidates.slice(i,i+50).map(row=>row.id);
   const rows=await env.DB.prepare('SELECT id FROM bookings WHERE email=\'\' AND id IN ('+ids.map(()=>'?').join(',')+')').bind(...ids).all();
   for(const r of rows.results||[])confirmed.add(r.id);
  }
  if(!confirmed.size)return res;
  const headers=new Headers(res.headers);headers.delete('Content-Length');headers.delete('ETag');headers.set('Cache-Control','no-store');
  return new Response(JSON.stringify(data.map(row=>confirmed.has(row.id)?{...row,email:null,guest:true,phoneVerified:false}:row)),{status:200,headers});
 }catch{return res;}
}
export function withGuestAccess(base,schedule=null){
 if(typeof base?.fetch!=='function')throw Error('Invalid active Worker');
 return {...base,async fetch(req,env,ctx){
  const path=new URL(req.url).pathname,share=/^\/api\/operator\/requests\/(VIA-[A-Z0-9-]{3,80})\/guest-quote-link$/.exec(path),staff=path==='/api/admin/passenger-access'||Boolean(share);
  const guest=path==='/api/requests/guest',policy=path==='/api/public/passenger-access';
  if(!staff&&!guest&&!policy){
   const res=await base.fetch(req,env,ctx);
   return path==='/api/operator/requests'&&req.method==='GET'?annotateGuest(res,env):res;
  }
  const send=reply(req,env,staff),err=(error,status=400)=>send({error},status);
  if(!allowedOrigin(req,env,staff))return err('Origen no autorizado',403);
  if(req.method==='OPTIONS')return send(null,204);
  if(!env.DB)return err('Servicio no disponible',503);
  const ready=guestIntakeReady(env);
  if(share){
   if(req.method!=='GET')return err('Método no permitido',405);
   if(req.headers.has('X-Operator-Key')||!/^Bearer [a-f0-9]{64}$/i.test(req.headers.get('Authorization')||''))return err('Acceso no autorizado',401);
   try{
    const proof=await base.fetch(internalGet(req,'/api/staff/me'),env,ctx);
    if(proof.status!==200)return err('Acceso no autorizado',401);
    const actor=(await proof.json())?.user;
    if(!actor||actor.master||!['admin','driver'].includes(actor.role))return err('Acceso no autorizado',403);
    if(!await serviceOpen(base,req,env,ctx))return err('El servicio está temporalmente fuera de servicio.',503);
    const result=await quoteShareFor(env,actor,share[1]);
    return result?send(result):err('La cotización no está disponible para compartir.',404);
   }catch{return err('No se pudo preparar el enlace seguro.',503);}
  }
  if(staff){
   const actor=await founder(base,req,env,ctx);
   return adminAccess(req,env,send,err,actor,Boolean(actor),ready);
  }
  if(policy&&req.method==='GET'){
   if(!ready||!await serviceOpen(base,req,env,ctx))return send({guestAllowed:false});
   return publicAccess(req,env,send,ready);
  }
  if(guest&&req.method==='POST'){
   if(!ready)return err('Necesitás registrarte para solicitar un traslado.',403);
   if(!await serviceOpen(base,req,env,ctx))return err('Vía Traslados está temporalmente fuera de servicio.',503);
   return guestRequest(req,env,send,err,validateGuestTrip,ctx,schedule,true);
  }
  return err('Método no permitido',405);
 }};
}
