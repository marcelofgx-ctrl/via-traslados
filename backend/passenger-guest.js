// Guest requests never create a customer account or a fictitious email.
// The empty email sentinel is non-authenticatable under normalizeEmail; bookings
// retain their unique token. This code is not activated in production by default.
import {expectedChallengeHostname} from './origins.js';
import {guestPhoneInternational} from './guest-phone.js';
import {guestEligible,readAccess,ACCESS_KEY,GUEST_UY} from './passenger-access.js';
const RATE="INSERT INTO otp_rate_limits (rate_key,window_started,attempts) VALUES (?,unixepoch(),1) ON CONFLICT(rate_key) DO UPDATE SET window_started=CASE WHEN unixepoch()-window_started>=? THEN unixepoch() ELSE window_started END,attempts=CASE WHEN unixepoch()-window_started>=? THEN 1 ELSE attempts+1 END RETURNING attempts";
const encoder=new TextEncoder();
const hex=bytes=>Array.from(new Uint8Array(bytes),x=>x.toString(16).padStart(2,'0')).join('');
const token=()=>hex(crypto.getRandomValues(new Uint8Array(32)));
const sha=async s=>hex(await crypto.subtle.digest('SHA-256',encoder.encode(s)));
const hashKey=async(env,s)=>{
 const k=await crypto.subtle.importKey('raw',encoder.encode(env.OTP_PEPPER),{name:'HMAC',hash:'SHA-256'},false,['sign']);
 return hex(await crypto.subtle.sign('HMAC',k,encoder.encode('guest-v1:'+s)));
};
export function guestIntakeReady(env){
 // Separate deployment interlock: do not set until exact live API + PWA,
 // international-number validation and all operational regressions pass.
 return env.VIA_GUEST_INTAKE_READY==='1'&&typeof env.OTP_PEPPER==='string'&&env.OTP_PEPPER.length>=32&&Boolean(env.TURNSTILE_SECRET_KEY&&env.PUBLIC_ORIGIN);
}
export function normalizeGuestPhone(value){
 const normalized=guestPhoneInternational(value);
 if(!normalized)throw Error('Ingresá un número internacional válido.');
 return normalized;
}
async function limit(env,scope,max,seconds){
 const row=await env.DB.prepare(RATE).bind(await hashKey(env,scope),seconds,seconds).first();
 return Number.isInteger(row?.attempts)&&row.attempts>0&&row.attempts<=max;
}
async function challengeGuest(req,env,value){
 const origin=req.headers.get('Origin');
 const hostname=expectedChallengeHostname(req,env);
 if(!origin||origin!==env.PUBLIC_ORIGIN||!hostname||typeof value!=='string'||value.length<4||value.length>2048)return false;
 try{
  const response=await fetch('https://challenges.cloudflare.com/turnstile/v0/siteverify',{method:'POST',body:new URLSearchParams({secret:env.TURNSTILE_SECRET_KEY,response:value,remoteip:req.headers.get('CF-Connecting-IP')||''}),signal:AbortSignal.timeout(8000)});
  if(!response.ok)return false;
  const j=await response.json();
  return j.success===true&&j.action==='guest_request'&&j.hostname===hostname;
 }catch{return false;}
}
export const INSERT_GUEST=`INSERT INTO bookings (id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,notes,access_token_hash,status)
 SELECT ?,?,?,'',?,?,?,?,?,?,?,?,'requested'
 WHERE EXISTS (SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?)
 AND NOT EXISTS (SELECT 1 FROM service_settings WHERE setting_key='public_web_enabled' AND setting_value='0')
 AND NOT EXISTS (SELECT 1 FROM bookings WHERE email='' AND phone=? AND lower(trim(origin))=lower(trim(?)) AND lower(trim(destination))=lower(trim(?))
 AND trip_date=? AND trip_time=? AND created_at>=datetime('now','-10 minutes'))`;
export const INSERT_EVENT=`INSERT INTO booking_events(booking_id,old_status,new_status,actor)
 SELECT ?,NULL,'requested','passenger' WHERE EXISTS(SELECT 1 FROM bookings WHERE id=? AND access_token_hash=? AND email='')`;
// Preserve the selected map point, without treating client metadata as identity or proof.
function guestPoint(p){
 if(!p||typeof p!=='object'||Array.isArray(p))return null;
 const lat=p.lat,lon=p.lon??p.lng;
 if(typeof lat!=='number'||typeof lon!=='number'||!Number.isFinite(lat)||!Number.isFinite(lon)||lat< -36||lat> -30||lon< -59||lon> -52)return null;
 const tag=v=>typeof v==='string'&&/^[a-z0-9_-]{1,40}$/i.test(v)?v:null;
 return {lat,lon,source:tag(p.source),postalStatus:tag(p.postalStatus)||'unknown',approximate:p.numberIsApproximate===true?1:0};
}
const INSERT_LOCATION=`INSERT INTO booking_locations (booking_id,origin_lat,origin_lng,destination_lat,destination_lng,origin_source,destination_source,origin_postal_status,destination_postal_status,origin_number_approximate,destination_number_approximate)
 SELECT ?,?,?,?,?,?,?,?,?,?,? WHERE EXISTS(SELECT 1 FROM bookings WHERE id=? AND access_token_hash=? AND email='')`;
