/* Vía Traslados V30 — forward confirmed pin coordinates to route preview. */
/* Vía Traslados · pasajeros sin contraseñas. El teléfono NO es autenticación.
   Un correo verificado o una passkey firmada permiten la sesión de 30 días. */
(function(global){
'use strict';
const cfg=global.VIA_CONFIG||{demo:true,apiUrl:''};
const DB='via-traslados-solo-demo-v3';
const ACCESS='via-traslados-solo-demo-access-v3';
const VERIFY='via-traslados-verified-session-v3';
const ACCOUNT='via-customer-session-v1';
const DEMO_PROFILE='via-demo-customer-profile-v1';
const isDemo=()=>cfg.demo===true;
function records(){try{return JSON.parse(localStorage.getItem(DB)||'[]')}catch{return []}}
function save(list){localStorage.setItem(DB,JSON.stringify(list));global.dispatchEvent(new Event('via-updated'))}
function demoId(){return 'VIA-'+Date.now().toString(36).toUpperCase()+'-'+Math.random().toString(36).slice(2,6).toUpperCase()}
function access(){try{return JSON.parse(localStorage.getItem(ACCESS)||'{}')}catch{return {}}}
// Separate ephemeral share capability; never replace an existing booking token or account session.
const guestShare=(()=>{try{
 const u=new URL(location.href),id=u.searchParams.get('id');
 if(!/^\/reserva(?:\.html)?$/.test(u.pathname)||!/^VIA-[A-Z0-9-]{3,80}$/.test(id||''))return null;
 const fragment=u.hash.match(/^#gq=(gq1\.\d{10}\.[a-f0-9]{64})$/);
 const key='via-guest-quote-share:'+id;
 if(fragment){
  const token=fragment[1];try{sessionStorage.setItem(key,token);}catch{}
  u.hash='';history.replaceState(history.state,'',u.pathname+u.search);
  return {id,token};
 }
 const saved=sessionStorage.getItem(key);
 if(/^gq1\.\d{10}\.[a-f0-9]{64}$/.test(saved||''))return {id,token:saved};
 }catch{}return null;})();
function shareFor(id){return guestShare?.id===id?guestShare.token:''}
function getToken(id){return shareFor(id)||access()[id]||''}
function bookingHeader(id){return shareFor(id)?{}:customerHeader()}
function remember(id,token){const a=access();a[id]=token;localStorage.setItem(ACCESS,JSON.stringify(a))}
function verified(){try{return JSON.parse(sessionStorage.getItem(VERIFY)||'null')}catch{return null}}
function setVerified(v){sessionStorage.setItem(VERIFY,JSON.stringify(v))}
function clearVerified(){sessionStorage.removeItem(VERIFY)}
function customer(){
 try{
  const session=JSON.parse(localStorage.getItem(ACCOUNT)||'null');
  if(!session||!session.profile||!session.expiresAt)return null;
  if(session.expiresAt*1000<Date.now()){localStorage.removeItem(ACCOUNT);return null}
  if(!isDemo()&&!/^[a-f0-9]{64}$/i.test(session.sessionToken||''))return null;
  return session;
 }catch{return null}
}
function setCustomer(data){
 if(!data?.profile||!data?.sessionToken||!data?.expiresAt)throw Error('Sesión inválida');
 const previous=customer();
 // Un dispositivo compartido no debe conservar credenciales de reservas de otra cuenta.
 if(!isDemo()&&previous?.profile?.email?.toLowerCase()!==data.profile.email?.toLowerCase())
   localStorage.removeItem(ACCESS);
 localStorage.setItem(ACCOUNT,JSON.stringify({sessionToken:data.sessionToken,
   expiresAt:data.expiresAt,profile:data.profile,passkeys:data.passkeys||0}));
 global.dispatchEvent(new Event('via-customer-session'));
}
function customerHeader(){
 const c=customer();
 return c?{'Authorization':'Bearer '+c.sessionToken}:{};
}
async function request(path,opts={}){
 const base=cfg.apiUrl.replace(/\/$/,'');
 const r=await fetch(base+path,{...opts,headers:{'Content-Type':'application/json','Accept-Language':ViaLanguage.locale,...(opts.headers||{})}});
 let data;try{data=await r.json()}catch{throw new Error('El servidor no devolvió una respuesta válida')}
 if(!r.ok){
  if(r.status===401&&path==='/api/customer/me'){const sent=(opts.headers?.Authorization||'').match(/^Bearer ([a-f0-9]{64})$/i)?.[1];if(sent&&customer()?.sessionToken===sent)localStorage.removeItem(ACCOUNT);}
  const ex=new Error(ViaLanguage.error(data.error||'No se pudo completar la operación',r.status));ex.status=r.status;throw ex;
 }
 return data
}
function demoEmail(email){const value=String(email||'').trim().toLowerCase();if(!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value))throw Error('Correo electrónico incorrecto');return value}
async function startVerification(email,turnstileToken){
 if(isDemo()){
  const normalized=demoEmail(email);
  sessionStorage.setItem('via-demo-otp-email-v3',normalized);clearVerified();
  return {email:normalized,maskedEmail:normalized.replace(/(^.{1,2})[^@]*(?=@)/,'$1•••'),demo:true};
 }
 return request('/api/auth/start',{method:'POST',body:JSON.stringify({email,turnstileToken})});
}
async function verifyCode(email,code,profile){
 if(isDemo()){
  if(code!=='123456'||email!==sessionStorage.getItem('via-demo-otp-email-v3'))throw Error('Código de prueba incorrecto. Usá 123456.');
  setVerified({email,token:'demo-verified',expires:Date.now()+15*60*1000});
  if(profile) {
   const known={email,name:profile.name,phone:profile.phone};
   localStorage.setItem(DEMO_PROFILE,JSON.stringify(known));
   setCustomer({sessionToken:'demo-only',expiresAt:Math.floor(Date.now()/1000)+30*86400,profile:known});
  }
  return {verified:true};
 }
 const verifiedResult=await request('/api/auth/verify',{method:'POST',body:JSON.stringify({email,code})});
 setVerified({email:verifiedResult.email,token:verifiedResult.verificationToken,expires:Date.now()+15*60*1000});
 if(profile){
  const enrolled=await request('/api/customer/session',{method:'POST',
   body:JSON.stringify({email:verifiedResult.email,name:profile.name,phone:profile.phone,
    verificationToken:verifiedResult.verificationToken})});
  setCustomer(enrolled);
 }
 return verifiedResult;
}
async function resume(){
 const c=customer();if(!c)return null;
 if(isDemo())return c.profile;
 const token=c.sessionToken;
 try{
  const controller=new AbortController();
  const timer=setTimeout(()=>controller.abort(),8000);
  let live;
  try{live=await request('/api/customer/me',{headers:{Authorization:'Bearer '+token},signal:controller.signal});}
  finally{clearTimeout(timer);}
  if(customer()?.sessionToken!==token)return null;
  if(!live?.profile)return null;
  setCustomer({...c,profile:live.profile,passkeys:live.passkeys||0});
  return live.profile;
 }catch(e){
  if((e.status===401||e.status===403)&&customer()?.sessionToken===token)
   localStorage.removeItem(ACCOUNT);
  return null;
 }
}
async function startPhoneLogin(phone,turnstileToken,grant){
 if(isDemo()){
  let profile;try{profile=JSON.parse(localStorage.getItem(DEMO_PROFILE)||'null')}catch{}
  const numbers=value=>String(value||'').replace(/\D/g,'').replace(/^598/,'0');
  if(!profile||numbers(profile.phone)!==numbers(phone))
   return{sent:false,recognized:false,message:'En esta demo, primero verificá tu correo una vez con el código 123456.'};
  sessionStorage.setItem('via-demo-phone-v1',phone);
  return{sent:true,recognized:true,maskedEmail:profile.email.replace(/(^.{1,2})[^@]*(?=@)/,'$1•••'),
   message:'DEMO: ingresá 123456. No se envía correo.'};
 }
 return request('/api/customer/login/start',{method:'POST',body:JSON.stringify({phone,turnstileToken,grant})});
}
async function finishPhoneLogin(phone,code){
 if(isDemo()){
  let profile;try{profile=JSON.parse(localStorage.getItem(DEMO_PROFILE)||'null')}catch{}
  const requested=sessionStorage.getItem('via-demo-phone-v1');
  if(code!=='123456'||!profile||requested!==phone)throw Error('Usá 123456 para esta demostración');
  const data={sessionToken:'demo-only',expiresAt:Math.floor(Date.now()/1000)+30*86400,profile};
  setCustomer(data);sessionStorage.removeItem('via-demo-phone-v1');
  return data;
 }
 const result=await request('/api/customer/login/verify',{method:'POST',body:JSON.stringify({phone,code})});
 setCustomer(result);return result;
}
async function identifyPhone(phone,turnstileToken){
 if(isDemo()){
  let profile;try{profile=JSON.parse(localStorage.getItem(DEMO_PROFILE)||'null')}catch{}
  const norm=v=>String(v||'').replace(/\D/g,'').replace(/^598/,'0');
  const registered=!!profile&&norm(profile.phone)===norm(phone);
  return{registered,hasPin:registered&&!!localStorage.getItem('via-demo-pin-v1'),
    hasPasskey:false,maskedEmail:registered?profile.email.replace(/(^.{1,2})[^@]*(?=@)/,'$1•••'):'',
    grant:'demo-phone-grant'};
 }
 return request('/api/customer/phone/identify',{method:'POST',body:JSON.stringify({phone,turnstileToken})});
}
async function pinLogin(phone,pin,grant){
 if(isDemo()){
  let profile;try{profile=JSON.parse(localStorage.getItem(DEMO_PROFILE)||'null')}catch{}
  const norm=v=>String(v||'').replace(/\D/g,'').replace(/^598/,'0');
  if(!profile||norm(phone)!==norm(profile.phone)||pin!==localStorage.getItem('via-demo-pin-v1'))throw Error('PIN incorrecto');
  const info={sessionToken:'demo-only',expiresAt:Math.floor(Date.now()/1000)+30*86400,profile};
  setCustomer(info);return info;
 }
 const data=await request('/api/customer/pin/login',{method:'POST',body:JSON.stringify({phone,pin,grant})});
 setCustomer(data);return data;
}
async function setPin(pin){
 if(!/^\d{6}$/.test(String(pin)))throw Error('El PIN debe tener seis cifras');
 if(isDemo()){localStorage.setItem('via-demo-pin-v1',pin);return{configured:true}}
 return request('/api/customer/pin/set',{method:'POST',headers:customerHeader(),body:JSON.stringify({pin})});
}
/* Route estimates only: bounded local cache, privacy-preserving hashed keys, single flight. */
function createRoutePreviewCache({load,storage,subtle=globalThis.crypto?.subtle,clock=Date.now}){
 const KEY='via-route-preview-cache-v1',MAX=48,DAY=86400000;
 const memory=new Map(),pending=new Map();
 const fold=s=>String(s||'').trim().toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/\s+/g,' ');
 const point=p=>{
  p=p?.point||p;const a=p?.lat,b=p?.lng??p?.lon;
  return typeof a==='number'&&typeof b==='number'&&Number.isFinite(a)&&Number.isFinite(b)&&a>=-36&&a<=-30&&b>=-59&&b<=-52?a.toFixed(6)+','+b.toFixed(6):null;
 };
 const valid=r=>r&&Number.isFinite(r.distanceKm)&&r.distanceKm>0&&Number.isFinite(r.durationMinutes)&&r.durationMinutes>0&&r.source==='Geoapify';
 const safe=r=>({distanceKm:r.distanceKm,durationMinutes:r.durationMinutes,source:r.source,estimate:true,trafficIncluded:false,attribution:'© OpenStreetMap contributors · Powered by Geoapify'});
 const fresh=(e,ttl)=>e&&Number.isFinite(e.at)&&e.at<=clock()&&clock()-e.at<ttl&&valid(e.value);
 function read(){try{const a=JSON.parse(storage?.getItem(KEY)||'{}');return a&&typeof a==='object'&&!Array.isArray(a)?a:{}}catch{return{}}}
 function write(key,e){
  try{const a=read();a[key]=e;
   const rows=Object.entries(a).filter(([k,v])=>/^[a-f0-9]{64}$/.test(k)&&fresh(v,DAY)).sort((a,b)=>b[1].at-a[1].at).slice(0,MAX);
   storage?.setItem(KEY,JSON.stringify(Object.fromEntries(rows)));
  }catch{}
 }
 async function hash(s){try{if(!subtle)return null;const b=await subtle.digest('SHA-256',new TextEncoder().encode(s));return [...new Uint8Array(b)].map(x=>x.toString(16).padStart(2,'0')).join('')}catch{return null}}
 function put(k,e){memory.delete(k);memory.set(k,e);while(memory.size>MAX)memory.delete(memory.keys().next().value)}
 function estimate(origin,destination,op,dp){
  const a=point(op),b=point(dp),both=!!(a&&b);
  if(!fold(origin)||!fold(destination)||fold(origin)===fold(destination))return load(origin,destination,op,dp);
  const key=JSON.stringify(['drive-v1',a||fold(origin),b||fold(destination)]);
  const ttl=both?DAY:21600000;
  if(fresh(memory.get(key),ttl))return Promise.resolve({...memory.get(key).value,cached:true});
  if(pending.has(key))return pending.get(key);
  const task=(async()=>{
   // Persist only confirmed coordinate-pair routes; never retain address labels or coordinates.
   const id=both?await hash(key):null;
   if(id){const saved=read()[id];if(fresh(saved,ttl)){put(key,saved);return {...saved.value,cached:true}}}
   const value=await load(origin,destination,op,dp);
   if(valid(value)){const e={at:clock(),value:safe(value)};put(key,e);if(id)write(id,e)}
   return value;
  })();
  pending.set(key,task);
  task.then(()=>pending.delete(key),()=>pending.delete(key));
  return task;
 }
 return {estimate};
}

 const routeCache=createRoutePreviewCache({load:(origin,destination,originLocation,destinationLocation)=>request('/api/public/route-preview',{method:'POST',body:JSON.stringify({origin,destination,originLocation,destinationLocation})}),storage:(()=>{try{return global.localStorage}catch{return null}})()});
 async function estimateRoute(origin,destination,originLocation=null,destinationLocation=null){if(isDemo())return null;return routeCache.estimate(origin,destination,originLocation,destinationLocation);}
async function logout(){
 const c=customer(),token=c?.sessionToken;
 // Limpiar primero la sesión local para poder usar otra identidad sin esperar red.
 localStorage.removeItem(ACCOUNT);
 if(!isDemo())localStorage.removeItem(ACCESS);

 sessionStorage.removeItem('via-demo-phone-v1');
 clearVerified();
 global.dispatchEvent(new Event('via-customer-session'));
 if(token&&!isDemo())try{
  await request('/api/customer/logout',{method:'POST',headers:{Authorization:'Bearer '+token},body:'{}'});
 }catch{}
}
async function guestAccess(){
 if(isDemo()||customer())return false;
 try{const data=await request('/api/public/passenger-access',{cache:'no-store',signal:AbortSignal.timeout(5000)});return data?.guestAllowed===true&&!customer();}
 catch{return false;}
}
async function createGuest(payload){
 if(isDemo()||customer())throw Error('Usá el acceso de tu cuenta.');
 // Only these values are sent. Never include an email, verification token or account ID.
 const body=Object.fromEntries(['name','phone','origin','destination','date','time','passengers','bags','notes','consent','turnstileToken','originLocation','destinationLocation'].map(k=>[k,payload[k]]));
 const res=await request('/api/requests/guest',{method:'POST',body:JSON.stringify(body)});
 if(!/^VIA-[A-Z0-9-]+$/.test(res?.id||'')||!/^[a-f0-9]{64}$/.test(res?.access_token||'')||res.guest!==true)throw Error('Respuesta de solicitud inválida.');
 remember(res.id,res.access_token);return res;
}

async function create(payload){
 const existing=customer(),auth=verified();
 const same=existing?.profile?.email?.toLowerCase()===payload.email.toLowerCase();
 if(!same&&(!auth||auth.expires<Date.now()||auth.email!==payload.email.toLowerCase()))
  throw Error('Primero verificá tu correo o ingresá a tu cuenta.');
 if(isDemo()){
  const now=new Date().toISOString(),id=demoId();
  const rec={...payload,id,status:'requested',price:null,created_at:now,updated_at:now,verification_status:'demo_only'};
  save([rec,...records()]);remember(id,'demo');clearVerified();
  return {id,access_token:'demo',status:rec.status};
 }
 const headers=same?customerHeader():{'X-Verification-Token':auth.token};
 const res=await request('/api/requests',{method:'POST',headers,body:JSON.stringify(payload)});
 remember(res.id,res.access_token);clearVerified();return res;
}
async function get(id){
 if(isDemo())return records().find(x=>x.id===id)||null;
 const token=getToken(id),user=customer();
 if(!token&&!user)throw Error('Esta reserva no está disponible en este dispositivo');
 return request('/api/requests/'+encodeURIComponent(id),{headers:{...bookingHeader(id),...(token?{'X-Booking-Token':token}:{})}});
}
async function mine(){
 if(isDemo())return records();
 const account=customer();
 if(account){
  try{
   const rows=await request('/api/customer/bookings',{headers:{Authorization:'Bearer '+account.sessionToken}});
   return customer()?.sessionToken===account.sessionToken?rows:[];
  }catch(e){
   if(e.status===401&&customer()?.sessionToken===account.sessionToken)
    localStorage.removeItem(ACCOUNT);
   else if(e.status!==401)throw e;
   return [];
  }
 }
 const ids=Object.keys(access());
 const list=await Promise.all(ids.map(async id=>{try{return await get(id)}catch{return null}}));
 return customer()?[]:list.filter(Boolean);
}
async function list(key){if(isDemo())return records();return request('/api/operator/requests',{headers:{'X-Operator-Key':key}})}
async function operatorUpdate(id,patch,key){
 if(isDemo()){const rows=records(),idx=rows.findIndex(x=>x.id===id);if(idx===-1)throw new Error('Solicitud no encontrada');rows[idx]={...rows[idx],...patch,updated_at:new Date().toISOString()};save(rows);return rows[idx]}
 return request('/api/operator/requests/'+encodeURIComponent(id),{method:'PATCH',headers:{'X-Operator-Key':key},body:JSON.stringify(patch)});
}
async function reschedule(id,payload){
 if(shareFor(id))throw Error('Para cambiar el horario desde un enlace de invitado, contactá a Vía Traslados.');
 if(isDemo())throw Error('La edición está disponible en producción.');
 const token=getToken(id),user=customer();
 if(!token&&!user)throw Error('Esta reserva no está disponible en este dispositivo');
 return request('/api/requests/'+encodeURIComponent(id)+'/schedule',{method:'PATCH',headers:{...customerHeader(),...(token?{'X-Booking-Token':token}:{})},body:JSON.stringify(payload)});
}
async function accept(id){
 if(isDemo()){
  const b=await get(id);if(!b||b.status!=='quoted')throw new Error('Esta oferta no está disponible');
  const rows=records(),idx=rows.findIndex(x=>x.id===id);
  rows[idx]={...rows[idx],status:'accepted',updated_at:new Date().toISOString()};save(rows);return rows[idx];
 }
 return request('/api/requests/'+encodeURIComponent(id)+'/accept',{method:'POST',headers:{...bookingHeader(id),...(getToken(id)?{'X-Booking-Token':getToken(id)}:{})}});
}
async function cancel(id){
 if(isDemo()){
  const b=await get(id);if(!b||!['requested','quoted','accepted'].includes(b.status))throw new Error('No se puede cancelar esta reserva');
  const rows=records(),idx=rows.findIndex(x=>x.id===id);
  rows[idx]={...rows[idx],status:'cancelled',updated_at:new Date().toISOString()};save(rows);return rows[idx];
 }
 return request('/api/requests/'+encodeURIComponent(id)+'/cancel',{method:'POST',headers:{...bookingHeader(id),...(getToken(id)?{'X-Booking-Token':getToken(id)}:{})}});
}
async function passkeyRequest(path,payload){
 if(isDemo())throw Error('La huella solo se activa en viatraslados.com, no en la demo.');
 return request('/api/customer/passkeys/'+path,{method:'POST',headers:customerHeader(),body:JSON.stringify(payload||{})});
}
global.ViaStore={isDemo,startVerification,verifyCode,create,get,mine,list,operatorUpdate,guestAccess,createGuest,
 accept,cancel,reschedule,resume,customer,saveCustomer:setCustomer,customerHeader,startPhoneLogin,finishPhoneLogin,identifyPhone,pinLogin,setPin,estimateRoute,logout,passkeyRequest};
})(window);
