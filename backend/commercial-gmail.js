// Commercial Gmail integration: independent of OTP/Resend. No automatic sends.
import {normalizeStaffPhone} from './staff-phone.js';
import {previewTemplate} from './commercial-template.js';
import {CARD_FILENAME,CARD_SHA256,commercialMessage} from './commercial-cards.js';
import {CommercialAuthorizationRequired,checkCommercialPermission,buildCommercialMime,sendCommercialViaGmail,createCommercialDraft} from './commercial-transport.js';
const encoder=new TextEncoder(), decoder=new TextDecoder();
const EMAIL='via.traslados.uy@gmail.com';
const SCOPE='https://www.googleapis.com/auth/gmail.send';
const COMPOSE='https://www.googleapis.com/auth/gmail.compose';
const DRAFT_MARKER='draft-test-confirmation-v1';
const TEST_RECIPIENT='marcelof.gx@gmail.com';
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
export const TEMPLATE_READY=true;
export function commercialGreeting(hotel,now=new Date()){
 const hour=Number(new Intl.DateTimeFormat('en-GB',{timeZone:'America/Montevideo',hour:'2-digit',hourCycle:'h23'}).format(now));
 const salutation=hour>=6&&hour<12?'Buenos días':hour>=12&&hour<20?'Buenas tardes':'Buenas noches';
 const name=hotel.trim();
 const recipient=/^el\s+/i.test(name)?'del '+name.slice(3):/^(la|los|las)\s+/i.test(name)?'de '+name:/^(sofitel|hotel)(\s|$)/i.test(name)?'del '+name:'de '+name;
 return {heading:'A la atención de la Gerencia '+recipient+':',salutation};
}
export function commercialPreview(p,now=new Date()){
 if(typeof p?.hotel!=='string'||typeof p?.email!=='string')throw Error('Ingresá el hotel y su correo.');
 const hotel=p.hotel.trim(),email=p.email.trim().toLowerCase();
 if(hotel.length<2||hotel.length>120||/[\x00-\x1f\x7f]/.test(hotel))throw Error('Nombre de hotel inválido.');
 if(email.length>254||!/^[a-z0-9.!#$%&'*+/=?^_{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$/i.test(email)||email.includes('..')||email.startsWith('.')||email.includes('.@'))throw Error('Correo inválido.');
 const subject='Vía Traslados | Propuesta para '+hotel;
 const {heading,salutation}=commercialGreeting(hotel,now);
 const text=heading+'\n\n'+salutation+',\n\nLes presentamos Vía Traslados, una propuesta pensada para facilitar la coordinación de traslados privados programados, con atención personalizada, comodidad y tarifas competitivas para sus huéspedes.\n\nOfrecemos coordinación personalizada, vehículos eléctricos, agua, bebidas refrigeradas y Wi-Fi, sujetos a disponibilidad.\n\nMás información: https://viatraslados.com\n\nEquipo de Vía Traslados\n'+EMAIL+'\nSi prefieren no recibir nuevas propuestas, pueden indicarlo respondiendo a este correo.';
 const html=previewTemplate.replace('Estimado equipo de __VIA_HOTEL__:',()=>esc(heading)).replace('</h1><p style="margin:0 0 12px">Les presentamos',()=>'</h1><p style="margin:0 0 12px">'+esc(salutation)+',</p><p style="margin:0 0 12px">Les presentamos');
 return {hotel,email,subject,text,html,templateReady:TEMPLATE_READY,canSend:false,attachments:[CARD_FILENAME],notice:'Incluye una tarjeta institucional conjunta. No se envía sin confirmación.'};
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
export async function authorizationUrl(env,state,verifier,withDraft=false){
 const url=new URL(AUTH);
 url.search=new URLSearchParams({client_id:env.GMAIL_CLIENT_ID,redirect_uri:CALLBACK,response_type:'code',scope:'openid email '+SCOPE+(withDraft?' '+COMPOSE:''),access_type:'offline',prompt:'consent select_account',login_hint:EMAIL,state,code_challenge:b64url(await digest(verifier)),code_challenge_method:'S256'}).toString();
 return url.toString();
}
async function stillFounder(env,row){
 if(!env.VIA_FOUNDER_PHONE||!env.VIA_FOUNDER_EMAIL)return false;
 const actor=await env.DB.prepare("SELECT u.email,c.phone,c.email_verified_at FROM staff_sessions s JOIN staff_users u ON u.id=s.staff_id JOIN staff_contacts c ON c.staff_id=u.id WHERE s.token_hash=? AND s.staff_id=? AND s.revoked_at IS NULL AND s.expires_at>unixepoch() AND u.role='admin' AND u.status='approved'").bind(row.session_hash,row.actor_id).first();
 return !!actor?.email_verified_at&&actor.email===env.VIA_FOUNDER_EMAIL.trim().toLowerCase()&&actor.phone===normalizeStaffPhone(env.VIA_FOUNDER_PHONE);
}
async function exchange(env,params){
 // Manual redirect mode is supported on older Workers runtimes. Never follow any redirect.
 let r;
 try{r=await fetch(TOKEN,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({client_id:env.GMAIL_CLIENT_ID,client_secret:env.GMAIL_CLIENT_SECRET,...params}).toString(),redirect:'manual'});}
 catch{throw new Error('GOOGLE_NETWORK');}
 if(r.status>=300&&r.status<400)throw new Error('GOOGLE_REDIRECT');
 if(!r.ok){
   let reason=r.status===429?'GOOGLE_LIMIT':r.status>=500?'GOOGLE_UPSTREAM':'GOOGLE_HTTP_'+r.status;
   try{const p=await r.json();if(p.error==='invalid_client')reason='GOOGLE_CLIENT';else if(p.error==='invalid_grant')reason='GOOGLE_GRANT';else if(p.error==='unauthorized_client')reason='GOOGLE_CLIENT';else if(p.error==='invalid_request')reason='GOOGLE_REQUEST';else if(p.error==='redirect_uri_mismatch')reason='GOOGLE_REDIRECT_URI';}catch{}
   throw new Error(reason);
 }
 return r.json();
}
export async function commercialRoutes(req,env,path,send,err,actor,founder,qa=false){
 if(!path.startsWith('/api/admin/commercial-mail/'))return null;
 if(!actor||actor.master||actor.role!=='admin'||actor.status!=='approved')return err('Solo administración autorizada',403);
 const action=path.slice('/api/admin/commercial-mail/'.length);
 if((action==='authorize'||action==='draft')&&!founder)return err('Configuración reservada al fundador',403);
 if(action==='status'&&req.method==='GET'){
   const ready=!qa&&configured(env);
   const verify=founder&&ready&&new URL(req.url).searchParams.get('verify')==='1';
   const token=ready?await env.DB.prepare(verify?'SELECT sender,encrypted_refresh FROM commercial_gmail_token WHERE id=1':'SELECT sender FROM commercial_gmail_token WHERE id=1').first():null;
   const connected=token?.sender===EMAIL,canSend=connected&&env.GMAIL_COMMERCIAL_SEND_ENABLED==='true';
   const publicStatus={canSend,canManageGmail:!!founder&&!qa,qa,templateReady:TEMPLATE_READY};
   let permission='unchecked';
   if(verify&&canSend){
     try{permission=await checkCommercialPermission(env,await unseal(env,token.encrypted_refresh));}
     catch{permission='unavailable';}
   }
   return send(founder?{...publicStatus,configured:ready,connected,canDraft:canSend,permission,diagnosticVersion:'1433.0'}:publicStatus);
 }
 if(action==='preview'&&req.method==='POST'){
   try{if(Number(req.headers.get('Content-Length')||0)>1500)return err('Datos demasiado extensos',413);const raw=await req.text();if(raw.length>1500)return err('Datos demasiado extensos',413);const p=commercialPreview(JSON.parse(raw));
     if(!qa&&configured(env)&&env.GMAIL_COMMERCIAL_SEND_ENABLED==='true'){
       const token=await env.DB.prepare('SELECT sender FROM commercial_gmail_token WHERE id=1').first();
       const bearer=/^Bearer ([a-f0-9]{64})$/i.exec(req.headers.get('Authorization')||'');
       if(token?.sender===EMAIL&&bearer){
         const id=random(),sessionHash=await sha(bearer[1]),contentHash=await sha(JSON.stringify([p.hotel,p.email,p.subject,p.html,p.text,p.attachments,CARD_SHA256]));
         await env.DB.batch([
           env.DB.prepare("DELETE FROM commercial_gmail_outbox WHERE state='preview' AND expires_at<=unixepoch()"),
           env.DB.prepare("INSERT INTO commercial_gmail_outbox(id,actor_id,session_hash,recipient_hash,content_hash,expires_at,state,created_at) VALUES(?,?,?,?,?,unixepoch()+600,'preview',unixepoch())").bind(id,actor.id,sessionHash,await sha(p.email),contentHash)
         ]);
         p.canSend=true;p.canDraft=!!founder;p.previewId=id;
       }
     }
     return send(p);}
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
   return send({url:await authorizationUrl(env,state,verifier,false),expiresIn:600});
 }
 if((action==='send'||action==='draft')&&req.method==='POST'){
   const asDraft=action==='draft';
   if(qa||!configured(env)||env.GMAIL_COMMERCIAL_SEND_ENABLED!=='true')return err('Envío no habilitado',403);
   const bearer=/^Bearer ([a-f0-9]{64})$/i.exec(req.headers.get('Authorization')||'');
   if(!bearer)return err('Sesión requerida',401);
   let payload,p;
   try{if(Number(req.headers.get('Content-Length')||0)>1500)return err('Solicitud demasiado extensa',413);const raw=await req.text();if(raw.length>1500)return err('Solicitud demasiado extensa',413);payload=JSON.parse(raw);p=commercialPreview(payload);}
   catch{return err('Datos inválidos',400);}
   if(payload.confirmation!==(asDraft?'BORRADOR':'ENVIAR')||!HEX.test(payload.previewId||''))return err('Confirmación y vista previa requeridas',400);
   if(payload.consent!==true)return err('Confirmá que el destinatario solicitó o aceptó recibir esta propuesta.',400);
   const sessionHash=await sha(bearer[1]),contentHash=await sha(JSON.stringify([p.hotel,p.email,p.subject,p.html,p.text,p.attachments,CARD_SHA256]));
   const token=await env.DB.prepare('SELECT encrypted_refresh,sender FROM commercial_gmail_token WHERE id=1').first();
   if(token?.sender!==EMAIL)return err('Conectá Gmail primero',409);
   let refresh,rawMime;
   try{refresh=await unseal(env,token.encrypted_refresh);}
   catch{return err('No se pudo leer la autorización institucional. Consultá al fundador.',409);}
   try{rawMime=buildCommercialMime(await commercialMessage(p,env));}
   catch(e){console.error('commercial-mail-prepare',e?.message==='Institutional PDF unavailable'?'CARD_UNAVAILABLE':e?.message==='Institutional PDF integrity mismatch'||e?.message==='Institutional PDF size mismatch'?'CARD_INTEGRITY':'MIME_PREPARATION');return err('No se pudo preparar el adjunto institucional. No se envió el correo. Consultá al fundador.',503);}
   // One authenticated and reviewed preview, one operation. No app-imposed daily/recipient cooldown.
   // Independent new previews require independent explicit confirmation; no bulk or automatic retries.
   const claim=await env.DB.prepare("UPDATE commercial_gmail_outbox SET state='sending',gmail_id=?,claimed_at=unixepoch() WHERE id=? AND actor_id=? AND session_hash=? AND content_hash=? AND state='preview' AND expires_at>unixepoch() RETURNING id").bind(asDraft?'draft:pending':null,payload.previewId,actor.id,sessionHash,contentHash).first();
   if(!claim){
     const current=await env.DB.prepare('SELECT state,gmail_id,expires_at<=unixepoch() AS expired FROM commercial_gmail_outbox WHERE id=? AND actor_id=? AND session_hash=? AND content_hash=?').bind(payload.previewId,actor.id,sessionHash,contentHash).first();
     if(current?.state==='sent'&&String(current.gmail_id||'').startsWith('draft:'))return asDraft?send({drafted:true,alreadyCreated:true,openUrl:'https://mail.google.com/mail/u/via.traslados.uy@gmail.com/#drafts'}):err('Esta vista previa ya se utilizó para un borrador. Revisá con el fundador antes de generar otra.',409);
     if(current?.state==='sent'&&typeof current.gmail_id==='string'&&current.gmail_id.trim())return asDraft?err('Esta propuesta ya fue enviada.',409):send({sent:true,id:current.gmail_id,alreadySent:true});
     if(current?.state==='sending'||current?.state==='uncertain')return err('Envío pendiente o sin confirmar. Consultá al fundador antes de generar otra propuesta.',409);
     if(!current||current.expired)return err('Vista previa vencida o saludo horario actualizado. Volvé a generar la propuesta.',409);
     return err('Esta vista previa ya fue utilizada. Revisá el estado del envío.',409);
   }
   try{
     const result=asDraft?await createCommercialDraft(env,refresh,rawMime):await sendCommercialViaGmail(env,refresh,rawMime);
     const saved=await env.DB.prepare("UPDATE commercial_gmail_outbox SET state='sent',gmail_id=? WHERE id=? AND state='sending'").bind(asDraft?'draft:'+result.id:result.id,claim.id).run();
     if(!saved?.success||saved.meta?.changes!==1)throw Error('Gmail outbox confirmation unpersisted');
     // Legacy outbox 'sent' is a completed submission; draft: prefix distinguishes it from a real send.
     return asDraft?send({drafted:true,id:result.id,openUrl:'https://mail.google.com/mail/u/via.traslados.uy@gmail.com/#drafts'}):send({sent:true,id:result.id});
   }catch(e){
     if(e instanceof CommercialAuthorizationRequired){
       // Credential rejection precedes submission. Invalidate this preview without retry.
       await env.DB.prepare("UPDATE commercial_gmail_outbox SET state='preview',expires_at=0 WHERE id=? AND state='sending'").bind(claim.id).run().catch(()=>{});
       return err('Gmail requiere autorización. No se envió el correo. El fundador debe reconectar la cuenta institucional.',409);
     }
     await env.DB.prepare("UPDATE commercial_gmail_outbox SET state='uncertain' WHERE id=? AND state='sending'").bind(claim.id).run().catch(()=>{});
     return err(asDraft?'Borrador no confirmado. Revisá Gmail Borradores y, si falta permiso, reconectá la cuenta. No se repetirá automáticamente.':'Envío no confirmado. Consultá al fundador antes de repetir. No se reintentará automáticamente.',502);
   }
 }
 return err('Ruta comercial no disponible',404);
}
// Fixed diagnostic messages only: never echo Google error descriptions, URL,
 // account identifiers, authorization codes, state, token or credentials.
const CALLBACK_MESSAGES={
 INVALID:'Solicitá una conexión nueva desde la APK. El enlace no es válido.',
 CONFIG:'La configuración institucional no está habilitada en el servidor.',
 STATE:'La solicitud venció o ya fue utilizada. Iniciá una nueva conexión desde la APK.',
 DENIED:'Google no concedió la autorización. Revisá los permisos solicitados.',
 SESSION:'La sesión administrativa cambió o venció. Iniciá sesión nuevamente en la APK.',
 GOOGLE_CLIENT:'Google rechazó las credenciales del cliente OAuth. Revisá el ID y el secreto en Google Cloud y Cloudflare.',
 GOOGLE_GRANT:'Google rechazó el código de autorización. Iniciá una conexión nueva, sin reutilizar esta página.',
 GOOGLE_TOKEN:'Google no pudo completar el intercambio de autorización.',
 GOOGLE_NETWORK:'No se pudo establecer la solicitud al servidor de tokens de Google.',
 GOOGLE_REDIRECT:'Google devolvió una redirección inesperada; se bloqueó por seguridad.',
 GOOGLE_REQUEST:'Google rechazó los parámetros de intercambio OAuth.',
 GOOGLE_REDIRECT_URI:'Google no acepta la dirección de retorno configurada.',
 GOOGLE_LIMIT:'Google limitó temporalmente las solicitudes.',
 GOOGLE_UPSTREAM:'Google devolvió un error temporal de servidor.',
 REFRESH:'Google no entregó un token de renovación. Revisá el consentimiento de la cuenta institucional.',
 SCOPE:'No se concedió el permiso de envío de Gmail. Volvé a autorizarlo.',
 IDENTITY:'No se pudo verificar la identidad de la cuenta con Google.',
 ACCOUNT:'La cuenta autorizada no coincide con la cuenta institucional verificada.',
 STORAGE:'No se pudo guardar la autorización de forma segura.',
 INTERNAL:'No se pudo finalizar el proceso en el servidor.'
};
function callbackPage(ok,reason='INVALID'){
 const msg=ok?'Cuenta institucional autorizada. Volvé a la aplicación de Vía Traslados.':'No se completó la autorización. '+(CALLBACK_MESSAGES[reason]||CALLBACK_MESSAGES.INTERNAL);
 const detail=ok?'':'<p>Referencia de diagnóstico: '+esc(reason)+'</p>';
 return new Response('<!doctype html><html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Vía Traslados</title><body><h1>Vía Traslados</h1><p>'+msg+'</p>'+detail+'</body></html>',{status:ok?200:400,headers:{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Content-Type-Options':'nosniff','Content-Security-Policy':"default-src 'none'; frame-ancestors 'none'; base-uri 'none'"}});
}
function draftPage(message,state=null,created=false,status=200){
 const form=state?'<p>Destinatario de prueba: '+TEST_RECIPIENT+'</p><p>Se conservarán las cuatro imágenes y la tarjeta institucional PDF. No se enviará ningún correo.</p><form method="post" action="/oauth/gmail/callback"><input type="hidden" name="draft_state" value="'+esc(state)+'"><button type="submit">Crear borrador de prueba</button></form>':'';
 const link=created?'<p><a href="https://mail.google.com/mail/u/via.traslados.uy@gmail.com/#drafts">Abrir borradores de Gmail</a></p>':'';
 return new Response('<!doctype html><html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Vía Traslados</title><body><h1>Vía Traslados</h1><p>'+esc(message)+'</p>'+form+link+'</body></html>',{status,headers:{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'no-referrer','X-Content-Type-Options':'nosniff','Content-Security-Policy':"default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"}});
}
async function confirmTestDraft(req,env){
 if(!configured(env))return draftPage('Servicio no disponible.',null,false,503);
 const origin=req.headers.get('Origin');
 if(origin&&origin!=='null'&&origin!==new URL(CALLBACK).origin)return draftPage('Origen no autorizado.',null,false,403);
 if(!/^application\/x-www-form-urlencoded(?:;|$)/i.test(req.headers.get('Content-Type')||'')||Number(req.headers.get('Content-Length')||0)>512)return draftPage('Solicitud inválida.',null,false,400);
 const raw=await req.text();
 if(raw.length>512)return draftPage('Solicitud inválida.',null,false,400);
 const state=new URLSearchParams(raw).get('draft_state')||'';
 if(!HEX.test(state))return draftPage('Confirmación inválida.',null,false,400);
 const row=await env.DB.prepare('DELETE FROM commercial_gmail_state WHERE state_hash=? AND verifier=? AND expires_at>unixepoch() RETURNING actor_id,session_hash,verifier').bind(await sha(state),DRAFT_MARKER).first();
 if(!row||row.verifier!==DRAFT_MARKER||!await stillFounder(env,row))return draftPage('La confirmación venció o ya fue utilizada. Revisá Gmail Borradores antes de repetir.',null,false,409);
 const token=await env.DB.prepare('SELECT encrypted_refresh,sender FROM commercial_gmail_token WHERE id=1').first();
 if(token?.sender!==EMAIL)return draftPage('La cuenta no está conectada.',null,false,409);
 try{
   const p=commercialPreview({hotel:'Hotel Prueba',email:TEST_RECIPIENT});
   const mime=buildCommercialMime(await commercialMessage(p,env));
   await createCommercialDraft(env,await unseal(env,token.encrypted_refresh),mime);
   return draftPage('Borrador comercial completo creado. No se ha enviado ningún correo. Abrilo en Gmail y revisalo antes de pulsar Enviar.',null,true);
 }catch{return draftPage('No se pudo confirmar la creación. Revisá la carpeta Borradores antes de repetir. No se enviará ni reintentará automáticamente.',null,false,502);}
}
export async function gmailCallback(req,env){
 try{
   const url=new URL(req.url);
   if(url.origin+url.pathname!==CALLBACK)return callbackPage(false,'INVALID');
   if(req.method==='POST')return await confirmTestDraft(req,env);
   if(req.method!=='GET')return callbackPage(false,'INVALID');
   const state=url.searchParams.get('state')||'',code=url.searchParams.get('code')||'';
   if(!HEX.test(state))return callbackPage(false,'INVALID');
   if(!configured(env))return callbackPage(false,'CONFIG');
   // Consume once before contacting Google; no replay or privilege relaxation.
   const row=await env.DB.prepare('DELETE FROM commercial_gmail_state WHERE state_hash=? AND verifier<>? AND expires_at>unixepoch() RETURNING actor_id,session_hash,verifier').bind(await sha(state),DRAFT_MARKER).first();
   if(!row)return callbackPage(false,'STATE');
   if(!await stillFounder(env,row))return callbackPage(false,'SESSION');
   if(url.searchParams.has('error')||!code||code.length>2048)return callbackPage(false,'DENIED');
   let tokens;
   try{tokens=await exchange(env,{code,code_verifier:row.verifier,redirect_uri:CALLBACK,grant_type:'authorization_code'});}
   catch(e){return callbackPage(false,(Object.hasOwn(CALLBACK_MESSAGES,e?.message)||/^GOOGLE_HTTP_[45][0-9]{2}$/.test(e?.message||''))?e.message:'GOOGLE_TOKEN');}
   if(typeof tokens.access_token!=='string')return callbackPage(false,'GOOGLE_TOKEN');
   if(typeof tokens.refresh_token!=='string'||!tokens.refresh_token)return callbackPage(false,'REFRESH');
   const scopes=String(tokens.scope||'').split(/\s+/),canDraft=scopes.includes(COMPOSE);
   if(!scopes.includes(SCOPE)&&!canDraft)return callbackPage(false,'SCOPE');
   let identity;
   try{const response=await fetch(USERINFO,{headers:{Authorization:'Bearer '+tokens.access_token},redirect:'manual'});if(!response.ok)return callbackPage(false,'IDENTITY');identity=await response.json();}
   catch{return callbackPage(false,'IDENTITY');}
   if(identity.email_verified!==true||identity.email!==EMAIL||typeof identity.sub!=='string')return callbackPage(false,'ACCOUNT');
   if(!await stillFounder(env,row))return callbackPage(false,'SESSION');
   try{
     const encrypted=await seal(env,tokens.refresh_token);
     await env.DB.prepare('INSERT INTO commercial_gmail_token(id,sender,subject,encrypted_refresh,updated_at) VALUES(1,?,?,?,unixepoch()) ON CONFLICT(id) DO UPDATE SET sender=excluded.sender,subject=excluded.subject,encrypted_refresh=excluded.encrypted_refresh,updated_at=excluded.updated_at').bind(EMAIL,identity.sub,encrypted).run();
   }catch{return callbackPage(false,'STORAGE');}
   // Final workflow creates drafts from authenticated APK previews. No new fixed test link on reauthorization.
   return callbackPage(true);
 }catch{return callbackPage(false,'INTERNAL');}
}
