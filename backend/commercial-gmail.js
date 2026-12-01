// Commercial Gmail integration: independent of OTP/Resend. No automatic sends.
import {normalizeStaffPhone} from './staff-phone.js';
const encoder=new TextEncoder(), decoder=new TextDecoder();
const EMAIL='via.traslados.uy@gmail.com';
const SCOPE='https://www.googleapis.com/auth/gmail.send';
const CALLBACK='https://viatraslados.com/oauth/gmail/callback';
const AUTH='https://accounts.google.com/o/oauth2/v2/auth';
const TOKEN='https://oauth2.googleapis.com/token';
const USERINFO='https://openidconnect.googleapis.com/v1/userinfo';
const HEX=/^[a-f0-9]{64}$/;
const hex=a=>Array.from(a,v=>v.toString(16).padStart(2,'0')).join('');
const random=()=>hex(crypto.getRandomValues(new Uint8Array(32)));
const digest=async s=>new Uint8Array(await crypto.subtle.digest('SHA-256',encoder.encode(s)));
const sha=async s=>hex(await digest(s));
const b64=a=>btoa(Array.from(a,x=>String.fromCharCode(x)).join(''));
const b64url=a=>b64(a).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');
const from64=s=>Uint8Array.from(atob(s),x=>x.charCodeAt(0));
const esc=s=>s.replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
// Asset approval is a compile-time gate. Do not change until real approved artwork and
// individual business-card attachments are integrated and previewed.
export const TEMPLATE_READY=false;
export function commercialPreview(p){
 if(typeof p?.hotel!=='string'||typeof p?.email!=='string')throw Error('Ingresá el hotel y su correo.');
 const hotel=p.hotel.trim(),email=p.email.trim().toLowerCase();
 if(hotel.length<2||hotel.length>120||/[\x00-\x1f\x7f]/.test(hotel))throw Error('Nombre de hotel inválido.');
 if(email.length>254||!/^[a-z0-9.!#$%&'*+/=?^_{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$/i.test(email)||email.includes('..')||email.startsWith('.')||email.includes('.@'))throw Error('Correo inválido.');
 const subject='Vía Traslados | Propuesta para '+hotel;
 const text='Estimado equipo de '+hotel+',\n\nDesde Vía Traslados nos ponemos a disposición para coordinar traslados privados programados para sus huéspedes, con cotización y reserva anticipadas.\n\nOfrecemos coordinación personalizada, vehículos eléctricos, agua, bebidas refrigeradas y Wi-Fi, sujetos a disponibilidad.\n\nMás información: https://viatraslados.com\n\nEquipo de Vía Traslados\n'+EMAIL;
 const html='<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head><body style="margin:0;background:#f1f5f3;color:#153d38;font:16px Arial,sans-serif"><table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr><td align="center" style="padding:16px"><table role="presentation" width="100%" style="max-width:600px;background:white;border-radius:14px;overflow:hidden"><tr><td style="padding:30px;background:#103e39;color:white"><div style="font-size:13px;color:#e5c782;letter-spacing:2px">VÍA TRASLADOS</div><h1 style="font-size:26px;line-height:1.2;margin-bottom:0">Traslados programados para sus huéspedes</h1></td></tr><tr><td style="padding:26px;line-height:1.6"><p>Estimado equipo de '+esc(hotel)+',</p><p>Nos ponemos a disposición para coordinar traslados privados programados, con cotización y reserva anticipadas.</p><p>Coordinación personalizada, vehículos eléctricos, agua, bebidas refrigeradas y Wi-Fi, sujetos a disponibilidad.</p><p><a style="display:inline-block;padding:13px 22px;background:#126c58;color:white;text-decoration:none;border-radius:8px" href="https://viatraslados.com">Conocer Vía Traslados</a></p><p>Equipo de Vía Traslados<br>'+EMAIL+'</p></td></tr></table></td></tr></table></body></html>';
 return {hotel,email,subject,text,html,templateReady:TEMPLATE_READY,canSend:false,attachments:[],notice:'Vista previa preliminar: faltan fotografías, QR y tarjetas aprobadas. Envío deshabilitado.'};
}
function configured(env){return env.GMAIL_OAUTH_ENABLED==='true'&&env.GMAIL_SENDER_EMAIL===EMAIL&&env.GMAIL_REDIRECT_URI===CALLBACK&&typeof env.GMAIL_CLIENT_ID==='string'&&env.GMAIL_CLIENT_ID.endsWith('.apps.googleusercontent.com')&&typeof env.GMAIL_CLIENT_SECRET==='string'&&env.GMAIL_CLIENT_SECRET.length>=16&&HEX.test(env.GMAIL_TOKEN_KEY||'')&&!!env.DB;}
async function key(env){return crypto.subtle.importKey('raw',Uint8Array.from(env.GMAIL_TOKEN_KEY.match(/../g),x=>parseInt(x,16)),'AES-GCM',false,['encrypt','decrypt']);}
export async function seal(env,value){
 const iv=crypto.getRandomValues(new Uint8Array(12));
 const data=new Uint8Array(await crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:encoder.encode(EMAIL)},await key(env),encoder.encode(value)));
 return b64(iv)+'.'+b64(data);
}
export async function unseal(env,value){
 const [iv,data]=value.split('.');
 return decoder.decode(await crypto.subtle.decrypt({name:'AES-GCM',iv:from64(iv),additionalData:encoder.encode(EMAIL)},await key(env),from64(data)));
}
export async function authorizationUrl(env,state,verifier){
 const url=new URL(AUTH);
 url.search=new URLSearchParams({client_id:env.GMAIL_CLIENT_ID,redirect_uri:CALLBACK,response_type:'code',scope:'openid email '+SCOPE,access_type:'offline',prompt:'consent select_account',login_hint:EMAIL,state,code_challenge:b64url(await digest(verifier)),code_challenge_method:'S256'}).toString();
 return url.toString();
}
async function stillFounder(env,row){
 if(!env.VIA_FOUNDER_PHONE||!env.VIA_FOUNDER_EMAIL)return false;
 const actor=await env.DB.prepare("SELECT u.email,c.phone,c.email_verified_at FROM staff_sessions s JOIN staff_users u ON u.id=s.staff_id JOIN staff_contacts c ON c.staff_id=u.id WHERE s.token_hash=? AND s.staff_id=? AND s.revoked_at IS NULL AND s.expires_at>unixepoch() AND u.role='admin' AND u.status='approved'").bind(row.session_hash,row.actor_id).first();
 return !!actor?.email_verified_at&&actor.email===env.VIA_FOUNDER_EMAIL.trim().toLowerCase()&&actor.phone===normalizeStaffPhone(env.VIA_FOUNDER_PHONE);
}
async function exchange(env,params){
 const r=await fetch(TOKEN,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({client_id:env.GMAIL_CLIENT_ID,client_secret:env.GMAIL_CLIENT_SECRET,...params}),redirect:'error'});
 if(!r.ok)throw Error('OAuth exchange failed');
 return r.json();
}
export async function commercialRoutes(req,env,path,send,err,actor,founder,qa=false){
 if(!path.startsWith('/api/admin/commercial-mail/'))return null;
 if(!founder||!actor||actor.master)return err('Solo administración autorizada',403);
 const action=path.slice('/api/admin/commercial-mail/'.length);
 if(action==='status'&&req.method==='GET'){
   if(qa||!configured(env))return send({configured:false,connected:false,canSend:false,qa,templateReady:TEMPLATE_READY});
   const token=await env.DB.prepare('SELECT sender FROM commercial_gmail_token WHERE id=1').first();
   return send({configured:true,connected:token?.sender===EMAIL,canSend:false,templateReady:TEMPLATE_READY});
 }
 if(action==='preview'&&req.method==='POST'){
   try{if(Number(req.headers.get('Content-Length')||0)>1500)return err('Datos demasiado extensos',413);const raw=await req.text();if(raw.length>1500)return err('Datos demasiado extensos',413);return send(commercialPreview(JSON.parse(raw)));}
   catch(e){return err(e instanceof SyntaxError?'Datos inválidos':e.message,400);}
 }
 if(action==='authorize'&&req.method==='POST'){
   if(qa||!configured(env))return err('Autorización Gmail no habilitada',503);
   const bearer=/^Bearer ([a-f0-9]{64})$/i.exec(req.headers.get('Authorization')||'');
   if(!bearer)return err('Sesión requerida',401);
   const state=random(),verifier=random(),stateHash=await sha(state),sessionHash=await sha(bearer[1]);
   // Single pending authorization per founder. Atomic replacement; stale links fail.
   await env.DB.batch([
     env.DB.prepare('DELETE FROM commercial_gmail_state WHERE actor_id=? OR expires_at<=unixepoch()').bind(actor.id),
     env.DB.prepare('INSERT INTO commercial_gmail_state(state_hash,actor_id,session_hash,verifier,expires_at) VALUES(?,?,?,?,unixepoch()+600)').bind(stateHash,actor.id,sessionHash,verifier)
   ]);
   return send({url:await authorizationUrl(env,state,verifier),expiresIn:600});
 }
 // No outbound mail in this increment, regardless of environment or request.
 if(action==='send'&&req.method==='POST')return err('Envío deshabilitado hasta validar la plantilla y autorizar la publicación',403);
 return err('Ruta comercial no disponible',404);
}
function callbackPage(ok){
 const msg=ok?'Cuenta institucional autorizada. Volvé a la aplicación de Vía Traslados.':'No se completó la autorización. Volvé a la aplicación y solicitá una conexión nueva.';
 return new Response('<!doctype html><html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Vía Traslados</title><body><h1>Vía Traslados</h1><p>'+msg+'</p></body></html>',{status:ok?200:400,headers:{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Content-Type-Options':'nosniff','Content-Security-Policy':"default-src 'none'; frame-ancestors 'none'; base-uri 'none'"}});
}
export async function gmailCallback(req,env){
 try{
   const url=new URL(req.url);
   if(req.method!=='GET'||url.origin+url.pathname!==CALLBACK||!configured(env))return callbackPage(false);
   const state=url.searchParams.get('state')||'',code=url.searchParams.get('code')||'';
   if(!HEX.test(state))return callbackPage(false);
   // Consume before any network call; replay is impossible even if exchange fails.
   const row=await env.DB.prepare('DELETE FROM commercial_gmail_state WHERE state_hash=? AND expires_at>unixepoch() RETURNING actor_id,session_hash,verifier').bind(await sha(state)).first();
   if(!row||url.searchParams.has('error')||!code||code.length>2048||!await stillFounder(env,row))return callbackPage(false);
   const tokens=await exchange(env,{code,code_verifier:row.verifier,redirect_uri:CALLBACK,grant_type:'authorization_code'});
   if(typeof tokens.access_token!=='string'||typeof tokens.refresh_token!=='string'||!String(tokens.scope||'').split(/\s+/).includes(SCOPE))return callbackPage(false);
   const response=await fetch(USERINFO,{headers:{Authorization:'Bearer '+tokens.access_token},redirect:'error'});
   if(!response.ok)return callbackPage(false);
   const identity=await response.json();
   if(identity.email_verified!==true||identity.email!==EMAIL||typeof identity.sub!=='string'||!await stillFounder(env,row))return callbackPage(false);
   const encrypted=await seal(env,tokens.refresh_token);
   await env.DB.prepare('INSERT INTO commercial_gmail_token(id,sender,subject,encrypted_refresh,updated_at) VALUES(1,?,?,?,unixepoch()) ON CONFLICT(id) DO UPDATE SET sender=excluded.sender,subject=excluded.subject,encrypted_refresh=excluded.encrypted_refresh,updated_at=excluded.updated_at').bind(EMAIL,identity.sub,encrypted).run();
   return callbackPage(true);
 }catch{return callbackPage(false);}
}