export async function guestRequest(req,env,send,err,validateTrip,ctx,schedule,locations=false){
 const ready=guestIntakeReady(env),access=await readAccess(env,ready);
 if(!guestEligible(req,access.mode,access.guestReady))return err('Necesitás registrarte para solicitar un traslado.',403);
 const ip=req.headers.get('CF-Connecting-IP');
 if(!ip||ip.length>64||!/^[0-9a-f:.]+$/i.test(ip)||req.headers.get('Origin')!==env.PUBLIC_ORIGIN)return err('Conexión no autorizada',403);
 if(req.headers.has('Authorization')||req.headers.has('X-Verification-Token'))return err('Usá el acceso correspondiente a tu cuenta.',400);
 let p,booking;
 try{
  if(Number(req.headers.get('Content-Length')||0)>6000)return err('Solicitud demasiado grande',413);
  const reader=req.body?.getReader();if(!reader)return err('Datos incorrectos',400);
  const decoder=new TextDecoder('utf-8',{fatal:true});let raw='',bytes=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;bytes+=value.byteLength;if(bytes>6000){await reader.cancel();return err('Solicitud demasiado grande',413);}raw+=decoder.decode(value,{stream:true});}raw+=decoder.decode();}
  finally{reader.releaseLock();}
  p=JSON.parse(raw);
  if(!p||typeof p!=='object'||Array.isArray(p)||p.website||p.consent!==true||Object.hasOwn(p,'email')||Object.hasOwn(p,'customerId'))return err('Datos incorrectos o consentimiento pendiente',400);
  booking=validateTrip({...p,phone:normalizeGuestPhone(p.phone)});
 }catch(e){return err(e.message?.startsWith('Ingresá')||e.message?.startsWith('Revisá')?e.message:'Revisá los datos de tu solicitud',400);}
 try{
  if(!await limit(env,'ip:'+ip,8,900))return err('Demasiados intentos. Probá más tarde.',429);
  if(!await challengeGuest(req,env,p.turnstileToken))return err('Completá la comprobación de seguridad.',403);
  if(!await limit(env,'phone:'+booking.phone,4,3600)||!await limit(env,'global',100,3600))return err('Demasiadas solicitudes. Probá más tarde.',429);
  const id='VIA-'+crypto.randomUUID().slice(0,12).toUpperCase(),secret=token(),tokenHash=await sha(secret);
  // D1 batch is atomic. Recheck policy and duplicate at insert time, not only
  // at form display; a founder closing guest intake wins if it commits first.
  const statements=[
   env.DB.prepare(INSERT_GUEST).bind(id,booking.name,booking.phone,booking.origin,booking.destination,booking.date,booking.time,booking.passengers,booking.bags,booking.notes,tokenHash,ACCESS_KEY,JSON.stringify(GUEST_UY),booking.phone,booking.origin,booking.destination,booking.date,booking.time),
   env.DB.prepare(INSERT_EVENT).bind(id,id,tokenHash)
  ];
  if(locations){
   const op=guestPoint(p.originLocation),dp=guestPoint(p.destinationLocation);
   statements.splice(1,0,env.DB.prepare(INSERT_LOCATION).bind(id,op?.lat??null,op?.lon??null,dp?.lat??null,dp?.lon??null,op?.source??null,dp?.source??null,op?.postalStatus||'unknown',dp?.postalStatus||'unknown',op?.approximate||0,dp?.approximate||0,id,tokenHash));
  }
  const result=await env.DB.batch(statements);
  if(result?.[0]?.meta?.changes!==1){
   // Confirm the exact booking and its event by the new random id and token hash.
   // Never return a token or identifier for a different, possibly duplicate request.
   const proof=await env.DB.prepare("SELECT b.id FROM bookings b WHERE b.id=? AND b.access_token_hash=? AND b.email='' AND EXISTS(SELECT 1 FROM booking_events e WHERE e.booking_id=b.id AND e.new_status='requested')").bind(id,tokenHash).first();
   if(proof?.id!==id){
    const now=await readAccess(env,ready);
    if(!guestEligible(req,now.mode,now.guestReady))return err('Ahora es necesario ingresar o registrarse.',403);
    const closed=await env.DB.prepare("SELECT setting_key FROM service_settings WHERE setting_key='public_web_enabled' AND setting_value='0'").bind().first();
    if(closed)return err('El servicio no está disponible en este momento.',503);
    return err('No se confirmó una nueva solicitud. Si ya la enviaste hace unos minutos, no la repitas. Contactá a Vía Traslados para verificarla.',409);
   }
  }
  // Route enrichment is secondary; its failure must not hide a committed booking.
  try{schedule?.(env,ctx,[{id,origin:booking.origin,destination:booking.destination,status:'requested'}],1);}catch{}
  return send({id,access_token:secret,status:'requested',guest:true,phoneVerified:false},201);
 }catch{return err('No se pudo registrar la solicitud. Intentá nuevamente.',503);}
}
