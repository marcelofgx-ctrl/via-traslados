/* Vía Traslados V30 — same validated passenger flow with pin-aware route preview. */
/* Vía Traslados V29.1.14 — isolated trip/route lifecycle reset; customer session preserved. */
(function(){
'use strict';
const S=window.ViaStore, $=(id)=>document.getElementById(id);
const esc=(v)=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
// Solo cambia lo visible. Las direcciones y coordenadas originales permanecen en la reserva.
const displayAddress=v=>String(v??'').replace(/^\s*(?:Cerca de|Punto en mapa cerca de)\s+/i,'');
const labels={requested:'Nueva solicitud',quoted:'Cotización enviada',accepted:'Oferta aceptada',confirmed:'Reserva confirmada',en_route:'Conductor en camino',arrived:'Conductor llegó',in_progress:'Viaje en curso',completed:'Viaje finalizado',cancelled:'Cancelada'};
function fmtDate(s){try{return new Date(s+'T12:00:00').toLocaleDateString(ViaLanguage.locale,{weekday:'short',day:'numeric',month:'short'})}catch{return s}}
function errorPlace(id,msg){const el=$(id);if(!el)return;el.className='notice error';el.textContent=msg;el.classList.remove('hidden')}
function initPassenger(){
 const form=$('booking-form'),date=$('date'),hero=$('inicio'),wizard=$('solicitar');
 if(!form||!wizard)return;
 const localDate=new Date(Date.now()-new Date().getTimezoneOffset()*60000).toISOString().slice(0,10);
 date.min=localDate;date.value=localDate;
 let step=1,turnstileToken='',widgetId=null,grant='',selectedPhone='',verifiedEmail='',signupPayload=null;
 let registered=false,hasPin=false,needsPinReset=false,enrolled=false,tripLast='',routePending=0;
 const DRAFT_KEY='via-passenger-draft-v2',DRAFT_TTL=30*60*1000,OTP_TTL=10*60*1000;
 const draftFields=['origin','destination','date','time','passengers','bags','notes','name','phone','email','account-phone'];
 let draftMode='trip',otpAt=0,otpMasked='',restoringDraft=false,draftCompleted=false;
 // A standalone PWA can be restarted in a different browsing context, with
 // an empty sessionStorage. Keep one short-lived same-origin draft instead.
 const draftOwner=globalThis.crypto?.randomUUID?.()||String(Date.now())+'-'+Math.random();
 let draftOwned=false,allowDraftCreate=false,draftStorage=null,draftExpiryTimer=null;
 try{const k=DRAFT_KEY+'-probe';localStorage.setItem(k,'1');localStorage.removeItem(k);draftStorage=localStorage}
 catch{try{draftStorage=sessionStorage}catch{}}
 function storedDraft(){try{return JSON.parse(draftStorage?.getItem(DRAFT_KEY)||'null')}catch{return null}}
 function clearDraft(force=false){
  clearTimeout(draftExpiryTimer);
  try{const d=storedDraft();if(force||!d||d.owner===draftOwner){draftStorage?.removeItem(DRAFT_KEY);sessionStorage.removeItem('via-passenger-draft-v1')}}catch{}
  draftOwned=false;allowDraftCreate=false;
 }
 function readDraft(){
  try{
   let d=storedDraft();
   if(!d&&!draftOwned){
    // Migrate an existing same-tab v1 draft, never a verification secret.
    const old=JSON.parse(sessionStorage.getItem('via-passenger-draft-v1')||'null');
    sessionStorage.removeItem('via-passenger-draft-v1');
    if(old?.v===1)d={...old,v:2};
   }
   const age=Date.now()-d?.savedAt;
   if(!d||d.v!==2||!Number.isFinite(age)||age<0||age>DRAFT_TTL||![1,2,3].includes(d.step)||!d.fields||typeof d.fields!=='object'){clearDraft(true);return null}
   return d;
  }catch{clearDraft(true);return null}
 }
 function armDraftExpiry(savedAt){
  clearTimeout(draftExpiryTimer);
  draftExpiryTimer=setTimeout(()=>{
   const d=storedDraft();
   if(d?.owner===draftOwner&&Date.now()-d.savedAt>=DRAFT_TTL)clearDraft();
  },Math.max(1,DRAFT_TTL-(Date.now()-savedAt)+25));
 }
 function saveDraft(){
  if(restoringDraft||draftCompleted||wizard.classList.contains('hidden'))return;
  try{
   const fields={};
   for(const id of draftFields)fields[id]=String($(id)?.value||'').slice(0,id==='notes'?500:200);
   const points={};
   for(const id of ['origin','destination']){
    const q=window.ViaAddress?.get(id);
    if(q&&q.label===fields[id]&&Number.isFinite(q.lat)&&Number.isFinite(q.lng)&&Math.abs(q.lat)<=90&&Math.abs(q.lng)<=180){
     points[id]=Object.fromEntries(['label','lat','lng','accuracy','source','postalStatus','city','department','gpsAccuracy','timestamp','referenceDistance','numberIsApproximate'].filter(k=>q[k]!=null).map(k=>[k,q[k]]));
    }
   }
   // Do not resurrect completed or cancelled drafts from a suspended old page.
   const existing=storedDraft();
   if(!allowDraftCreate&&(!draftOwned||existing?.owner!==draftOwner))return;
   const savedAt=Date.now();
   // Never store OTP, PIN, verification grants or session tokens.
   draftStorage?.setItem(DRAFT_KEY,JSON.stringify({v:2,owner:draftOwner,savedAt,step,mode:draftMode,fields,points,consent:!!$('privacy-consent')?.checked,otpAt,otpMasked,selectedPhone,verifiedEmail,needsPinReset:!!needsPinReset,hasPin:!!hasPin}));
   draftOwned=true;allowDraftCreate=false;armDraftExpiry(savedAt);
  }catch{}
 }
 function signupOTP(masked){
  $('verification-heading').textContent='Validá tu correo';
  $('verification-description').textContent='Enviamos un código a '+(masked||'tu correo')+'.';
  $('otp-guidance').textContent=S.isDemo()?'DEMO: ingresá 123456.':'El código vence en diez minutos y es personal.';
  hidden('verification-group',false);hidden('pin-create-group',false);
  hidden('booking-confirm',true);hidden('resend-code',false);
  $('verify-and-book').textContent='Crear cuenta y solicitar traslado →';
 }
 async function restoreDraft(){
  const d=readDraft();if(!d)return;
  restoringDraft=true;
  try{
   // Claim recovery before asynchronous identity validation. The older page cannot overwrite it.
   draftStorage?.setItem(DRAFT_KEY,JSON.stringify({...d,owner:draftOwner,v:2}));draftOwned=true;allowDraftCreate=false;armDraftExpiry(d.savedAt);
   for(const id of draftFields){const el=$(id);if(el&&typeof d.fields[id]==='string')el.value=d.fields[id]}
   for(const id of ['origin','destination']){
    const q=d.points?.[id];
    if(q&&q.label===$(id).value&&Number.isFinite(q.lat)&&Number.isFinite(q.lng)&&Math.abs(q.lat)<=90&&Math.abs(q.lng)<=180)
     window.ViaAddress?.set(id,q);
    $(id).dispatchEvent(new CustomEvent('via:address',{bubbles:true,detail:window.ViaAddress?.get(id)}));
   }
   if($('privacy-consent'))$('privacy-consent').checked=d.consent===true;
   if($('notes')?.value&&$('trip-notes'))$('trip-notes').open=true;
   selectedPhone=String(d.selectedPhone||d.fields.phone||d.fields['account-phone']||'').slice(0,40);
   hero.classList.add('hidden');wizard.classList.remove('hidden');
   const fresh=Number.isFinite(d.otpAt)&&Date.now()>=d.otpAt&&Date.now()-d.otpAt<OTP_TTL;
   const sameAccount=person=>person&&String(person.email||'').trim().toLowerCase()===String(d.fields.email||'').trim().toLowerCase()&&String(person.phone||'').replace(/\D/g,'').replace(/^598/,'0')===String(d.fields.phone||'').replace(/\D/g,'').replace(/^598/,'0');
   // An already verified session must still be revalidated against the API.
   if(d.mode==='confirm'||d.mode==='signup_otp'||d.mode==='signup_details'||d.mode==='return_otp'){
    const person=await revalidateIdentity();
    if(person&&!sameAccount(person)){
     for(const id of ['name','phone','email','account-phone'])$(id).value='';
     if($('privacy-consent'))$('privacy-consent').checked=false;
     selectedPhone='';draftMode='trip';remembered();changeStep(2);loadCaptcha();return;
    }
    if(sameAccount(person)){
     remembered();openConfirmation(d.mode==='signup_otp'||d.needsPinReset===true);return;
    }
   }
   if(d.mode==='signup_otp'||d.mode==='signup_details'){
    beginSignup();
    if(d.mode==='signup_otp'&&fresh&&d.consent===true&&d.verifiedEmail===d.fields.email&&/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(d.verifiedEmail)&&String(d.fields.name||'').trim().length>=2&&selectedPhone.replace(/\D/g,'').length>=8){
     verifiedEmail=d.verifiedEmail;signupPayload={name:d.fields.name,phone:selectedPhone,email:verifiedEmail};
     otpAt=d.otpAt;otpMasked=String(d.otpMasked||'').slice(0,200);draftMode='signup_otp';
     signupOTP(otpMasked);changeStep(3);return;
    }
    draftMode='signup_details';changeStep(2);loadCaptcha();
    if(d.mode==='signup_otp')error('El código anterior venció. Solicitá otro; conservamos los datos de tu viaje.');
    return;
   }
   if(d.mode==='return_otp'&&fresh&&selectedPhone.replace(/\D/g,'').length>=8){
    beginReturning({hasPin:d.hasPin===true,maskedEmail:String(d.otpMasked||'')});
    needsPinReset=d.needsPinReset===true;otpAt=d.otpAt;otpMasked=String(d.otpMasked||'').slice(0,200);draftMode='return_otp';
    $('return-otp-info').textContent='Código enviado a '+(otpMasked||'tu correo registrado')+'.';
    hidden('return-otp',false);changeStep(2);return;
   }
   draftMode='trip';changeStep(d.step===1?1:2);
   if(d.step!==1){await enterContactPolicy()}
   if(d.mode==='return_otp')error('El código anterior venció. Identificá tu celular y solicitá otro; conservamos el viaje.');
  }finally{
   restoringDraft=false;saveDraft();scheduleRoute();
  }
 }
 
 const current=S.customer;
 let validatedToken=null,identityEpoch=0,observedToken=current()?.sessionToken||null;
 // Nunca confundir una cuenta recordada con una sesión validada por la API.
 const authenticated=()=>{
  const account=current();
  return account?.sessionToken&&account.sessionToken===validatedToken&&account.profile?account:null;
 };
 const hasSession=()=>!!authenticated();
 const profile=()=>authenticated()?.profile||null;
 async function revalidateIdentity(){
  const before=current(),token=before?.sessionToken;
  if(!token){validatedToken=null;return null}
  const confirmed=await S.resume(); // Consulta /api/customer/me
  const after=current();
  if(!confirmed||after?.sessionToken!==token||
     !after.profile?.name||!after.profile?.phone||!after.profile?.email){
   if(validatedToken===token)validatedToken=null;
   return null;
  }
  validatedToken=token;
  return after.profile;
 }
 const hidden=(id,yes)=>$(id)?.classList.toggle('hidden',yes);
 const error=message=>{const node=$('form-result');node.textContent=message;node.className='notice error';node.scrollIntoView({block:'nearest',behavior:'smooth'})};
 const clearError=()=>{const node=$('form-result');if(node){node.classList.add('hidden');node.textContent=''}};
 function onBusy(id,busy,label){
  const button=$(id);if(!button)return;
  if(!button.dataset.originalMarkup)button.dataset.originalMarkup=button.innerHTML;
  button.disabled=busy;button.setAttribute('aria-busy',busy?'true':'false');
  if(busy&&label)button.textContent=label;
  if(!busy)button.innerHTML=button.dataset.originalMarkup;
 }
 function feedback(message,bad=false){
  const node=$('return-feedback');if(!node)return;
  node.textContent=message||'';node.classList.toggle('error',!!bad);node.classList.toggle('hidden',!message);
 }
 function routeFeedback(title,detail,retry=false){
  $('via-route-distance').textContent=title;
  $('via-route-eta').textContent=detail;
  hidden('via-route-retry',!retry);
 }
 function trip(){
  const d=new FormData(form),p=Object.fromEntries(d.entries());
  for(const k of ['origin','destination','name','phone','email','notes'])p[k]=String(p[k]||'').trim();
  p.passengers=Number(p.passengers);p.bags=Number(p.bags);
  p.originLocation=window.ViaAddress?.get('origin')||null;
  p.destinationLocation=window.ViaAddress?.get('destination')||null;
  if(profile()){p.name=profile().name;p.phone=profile().phone;p.email=profile().email}
  return p;
 }
 function validTrip(p){
  if(p.origin.length<4||p.destination.length<4||p.origin.toLocaleLowerCase('es-UY')===p.destination.toLocaleLowerCase('es-UY'))return 'Elegí dos direcciones distintas.';
  if(!p.date||p.date<localDate||!p.time)return 'Revisá la fecha y la hora de recogida.';
  if(!Number.isInteger(p.passengers)||p.passengers<1||p.passengers>4)return 'Revisá la cantidad de pasajeros.';
  return '';
 }
 let routeTimer=null;
 function routeKey(p){return JSON.stringify([p.origin,p.destination,p.originLocation?.lat??null,p.originLocation?.lng??p.originLocation?.lon??null,p.destinationLocation?.lat??null,p.destinationLocation?.lng??p.destinationLocation?.lon??null])}
 function cancelRouteTimer(){clearTimeout(routeTimer);routeTimer=null}
 function invalidateRoute(){cancelRouteTimer();++routePending;tripLast='';routeFeedback('Elegí origen y destino','Mostraremos los kilómetros por carretera.')}
 async function previewRoute(force=false){
  cancelRouteTimer();
  if(wizard.classList.contains('hidden'))return;
  const p=trip(),key=routeKey(p);
  if(p.origin.length<5||p.destination.length<5||p.origin===p.destination){invalidateRoute();return}
  if(!force&&tripLast===key)return;
  tripLast=key;const pending=++routePending;
  const current=()=>pending===routePending&&routeKey(trip())===key&&!wizard.classList.contains('hidden');
  routeFeedback('Calculando recorrido…','Buscando ruta por carretera, sin tráfico en vivo.');
  try{
   const res=await S.estimateRoute(p.origin,p.destination,p.originLocation,p.destinationLocation);
   if(!current())return;
   const distance=Number(res?.distanceKm),minutes=Number(res?.durationMinutes);
   if(!(distance>0&&minutes>0))throw Error('Ruta no disponible');
   routeFeedback(distance.toLocaleString(ViaLanguage.locale,{maximumFractionDigits:1})+' km · '+minutes+' min aprox.','Ruta estimada · Sin tránsito en vivo · © OpenStreetMap / Geoapify');
  }catch(ex){
   if(!current())return;
   tripLast='';
   routeFeedback('Kilómetros por confirmar',ex?.status===429?'Límite temporal de consultas. Podés reintentar más tarde o continuar.':'Podés continuar: el presupuesto se cotiza manualmente, sin inventar una distancia.',true);
  }
 }
 function scheduleRoute(){
  if(wizard.classList.contains('hidden'))return;
  const key=routeKey(trip());
  if(tripLast===key)return;
  invalidateRoute();routeTimer=setTimeout(()=>previewRoute(),500);
 }
 $('via-route-retry')?.addEventListener('click',()=>previewRoute(true));
 for(const id of ['origin','destination']){
  const el=$(id);if(!el)continue;
  el.addEventListener('input',invalidateRoute);
  el.addEventListener('via:address',scheduleRoute);
  el.addEventListener('change',scheduleRoute);
 }
/* Derived from Google libphonenumber PhoneNumberMetadata.xml, Apache-2.0.
 * Copyright (C) 2009 The Libphonenumber Authors.
 * Pinned upstream 347078b994239b613b2a5d3f8e0f611eba901042 (metadata release 9.0.46).
 * Extracted fixed-line, mobile, VoIP and personal-number national patterns.
 * Number-plan validity is not proof of ownership or WhatsApp registration.
 */
const guestPhoneMetadata={"AC":{"code":"247","patterns":["6\\d{4}","[2-47]\\d{4}"],"prefix":"","transform":""},"AD":{"code":"376","patterns":["[78]\\d{5}","690\\d{6}|[356]\\d{5}"],"prefix":"","transform":""},"AE":{"code":"971","patterns":["[2-4679][2-8]\\d{6}","5[02-68]\\d{7}"],"prefix":"0","transform":""},"AF":{"code":"93","patterns":["(?:[25][0-8]|[34][0-4]|6[0-5])[2-9]\\d{6}","7\\d{8}"],"prefix":"0","transform":""},"AG":{"code":"1","patterns":["268(?:4(?:6[0-38]|84)|56[0-2])\\d{4}","268(?:464|7(?:1[3-9]|[28]\\d|3[0246]|64|7[0-689]))\\d{4}","26848[01]\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([457]\\d{6})$|1","transform":"268$1"},"AI":{"code":"1","patterns":["264(?:292|4(?:6[12]|9[78]))\\d{4}","264(?:235|4(?:69|7[67])|5(?:3[6-9]|8[1-4])|7(?:29|72))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2457]\\d{6})$|1","transform":"264$1"},"AL":{"code":"355","patterns":["4505[0-2]\\d{3}|(?:[2358][16-9]\\d[2-9]|4410)\\d{4}|(?:[2358][2-5][2-9]|4(?:[2-57-9][2-9]|6\\d))\\d{5}","6(?:[78][2-9]|9\\d)\\d{6}","700[2-9]\\d{4}"],"prefix":"0","transform":""},"AM":{"code":"374","patterns":["(?:(?:1[0-25]|47)\\d|2(?:2[2-46]|3[1-8]|4[2-69]|5[2-7]|6[1-9]|8[1-7])|3[12]2)\\d{5}","(?:33|4[1349]|55|77|88|9[13-9])\\d{6}","60(?:2[78]|3[5-9]|4[02-9]|5[0-46-9]|[6-8]\\d|9[0-2])\\d{4}"],"prefix":"0","transform":""},"AO":{"code":"244","patterns":["2\\d(?:[0134][25-9]|[25-9]\\d)\\d{5}","9[1-79]\\d{7}"],"prefix":"","transform":""},"AR":{"code":"54","patterns":["(?:2972[245]|3(?:7(?:1[15]|81)|8(?:21|4[16]|69|9[12]))[46])\\d{5}|(?:2(?:2(?:2[59]|44|52)|3(?:26|44)|47[35]|9(?:02|2[26]|34|46))|3327)[45]\\d{5}|(?:2(?:657|9(?:54|66))|3(?:48[27]|7(?:55|77)|8(?:65|78)))[2-8]\\d{5}|(?:2(?:284|3(?:02|23)|477|622|920)|3(?:4(?:46|89|92)|541))[2-7]\\d{5}|(?:(?:11[0-8]|670)\\d|2(?:2(?:0[45]|1[2-6]|3[3-6])|3(?:[06]4|7[45])|494|6(?:04|1[2-8]|[36][45]|4[3-6])|80[45]|9(?:[17][4-6]|[48][45]|9[3-6]))|3(?:364|4(?:1[2-8]|[25][4-6]|3[3-6]|84)|5(?:1[2-9]|[38][4-6])|6(?:2[45]|44)|7[069][45]|8(?:0[45]|1[2-7]|3[4-6]|5[3-6]|7[2-6]|8[3-68])))\\d{6}|(?:2(?:2(?:62|81)|320|9(?:42|83))|3(?:329|4(?:62|7[16])|5(?:43|64)|7(?:18|5[17])))[2-6]\\d{5}|2(?:2(?:21|4[23]|6[145]|7[1-4]|8[356]|9[267])|3(?:16|3[13-8]|43|5[346-8]|9[3-5])|6(?:2[46]|4[78]|5[1568])|9(?:03|2[1457-9]|3[1356]|4[08]|[56][23]|82))4\\d{5}|(?:2(?:257|3(?:24|46|92)|9(?:01|23|64))|3(?:4(?:42|64)|5(?:25|37|4[47]|71)|7(?:35|72)|825))[3-6]\\d{5}|(?:2(?:2(?:02|2[3467]|4[156]|5[45]|6[6-8]|91)|3(?:1[47]|25|[45][25]|96)|47[48]|625|932)|3(?:38[2578]|4(?:0[0-24-9]|3[78]|4[457]|58|6[035-9]|72|83|9[136-8])|5(?:2[124]|[368][23]|4[2689]|7[2-6])|7(?:16|2[15]|3[14]|4[13]|5[468]|7[3-5]|8[26])|8(?:2[67]|3[278]|4[3-5]|5[78]|6[1-378]|[78]7|94)))[4-6]\\d{5}","9(?:2972[245]|3(?:7(?:1[15]|81)|8(?:21|4[16]|69|9[12]))[46])\\d{5}|9(?:2(?:2(?:2[59]|44|52)|3(?:26|44)|47[35]|9(?:02|2[26]|34|46))|3327)[45]\\d{5}|9(?:2(?:657|9(?:54|66))|3(?:48[27]|7(?:55|77)|8(?:65|78)))[2-8]\\d{5}|9(?:2(?:284|3(?:02|23)|477|622|920)|3(?:4(?:46|89|92)|541))[2-7]\\d{5}|(?:675\\d|9(?:11[0-8]\\d|2(?:2(?:0[45]|1[2-6]|3[3-6])|3(?:[06]4|7[45])|494|6(?:04|1[2-8]|[36][45]|4[3-6])|80[45]|9(?:[17][4-6]|[48][45]|9[3-6]))|3(?:364|4(?:1[2-8]|[25][4-6]|3[3-6]|84)|5(?:1[2-9]|[38][4-6])|6(?:2[45]|44)|7[069][45]|8(?:0[45]|1[2-7]|3[4-6]|5[3-6]|7[2-6]|8[3-68]))))\\d{6}|9(?:2(?:2(?:62|81)|320|9(?:42|83))|3(?:329|4(?:62|7[16])|5(?:43|64)|7(?:18|5[17])))[2-6]\\d{5}|92(?:2(?:21|4[23]|6[145]|7[1-4]|8[356]|9[267])|3(?:16|3[13-8]|43|5[346-8]|9[3-5])|6(?:2[46]|4[78]|5[1568])|9(?:03|2[1457-9]|3[1356]|4[08]|[56][23]|82))4\\d{5}|9(?:2(?:257|3(?:24|46|92)|9(?:01|23|64))|3(?:4(?:42|64)|5(?:25|37|4[47]|71)|7(?:35|72)|825))[3-6]\\d{5}|9(?:2(?:2(?:02|2[3467]|4[156]|5[45]|6[6-8]|91)|3(?:1[47]|25|[45][25]|96)|47[48]|625|932)|3(?:38[2578]|4(?:0[0-24-9]|3[78]|4[457]|58|6[035-9]|72|83|9[136-8])|5(?:2[124]|[368][23]|4[2689]|7[2-6])|7(?:16|2[15]|3[14]|4[13]|5[468]|7[3-5]|8[26])|8(?:2[67]|3[278]|4[3-5]|5[78]|6[1-378]|[78]7|94)))[4-6]\\d{5}"],"prefix":"0?(?:(11|2(?:2(?:02?|[13]|2[13-79]|4[1-6]|5[2457]|6[124-8]|7[1-4]|8[13-6]|9[1267])|3(?:02?|1[467]|2[03-6]|3[13-8]|[49][2-6]|5[2-8]|[67])|4(?:7[3-578]|9)|6(?:[0136]|2[24-6]|4[6-8]?|5[15-8])|80|9(?:0[1-3]|[19]|2\\d|3[1-6]|4[02568]?|5[2-4]|6[2-46]|72?|8[23]?))|3(?:3(?:2[79]|6|8[2578])|4(?:0[0-24-9]|[12]|3[5-8]?|4[24-7]|5[4-68]?|6[02-9]|7[126]|8[2379]?|9[1-36-8])|5(?:1|2[1245]|3[237]?|4[1-46-9]|6[2-4]|7[1-6]|8[2-5]?)|6[24]|7(?:[069]|1[1568]|2[15]|3[145]|4[13]|5[14-8]|7[2-57]|8[126])|8(?:[01]|2[15-7]|3[2578]?|4[13-6]|5[4-8]?|6[1-357-9]|7[36-8]?|8[5-8]?|9[124])))15)?","transform":"9$1"},"AS":{"code":"1","patterns":["684(?:274|6(?:22|33|44|55|77|88|9[19]))\\d{4}","684(?:2(?:48|5[2468]|7[246])|7(?:3[13]|70|82))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([267]\\d{6})$|1","transform":"684$1"},"AT":{"code":"43","patterns":["1(?:11\\d|[2-9]\\d{3,11})|(?:316|463)\\d{3,10}|648[34]\\d{3,9}|(?:51|66|73)2\\d{3,10}|(?:2(?:1[467]|2[13-8]|5[2357]|6[1-46-8]|7[1-8]|8[124-7]|9[1458])|3(?:1[1-578]|3[23568]|4[5-7]|5[1378]|6[1-38]|8[3-68])|4(?:2[1-8]|35|7[1368]|8[2457])|5(?:2[1-8]|3[357]|4[147]|5[12578]|6[37])|6(?:13|2[1-47]|4[135-7]|5[468])|7(?:2[1-8]|35|4[13478]|5[68]|6[16-8]|7[1-6]|9[45]))\\d{4,10}","6(?:485|(?:5[0-3579]|6[013-9]|[7-9]\\d)\\d)\\d{3,9}","5(?:0[1-9]|17|[79]\\d)\\d{2,10}|7[28]0\\d{6,10}"],"prefix":"0","transform":""},"AU":{"code":"61","patterns":["(?:(?:241|349)0\\d\\d|8(?:51(?:0(?:0[03-9]|[12479]\\d|3[2-9]|5[0-8]|6[1-9]|8[0-7])|1(?:[0235689]\\d|1[0-69]|4[0-589]|7[0-47-9])|2(?:0[0-79]|[18][13579]|2[14-9]|3[0-46-9]|[4-6]\\d|7[89]|9[0-4])|[34]\\d\\d)|91(?:(?:[0-58]\\d|6[0135-9])\\d|7(?:0[0-24-9]|[1-9]\\d)|9(?:[0-46-9]\\d|5[0-79]))))\\d{3}|(?:2(?:[0-26-9]\\d|3[0-8]|4[02-9]|5[0135-9])|3(?:[0-3589]\\d|4[0-578]|6[1-9]|7[0-35-9])|7(?:[013-57-9]\\d|2[0-8])|8(?:55|6[0-8]|[78]\\d|9[02-9]))\\d{6}","4(?:79[01]|83[0-36-9]|9(?:5[0-3]|6[0-4]))\\d{5}|4(?:[0-36]\\d|4[047-9]|[58][0-24-9]|7[02-8]|9[0-47-9])\\d{6}","14(?:5(?:1[0458]|[23][458])|71\\d)\\d{4}"],"prefix":"(183[12])|0","transform":""},"AW":{"code":"297","patterns":["5(?:2\\d|8[1-9])\\d{4}","(?:290|5[69]\\d|6(?:[03]0|22|4[0-2]|[69]\\d)|7(?:[34]\\d|7[07])|9(?:6[45]|9[4-8]))\\d{4}","(?:28\\d|501)\\d{4}"],"prefix":"","transform":""},"AX":{"code":"358","patterns":["18[1-8]\\d{3,6}","(?:4[0-8]|50)\\d{4,8}"],"prefix":"0","transform":""},"AZ":{"code":"994","patterns":["(?:2[12]428|3655[02])\\d{4}|(?:2(?:22[0-79]|63[0-28])|3654)\\d{5}|(?:(?:1[28]|46)\\d|2(?:[014-6]2|[23]3))\\d{6}","36554\\d{4}|(?:[16]0|4[04]|5[015]|7[07]|99)\\d{7}"],"prefix":"0","transform":""},"BA":{"code":"387","patterns":["(?:3(?:[05-79][2-9]|1[4579]|[23][24-9]|4[2-4689]|8[2457-9])|49[2-579]|5(?:0[2-49]|[13][2-9]|[268][2-4679]|4[4689]|5[2-79]|7[2-69]|9[2-4689]))\\d{5}","6040\\d{5}|6(?:03|[1-356]|44|7\\d)\\d{6}"],"prefix":"0","transform":""},"BB":{"code":"1","patterns":["246521[0369]\\d{3}|246(?:2(?:2[78]|7[0-4])|4(?:1[024-6]|2\\d|3[2-9])|5(?:20|[34]\\d|54|7[1-3])|6(?:2\\d|38)|7[35]7|9(?:1[89]|63))\\d{4}","246(?:(?:2(?:[3568]\\d|4[0-57-9])|3(?:5[2-9]|6[0-6])|4(?:46|5\\d)|69[5-7]|8(?:[2-5]\\d|83))\\d|52(?:1[147]|20))\\d{3}","24631\\d{5}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"246$1"},"BD":{"code":"880","patterns":["(?:4(?:31\\d\\d|423)|5222)\\d{3}(?:\\d{2})?|8332[6-9]\\d\\d|(?:3(?:03[56]|224)|4(?:22[25]|653))\\d{3,4}|(?:3(?:42[47]|529|823)|4(?:027|525|65(?:28|8))|562|6257|7(?:1(?:5[3-5]|6[12]|7[156]|89)|22[589]56|32|42675|52(?:[25689](?:56|8)|[347]8)|71(?:6[1267]|75|89)|92374)|82(?:2[59]|32)56|9(?:03[23]56|23(?:256|373)|31|5(?:1|2[4589]56)))\\d{3}|(?:3(?:02[348]|22[35]|324|422)|4(?:22[67]|32[236-9]|6(?:2[46]|5[57])|953)|5526|6(?:024|6655)|81)\\d{4,5}|(?:2(?:7(?:1[0-267]|2[0-289]|3[0-29]|4[01]|5[1-3]|6[013]|7[0178]|91)|8(?:0[125]|1[1-6]|2[0157-9]|3[1-69]|41|6[1-35]|7[1-5]|8[1-8]|9[0-6])|9(?:0[0-2]|1[0-4]|2[568]|3[3-6]|5[5-7]|6[0136-9]|7[0-7]|8[014-9]))|3(?:0(?:2[025-79]|3[2-4])|181|22[12]|32[2356]|824)|4(?:02[09]|22[348]|32[045]|523|6(?:27|54))|666(?:22|53)|7(?:22[57-9]|42[56]|82[35])8|8(?:0[124-9]|2(?:181|2[02-4679]8)|4[12]|[5-7]2)|9(?:[04]2|2(?:2|328)|81))\\d{4}|(?:2(?:[23]\\d|[45])\\d\\d|3(?:1(?:2[5-7]|[5-7])|425|822)|4(?:033|1\\d|[257]1|332|4(?:2[246]|5[25])|6(?:2[35]|56|62)|8(?:23|54)|92[2-5])|5(?:02[03489]|22[457]|32[35-79]|42[46]|6(?:[18]|53)|724|826)|6(?:023|2(?:2[2-5]|5[3-5]|8)|32[3478]|42[34]|52[47]|6(?:[18]|6(?:2[34]|5[24]))|[78]2[2-5]|92[2-6])|7(?:02|21\\d|[3-589]1|6[12]|72[24])|8(?:217|3[12]|[5-7]1)|9[24]1)\\d{5}|(?:(?:3[2-8]|5[2-57-9]|6[03-589])1|4[4689][18])\\d{5}|[59]1\\d{5}","(?:1[13-9]|64)\\d{8}|(?:3[78]|44|66)[02-9]\\d{7}","96(?:0[1-69]|1[0-479]|2[278]|3[13-9]|4[0-47-9]|54|6[69]|7[78]|88)\\d{6}"],"prefix":"0","transform":""},"BE":{"code":"32","patterns":["80[2-8]\\d{5}|(?:1[0-69]|[23][2-8]|4[23]|5\\d|6[013-57-9]|71|8[1-79]|9[2-4])\\d{6}","4[5-9]\\d{7}"],"prefix":"0","transform":""},"BF":{"code":"226","patterns":["2[045]\\d{6}","(?:0[1-7]|4[4-6]|5[0-8]|[67]\\d)\\d{6}"],"prefix":"","transform":""},"BG":{"code":"359","patterns":["2\\d{5,7}|(?:43[1-6]|70[1-9])\\d{4,5}|(?:[36]\\d|4[124-7]|[57][1-9]|8[1-6]|9[1-7])\\d{5,6}","(?:43[07-9]|99[69]\\d)\\d{5}|(?:8[7-9]|98)\\d{7}"],"prefix":"0","transform":""},"BH":{"code":"973","patterns":["(?:1(?:3[1356]|6[0156]|7\\d)\\d|6(?:1[16]\\d|500|6(?:0\\d|3[12]|44|55|7[7-9]|88)|9[69][69])|7(?:[07]\\d\\d|1(?:11|78)))\\d{4}","(?:3(?:[0-79]\\d|8[0-57-9])\\d|6(?:3(?:00|33|6[16])|441|6(?:3[03-9]|[69]\\d|7[0-689])))\\d{4}"],"prefix":"","transform":""},"BI":{"code":"257","patterns":["(?:22|31)\\d{6}","(?:29|6[1-9]|7[125-9])\\d{6}"],"prefix":"","transform":""},"BJ":{"code":"229","patterns":["012\\d{7}","01(?:2[5-9]|[4-69]\\d)\\d{6}"],"prefix":"","transform":""},"BL":{"code":"590","patterns":["(?:59(?:0(?:[0-589]\\d|6[0-689]|7[07-9])|87\\d)|80[6-9]\\d\\d)\\d{4}","(?:69(?:0\\d\\d|1(?:2[2-9]|3[0-5]))|7090[0-4])\\d{4}","9(?:(?:39[5-7]|76[018])\\d|475[0-6])\\d{4}"],"prefix":"0","transform":""},"BM":{"code":"1","patterns":["441(?:[46]\\d\\d|5(?:4\\d|60|89))\\d{4}","441(?:[2378]\\d|5[0-39]|9[02])\\d{5}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"441$1"},"BN":{"code":"673","patterns":["22[0-7]\\d{4}|(?:2[013-9]|[34]\\d|5[0-25-9])\\d{5}","(?:22[89]|[78]\\d\\d)\\d{4}","5[34]\\d{5}"],"prefix":"","transform":""},"BO":{"code":"591","patterns":["(?:2(?:2\\d\\d|5(?:11|[258]\\d|9[67])|6(?:12|2\\d|9[34])|8(?:2[34]|39|62))|3(?:3\\d\\d|4(?:6\\d|8[24])|8(?:25|42|5[257]|86|9[25])|9(?:[27]\\d|3[2-4]|4[248]|5[24]|6[2-6]))|4(?:4\\d\\d|6(?:11|[24689]\\d|72)))\\d{4}","(?:57|[67]\\d)\\d{6}","50\\d{6}"],"prefix":"0(1\\d)?","transform":""},"BQ":{"code":"599","patterns":["(?:318[023]|41(?:6[023]|70)|7(?:1[578]|2[05]|50)\\d)\\d{3}","(?:31(?:8[14-8]|9[14578])|416[14-9]|7(?:0[01]|7[07]|8\\d|9[056])\\d)\\d{3}"],"prefix":"","transform":""},"BR":{"code":"55","patterns":["(?:[14689][1-9]|2[12478]|3[1-578]|5[13-5]|7[13-579])[2-5]\\d{7}","(?:[14689][1-9]|2[12478]|3[1-578]|5[13-5]|7[13-579])(?:7|9\\d)\\d{7}"],"prefix":"(?:0|90)(?:(1[245]|2[1-35]|31|4[13]|[56]5|99)(\\d{10,11}))?","transform":"$2"},"BS":{"code":"1","patterns":["242(?:3(?:02|[236][1-9]|4[0-24-9]|5[0-68]|7[347]|8[0-4]|9[2-467])|461|502|6(?:0[1-5]|12|2[013]|[45]0|7[67]|8[78]|9[89])|7(?:02|88))\\d{4}","242(?:3(?:5[79]|7[56]|95)|4(?:[23][1-9]|4[1-35-9]|5[1-8]|6[2-8]|7\\d|81)|5(?:2[45]|3[35]|44|5[1-46-9]|65|77)|6[34]6|7(?:27|38)|8(?:0[1-9]|1[02-9]|2\\d|3[0-4]|[89]9))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([3-8]\\d{6})$|1","transform":"242$1"},"BT":{"code":"975","patterns":["(?:2[3-6]|[34][5-7]|5[236]|6[2-46]|7[246]|8[2-4])\\d{5}","(?:1[67]|[78]7)\\d{6}"],"prefix":"","transform":""},"BW":{"code":"267","patterns":["(?:2(?:1[01]|31|[469]\\d|5[0-2]|7[5-7]|89)|3(?:[15-79]\\d|2[1-5]|45|8[0-5])|4(?:[38]0|42|51|[679]\\d)|5(?:[056][01]|1[23]|2[034]|[347-9]\\d)|6(?:0[01]|[258]\\d|[34]0|6[03]))\\d{4}","7(?:[1-8]\\d{3}|9(?:(?:[03]\\d|2[0-7])\\d|1(?:0[13-9]|1[0-35-9]|2\\d|3[0-8])))\\d{3}"],"prefix":"","transform":""},"BY":{"code":"375","patterns":["(?:1(?:5(?:1[1-5]|[24]\\d|6[2-4]|9[1-7])|6(?:[235]\\d|4[1-7])|7\\d\\d)|2(?:1(?:[246]\\d|3[0-35-9]|5[1-9])|2(?:[235]\\d|4[0-8])|3(?:[26]\\d|3[02-79]|4[024-7]|5[03-7])))\\d{5}","(?:2(?:5[5-79]|9[1-9])|(?:33|44)\\d)\\d{6}","249\\d{6}"],"prefix":"0|80?","transform":""},"BZ":{"code":"501","patterns":["(?:2(?:[02]\\d|36|[68]0)|[3-58](?:[02]\\d|[68]0)|7(?:[02]\\d|32|[68]0))\\d{4}","6[0-35-7]\\d{5}"],"prefix":"","transform":""},"CA":{"code":"1","patterns":["(?:2(?:04|[23]6|[48]9|5[07]|[67]3)|3(?:06|43|54|6[578]|82)|4(?:03|1[68]|[26]8|3[178]|50|74)|5(?:06|1[49]|48|79|8[147])|6(?:04|[18]3|39|47|72)|7(?:0[59]|42|53|78|8[02])|8(?:[06]7|19|25|7[39])|9(?:0[25]|42))[2-9]\\d{6}","600[2-9]\\d{6}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|(?:5(?:2[125-9]|3[23]|44|66|77|88)|6(?:22|33))[2-9]\\d{6}"],"prefix":"1","transform":""},"CC":{"code":"61","patterns":["8(?:51(?:0(?:02|31|60|89)|1(?:18|76)|223)|91(?:0(?:1[0-2]|29)|1(?:[28]2|50|79)|2(?:10|64)|3(?:[06]8|22)|4[29]8|62\\d|70[23]|959))\\d{3}","4(?:79[01]|83[0-36-9]|9(?:5[0-3]|6[0-4]))\\d{5}|4(?:[0-36]\\d|4[047-9]|[58][0-24-9]|7[02-8]|9[0-47-9])\\d{6}","14(?:5(?:1[0458]|[23][458])|71\\d)\\d{4}"],"prefix":"([59]\\d{7})$|0","transform":"8$1"},"CD":{"code":"243","patterns":["(?:(?:12|573)\\d\\d|276)\\d{5}|[1-6]\\d{6}","88\\d{5}|(?:8[0-79]|9[016-9])\\d{7}"],"prefix":"0","transform":""},"CF":{"code":"236","patterns":["(?:2[12]|61)\\d{6}","7[02-7]\\d{6}"],"prefix":"","transform":""},"CG":{"code":"242","patterns":["222[1-589]\\d{5}","026(?:1[0-5]|6[6-9])\\d{4}|0(?:[14-6]\\d\\d|2(?:40|5[5-8]|6[07-9]))\\d{5}"],"prefix":"","transform":""},"CH":{"code":"41","patterns":["(?:2[12467]|3[1-4]|4[134]|5[256]|6[12]|[7-9]1)\\d{7}","(?:6[89]|7[235-9])\\d{7}","878\\d{6}"],"prefix":"0","transform":""},"CI":{"code":"225","patterns":["2(?:[15]\\d{3}|7(?:2(?:0[23]|1[2357]|2[245]|3[45]|4[3-5])|3(?:06|1[69]|[2-6]7)))\\d{5}","0[157]\\d{8}"],"prefix":"","transform":""},"CK":{"code":"682","patterns":["(?:2\\d|3[13-7]|4[1-5])\\d{3}","[578]\\d{4}"],"prefix":"","transform":""},"CL":{"code":"56","patterns":["2(?:1982[0-6]|3314[05-9])\\d{3}|(?:2(?:1(?:160|962)|3(?:(?:[24]\\d|50)\\d|3(?:[0346-9]\\d|1[0-35-9]|2[1-9]|5[0-24-9])|600)|646[59])|(?:600|80[1-9])\\d\\d|9(?:(?:10[0-2]|7[1-9]\\d)\\d|3(?:[0-57-9]\\d\\d|6(?:0[02-9]|[1-9]\\d))|6(?:[0-8]\\d\\d|9(?:[02-79]\\d|1[05-9]))|9(?:[03-9]\\d\\d|1(?:[0235-9]\\d|4[0-24-9])|2(?:[0-79]\\d|8[0-46-9]))))\\d{4}|(?:22|3[2-5]|[47][1-35]|5[1-3578]|6[13-57]|8[1-9]|9[2458])\\d{7}","2(?:1982[0-6]|3314[05-9])\\d{3}|(?:2(?:1(?:160|962)|3(?:(?:[24]\\d|50)\\d|3(?:[0346-9]\\d|1[0-35-9]|2[1-9]|5[0-24-9])|600)|646[59])|80[1-8]\\d\\d|9(?:(?:10[0-2]|7[1-9]\\d)\\d|3(?:[0-57-9]\\d\\d|6(?:0[02-9]|[1-9]\\d))|6(?:[0-8]\\d\\d|9(?:[02-79]\\d|1[05-9]))|9(?:[03-9]\\d\\d|1(?:[0235-9]\\d|4[0-24-9])|2(?:[0-79]\\d|8[0-46-9]))))\\d{4}|(?:22|3[2-5]|[47][1-35]|5[1-3578]|6[13-57]|8[1-9]|9[2458])\\d{7}","44\\d{7}"],"prefix":"","transform":""},"CM":{"code":"237","patterns":["2(?:22|33)\\d{6}","(?:24[23]|6(?:[25-9]\\d|4[0-2]))\\d{6}"],"prefix":"","transform":""},"CN":{"code":"86","patterns":["(?:10(?:[02-79]\\d\\d|[18](?:0[1-9]|[1-9]\\d))|2(?:[02-57-9]\\d{3}|1(?:[18](?:0[1-9]|[1-9]\\d)|[2-79]\\d\\d))|9(?:78|94)\\d\\d)\\d{5}|(?:43[35]|754|851)\\d{7,8}|(?:10|2[0-57-9])(?:1(?:00|23)\\d\\d|95\\d{3,4})|(?:43[35]|754|851)(?:1(?:00\\d|23)\\d|95\\d{3,4})|9(?:78|94)(?:100\\d\\d|95\\d{3,4})|(?:3(?:11|7[179])|4(?:[15]1|3[12])|5(?:1\\d|2[37]|3[12]|51|7[13-79]|9[15])|7(?:[39]1|5[57]|6[09])|8(?:71|98))(?:[02-8]\\d{7}|1(?:0(?:0\\d\\d(?:\\d{3})?|[1-9]\\d{5})|[13-9]\\d{6}|2(?:[0-24-9]\\d{5}|3\\d(?:\\d{4})?))|9(?:[0-46-9]\\d{6}|5\\d{3}(?:\\d(?:\\d{2})?)?))|(?:3(?:1[02-9]|35|49|5\\d|7[02-6]|9[1-68])|4(?:1[25-9]|2[179]|3[46-9]|5[2-9]|6[47-9]|7\\d|8[23])|5(?:3[03-9]|4[36]|5[02-9]|6[1-46]|7[028]|80|9[2-46-9])|6(?:3[1-35]|6[0238]|9[12])|7(?:01|[17]\\d|2[248]|3[04-9]|4[3-6]|5[0-3689]|6[2368]|9[02-9])|8(?:1[236-8]|2[5-7]|3\\d|5[4-9]|7[02-9]|8[36-8]|9[1-7])|9(?:0[1-3689]|1[1-79]|3\\d|4[13]|5[1-5]|7[0-79]|9[0-35-9]))(?:[02-8]\\d{6}|1(?:0(?:0\\d\\d(?:\\d{2})?|[1-9]\\d{4})|[13-9]\\d{5}|2(?:[0-24-9]\\d{4}|3\\d(?:\\d{3})?))|9(?:[0-46-9]\\d{5}|5\\d{3,5}))","1(?:610\\d|740[0-5])\\d{6}|1(?:[38]\\d|4[57]|[59][0-35-9]|6[25-7]|7[0-35-8])\\d{8}"],"prefix":"(1(?:[12]\\d|79)\\d\\d)|0","transform":""},"CO":{"code":"57","patterns":["601055(?:[0-4]\\d|50)\\d\\d|6010(?:[0-4]\\d|5[0-4])\\d{4}|(?:46|60(?:[18][1-9]|[24-7][2-9]))\\d{6}","333301[0-5]\\d{3}|3333(?:00|2[5-9]|[3-9]\\d)\\d{4}|(?:3(?:24[1-9]|3(?:00|3[0-24-9]))|9408)\\d{6}|3(?:0[0-5]|1\\d|2[0-3]|5[01]|70)\\d{7}"],"prefix":"0([3579]|4(?:[14]4|56))?","transform":""},"CR":{"code":"506","patterns":["2(?:010|1(?:0[7-9]|[1-9]\\d)|[24-7]\\d\\d)\\d{4}","(?:3005\\d|6500[01])\\d{3}|(?:5[07]|6[0-4]|7[0-3]|8[3-9])\\d{6}","(?:2(?:00[0-3]|10[0-6])|4\\d{3}|5100)\\d{4}"],"prefix":"(19(?:0[01589]|1[129]|20|5[45]|6[56]|75|88|99))","transform":""},"CU":{"code":"53","patterns":["(?:3[23]|4[89])\\d{4,6}|(?:31|4[36]|8(?:0[25]|78)\\d)\\d{6}|(?:2[1-4]|4[1257]|7\\d)\\d{5,6}","(?:5\\d|6[2-4])\\d{6}"],"prefix":"0","transform":""},"CV":{"code":"238","patterns":["2(?:2[1-7]|3[0-8]|4[12]|5[1256]|6\\d|7[1-3]|8[1-5])\\d{4}","(?:36|5[1-37-9]|9\\d)\\d{5}","(?:3[3-5]|4[356])\\d{5}"],"prefix":"","transform":""},"CW":{"code":"599","patterns":["9(?:4(?:3[0-5]|4[14]|6\\d)|50\\d|7(?:2[014]|3[02-9]|4[4-9]|6[357]|77|8[7-9])|8(?:3[39]|[46]\\d|7[01]|8[57-9]))\\d{4}","953[01]\\d{4}|9(?:5[12467]|6[5-9])\\d{5}"],"prefix":"","transform":""},"CX":{"code":"61","patterns":["8(?:51(?:0(?:01|30|59|88)|1(?:17|46|75)|2(?:22|35))|91(?:00[6-9]|1(?:[28]1|49|78)|2(?:09|63)|3(?:12|26|75)|4(?:56|97)|64\\d|7(?:0[01]|1[0-2])|958))\\d{3}","4(?:79[01]|83[0-36-9]|9(?:5[0-3]|6[0-4]))\\d{5}|4(?:[0-36]\\d|4[047-9]|[58][0-24-9]|7[02-8]|9[0-47-9])\\d{6}","14(?:5(?:1[0458]|[23][458])|71\\d)\\d{4}"],"prefix":"([59]\\d{7})$|0","transform":"8$1"},"CY":{"code":"357","patterns":["2[2-6]\\d{6}","9(?:10|[4-79]\\d)\\d{5}","700\\d{5}"],"prefix":"","transform":""},"CZ":{"code":"420","patterns":["(?:2\\d|3[1257-9]|4[16-9]|5[13-9])\\d{7}","7060\\d{5}|(?:60[1-8]|7(?:0[2-5]|19|[2379]\\d))\\d{6}","9[17]0\\d{6}","70[01]\\d{6}"],"prefix":"","transform":""},"DE":{"code":"49","patterns":["32\\d{9,11}|49[1-6]\\d{10}|322\\d{6}|49[0-7]\\d{3,9}|(?:[34]0|[68]9)\\d{3,13}|(?:2(?:0[1-689]|[1-3569]\\d|4[0-8]|7[1-7]|8[0-7])|3(?:[3569]\\d|4[0-79]|7[1-7]|8[1-8])|4(?:1[02-9]|[2-48]\\d|5[0-6]|6[0-8]|7[0-79])|5(?:0[2-8]|[124-6]\\d|[38][0-8]|[79][0-7])|6(?:0[02-9]|[1-358]\\d|[47][0-8]|6[1-9])|7(?:0[2-8]|1[1-9]|[27][0-7]|3\\d|[4-6][0-8]|8[0-5]|9[013-7])|8(?:0[2-9]|1[0-79]|2\\d|3[0-46-9]|4[0-6]|5[013-9]|6[1-8]|7[0-8]|8[0-24-6])|9(?:0[6-9]|[1-4]\\d|[589][0-7]|6[0-8]|7[0-467]))\\d{3,12}","1(?:6[023]|7\\d)\\d{7,8}|15(?:[0-25-9]\\d\\d|3(?:10|33)|410)\\d{6}","700\\d{8}"],"prefix":"0","transform":""},"DJ":{"code":"253","patterns":["2(?:1[2-5]|7[45])\\d{5}","77\\d{6}"],"prefix":"","transform":""},"DK":{"code":"45","patterns":["(?:2(?:[0-59][1-9]|[6-8]\\d)|3(?:[0-3][1-9]|4[13]|5[1-58]|6[1347-9]|8[1-8]|9[1-79])|4(?:[0-25][1-9]|[34][2-9]|6[13-579]|7[13579]|8[1-47]|9[127])|5(?:[0-36][1-9]|4[146-9]|5[3-57-9]|7[568]|8[1-358]|9[1-69])|6(?:[0135][1-9]|2[1-68]|4[2-8]|6[1689]|[78]\\d|9[15689])|7(?:[0-69][1-9]|7[3-9]|8[147])|8(?:[16-9][1-9]|2[1-58])|9(?:[1-47-9][1-9]|6\\d))\\d{5}","(?:2[6-8]|6[78]|96)\\d{6}|(?:2[0-59]|3[0-689]|[457]\\d|6[0-69]|8[126-9]|9[1-47-9])[1-9]\\d{5}"],"prefix":"","transform":""},"DM":{"code":"1","patterns":["767(?:2(?:55|66)|4(?:2[01]|4[0-25-9])|50[0-4])\\d{4}","767(?:2(?:[2-4689]5|7[5-7])|31[5-7]|61[1-8]|70[1-6])\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-7]\\d{6})$|1","transform":"767$1"},"DO":{"code":"1","patterns":["8(?:09(?:2(?:0[13-9]|[1-9]\\d)|[3-9]\\d\\d)|29(?:2(?:[0-59]\\d|6[04-9]|7[0-27]|8[0237-9])|3(?:[0-35-9]\\d|4[7-9])|[45]\\d\\d|6(?:[0-27-9]\\d|[3-5][1-9]|6[0135-8])|7(?:0[013-9]|[1-37]\\d|4[1-35689]|5[1-4689]|6[1-57-9]|8[1-79]|9[1-8])|8(?:0[146-9]|1[0-48]|[248]\\d|3[1-79]|5[01589]|6[013-68]|7[124-8]|9[0-8])|9(?:[0-24]\\d|3[02-46-9]|5[0-79]|60|7[0169]|8[57-9]|9[02-9]))|49[2-9]\\d\\d)\\d{4}","8092(?:0[13-9]|[1-9]\\d)\\d{4}|8(?:09[3-9]|[24]9[2-9])\\d{6}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"1","transform":""},"DZ":{"code":"213","patterns":["(?:[1-4]\\d\\d|9619)\\d{5}","5(?:4[0-29]|6[0-5])\\d{6}|(?:55|6\\d|7[7-9])\\d{7}","98[23]\\d{6}"],"prefix":"0","transform":""},"EC":{"code":"593","patterns":["[2-7][2-7]\\d{6}","964[0-2]\\d{5}|9(?:3[0-29]|[57][89]|6[0-36-9]|[89]\\d)\\d{6}","[2-7]890\\d{4}"],"prefix":"0","transform":""},"EE":{"code":"372","patterns":["(?:3[23589]|4[3-8]|6\\d|7[1-9]|88)\\d{5}","(?:5\\d{5}|8(?:1(?:0(?:0(?:00|[178]\\d)|[3-9]\\d\\d)|(?:1(?:0[2-6]|1\\d)|[2-79]\\d\\d)\\d)|2(?:0(?:0(?:00|4\\d)|[1-7]\\d\\d)|(?:(?:[124-69]\\d|3[5-9])\\d|7(?:[0-79]\\d|8[013-9])|8(?:[2-6]\\d|7[01]))\\d)|[349]\\d{4}))\\d\\d|5(?:(?:[02]\\d|5[0-478])\\d|1(?:[0-8]\\d|95)|4[67]0|6(?:4[0-4]|5[1-589]))\\d{3}","70[0-2]\\d{5}"],"prefix":"","transform":""},"EG":{"code":"20","patterns":["13[23]\\d{6}|(?:15|57)\\d{6,7}|(?:2\\d|3|4[05-8]|5[05]|6[24-689]|8[2468]|9[235-7])\\d{7}","1[0-25]\\d{8}"],"prefix":"0","transform":""},"EH":{"code":"212","patterns":["528[89]\\d{5}","(?:6(?:[0-79]\\d|8[0-247-9])|7(?:[016-8]\\d|2[0-8]|3[01]|5[0-5]))\\d{6}","(?:592(?:4[0-2]|93)|80[89]\\d\\d)\\d{4}"],"prefix":"0","transform":""},"ER":{"code":"291","patterns":["(?:1(?:1[12568]|[24]0|55|6[146])|8\\d\\d)\\d{4}","(?:17[1-3]|7\\d\\d)\\d{4}"],"prefix":"0","transform":""},"ES":{"code":"34","patterns":["96906(?:0[0-8]|1[1-9]|[2-9]\\d)\\d\\d|9(?:69(?:0[0-57-9]|[1-9]\\d)|73(?:[0-8]\\d|9[1-9]))\\d{4}|(?:400|8(?:[1356]\\d|[28][0-8]|[47][1-9])|9(?:[135]\\d|[268][0-8]|4[1-9]|7[124-9]))\\d{6}","9(?:6906(?:09|10)|7390\\d\\d)\\d\\d|(?:6\\d|7[1-48])\\d{7}","70\\d{7}"],"prefix":"","transform":""},"ET":{"code":"251","patterns":["(?:11(?:[124]\\d\\d|3(?:[0-79]\\d|8[0-7])|5(?:[02-9]\\d|1[0-57-9])|6(?:[02-79]\\d|1[0-57-9]|8[0-8]))|2(?:2(?:11[1-9]|22[0-7]|33\\d|44[1467]|66[1-68])|5(?:11[124-6]|33[2-8]|44[1467]|55[14]|66[1-3679]|77[124-79]|880))|3(?:3(?:11[0-46-8]|(?:22|55)[0-6]|33[0134689]|44[04]|66[01467])|4(?:44[0-8]|55[0-69]|66[0-3]|77[1-5]))|4(?:6(?:119|22[0-24-7]|33[1-5]|44[13-69]|55[14-689]|660|88[1-4])|7(?:(?:11|22)[1-9]|33[13-7]|44[13-6]|55[1-689]))|5(?:7(?:227|55[05]|(?:66|77)[14-8])|8(?:11[149]|22[013-79]|33[0-68]|44[013-8]|550|66[1-5]|77\\d)))\\d{4}","(?:7(?:[03]\\d|1[0-8]|2[1-35-79]|77|86|99)|(?:8[01]|9\\d)\\d)\\d{6}"],"prefix":"0","transform":""},"FI":{"code":"358","patterns":["1[3-7][1-8]\\d{3,6}|(?:19[1-8]|[23568][1-8]\\d|9(?:00|[1-8]\\d))\\d{2,6}","(?:4[0-8]|50)\\d{4,8}"],"prefix":"0","transform":""},"FJ":{"code":"679","patterns":["603\\d{4}|(?:3[0-6]|6[25-7]|8[58])\\d{5}","(?:[279]\\d|45|5[01568]|8[034679])\\d{5}"],"prefix":"","transform":""},"FK":{"code":"500","patterns":["[2-47]\\d{4}","[56]\\d{4}"],"prefix":"","transform":""},"FM":{"code":"691","patterns":["31(?:00[67]|208|309)\\d\\d|(?:3(?:[2357]0[1-9]|602|804|905)|(?:820|9[2-6]\\d)\\d)\\d{3}","31(?:00[67]|208|309)\\d\\d|(?:3(?:[2357]0[1-9]|602|804|905)|(?:820|9[2-7]\\d)\\d)\\d{3}"],"prefix":"","transform":""},"FO":{"code":"298","patterns":["(?:20|[34]\\d|8[19])\\d{4}","(?:[27][1-9]|5\\d|9[16])\\d{4}","6[0-36]\\d{4}"],"prefix":"(10(?:01|[12]0|88))","transform":""},"FR":{"code":"33","patterns":["(?:26[013-9]|59[1-35-9])\\d{6}|(?:[13]\\d|2[0-57-9]|4[1-9]|5[0-8])\\d{7}","(?:6(?:[0-24-8]\\d|3[0-8]|9[589])|7[3-9]\\d)\\d{6}","9\\d{8}"],"prefix":"0","transform":""},"GA":{"code":"241","patterns":["[01]1\\d{6}","(?:(?:0[2-7]|7[467])\\d|6(?:0[0-4]|10|[256]\\d))\\d{5}|[2-7]\\d{6}"],"prefix":"0(11\\d{6}|60\\d{6}|61\\d{6}|6[256]\\d{6}|7[467]\\d{6})","transform":"$1"},"GB":{"code":"44","patterns":["(?:1(?:1(?:3(?:[0-58]\\d\\d|73[0-5])|4(?:(?:[0-5]\\d|70)\\d|69[7-9])|(?:(?:5[0-26-9]|[78][0-49])\\d|6(?:[0-4]\\d|5[01]))\\d)|(?:2(?:(?:0[024-9]|2[3-9]|3[3-79]|4[1-689]|[58][02-9]|6[0-47-9]|7[013-9]|9\\d)\\d|1(?:[0-7]\\d|8[0-3]))|(?:3(?:0\\d|1[0-8]|[25][02-9]|3[02-579]|[468][0-46-9]|7[1-35-79]|9[2-578])|4(?:0[03-9]|[137]\\d|[28][02-57-9]|4[02-69]|5[0-8]|[69][0-79])|5(?:0[1-35-9]|[16]\\d|2[024-9]|3[015689]|4[02-9]|5[03-9]|7[0-35-9]|8[0-468]|9[0-57-9])|6(?:0[034689]|1\\d|2[0-35689]|[38][013-9]|4[1-467]|5[0-69]|6[13-9]|7[0-8]|9[0-24578])|7(?:0[0246-9]|2\\d|3[0236-8]|4[03-9]|5[0-46-9]|6[013-9]|7[0-35-9]|8[024-9]|9[02-9])|8(?:0[35-9]|2[1-57-9]|3[02-578]|4[0-578]|5[124-9]|6[2-69]|7\\d|8[02-9]|9[02569])|9(?:0[02-589]|[18]\\d|2[02-689]|3[1-57-9]|4[2-9]|5[0-579]|6[2-47-9]|7[0-24578]|9[2-57]))\\d)\\d)|2(?:0[013478]|3[0189]|4[017]|8[0-46-9]|9[0-2])\\d{3})\\d{4}|1(?:2(?:0(?:46[1-4]|87[2-9])|545[1-79]|76(?:2\\d|3[1-8]|6[1-6])|9(?:7(?:2[0-4]|3[2-5])|8(?:2[2-8]|7[0-47-9]|8[3-5])))|3(?:6(?:38[2-5]|47[23])|8(?:47[04-9]|64[0157-9]))|4(?:044[1-7]|20(?:2[23]|8\\d)|6(?:0(?:30|5[2-57]|6[1-8]|7[2-8])|140)|8(?:052|87[1-3]))|5(?:2(?:4(?:3[2-79]|6\\d)|76\\d)|6(?:26[06-9]|686))|6(?:06(?:4\\d|7[4-79])|295[5-7]|35[34]\\d|47(?:24|61)|59(?:5[08]|6[67]|74)|9(?:55[0-4]|77[23]))|7(?:26(?:6[13-9]|7[0-7])|(?:442|688)\\d|50(?:2[0-3]|[3-68]2|76))|8(?:27[56]\\d|37(?:5[2-5]|8[239])|843[2-58])|9(?:0(?:0(?:6[1-8]|85)|52\\d)|3583|4(?:66[1-8]|9(?:2[01]|81))|63(?:23|3[1-4])|9561))\\d{3}","7(?:457[0-57-9]|700[01]|911[028])\\d{5}|7(?:[1-3]\\d\\d|4(?:[0-46-9]\\d|5[0-689])|5(?:0[0-8]|[13-9]\\d|2[0-35-9])|7(?:0[1-9]|[1-7]\\d|8[02-9]|9[0-689])|8(?:[014-9]\\d|[23][0-8])|9(?:[024-9]\\d|1[02-9]|3[0-689]))\\d{6}","56\\d{8}","70\\d{8}"],"prefix":"0|180020","transform":""},"GD":{"code":"1","patterns":["473(?:2(?:3[0-2]|69)|3(?:2[89]|86)|4(?:[06]8|3[5-9]|4[0-4]|5[59]|73|90)|63[68]|7(?:58|84)|800|938)\\d{4}","473(?:4(?:0[2-79]|1[04-9]|2[0-5]|49|5[6-8])|5(?:2[01]|3[3-8])|901)\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"473$1"},"GE":{"code":"995","patterns":["(?:3(?:[256]\\d|4[124-9]|7[0-4])|4(?:1\\d|2[2-7]|3[1-79]|4[2-8]|7[239]|9[1-7]))\\d{6}","5(?:(?:(?:0555|1(?:[17]77|555))[5-9]|757(?:7[7-9]|8[01]))\\d|22252[0-4])\\d\\d|5(?:0(?:0(?:1[09]|70)|505)|1(?:0[01]0|1(?:07|33|51))|2(?:0[02]0|2[25]2)|3(?:0[03]0|3[35]3)|4(?:0[04]0|411)|5222|9000)[0-4]\\d{3}|(?:5(?:0(?:0(?:0\\d|1[125-8]|2[02]|3[0-6]|4[04]|5[05]|77|8[0-58]|9[09])|(?:[14]\\d|77)\\d|22[02]|888)|1(?:1(?:[03][01]|[124]\\d|5[02-6]|7[0-6])|4\\d\\d)|2(?:228|555)|3555|4(?:4(?:[02-9]\\d|14)|555)|5(?:[0157-9]\\d\\d|200|333|4(?:44|55))|6[89]\\d\\d|7(?:(?:[0147-9]\\d|22)\\d|5(?:00|[57]5))|8(?:0(?:[018]\\d|2[0-4])|5(?:55|8[89])|8(?:55|88))|9(?:090|[1-35-9]\\d\\d))|790\\d\\d)\\d{4}","70[67]\\d{6}"],"prefix":"0","transform":""},"GF":{"code":"594","patterns":["(?:59(?:4(?:[02-49]\\d|1[0-5]|5[6-9]|6[0-3]|80)|88\\d)|80[6-9]\\d\\d)\\d{4}","(?:694(?:[0-249]\\d|3[0-8])|7093[0-3])\\d{4}","9(?:(?:396|76\\d)\\d|476[0-6])\\d{4}"],"prefix":"0","transform":""},"GG":{"code":"44","patterns":["1481[25-9]\\d{5}","7(?:(?:781|839)\\d|911[17])\\d{5}","56\\d{8}","70\\d{8}"],"prefix":"([25-9]\\d{5})$|0|180020","transform":"1481$1"},"GH":{"code":"233","patterns":["3(?:181[0-5]|285[0-7]|3810)\\d{4}|3(?:0(?:[237-9]\\d|60)|[167](?:2[0-6]|7\\d|80)|2(?:2[0-5]|7\\d|8[0-4])|3(?:2[0-3]|7\\d|80)|4(?:2[013-9]|3[01]|7\\d|80)|5(?:2[0-7]|7\\d|80)|8(?:2[0-2]|7\\d|80)|9(?:[28]0|7\\d))\\d{5}","(?:2(?:[0346-9]\\d|5[67])|5(?:[03-7]\\d|9[1-9]))\\d{6}"],"prefix":"0","transform":""},"GI":{"code":"350","patterns":["2190[0-2]\\d{3}|2(?:0(?:[02]\\d|3[01])|16[24-9]|2[2-5]\\d)\\d{4}","5251[0-4]\\d{3}|(?:5(?:[146-8]\\d\\d|250)|60(?:1[01]|6\\d))\\d{4}"],"prefix":"","transform":""},"GL":{"code":"299","patterns":["(?:19|3[1-7]|[68][1-9]|70|9\\d)\\d{4}","[245]\\d{5}","3[89]\\d{4}"],"prefix":"","transform":""},"GM":{"code":"220","patterns":["(?:4(?:[23]\\d\\d|4(?:1[024679]|(?:4(?:[237-9]\\d|4[14-9])|8[0-389]\\d)\\d|5(?:5(?:3\\d|4[0-7])|[67]\\d\\d)))|5(?:5(?:3\\d|4[0-7])|6[67]\\d|7(?:1[04]|2[035]|3[58]|48))|8[0-389]\\d\\d)\\d{3}|44[6-9]\\d{4}","(?:(?:[23679]\\d|4[015]|8(?:(?:3[35]|6[68]|99)\\d|7(?:[27]\\d|4[015])))\\d|5(?:[0-489]\\d|56))\\d{4}|8[4-7]\\d{5}"],"prefix":"","transform":""},"GN":{"code":"224","patterns":["3(?:0(?:24|3[12]|4[1-35-7]|5[13]|6[189]|[78]1|9[1478])|1\\d\\d)\\d{4}","6[0-356]\\d{7}","722\\d{6}"],"prefix":"","transform":""},"GP":{"code":"590","patterns":["(?:59(?:0(?:[0-589]\\d|6[0-689]|7[07-9])|87\\d)|80[6-9]\\d\\d)\\d{4}","(?:69(?:0\\d\\d|1(?:2[2-9]|3[0-5]))|7090[0-4])\\d{4}","9(?:(?:39[5-7]|76[018])\\d|475[0-6])\\d{4}"],"prefix":"0","transform":""},"GQ":{"code":"240","patterns":["33[0-24-9]\\d[46]\\d{4}|3(?:33|5\\d)\\d[7-9]\\d{4}","(?:222|55\\d)\\d{6}"],"prefix":"","transform":""},"GR":{"code":"30","patterns":["2(?:1\\d\\d|2(?:2[1-46-9]|[36][1-8]|4[1-7]|5[1-4]|7[1-5]|[89][1-9])|3(?:1\\d|2[1-57]|[35][1-3]|4[13]|7[1-7]|8[124-6]|9[1-79])|4(?:1\\d|2[1-8]|3[1-4]|4[13-5]|6[1-578]|9[1-5])|5(?:1\\d|[29][1-4]|3[1-5]|4[124]|5[1-6])|6(?:1\\d|[269][1-6]|3[1245]|4[1-7]|5[13-9]|7[14]|8[1-5])|7(?:1\\d|2[1-5]|3[1-6]|4[1-7]|5[1-57]|6[135]|9[125-7])|8(?:1\\d|2[1-5]|[34][1-4]|9[1-57]))\\d{6}","68[57-9]\\d{7}|(?:69|94)\\d{8}","70\\d{8}"],"prefix":"","transform":""},"GT":{"code":"502","patterns":["[267][2-9]\\d{6}","(?:[3-5]\\d\\d|80[0-4])\\d{5}"],"prefix":"","transform":""},"GU":{"code":"1","patterns":["671(?:2\\d\\d|3(?:00|3[39]|4[349]|55|6[26])|4(?:00|56|7[1-9]|8[02-9])|5(?:55|6[2-5]|88)|6(?:3[2-578]|4[24-9]|5[34]|78|8[235-9])|7(?:[0479]7|2[0167]|3[45]|8[7-9])|8(?:[2-57-9]8|6[478])|9(?:2[29]|6[79]|7[1279]|8[7-9]|9[16-9]))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"671$1"},"GW":{"code":"245","patterns":["443\\d{6}","9(?:5\\d|6[569]|77)\\d{6}","40\\d{5}"],"prefix":"","transform":""},"GY":{"code":"592","patterns":["(?:2(?:1[6-9]|2[0-35-9]|3[1-4]|5[3-9]|6\\d|7[0-79])|3(?:2[25-9]|3\\d)|4(?:4[0-24]|5[56])|5(?:0[0-6]|1[0-256])|77[1-57])\\d{4}","(?:6\\d\\d|7(?:[0-6]\\d|7[089]|8[016-9]))\\d{4}"],"prefix":"","transform":""},"HK":{"code":"852","patterns":["(?:2(?:[13-9]\\d|2[013-9])\\d|3(?:(?:[1569][0-24-9]|4[0-246-9]|7[0-24-69])\\d|8(?:4[0-8]|[579]\\d|6[0-5]))|58(?:0[1-9]|1[2-9]))\\d{4}","(?:4(?:0(?:6[0-3]|9[3-6])|24[3-6]|44[0-35-9]|6(?:4[0-57-9]|6[0-6])|7(?:4[0-48]|6[0-5]))|5(?:25[3-7]|35[4-8]|73[0-6]|95[0-8])|6(?:26[013-8]|(?:66|78)[0-5])|7(?:0(?:7[1-8]|8[0-8])|10[1-4])|84(?:4[0-2]|5[01]|8[0-35-9])|9(?:29[013-9]|39[014-9]|59[0-467]|899))\\d{4}|(?:4(?:4[0-35-9]|6[0-357-9]|7[0-35])|5(?:[1-59][0-46-9]|6[0-4689]|7[0-246-9])|6(?:0[1-9]|[13-59]\\d|[268][0-57-9]|7[0-79])|70[1-59]|84[0-39]|9(?:0[1-9]|1[02-9]|[2358][0-8]|[467]\\d))\\d{5}","8(?:1[0-4679]\\d|2(?:[0-36]\\d|7[0-4])|3(?:[034]\\d|2[09]|70))\\d{4}"],"prefix":"","transform":""},"HN":{"code":"504","patterns":["2(?:2(?:0[0-59]|1[1-9]|[23]\\d|4[02-8]|5[57]|6[2458]|7[0135689]|8[01346-9]|9[0-2])|4(?:0[578]|2[3-59]|3[13-9]|4[0-68]|5[1-3589]|80)|5(?:0[2357-9]|1[1-6]|4[03-58]|5\\d|6[014-69]|7[04]|80)|6(?:[056]\\d|17|2[067]|3[047]|4[0-378]|[78][0-8]|9[01])|7(?:0[5-79]|2[01]|58|6[46-9]|7[02-9]|8[034]|91)|8(?:79|8[0-357-9]|9[1-57-9]))\\d{4}","[37-9]\\d{7}"],"prefix":"","transform":""},"HR":{"code":"385","patterns":["1\\d{7}|(?:2[0-3]|3[1-5]|4[02-47-9]|5[1-3])\\d{6,7}","9(?:(?:0[1-9]|[12589]\\d)\\d\\d|7(?:[0679]\\d\\d|5(?:[01]\\d|44|55|77|9[5-79])))\\d{4}|98\\d{6}","7[45]\\d{6}"],"prefix":"0","transform":""},"HT":{"code":"509","patterns":["2(?:2\\d|5[1-5]|81|9[149])\\d{5}","(?:[34]\\d|5[568])\\d{6}","9(?:[67][0-4]|8[0-3589]|9\\d)\\d{5}"],"prefix":"","transform":""},"HU":{"code":"36","patterns":["(?:1\\d|[27][2-9]|3[2-7]|4[24-9]|5[2-79]|6[23689]|8[2-57-9]|9[2-69])\\d{6}","(?:[257]0|3[01])\\d{7}","21\\d{7}"],"prefix":"06","transform":""},"ID":{"code":"62","patterns":["2[124]\\d{7,8}|619\\d{8}|2(?:1(?:14|500)|2\\d{3})\\d{3}|61\\d{5,8}|(?:2(?:[35][1-4]|6[0-8]|7[1-6]|8\\d|9[1-8])|3(?:1|[25][1-8]|3[1-68]|4[1-3]|6[1-3568]|7[0-469]|8\\d)|4(?:0[1-589]|1[01347-9]|2[0-36-8]|3[0-24-68]|43|5[1-378]|6[1-5]|7[134]|8[1245])|5(?:1[1-35-9]|2[25-8]|3[124-9]|4[1-3589]|5[1-46]|6[1-8])|6(?:[25]\\d|3[1-69]|4[1-6])|7(?:02|[125][1-9]|[36]\\d|4[1-8]|7[0-36-9])|9(?:0[12]|1[013-8]|2[0-479]|5[125-8]|6[23679]|7[159]|8[01346]))\\d{5,8}","8[1-35-9]\\d{7,10}"],"prefix":"0","transform":""},"IE":{"code":"353","patterns":["(?:1\\d|21)\\d{6,7}|(?:2[24-9]|4(?:0[24]|5\\d|7)|5(?:0[45]|1\\d|8)|6(?:1\\d|[237-9])|9(?:1\\d|[35-9]))\\d{5}|(?:23|4(?:[1-469]|8\\d)|5[23679]|6[4-6]|7[14]|9[04])\\d{7}","8(?:22|[35-9]\\d)\\d{6}","76\\d{7}","700\\d{6}"],"prefix":"0","transform":""},"IL":{"code":"972","patterns":["153\\d{8,9}|29[1-9]\\d{5}|(?:2[0-8]|[3489]\\d)\\d{6}","55(?:4(?:0[0-4]|10|6[015-9])|57[0-289]|8[06][0-2])\\d{4}|5(?:(?:[0-2][02-9]|[36]\\d|[49][2-9]|8[3-7])\\d|5(?:01|2\\d|3[0-3]|4[3-5]|5[0-25689]|6[6-8]|7[0-267]|8[7-9]|9[1-9]))\\d{5}","7(?:280[01]|38(?:[05]\\d|8[0-358])|8(?:33|55|77|81)\\d)\\d{4}|7(?:18|2[23]|3[237]|47|6[258]|7\\d|82|9[2-9])\\d{6}"],"prefix":"0","transform":""},"IM":{"code":"44","patterns":["1624(?:230|[5-8]\\d\\d)\\d{3}","76245[06]\\d{4}|7(?:4576|[59]24\\d|62(?:0\\d|4[0-4689]))\\d{5}","56\\d{8}","70\\d{8}"],"prefix":"([25-8]\\d{5})$|0|180020","transform":"1624$1"},"IN":{"code":"91","patterns":["(?:2717(?:[2-7]\\d|95)|6828[235-7]\\d)\\d{4}|(?:170[24]|280[13468]|4(?:20[24]|72[2-8])|552[1-7])\\d{6}|(?:271[0-689]|682[0-79]|782[0-6])[2-7]\\d{5}|(?:2(?:[02][2-79]|90)|3(?:23|80)|683|79[1-5])\\d{7}|(?:11|33|4[04]|80)[2-7]\\d{7}|(?:342|674|788)(?:[0189][2-7]|[2-7]\\d)\\d{5}|(?:1(?:2[0-249]|3[0-25]|4[145]|[59][14]|6[014]|7[1257]|8[01346])|2(?:1[257]|3[013]|4[01]|5[0137]|6[0158]|78|8[1568]|9[14])|3(?:26|4[13]|5[34]|6[01489]|7[02-46]|8[159])|4(?:1[36]|2[1-47]|3[15]|5[12]|6[0-26-9]|7[014-9]|8[013-57]|9[014-7])|5(?:1[025]|22|[36][25]|4[28]|[578]1|9[15])|6(?:12|[2-47]1|5[17]|6[13]|80)|7(?:12|2[14]|3[134]|4[47]|5[15]|[67]1)|8(?:16|2[014]|3[126]|6[136]|7[078]|8[34]|91))[2-7]\\d{6}|(?:1(?:2[35-8]|3[346-9]|4[236-9]|[59][0235-9]|6[235-9]|7[34689]|8[257-9])|2(?:1[134689]|3[24-8]|4[2-8]|5[25689]|6[2-4679]|7[3-79]|8[2-479]|9[235-9])|3(?:01|1[79]|2[1245]|4[5-8]|5[125689]|6[235-7]|7[157-9]|8[2-46-8])|4(?:1[14578]|2[5689]|3[2-467]|5[4-7]|6[35]|73|8[2689]|9[2389])|5(?:[16][146-9]|2[14-8]|3[1346]|4[14-69]|5[46]|7[2-4]|8[2-8]|9[246])|6(?:1[1358]|2[2457]|3[2-4]|4[235-7]|5[2-689]|6[24578]|7[235689]|8[14-6])|7(?:1[013-9]|2[0235-9]|3[2679]|4[1-35689]|5[2-46-9]|[67][02-9]|8[013-7]|90)|8(?:1[1357-9]|2[235-8]|3[03-57-9]|4[0-24-9]|5\\d|6[2457-9]|7[1-6]|8[1256]|9[2-4]))\\d[2-7]\\d{5}","(?:6(?:1279|828[01489])|7(?:887[02-9]|9313)|8(?:079[04-9]|(?:84|91)7[02-8]))\\d{5}|(?:160[01]|6(?:(?:12|[2-4]1|5[17]|6[13]|80)[0189]|7(?:1[0189]|86))|7(?:1(?:2[0189]|9[0-5])|3(?:2[5-8]|[34][017-9]|9[016-9])|5(?:[15][017-9]|2[04-9]|9[7-9])|6(?:0[0-47]|1[0-257-9]|2[0-4]|3[19]|5[4589])|70[0289]|88[089])|8(?:0(?:6[67]|7[02-8])|70[017-9]|84[01489]|91[0-289]))\\d{6}|(?:731|8(?:16|2[014]|3[126]|6[136]|7[78]|83))(?:[0189]\\d|7[02-8])\\d{5}|(?:6(?:(?:1[1358]|2[2457]|3[2-4]|4[235-7]|5[2-689]|6[24578])\\d|7(?:[23569]\\d|4[0189]|8[0-57-9])|8(?:[14-6]\\d|2[0-79]))|7(?:1(?:[013-8]\\d|9[6-9])|3(?:2[0-49]|9[2-5])|5(?:2[1-3]|9[0-6])|6(?:0[5689]|2[5-9]|3[02-8]|4\\d|5[0-367])|70[13-7]|881))[0189]\\d{5}|(?:6(?:[09]\\d|1[04679]|2[03689]|3[05-9]|4[0489]|50|6[069]|7[07]|8[7-9])|7(?:[024]\\d|3[05-8]|5[0346-8]|6[6-9]|7[1-9]|8[0-79]|9[06-9])|8(?:0[01589]|1[0-57-9]|2[235-9]|3[03-57-9]|[45]\\d|6[02457-9]|7[1-69]|8[0-25-9]|9[02-9])|9\\d\\d)\\d{7}"],"prefix":"0","transform":""},"IO":{"code":"246","patterns":["37\\d{5}","38\\d{5}"],"prefix":"","transform":""},"IQ":{"code":"964","patterns":["1\\d{7}|(?:2[13-5]|3[02367]|4[023]|5[03]|6[026])\\d{6,7}","7[3-9]\\d{8}"],"prefix":"0","transform":""},"IR":{"code":"98","patterns":["(?:1[137]|2[13-68]|3[1458]|4[145]|5[1468]|6[16]|7[1467]|8[13467])(?:[03-57]\\d{7}|[16]\\d{3}(?:\\d{4})?|[289]\\d{3}(?:\\d(?:\\d{3})?)?)|94(?:000[09]|(?:12\\d|30[0-2])\\d|2(?:[02689]0\\d|121)|4(?:111|40\\d))\\d{4}","9(?:(?:0[0-5]|[13]\\d|2[0-3])\\d\\d|9(?:[0-46]\\d\\d|5(?:10|5\\d)|8(?:[12]\\d|3[0-2]|88)|9(?:[0-359]\\d|69|77|8[7-9])))\\d{5}"],"prefix":"0","transform":""},"IS":{"code":"354","patterns":["(?:4(?:1[0-24-69]|2[0-7]|[37][0-8]|4[0-24589]|5[0-68]|6\\d|8[0-36-8])|5(?:05|[156]\\d|2[02578]|3[0-579]|4[03-7]|7[0-2578]|8[0-35-9]|9[013-689])|872)\\d{4}","(?:38[589]\\d\\d|6(?:1[1-8]|2[0-6]|3[026-9]|4[014679]|5[0159]|6[0-69]|70|8[06-8]|9\\d)|7(?:5[057]|[6-9]\\d)|8(?:2[0-59]|[3-69]\\d|8[238]))\\d{4}","49[0-24-79]\\d{4}"],"prefix":"","transform":""},"IT":{"code":"39","patterns":["0(?:669[0-79]\\d{1,6}|831\\d{2,8})|0(?:1(?:[0159]\\d|[27][1-5]|31|4[1-4]|6[1356]|8[2-57])|2\\d\\d|3(?:[0159]\\d|2[1-4]|3[12]|[48][1-6]|6[2-59]|7[1-7])|4(?:[0159]\\d|[23][1-9]|4[245]|6[1-5]|7[1-4]|81)|5(?:[0159]\\d|2[1-5]|3[2-6]|4[1-79]|6[4-6]|7[1-578]|8[3-8])|6(?:[0-57-9]\\d|6[0-8])|7(?:[0159]\\d|2[12]|3[1-7]|4[2-46]|6[13569]|7[13-6]|8[1-59])|8(?:[0159]\\d|2[3-578]|3[2356]|[6-8][1-5])|9(?:[0159]\\d|[238][1-5]|4[12]|6[1-8]|7[1-6]))\\d{2,7}","3[2-9]\\d{7,8}|(?:31|43)\\d{8}","55\\d{8}","1(?:78\\d|99)\\d{6}"],"prefix":"","transform":""},"JE":{"code":"44","patterns":["1534[0-24-8]\\d{5}","7(?:(?:(?:50|82)9|937)\\d|7(?:00[378]|97\\d))\\d{5}","56\\d{8}","701511\\d{4}"],"prefix":"([0-24-8]\\d{5})$|0|180020","transform":"1534$1"},"JM":{"code":"1","patterns":["8766060\\d{3}|(?:658(?:2(?:[5-8]\\d|9[0-46-9])|[3-9]\\d\\d)|876(?:52[35]|6(?:0[1-3579]|1[0235-9]|[23]\\d|40|5[06]|6[2-589]|7[0-25-9]|8[04]|9[4-9])|7(?:0[2-689]|[1-6]\\d|8[056]|9[45])|9(?:0[1-8]|1[02378]|[2-8]\\d|9[2-468])))\\d{4}","(?:6582(?:[0-4]\\d|95)|876(?:2(?:0[1-9]|[13-9]\\d|2[013-9])|[348]\\d\\d|5(?:0[1-9]|[1-9]\\d)|6(?:4[89]|6[67])|7(?:0[07]|7\\d|8[1-47-9]|9[0-36-9])|9(?:[01]9|9[0579])))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"1","transform":""},"JO":{"code":"962","patterns":["87(?:000|90[01])\\d{3}|(?:2(?:6(?:2[0-35-9]|3[0-578]|4[24-7]|5[0-24-8]|[6-8][023]|9[0-3])|7(?:0[1-79]|10|2[014-7]|3[0-689]|4[019]|5[0-3578]))|32(?:0[1-69]|1[1-35-7]|2[024-7]|3\\d|4[0-3]|[5-7][023])|53(?:0[0-3]|[13][023]|2[0-59]|49|5[0-35-9]|6[15]|7[45]|8[1-6]|9[0-36-9])|6(?:2(?:[05]0|22)|3(?:00|33)|4(?:0[0-25]|1[2-7]|2[0569]|[38][07-9]|4[025689]|6[0-589]|7\\d|9[0-2])|5(?:[01][056]|2[034]|3[0-57-9]|4[178]|5[0-69]|6[0-35-9]|7[1-379]|8[0-68]|9[0239]))|87(?:20|7[078]|99))\\d{4}","(?:427|7(?:11|[29]\\d|[78][0-25-9]))\\d{6}","70\\d{7}"],"prefix":"0","transform":""},"JP":{"code":"81","patterns":["(?:1(?:1[235-8]|2[3-6]|3[3-9]|4[2-6]|[58][2-8]|6[2-7]|7[2-9]|9[1-9])|(?:2[2-9]|[36][1-9])\\d|4(?:[2-578]\\d|6[02-8]|9[2-59])|5(?:[2-589]\\d|6[1-9]|7[2-8])|7(?:[25-9]\\d|3[4-9]|4[02-9])|8(?:[2679]\\d|3[2-9]|4[5-9]|5[1-9]|8[03-9])|9(?:[2-58]\\d|[679][1-9]))\\d{6}","[6-9]0[1-9]\\d{7}","50[1-9]\\d{7}","60\\d{7}"],"prefix":"(000[2569]\\d{4,6})$|(?:(?:003768)0?)|0","transform":"$1"},"KE":{"code":"254","patterns":["(?:4[245]|5[1-79]|6[01457-9])\\d{5,7}|(?:4[136]|5[08]|62)\\d{7}|(?:[24]0|66)\\d{6,7}","(?:1(?:0[0-8]|[18]\\d|2[014]|3[05-9]|4[0-6])|7\\d\\d)\\d{6}"],"prefix":"0","transform":""},"KG":{"code":"996","patterns":["312(?:5[0-79]\\d|9(?:[0-689]\\d|7[0-24-9]))\\d{3}|(?:3(?:1(?:2[0-46-8]|3[1-9]|47|[56]\\d)|2(?:22|3[0-479]|6[0-7])|4(?:22|5[6-9]|6\\d)|5(?:22|3[4-7]|59|6\\d)|6(?:22|5[35-7]|6\\d)|7(?:22|3[468]|4[1-9]|59|[67]\\d)|9(?:22|4[1-8]|6\\d))|6(?:09|12|2[2-4])\\d)\\d{5}","312(?:58\\d|973)\\d{3}|(?:2(?:0[0-35]|2\\d)|5[0-24-7]\\d|600|7(?:[07]\\d|55)|88[08]|9(?:12|9[05-9]))\\d{6}"],"prefix":"0","transform":""},"KH":{"code":"855","patterns":["23(?:4(?:[2-4]|[56]\\d)|[568]\\d\\d)\\d{4}|23[236-9]\\d{5}|(?:2[4-6]|3[2-6]|4[2-4]|[5-7][2-5])(?:(?:[237-9]|4[56]|5\\d)\\d{5}|6\\d{5,6})","(?:(?:1[28]|3[18]|9[67])\\d|6[016-9]|7(?:[07-9]|[16]\\d)|8(?:[013-79]|8\\d))\\d{6}|(?:1\\d|9[0-57-9])\\d{6}|(?:2[3-6]|3[2-6]|4[2-4]|[5-7][2-5])48\\d{5}"],"prefix":"0","transform":""},"KI":{"code":"686","patterns":["(?:[24]\\d|3[1-9]|50|65(?:02[12]|12[56]|22[89]|[3-5]00)|7(?:27\\d\\d|3100|5(?:02[12]|12[56]|22[89]|[34](?:00|81)|500))|8[0-5])\\d{3}","(?:6200[01]|7(?:310[1-9]|5(?:02[03-9]|12[0-47-9]|22[0-7]|[34](?:0[1-9]|8[02-9])|50[1-9])))\\d{3}|(?:63\\d\\d|7(?:(?:[0146-9]\\d|2[0-689])\\d|3(?:[02-9]\\d|1[1-9])|5(?:[0-2][013-9]|[34][1-79]|5[1-9]|[6-9]\\d)))\\d{4}","30(?:0[01]\\d\\d|12(?:11|20))\\d\\d"],"prefix":"0","transform":""},"KM":{"code":"269","patterns":["7[4-7]\\d{5}","[34]\\d{6}"],"prefix":"","transform":""},"KN":{"code":"1","patterns":["869(?:2(?:29|36)|302|4(?:6[015-9]|70)|56[5-7])\\d{4}","869(?:48[89]|55[6-8]|66\\d|76[02-7])\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-7]\\d{6})$|1","transform":"869$1"},"KP":{"code":"850","patterns":["(?:(?:195|2)\\d|3[19]|4[159]|5[37]|6[17]|7[39]|85)\\d{6}","19[1-3]\\d{7}"],"prefix":"0","transform":""},"KR":{"code":"82","patterns":["(?:2|3[1-3]|[46][1-4]|5[1-5])[1-9]\\d{6,7}|(?:3[1-3]|[46][1-4]|5[1-5])1\\d{2,3}","1(?:05(?:[0-8]\\d|9[0-6])|22[13]\\d)\\d{4,5}|1(?:0[0-46-9]|[16-9]\\d|2[013-9])\\d{6,7}","70\\d{8}","50\\d{8,9}"],"prefix":"0(8(?:[1-46-8]|5\\d\\d))?","transform":""},"KW":{"code":"965","patterns":["2(?:[23]\\d\\d|4(?:[1-35-9]\\d|44)|5(?:0[034]|[2-46]\\d|5[1-3]|7[1-7]))\\d{4}","(?:41\\d\\d|5(?:(?:[05]\\d|1[0-7]|6[56])\\d|2(?:22|5[25])|7(?:55|77)|88[58]|999)|6(?:(?:0[034679]|5[015-9]|6\\d)\\d|1(?:00|11|6[16])|2[26]2|3[36]3|4[46]4|7(?:0[013-9]|[67]\\d)|8[68]8|9(?:[069]\\d|3[039]))|9(?:(?:[04679]\\d|8[057-9])\\d|1(?:00|1[01]|99)|2(?:00|2\\d)|3(?:00|3[03])|5(?:00|5\\d)))\\d{4}"],"prefix":"","transform":""},"KY":{"code":"1","patterns":["345(?:2(?:22|3[23]|44|66)|333|444|6(?:23|38|40)|7(?:30|4[35-79]|6[6-9]|77)|8(?:00|1[45]|4[89]|88)|9(?:14|4[035-9]))\\d{4}","345(?:32[1-9]|4(?:1[2-6]|2[0-4])|5(?:1[67]|2[5-79]|4[6-9]|50|76)|649|82[56]|9(?:1[679]|2[2-9]|3[06-9]|90))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"345$1"},"KZ":{"code":"7","patterns":["7(?:1(?:0(?:[23]\\d|4[0-3]|59|63)|1(?:[23]\\d|4[0-79]|59)|2(?:[23]\\d|59)|3(?:2\\d|3[0-79]|4[0-35-9]|59)|4(?:[24]\\d|3[013-9]|5[1-9]|97)|5(?:2\\d|3[1-9]|4[0-7]|59)|6(?:[2-4]\\d|5[19]|61)|72\\d|8(?:[27]\\d|3[1-46-9]|4[0-5]|59))|2(?:1(?:[23]\\d|4[46-9]|5[3469])|2(?:2\\d|3[0679]|46|5[12679])|3(?:[2-4]\\d|5[139])|4(?:2\\d|3[1-35-9]|59)|5(?:[23]\\d|4[0-8]|59|61)|6(?:2\\d|3[1-9]|4[0-4]|59)|7(?:[2379]\\d|40|5[279])|8(?:[23]\\d|4[0-3]|59)|9(?:2\\d|3[124578]|59)))\\d{5}","7(?:0[0-25-8]|47|6[0-4]|7[15-8]|85)\\d{7}","751\\d{7}","808\\d{7}"],"prefix":"8","transform":""},"LA":{"code":"856","patterns":["(?:2[13]|[35-7][14]|41|8[1468])\\d{6}","208[78]\\d{6}|(?:20[23579]|30)\\d{7}"],"prefix":"0","transform":""},"LB":{"code":"961","patterns":["7(?:62|8[0-6]|9[04-9])\\d{4}|(?:[14-69]\\d|2(?:[14-69]\\d|[78][1-9])|7[2-57]|8[02-9])\\d{5}","(?:(?:3|81)\\d|7(?:[01]\\d|6[013-9]|8[7-9]|9[0-4]))\\d{5}"],"prefix":"0","transform":""},"LC":{"code":"1","patterns":["758(?:234|4(?:30|5\\d|6[2-9]|8[0-2])|57[0-2]|(?:63|75)8)\\d{4}","758(?:28[4-7]|384|4(?:6[01]|8[4-9])|5(?:1[89]|20|84)|7(?:1[2-9]|2\\d|3[0-3])|812)\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-8]\\d{6})$|1","transform":"758$1"},"LI":{"code":"423","patterns":["(?:2(?:01|1[27]|2[024]|3\\d|6[02-578]|9[06])|3(?:[24]0|33|7[0135-7]|8[048]|9[0269]))\\d{4}","(?:6(?:(?:4[5-9]|5\\d)\\d|6(?:[024-68]\\d|1[01]|3[7-9]|7[02]))\\d|7(?:[37-9]\\d|42|56))\\d{4}"],"prefix":"(1001)|0","transform":""},"LK":{"code":"94","patterns":["(?:12[2-9]|602|8[12]\\d|9(?:1\\d|22|9[245]))\\d{6}|(?:11|2[13-7]|3[1-8]|4[157]|5[12457]|6[35-7])[2-57]\\d{6}","7(?:[0-25-8]\\d|4[0-4])\\d{6}"],"prefix":"0","transform":""},"LR":{"code":"231","patterns":["2\\d{7}","(?:(?:(?:22|33)0|555|7(?:6[01]|7\\d)|88\\d)\\d|4(?:240|[67]))\\d{5}|[56]\\d{6}"],"prefix":"0","transform":""},"LS":{"code":"266","patterns":["2\\d{7}","[56]\\d{7}"],"prefix":"","transform":""},"LT":{"code":"370","patterns":["(?:3[1478]|4[124-6]|52)\\d{6}","6\\d{7}","[89]01\\d{5}","70[05]\\d{5}"],"prefix":"[08]","transform":""},"LU":{"code":"352","patterns":["(?:35[013-9]|80[2-9]|90[89])\\d{1,8}|(?:2[2-9]|3[0-46-9]|[457]\\d|8[13-9]|9[2-579])\\d{2,9}","6(?:[26][18]|5[1568]|7[189]|81|9[128])\\d{6}","20(?:1\\d{5}|[2-689]\\d{1,7})"],"prefix":"(15(?:0[06]|1[12]|[35]5|4[04]|6[26]|77|88|99)\\d)","transform":""},"LV":{"code":"371","patterns":["6\\d{7}","2333[0-8]\\d{3}|2(?:[0-24-9]\\d\\d|3(?:0[07]|[14-9]\\d|2[02-9]|3[0-24-9]))\\d{4}"],"prefix":"","transform":""},"LY":{"code":"218","patterns":["(?:2(?:0[56]|[1-6]\\d|7[124579]|8[124])|3(?:1\\d|2[2356])|4(?:[17]\\d|2[1-357]|5[2-4]|8[124])|5(?:[1347]\\d|2[1-469]|5[13-5]|8[1-4])|6(?:[1-479]\\d|5[2-57]|8[1-5])|7(?:[13]\\d|2[13-79])|8(?:[124]\\d|5[124]|84))\\d{6}","9[1-6]\\d{7}"],"prefix":"0","transform":""},"MA":{"code":"212","patterns":["5(?:(?:18|4[0679]|5[03])\\d|2(?:[0-25-79]\\d|3[1-578]|4[02-46-8]|8[0235-9])|3(?:[0-47]\\d|5[02-9]|6[02-8]|8[014-9]|9[3-9]))\\d{5}","(?:6(?:[0-79]\\d|8[0-247-9])|7(?:[016-8]\\d|2[0-8]|3[01]|5[0-5]))\\d{6}","(?:592(?:4[0-2]|93)|80[89]\\d\\d)\\d{4}"],"prefix":"0","transform":""},"MC":{"code":"377","patterns":["(?:870|9[2-47-9]\\d)\\d{5}","4(?:[46]\\d|5[1-9])\\d{5}|(?:3|[67]\\d)\\d{7}"],"prefix":"0","transform":""},"MD":{"code":"373","patterns":["(?:(?:2[1-9]|3[1-79])\\d|5(?:33|5[257]))\\d{5}","562\\d{5}|(?:6\\d|7[16-9])\\d{6}","3[08]\\d{6}"],"prefix":"0","transform":""},"ME":{"code":"382","patterns":["(?:20[2-8]|3(?:[0-2][2-7]|3[24-7])|4(?:0[2-467]|1[2467])|5(?:0[2467]|1[24-7]|2[2-467]))\\d{5}","6(?:[07-9]\\d|3[024]|6[0-25])\\d{5}","78[1-49]\\d{5}"],"prefix":"0","transform":""},"MF":{"code":"590","patterns":["(?:59(?:0(?:[0-589]\\d|6[0-689]|7[07-9])|87\\d)|80[6-9]\\d\\d)\\d{4}","(?:69(?:0\\d\\d|1(?:2[2-9]|3[0-5]))|7090[0-4])\\d{4}","9(?:(?:39[5-7]|76[018])\\d|475[0-6])\\d{4}"],"prefix":"0","transform":""},"MG":{"code":"261","patterns":["2072[29]\\d{4}|20(?:2\\d|4[47]|5[3467]|6[279]|7[356]|8[268]|9[2457])\\d{5}","3[2-9]\\d{7}","22\\d{7}"],"prefix":"([24-9]\\d{6})$|0","transform":"20$1"},"MH":{"code":"692","patterns":["(?:247|528|625)\\d{4}","(?:(?:23|54)5|329|45[35-8])\\d{4}","635\\d{4}"],"prefix":"1","transform":""},"MK":{"code":"389","patterns":["(?:(?:2(?:62|77)0|3444)\\d|4[56]440)\\d{3}|(?:34|4[357])700\\d{3}|(?:2(?:[0-3]\\d|5[0-578]|6[01]|82)|3(?:1[3-68]|[23][2-68]|4[23568])|4(?:[23][2-68]|4[3-68]|5[2568]|6[25-8]|7[24-68]|8[4-68]))\\d{5}","7(?:3555|(?:474|9[019]7)7)\\d{3}|7(?:[0-25-8]\\d\\d|3(?:[1-478]\\d|6[01])|4(?:2\\d|60|7[01578])|9(?:[2-4]\\d|5[01]|7[015]))\\d{4}"],"prefix":"0","transform":""},"ML":{"code":"223","patterns":["2(?:07[0-8]|12[67])\\d{4}|(?:2(?:02|1[4-689])|4(?:0[0-4]|4[1-69]))\\d{5}","2(?:0(?:01|79)|17\\d)\\d{4}|(?:5[0-3]|[679]\\d|8[2-59])\\d{6}"],"prefix":"","transform":""},"MM":{"code":"95","patterns":["(?:1(?:(?:12|[28]\\d|3[56]|7[3-6]|9[0-6])\\d|4(?:2[29]|7[0-2]|83)|6)|2(?:2(?:00|8[34])|4(?:0\\d|22|7[0-2]|83)|51\\d\\d)|4(?:2(?:2\\d\\d|48[013])|3(?:20\\d|4(?:70|83)|56)|420\\d|5(?:2\\d|470))|6(?:0(?:[23]|88\\d)|(?:124|[56]2\\d)\\d|2472|3(?:20\\d|470)|4(?:2[04]\\d|472)|7(?:3\\d\\d|4[67]0|8(?:[01459]\\d|8))))\\d{4}|5(?:2(?:2\\d{5,6}|47[02]\\d{4})|(?:3472|4(?:2(?:1|86)|470)|522\\d|6(?:20\\d|483)|7(?:20\\d|48[01])|8(?:20\\d|47[02])|9(?:20\\d|470))\\d{4})|7(?:(?:0470|4(?:25\\d|470)|5(?:202|470|96\\d))\\d{4}|1(?:20\\d{4,5}|4(?:70|83)\\d{4}))|8(?:1(?:2\\d{5,6}|4(?:10|7[01]\\d)\\d{3})|2(?:2\\d{5,6}|(?:320|490\\d)\\d{3})|(?:3(?:2\\d\\d|470)|4[24-7]|5(?:(?:2\\d|51)\\d|4(?:[1-35-9]\\d|4[0-57-9]))|6[23])\\d{4})|(?:1[2-6]\\d|4(?:2[24-8]|3[2-7]|[46][2-6]|5[3-5])|5(?:[27][2-8]|3[2-68]|4[24-8]|5[23]|6[2-4]|8[24-7]|9[2-7])|6(?:[19]20|42[03-6]|(?:52|7[45])\\d)|7(?:[04][24-8]|[15][2-7]|22|3[2-4])|8(?:1[2-689]|2[2-8]|(?:[35]2|64)\\d))\\d{4}|25\\d{5,6}|(?:2[2-9]|6(?:1[2356]|[24][2-6]|3[24-6]|5[2-4]|6[2-8]|7[235-7]|8[245]|9[24])|8(?:3[24]|5[245]))\\d{4}","(?:17[01]|9(?:2(?:[0-4]|[56]\\d\\d)|(?:3(?:[0-36]|4\\d)|(?:6\\d|8[89]|9[4-8])\\d|7(?:3|40|[5-9]\\d))\\d|4(?:(?:[0245]\\d|[1379])\\d|88)|5[0-6])\\d)\\d{4}|9[69]1\\d{6}|9(?:[68]\\d|9[089])\\d{5}","1333\\d{4}"],"prefix":"0","transform":""},"MN":{"code":"976","patterns":["[12](?:2[1-3]|(?:3[2-8]|4[2-68]|5[1-4689])\\d)\\d{5,6}|7(?:0(?:[0-5]\\d|7[078]|80)|128)\\d{4}|[12]27\\d{6}|(?:11|2[16]|5[368])\\d{6}","(?:87[01]|92[0139])\\d{5}|(?:5[05]|6[069]|7[28]|8[0135689]|9[013-9])\\d{6}","712[0-79]\\d{4}|7(?:1[013-9]|[5-79]\\d)\\d{5}"],"prefix":"0","transform":""},"MO":{"code":"853","patterns":["(?:28[2-9]|8(?:11|[2-57-9]\\d))\\d{5}","6800[0-79]\\d{3}|6(?:[235]\\d\\d|6(?:0[0-5]|[1-9]\\d)|8(?:0[1-9]|[14-8]\\d|2[5-9]|[39][0-4]))\\d{4}"],"prefix":"","transform":""},"MP":{"code":"1","patterns":["670(?:2(?:3[3-7]|56|8[4-8])|32[1-38]|4(?:33|8[348])|5(?:32|55|88)|6(?:64|70|82)|78[3589]|8[3-9]8|989)\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"670$1"},"MQ":{"code":"596","patterns":["(?:59(?:6(?:[03-7]\\d|1[05]|2[7-9]|8[0-39]|9[04-9])|89\\d)|80[6-9]\\d\\d|9(?:477[6-9]|767[4589]))\\d{4}","(?:69[67]\\d\\d|7091[0-3])\\d{4}","9(?:397[0-3]|477[0-5]|76(?:6\\d|7[0-367]))\\d{4}"],"prefix":"0","transform":""},"MR":{"code":"222","patterns":["(?:25[08]|35\\d|45[1-7])\\d{5}","(?:[2-4][0-46-9]|77)\\d{6}"],"prefix":"","transform":""},"MS":{"code":"1","patterns":["6644(?:1[0-3]|91)\\d{4}","664(?:3(?:49|9[1-6])|49[2-6])\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([34]\\d{6})$|1","transform":"664$1"},"MT":{"code":"356","patterns":["20(?:3[1-4]|6[059])\\d{4}|2(?:0[19]|[1-357]\\d|60)\\d{5}","(?:7(?:210|[79]\\d\\d)|9(?:[29]\\d\\d|69[67]|8(?:1[1-3]|89|97)))\\d{4}","3550\\d{4}"],"prefix":"","transform":""},"MU":{"code":"230","patterns":["(?:2(?:[0346-8]\\d|1[0-8])|4(?:[013568]\\d|2[0-24-8]|71|90)|54(?:[3-5]\\d|71)|6\\d\\d|8(?:14|3[129]))\\d{4}","5(?:4(?:2[1-389]|7[1-9])|87[15-8])\\d{4}|(?:5(?:2[5-9]|4[3-689]|[57]\\d|8[0-689]|9[0-8])|7(?:0[0-7]|3[013]))\\d{5}","3(?:20|9\\d)\\d{4}"],"prefix":"","transform":""},"MV":{"code":"960","patterns":["(?:3(?:0[0-4]|3[0-59])|6(?:[58][024689]|6[024-68]|7[02468]))\\d{4}","(?:46[46]|[79]\\d\\d)\\d{4}"],"prefix":"","transform":""},"MW":{"code":"265","patterns":["1[2-9]\\d{5}","111\\d{6}|(?:2[12]|31|77|[89][89])\\d{7}"],"prefix":"0","transform":""},"MX":{"code":"52","patterns":["(?:2(?:0[01]|2\\d|3[1-35-8]|4[13-9]|7[1-689]|8[1-578]|9[467])|3(?:1[1-79]|[2458][1-9]|3\\d|7[1-8]|9[1-5])|4(?:1[1-57-9]|[267][1-9]|3[1-8]|[45]\\d|8[1-35-9]|9[2-689])|5(?:[56]\\d|88|9[1-79])|6(?:1[2-68]|[2-4][1-9]|5[1-36-9]|6[0-57-9]|7[1-7]|8[67]|9[4-8])|7(?:[1346][1-9]|[27]\\d|5[13-9]|8[1-69]|9[17])|8(?:1\\d|2[13-689]|3[1-6]|4[124-6]|6[1246-9]|7[0-378]|9[12479])|9(?:1[346-9]|2[1-4]|3[2-46-8]|5[1348]|[69]\\d|7[12]|8[1-8]))\\d{7}","(?:2(?:2\\d|3[1-35-8]|4[13-9]|7[1-689]|8[1-578]|9[467])|3(?:1[1-79]|[2458][1-9]|3\\d|7[1-8]|9[1-5])|4(?:1[1-57-9]|[267][1-9]|3[1-8]|[45]\\d|8[1-35-9]|9[2-689])|5(?:[56]\\d|88|9[1-79])|6(?:1[2-68]|[2-4][1-9]|5[1-36-9]|6[0-57-9]|7[1-7]|8[67]|9[4-8])|7(?:[1346][1-9]|[27]\\d|5[13-9]|8[1-69]|9[17])|8(?:1\\d|2[13-689]|3[1-6]|4[124-6]|6[1246-9]|7[0-378]|9[12479])|9(?:1[346-9]|2[1-4]|3[2-46-8]|5[1348]|[69]\\d|7[12]|8[1-8]))\\d{7}","500\\d{7}"],"prefix":"","transform":""},"MY":{"code":"60","patterns":["427[01]\\d{4}|(?:3(?:2[0-36-9]|3[0-368]|4[0-278]|5[0-24-8]|6[0-467]|7[1246-9]|8\\d|9[0-57])\\d|4(?:2[0-689]|[3-79]\\d|8[1-35689])|5(?:2[0-589]|[3468]\\d|5[0-489]|7[1-9]|9[23])|6(?:2[2-9]|3[1357-9]|[46]\\d|5[0-6]|7[0-35-9]|85|9[015-8])|7(?:[2579]\\d|3[03-68]|4[0-8]|6[5-9]|8[0-35-9])|8(?:[24][2-8]|3[2-5]|5[2-7]|6[2-589]|7[2-578]|[89][2-9])|9(?:0[57]|13|[25-7]\\d|[3489][0-8]))\\d{5}","1(?:(?:1888[689]|4400|8(?:47|8[27])[0-4])\\d{4}|9\\d{7,8})|1(?:0(?:[23568]\\d|4[0-6]|7[016-9]|9[0-8])|1(?:[1-5]\\d\\d|6(?:0[5-9]|[1-9]\\d)|7(?:[0-4]\\d|5[0-79]|6[02-4]|8[02-5]))|(?:[26]\\d|[37][1-9]|4[235-9])\\d|5(?:31|9\\d\\d)|8(?:1[23]|[236]\\d|4[06]|5(?:46|[7-9])|7[016-9]|8[01]|9[0-8]))\\d{5}","15(?:4(?:6[0-4]\\d|8(?:0[125]|[17]\\d|21|3[01]|4[01589]|5[014]|6[02]))|6(?:32[0-6]|78\\d))\\d{4}"],"prefix":"0","transform":""},"MZ":{"code":"258","patterns":["2(?:[1346]\\d|5[0-2]|[78][12]|93)\\d{5}","8[2-9]\\d{7}"],"prefix":"","transform":""},"NA":{"code":"264","patterns":["64426\\d{3}|6(?:1(?:2[2-7]|3[01378]|4[0-4])|254|32[0237]|4(?:27|41|5[25])|52[236-8]|626|7(?:2[2-4]|30))\\d{4,5}|6(?:1(?:(?:0\\d|2[0189]|3[24-69]|4[5-9])\\d|17|69|7[014])|2(?:17|5[0-36-8]|69|70)|3(?:17|2[14-689]|34|6[289]|7[01]|81)|4(?:17|2[0-2]|4[06]|5[0137]|69|7[01])|5(?:17|2[0459]|69|7[01])|6(?:17|25|38|42|69|7[01])|7(?:17|2[569]|3[13]|6[89]|7[01]))\\d{4}","(?:60|8[1245])\\d{7}","8(?:3\\d\\d|86)\\d{5}"],"prefix":"0","transform":""},"NC":{"code":"687","patterns":["(?:2[03-9]|3[0-5]|4[1-7]|88)\\d{4}","(?:[579]\\d|8[0-79])\\d{4}"],"prefix":"","transform":""},"NE":{"code":"227","patterns":["2(?:0(?:20|3[1-8]|4[13-5]|5[14]|6[14578]|7[1-578])|1(?:4[145]|5[14]|6[14-68]|7[169]|88))\\d{4}","(?:23|7[0467]|[89]\\d)\\d{6}"],"prefix":"","transform":""},"NF":{"code":"672","patterns":["(?:1(?:06|17|28|39)|3[0-2]\\d)\\d{3}","(?:14|3[58])\\d{4}"],"prefix":"([0-258]\\d{4})$","transform":"3$1"},"NG":{"code":"234","patterns":["20(?:[1259]\\d|3[013-9]|4[1-8]|6[024-689]|7[1-79]|8[2-9])\\d{6}","(?:702[0-24-9]|819[01])\\d{6}|(?:7(?:0[13-9]|[12]\\d)|8(?:0[1-9]|1[0-8])|9(?:0[1-9]|1[0-6]))\\d{7}"],"prefix":"0","transform":""},"NI":{"code":"505","patterns":["2\\d{7}","(?:5(?:5[0-7]|[78]\\d)|6(?:20|3[035]|4[045]|5[05]|77|8[1-9]|9[059])|(?:7[5-8]|8\\d)\\d)\\d{5}"],"prefix":"","transform":""},"NL":{"code":"31","patterns":["(?:1(?:[035]\\d|1[13-578]|6[124-8]|7[24]|8[0-467])|2(?:[0346]\\d|2[2-46-9]|5[125]|9[479])|3(?:[03568]\\d|1[3-8]|2[01]|4[1-8])|4(?:[0356]\\d|1[1-368]|7[58]|8[15-8]|9[23579])|5(?:[0358]\\d|[19][1-9]|2[1-57-9]|4[13-8]|6[126]|7[0-3578])|7\\d\\d)\\d{6}","(?:6[1-58]|970\\d)\\d{7}","(?:85|91)\\d{7}"],"prefix":"0","transform":""},"NO":{"code":"47","patterns":["(?:2[1-4]|3[1-3578]|5[1-35-7]|6[1-46-9]|7[0-8])\\d{6}","45(?:[0-24-9]\\d|3[0-57-9])\\d{4}|(?:4[016-8]|9\\d)\\d{6}","85[0-5]\\d{5}","880\\d{5}"],"prefix":"","transform":""},"NP":{"code":"977","patterns":["(?:1[0-6]\\d|99[02-6])\\d{5}|(?:2[13-79]|3[135-8]|4[146-9]|5[135-7]|6[13-9]|7[15-9]|8[1-46-9]|9[1-7])[2-6]\\d{5}","9(?:00|6[0-3]|7[0-24-6]|8[0-24-68])\\d{7}"],"prefix":"0","transform":""},"NR":{"code":"674","patterns":["444\\d{4}","(?:222|55[3-9]|666|777|8\\d\\d|999)\\d{4}"],"prefix":"","transform":""},"NU":{"code":"683","patterns":["[47]\\d{3}","(?:[56]|888[1-9])\\d{3}"],"prefix":"","transform":""},"NZ":{"code":"64","patterns":["240\\d{5}|(?:3[2-79]|[49][2-9]|6[235-9]|7[2-57-9])\\d{6}","2(?:[0-27-9]\\d|6)\\d{6,7}|2(?:1\\d|75)\\d{5}","70\\d{7}"],"prefix":"0","transform":""},"OM":{"code":"968","patterns":["2[1-6]\\d{6}","(?:1505|90[1-9]\\d)\\d{4}|(?:7[124-9]|9[1-9])\\d{6}"],"prefix":"","transform":""},"PA":{"code":"507","patterns":["(?:1(?:0\\d|1[0479]|2[37]|3[0137]|4[147]|5[05]|6[058]|7[0167]|8[2358]|9[1389])|2(?:[0235-79]\\d|1[0-7]|4[013-9]|8[02-9])|3(?:[0147-9]\\d|[25][0-5]|33|6[068])|4(?:00|3[0-79]|4\\d|7[0-57-9])|5(?:[01]\\d|2[0-7]|[56]0|79)|7(?:0[09]|2[0-26-8]|3[03]|4[04]|5[05-9]|6[0156]|7[0-24-9]|8[4-9]|90)|8(?:09|2[89]|3\\d|4[0-24-689]|5[014]|8[02])|9(?:0[5-9]|1[0-35-8]|2[036-9]|3[35-79]|40|5[0457-9]|6[05-9]|7[04-9]|8[235-8]|9\\d))\\d{4}","(?:1[16]1|21[89]|6\\d{3}|8(?:1[01]|7[23]))\\d{4}"],"prefix":"","transform":""},"PE":{"code":"51","patterns":["(?:(?:19[02-68]|(?:4[34]|5[14])[0-8]|687)\\d|7(?:173|(?:3[0-8]|55)\\d)|8(?:10[05689]|6(?:0[06-9]|1[6-9]|29)|7(?:0[0569]|[56]0)))\\d{4}|(?:1[0-8]|4[12]|5[236]|6[1-7]|7[246]|8[2-4])\\d{6}","9\\d{8}","80[24]\\d{5}"],"prefix":"0","transform":""},"PF":{"code":"689","patterns":["4(?:0[4-689]|9[4-68])\\d{5}","8[7-9]\\d{6}","499\\d{5}"],"prefix":"","transform":""},"PG":{"code":"675","patterns":["(?:(?:3[0-2]|4[257]|5[34]|9[78])\\d|64[1-9]|85[02-46-9])\\d{4}","(?:7\\d|8[1-58])\\d{6}","2(?:0[0-7]|7[568])\\d{4}"],"prefix":"","transform":""},"PH":{"code":"63","patterns":["(?:(?:2[3-8]|3[2-68]|4[2-9]|5[2-6]|6[2-58]|7[24578])\\d{3}|88(?:22\\d\\d|42))\\d{4}|(?:2|8[2-8]\\d\\d)\\d{5}","(?:8(?:1[37]|9[5-8])|9(?:0[5-9]|1[0-24-9]|[235-7]\\d|4[2-9]|8[135-9]|9[1-9]))\\d{7}"],"prefix":"0","transform":""},"PK":{"code":"92","patterns":["(?:(?:21|42)[2-9]|58[126])\\d{7}|(?:2[25]|4[0146-9]|5[1-35-7]|6[1-8]|7[14]|8[16]|91)[2-9]\\d{6,7}|(?:2(?:3[2358]|4[2-4]|9[2-8])|45[3479]|54[2-467]|60[468]|72[236]|8(?:2[2-689]|3[23578]|4[3478]|5[2356])|9(?:2[2-8]|3[27-9]|4[2-6]|6[3569]|9[25-8]))[2-9]\\d{5,6}","3(?:[0-2479]\\d|3[0-79]|55|64)\\d{7}","122\\d{6}"],"prefix":"0","transform":""},"PL":{"code":"48","patterns":["(?:30|47\\d\\d)\\d{5}|(?:1[2-8]|2[2-69]|3[2-4]|4[1-468]|5[24-689]|6[1-3578]|7[14-7]|8[1-79]|9[145])(?:[02-9]\\d{6}|1(?:[0-8]\\d{5}|9\\d{3}(?:\\d{2})?))","21(?:1[013-5]|2\\d|3[1-9])\\d{5}|(?:45|5[0137]|6[069]|7[2389]|88)\\d{7}","39\\d{7}"],"prefix":"","transform":""},"PM":{"code":"508","patterns":["80[6-9]\\d{6}|(?:[236-9]\\d|4[1-35-9]|5[0-47-9])\\d{4}","708(?:4[0-5]|5[0-6])\\d{4}|(?:[236-9]\\d|4[02-489]|5[02-9])\\d{4}"],"prefix":"0","transform":""},"PR":{"code":"1","patterns":["(?:787|939)[2-9]\\d{6}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"1","transform":""},"PS":{"code":"970","patterns":["(?:22[2-47-9]|42[45]|82[014-68]|92[3569])\\d{5}","5[69]\\d{7}"],"prefix":"0","transform":""},"PT":{"code":"351","patterns":["2(?:[12]\\d|3[1-689]|4[1-59]|[57][1-9]|6[1-35689]|8[1-69]|9[1256])\\d{6}","6(?:[06]92(?:30|9\\d)|[35]92(?:[049]\\d|3[034]))\\d{3}|(?:(?:16|6[0356])93|9(?:[1-36]\\d\\d|480))\\d{5}","30\\d{7}","884[0-4689]\\d{5}"],"prefix":"","transform":""},"PW":{"code":"680","patterns":["(?:2(?:55|77)|345|488|5(?:35|44|87)|6(?:22|54|79)|7(?:33|47)|8(?:24|55|76)|900)\\d{4}","(?:(?:46|83)[0-5]|(?:6[2-4689]|78)0)\\d{4}|(?:45|77|88)\\d{5}"],"prefix":"","transform":""},"PY":{"code":"595","patterns":["(?:3[289]|4[246-8]|61|7[1-3]|8[1-36])\\d{5,7}|(?:2(?:[14-68]\\d|2[4-68]|7[15]|9[1-5])|3(?:18|3[167]|4[2357]|51|[67]\\d)|4(?:1\\d|3[12]|5[13]|9[1-47])|5(?:[1-4]\\d|5[02-4])|6(?:3[1-3]|44|7[1-8])|7(?:4[0-4]|5\\d|6[1-578]|75|8[0-8])|858)\\d{5,6}","9881\\d{5}|9(?:51|6[129]|7[1-6]|8[1-7]|9[1-5])\\d{6}","8700[0-4]\\d{4}"],"prefix":"0","transform":""},"QA":{"code":"974","patterns":["4(?:(?:[014]\\d\\d|999)\\d|2022)\\d{3}","[35-7]\\d{7}"],"prefix":"","transform":""},"RE":{"code":"262","patterns":["2631[0-6]\\d{4}|26(?:2\\d|30|88)\\d{5}","(?:69(?:2\\d\\d|3(?:[06][0-6]|1[0-3]|2[0-2]|3[0-39]|4\\d|5[0-5]|7[0-37]|8[0-8]|9[0-479]))|7092[0-3])\\d{4}","9(?:399[0-3]|479[0-6]|76(?:2[278]|3[0-37]))\\d{4}"],"prefix":"0","transform":""},"RO":{"code":"40","patterns":["[23][13-6]\\d{7}|(?:2(?:19\\d|[3-6]\\d9)|31\\d\\d)\\d\\d","7020\\d{5}|7(?:0[013-9]|1[0-3]|[2-7]\\d|8[03-8]|9[0-39])\\d{6}"],"prefix":"0","transform":""},"RS":{"code":"381","patterns":["(?:11[1-9]\\d|(?:2[389]|39)(?:0[2-9]|[2-9]\\d))\\d{3,8}|(?:1[02-9]|2[0-24-7]|3[0-8])[2-9]\\d{4,9}","6(?:[0-689]|7\\d)\\d{6,7}"],"prefix":"0","transform":""},"RU":{"code":"7","patterns":["(?:3(?:0[12]|36|4[1-35-79]|5[1-3]|65|8[1-58]|9[0145])|4(?:01|1[1356]|2[13467]|7[1-5]|8[1-7]|9[1-689])|8(?:1[1-8]|2[01]|3[13-6]|4[0-8]|5[15-7]|6[0-35-79]|7[1-37-9]))\\d{7}","9\\d{9}","808\\d{7}"],"prefix":"8","transform":""},"RW":{"code":"250","patterns":["(?:06|2[23568]\\d)\\d{6}","7[237-9]\\d{7}"],"prefix":"0","transform":""},"SA":{"code":"966","patterns":["1(?:1\\d|2[24-8]|3[35-8]|4[3-68]|6[2-5]|7[235-7])\\d{6}","579[0-8]\\d{5}|5(?:[013-689]\\d|7[0-8])\\d{6}"],"prefix":"0","transform":""},"SB":{"code":"677","patterns":["(?:1[4-79]|[23]\\d|4[0-2]|5[03]|6[0-37])\\d{3}","(?:48|99[0-8]\\d)\\d{3}|(?:6[89]|7[1-9]|8[4-9]|9[0-8])\\d{5}","5[12]\\d{3}"],"prefix":"","transform":""},"SC":{"code":"248","patterns":["4[2-46]\\d{5}","2[125-8]\\d{5}","971\\d{4}|(?:64|95)\\d{5}"],"prefix":"","transform":""},"SD":{"code":"249","patterns":["1(?:5\\d|8[35-7])\\d{6}","(?:1[0-2]|9[0-3569])\\d{7}"],"prefix":"0","transform":""},"SE":{"code":"46","patterns":["(?:(?:[12][136]|3[356]|4[0246]|6[03]|8\\d)\\d|90[1-9])\\d{4,6}|(?:1(?:2[0-35]|4[0-4]|5[0-25-9]|7[13-6]|[89]\\d)|2(?:2[0-7]|4[0136-8]|5[0138]|7[018]|8[01]|9[0-57])|3(?:0[0-4]|1\\d|2[0-25]|4[056]|7[0-2]|8[0-3]|9[023])|4(?:1[013-8]|3[0135]|5[14-79]|7[0-246-9]|8[0156]|9[0-689])|5(?:0[0-6]|[15][0-5]|2[0-68]|3[0-4]|4\\d|6[03-5]|7[013]|8[0-79]|9[01])|6(?:1[1-3]|2[0-4]|4[02-57]|5[0-37]|6[0-3]|7[0-2]|8[0247]|9[0-356])|9(?:1[0-68]|2\\d|3[02-5]|4[0-3]|5[0-4]|[68][01]|7[0135-8]))\\d{5,6}","7[023689]\\d{7}","75[1-8]\\d{6}"],"prefix":"0","transform":""},"SG":{"code":"65","patterns":["662[0-24-9]\\d{4}|6(?:[0-578]\\d|6[013-57-9]|9[0-35-9])\\d{5}","80[1-9]\\d{5}|(?:8[1-9]|9[0-8])\\d{6}","(?:3[12]\\d|666)\\d{5}"],"prefix":"","transform":""},"SH":{"code":"290","patterns":["2(?:[0-57-9]\\d|6[4-9])\\d\\d","[569]\\d{4}","262\\d\\d"],"prefix":"","transform":""},"SI":{"code":"386","patterns":["(?:[1-357][2-8]|4[24-8])\\d{6}","65(?:[178]\\d|5[56]|6[01])\\d{4}|(?:[37][01]|4[013]|51|6[489])\\d{6}","(?:59\\d\\d|8(?:1(?:[67]\\d|8[0-589])|2(?:0\\d|2[0-37-9]|8[0-2489])|3[389]\\d))\\d{4}"],"prefix":"0","transform":""},"SJ":{"code":"47","patterns":["79\\d{6}","45(?:[0-24-9]\\d|3[0-57-9])\\d{4}|(?:4[016-8]|9\\d)\\d{6}","85[0-5]\\d{5}","880\\d{5}"],"prefix":"","transform":""},"SK":{"code":"421","patterns":["(?:2(?:16|[2-9]\\d{3})|(?:(?:[3-5][1-8]\\d|819)\\d|601[1-5])\\d)\\d{4}|(?:2|[3-5][1-8])1[67]\\d{3}|[3-5][1-8]16\\d\\d","909[1-9]\\d{5}|9(?:0[1-8]|1[0-24-9]|4[03-57-9]|5\\d)\\d{6}","6(?:02|5[0-4]|9[0-6])\\d{6}"],"prefix":"0","transform":""},"SL":{"code":"232","patterns":["22[2-4][2-9]\\d{4}","(?:25|3[0-5]|66|7\\d|8[08]|9[09])\\d{6}"],"prefix":"0","transform":""},"SM":{"code":"378","patterns":["0549(?:8[0157-9]|9\\d)\\d{4}","6[16]\\d{6}","5[158]\\d{6}"],"prefix":"([89]\\d{5})$","transform":"0549$1"},"SN":{"code":"221","patterns":["3(?:[026]\\d|3[89])\\d{6}","7(?:[015-9]\\d|21)\\d{6}","(?:39|93)\\d{7}"],"prefix":"","transform":""},"SO":{"code":"252","patterns":["(?:1\\d|2[0-79]|3[0-46-8]|4[0-7]|5[57-9])\\d{5}|(?:[134]\\d|8[125])\\d{4}","(?:(?:15|(?:3[59]|4[89]|6\\d|7[0-35-9]|8[08])\\d|9(?:0\\d|[2-9]))\\d|2(?:4\\d|8))\\d{5}|(?:[67]\\d\\d|904)\\d{5}"],"prefix":"0","transform":""},"SR":{"code":"597","patterns":["(?:2[1-3]|3[0-7]|4\\d|5[2-578])\\d{4}","(?:6[08]|7[1-79]|8[1-9])\\d{5}","(?:56|91\\d)\\d{4}"],"prefix":"","transform":""},"SS":{"code":"211","patterns":["1[89]\\d{7}","(?:12|9[1257-9])\\d{7}"],"prefix":"0","transform":""},"ST":{"code":"239","patterns":["22\\d{5}","900[5-9]\\d{3}|9(?:0[1-9]|[89]\\d)\\d{4}"],"prefix":"","transform":""},"SV":{"code":"503","patterns":["2(?:79(?:0[0347-9]|[1-9]\\d)|89(?:0[024589]|[1-9]\\d))\\d{3}|2(?:[1-69]\\d|[78][0-8])\\d{5}","[5-7]\\d{7}"],"prefix":"","transform":""},"SX":{"code":"1","patterns":["7215(?:4[2-8]|8[39]|9[056])\\d{4}","7215(?:1[02]|2\\d|5[034679]|8[0-24-8])\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"(5\\d{6})$|1","transform":"721$1"},"SY":{"code":"963","patterns":["(?:1(?:[1478]\\d|[2356])|21\\d|3(?:[13]\\d|4)|4[134]|5[1-3])\\d{6}|2[1-5]\\d{6}","(?:50|9[03-689])\\d{7}"],"prefix":"0","transform":""},"SZ":{"code":"268","patterns":["[23][2-5]\\d{6}","7[5-9]\\d{6}","70\\d{6}"],"prefix":"","transform":""},"TA":{"code":"290","patterns":["8\\d{3}"],"prefix":"","transform":""},"TC":{"code":"1","patterns":["649(?:266|712|9(?:4\\d|50))\\d{4}","649(?:2(?:3[129]|4[1-79])|3\\d\\d|4[34][1-3])\\d{4}","649(?:71[01]|966)\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-479]\\d{6})$|1","transform":"649$1"},"TD":{"code":"235","patterns":["22(?:[37-9]0|5[0-5]|6[89])\\d{4}","(?:3[01]|[69]\\d|77|8[5-7])\\d{6}"],"prefix":"","transform":""},"TG":{"code":"228","patterns":["2(?:2[2-7]|3[23]|4[45]|55|6[67]|77)\\d{5}","(?:7[0-389]|9[0-36-9])\\d{6}"],"prefix":"","transform":""},"TH":{"code":"66","patterns":["(?:1[0689]|2\\d|3[2-9]|4[2-5]|5[2-6]|7[3-7])\\d{6}","(?:(?:14|[89]\\d)\\d\\d|6(?:[1-6]\\d\\d|7(?:1[0-8]|2[4-7]|3[1-6])))\\d{5}","6[08]\\d{7}"],"prefix":"0","transform":""},"TJ":{"code":"992","patterns":["(?:3(?:1[3-5]|2[245]|3[12]|4[24-7]|5[25]|72)|4(?:46|74|87))\\d{6}","(?:33[03-9]|4(?:1[18]|4[02-479])|81[1-9])\\d{6}|(?:[09]\\d|1[0-27-9]|2[0-27]|3[08]|40|5[05]|66|7[0157-9]|8[07-9])\\d{7}"],"prefix":"","transform":""},"TK":{"code":"690","patterns":["(?:2[2-4]|[34]\\d)\\d{2,5}","7[2-4]\\d{2,5}"],"prefix":"","transform":""},"TL":{"code":"670","patterns":["(?:2[1-5]|3[1-9]|4[1-4])\\d{5}","7[2-8]\\d{6}","70\\d{5}"],"prefix":"","transform":""},"TM":{"code":"993","patterns":["(?:1(?:2\\d|3[1-9])|2(?:22|4[0-35-8])|3(?:22|4[03-9])|4(?:22|3[128]|4\\d|6[15])|5(?:22|5[7-9]|6[014-689]))\\d{5}","(?:6\\d|7[12])\\d{6}"],"prefix":"8","transform":""},"TN":{"code":"216","patterns":["81200\\d{3}|(?:3[0-2]|7\\d)\\d{6}","3(?:001|[12]40)\\d{4}|(?:(?:[259]\\d|4[0-8])\\d|3(?:1[1-35]|6[0-4]|91))\\d{5}"],"prefix":"","transform":""},"TO":{"code":"676","patterns":["(?:2\\d|3[0-8]|4[0-4]|50|6[09]|7[0-24-69]|8[05])\\d{3}","(?:5(?:4[0-5]|5[4-6])|6(?:[09]\\d|3[02]|8[15-9])|(?:7\\d|8[46-9])\\d|999)\\d{4}","55[0-37-9]\\d{4}"],"prefix":"","transform":""},"TR":{"code":"90","patterns":["(?:2(?:1[26]|[28][2468]|[3-5][268]|[67][246])|3(?:[13][28]|[24-6][2468]|[78][02468]|92)|4(?:[16][246]|[23578][2468]|4[26]))\\d{7}","561(?:011|61\\d)\\d{4}|5(?:7(?:2[4-9]|5[0-3689])|82[2-5])\\d{6}|5(?:[03-5]\\d|1[06]|[27]4|6[24]|9[46])\\d{7}","850\\d{7}","592(?:21[12]|461)\\d{4}"],"prefix":"0","transform":""},"TT":{"code":"1","patterns":["868(?:2(?:01|1[5-9]|[23]\\d|4[0-2])|6(?:0[7-9]|1[02-8]|2[1-9]|[3-69]\\d|7[0-79])|82[124])\\d{4}","868(?:(?:2[5-9]|3\\d)\\d|4(?:3[0-6]|[6-9]\\d)|6(?:20|78|8\\d)|7(?:0[1-9]|1[02-9]|[2-9]\\d))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-46-8]\\d{6})$|1","transform":"868$1"},"TV":{"code":"688","patterns":["2[02-9]\\d{3}","(?:7[01]\\d|90)\\d{4}"],"prefix":"","transform":""},"TW":{"code":"886","patterns":["(?:2[2-8]\\d|370|55[01]|7[1-9])\\d{6}|4(?:(?:0(?:0[1-9]|[2-48]\\d)|1[023]\\d)\\d{4,5}|(?:[239]\\d\\d|4(?:0[56]|12|49))\\d{5})|6(?:[01]\\d{7}|4(?:0[56]|12|24|4[09])\\d{4,5})|8(?:(?:2(?:3\\d|4[0-269]|[578]0|66)|36[24-9]|90\\d\\d)\\d{4}|4(?:0[56]|12|24|4[09])\\d{4,5})|(?:2(?:2(?:0\\d\\d|4(?:0[68]|[249]0|3[0-467]|5[0-25-9]|6[0235689]))|(?:3(?:[09]\\d|1[0-4])|(?:4\\d|5[0-49]|6[0-29]|7[0-5])\\d)\\d)|(?:(?:3[2-9]|5[2-8]|6[0-35-79]|8[7-9])\\d\\d|4(?:2(?:[089]\\d|7[1-9])|(?:3[0-4]|[78]\\d|9[01])\\d))\\d)\\d{3}","(?:40001[0-2]|9[0-8]\\d{4})\\d{3}","7010(?:[0-2679]\\d|3[0-7]|8[0-5])\\d{5}|70\\d{8}","99\\d{7}"],"prefix":"0","transform":""},"TZ":{"code":"255","patterns":["2[2-8]\\d{7}","(?:6[0-35-9]|7\\d)\\d{7}","41\\d{7}"],"prefix":"0","transform":""},"UA":{"code":"380","patterns":["(?:3[1-8]|4[13-8]|5[1-7]|6[12459])\\d{7}","790\\d{6}|(?:39|50|6[36-8]|7[1-357]|9[1-9])\\d{7}","89[1-579]\\d{6}"],"prefix":"0","transform":""},"UG":{"code":"256","patterns":["20(?:(?:24[09]|30[67])\\d|6(?:00[0-2]|30[0-4]))\\d{3}|(?:20(?:[017]\\d|2[5-9]|3[1-4]|5[0-4]|6[15-9])|[34]\\d{3})\\d{5}","7(?:28|34)0\\d{5}|7(?:[014-8]\\d|2[01467]|3[0-267]|9[0-589])\\d{6}"],"prefix":"0","transform":""},"US":{"code":"1","patterns":["983[2-57-9]\\d{6}|(?:2(?:0[1-35-9]|1[02-9]|2[03-57-9]|3[1459]|4[08]|5[1-46]|6[0279]|7[02469]|8[13])|3(?:0[1-57-9]|1[02-9]|2[013-79]|3[0-24679]|4[167]|5[0-3]|6[01349]|8[056])|4(?:0[124-9]|1[02-579]|2[3-5]|3[0245]|4[023578]|58|6[349]|7[02589]|8[04])|5(?:0[1-57-9]|1[0235-8]|20|3[0149]|4[01]|5[179]|6[1-47]|7[0-5]|8[0256])|6(?:0[1-35-9]|1[024-9]|2[03689]|3[016]|4[0156]|5[01679]|6[0-279]|78|8[0-269])|7(?:0[1-46-8]|1[2-9]|2[04-8]|3[0-2478]|4[0378]|5[47]|6[02359]|7[0-59]|8[156])|8(?:0[1-68]|1[02-8]|2[0168]|3[0-2589]|4[03578]|5[046-9]|6[02-5]|7[028])|9(?:0[1346-9]|1[02-9]|2[0589]|3[0146-8]|4[01357-9]|5[12469]|7[0-3589]|8[04-69]))[2-9]\\d{6}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"1","transform":""},"UY":{"code":"598","patterns":["(?:1(?:770|9(?:20|[89]7))|(?:2\\d|4[2-7])\\d\\d)\\d{4}","9[1-9]\\d{6}"],"prefix":"0","transform":""},"UZ":{"code":"998","patterns":["(?:55\\d\\d|6(?:1(?:22|3[124]|4[1-4]|5[1-3578]|64)|2(?:22|3[0-57-9]|41)|5(?:22|3[3-7]|5[024-8])|[69]\\d\\d|7(?:[23]\\d|7[69]))|7(?:[168]\\d\\d|2(?:22|3[13-57-9]|4[1-3579]|5[14])|3(?:2\\d|3[1578]|4[1-35-7]|5[1-57]|61)|4(?:2\\d|3[1-579]|7[1-79])|5(?:22|5[1-9]|6[1457])|9(?:22|5[1-9])))\\d{5}","(?:(?:[25]0|33|8[078]|9[0-57-9])\\d{3}|6(?:1(?:2(?:2[01]|98)|35[0-4]|50\\d|61[23]|7(?:[01][017]|4\\d|55|9[5-9]))|2(?:(?:11|7\\d)\\d|2(?:[12]1|9[01379])|5(?:[126]\\d|3[0-4]))|5(?:19[01]|2(?:27|9[26])|(?:30|59|7\\d)\\d)|6(?:2(?:1[5-9]|2[0367]|38|41|52|60)|(?:3[79]|9[0-3])\\d|4(?:56|83)|7(?:[07]\\d|1[017]|3[07]|4[047]|5[057]|67|8[0178]|9[79]))|7(?:2(?:24|3[237]|4[5-9]|7[15-8])|5(?:7[12]|8[0589])|7(?:0\\d|[39][07])|9(?:0\\d|7[079])))|7(?:[07]\\d{3}|2(?:2(?:2[79]|95)|3(?:2[5-9]|6[0-6])|57\\d|7(?:0\\d|1[17]|2[27]|3[37]|44|5[057]|66|88))|3(?:2(?:1[0-6]|21|3[469]|7[159])|(?:33|9[4-6])\\d|5(?:0[0-4]|5[579]|9\\d)|7(?:[0-3579]\\d|4[0467]|6[67]|8[078]))|4(?:2(?:29|5[0257]|6[0-7]|7[1-57])|5(?:1[0-4]|8\\d|9[5-9])|7(?:0\\d|1[024589]|2[0-27]|3[0137]|[46][07]|5[01]|7[5-9]|9[079])|9(?:7[015-9]|[89]\\d))|5(?:112|2(?:0\\d|2[29]|[49]4)|3[1568]\\d|52[6-9]|7(?:0[01578]|1[017]|[23]7|4[047]|[5-7]\\d|8[78]|9[079]))|9(?:22[128]|3(?:2[0-4]|7\\d)|57[02569]|7(?:2[05-9]|3[37]|4\\d|60|7[2579]|87|9[07]))))\\d{4}"],"prefix":"","transform":""},"VA":{"code":"39","patterns":["06698\\d{1,6}","3[1-9]\\d{8}|3[2-9]\\d{7}","55\\d{8}","1(?:78\\d|99)\\d{6}"],"prefix":"","transform":""},"VC":{"code":"1","patterns":["784(?:266|3(?:6[6-9]|7\\d|8[0-6])|4(?:38|5[0-36-8]|8[0-8])|5(?:55|7[0-2]|93)|638|784)\\d{4}","784(?:4(?:3[0-5]|5[45]|89|9[0-8])|5(?:2[6-9]|3[0-4])|720)\\d{4}","78451[0-2]\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-7]\\d{6})$|1","transform":"784$1"},"VE":{"code":"58","patterns":["(?:2(?:12|3[457-9]|[467]\\d|[58][1-9]|9[1-6])|[4-6]00)\\d{7}","4(?:1[24-8]|2[246])\\d{7}"],"prefix":"0","transform":""},"VG":{"code":"1","patterns":["284(?:229|4(?:22|9[45])|774|8(?:52|6[459]))\\d{4}","284(?:245|3(?:0[0-3]|4[0-7]|68|9[34])|4(?:4[0-6]|68|9[69])|5(?:4[0-7]|68|9[69]))\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-578]\\d{6})$|1","transform":"284$1"},"VI":{"code":"1","patterns":["340(?:2(?:0\\d|10|2[06-8]|4[49]|77)|3(?:32|44)|4(?:2[23]|44|7[34]|89)|5(?:1[34]|55)|6(?:2[56]|4[23]|77|9[023])|7(?:1[2-57-9]|2[57]|7\\d)|884|998)\\d{4}","52(?:3(?:[2-46-9][02-9]\\d|5(?:[02-46-9]\\d|5[0-46-9]))|4(?:[2-478][02-9]\\d|5(?:[034]\\d|2[024-9]|5[0-46-9])|6(?:0[1-9]|[2-9]\\d)|9(?:[05-9]\\d|2[0-5]|49)))\\d{4}|52[34][2-9]1[02-9]\\d{4}|5(?:00|2[125-9]|3[23]|44|66|77|88)[2-9]\\d{6}"],"prefix":"([2-9]\\d{6})$|1","transform":"340$1"},"VN":{"code":"84","patterns":["2(?:0[3-9]|1[0-689]|2[0-25-9]|[38][2-9]|4[2-8]|5[124-9]|6[0-39]|7[0-7]|9[0-4679])\\d{7}","121[0-3]\\d{5}|(?:1[46]0|(?:3\\d|7[06-9])\\d|5(?:[1689]\\d|2[238]|59)|8(?:[1-8]\\d|9[6-9])|9(?:[0-8]\\d|9[013-9]))\\d{6}","672\\d{6}"],"prefix":"0","transform":""},"VU":{"code":"678","patterns":["(?:38[0-8]|48[4-9])\\d\\d|(?:2[02-9]|3[4-7]|88)\\d{3}","(?:[58]\\d|7[0-7])\\d{5}","9(?:0[1-9]|1[01])\\d{4}"],"prefix":"","transform":""},"WF":{"code":"681","patterns":["72\\d{4}","(?:72|8[23])\\d{4}","9[23]\\d{4}"],"prefix":"","transform":""},"WS":{"code":"685","patterns":["6[1-9]\\d{3}|(?:[2-5]|60)\\d{4}","(?:7[1-35-8]|8(?:[3-7]|9\\d{3}))\\d{5}"],"prefix":"","transform":""},"XK":{"code":"383","patterns":["38\\d{6,10}|(?:2[89]|39)(?:0\\d{5,6}|[1-9]\\d{5})","4[3-9]\\d{6}"],"prefix":"0","transform":""},"YE":{"code":"967","patterns":["78[0-7]\\d{4}|17\\d{6}|(?:[12][2-68]|3[2358]|4[2-58]|5[2-6]|6[3-58]|7[24-6])\\d{5}","7[0-378]\\d{7}"],"prefix":"0","transform":""},"YT":{"code":"262","patterns":["26(?:89\\d|9(?:0[0-467]|15|5[0-4]|6\\d|[78]0))\\d{4}","(?:639(?:0[0-79]|1[019]|[267]\\d|3[09]|40|5[05-9]|9[04-79])|7093[5-7])\\d{4}","9(?:(?:39|47)8[01]|769\\d)\\d{4}"],"prefix":"0","transform":""},"ZA":{"code":"27","patterns":["(?:2(?:0330|4302)|52087)0\\d{3}|(?:1[0-8]|2[1-378]|3[1-69]|4\\d|5[1346-8])\\d{7}","(?:1(?:3492[0-25]|4495[0235]|549(?:20|5[01]))|4[34]492[01])\\d{3}|8[1-4]\\d{3,7}|(?:2[27]|47|54)4950\\d{3}|(?:1(?:049[2-4]|9[12]\\d\\d)|(?:50[0-2]|[67]\\d\\d)\\d\\d|8(?:5\\d{3}|7(?:08[67]|158|28[5-9]|310)))\\d{4}|(?:1[6-8]|28|3[2-69]|4[025689]|5[36-8])4920\\d{3}|(?:12|[2-5]1)492\\d{4}","87(?:08[0-589]|15[0-79]|28[0-4]|31[1-9])\\d{4}|87(?:[02][0-79]|1[0-46-9]|3[02-9]|[4-9]\\d)\\d{5}"],"prefix":"0","transform":""},"ZM":{"code":"260","patterns":["21[1-8]\\d{6}","(?:[59][5-8]|7[5-9])\\d{7}","63\\d{7}"],"prefix":"0","transform":""},"ZW":{"code":"263","patterns":["(?:2(?:02[014]|(?:42|9\\d)\\d|[56]20|72[03])|3(?:123|92\\d)|5(?:42\\d|525)|6(?:[16-8]21|52[013])|8(?:[1349]28|523))\\d{5}","7(?:[1278]\\d|3[1-9]|51|9[01])\\d{6}","86(?:1[12]|22|30|44|55|77|8[368])\\d{6}"],"prefix":"0","transform":""}};
const guestPhonePatterns=new Map();
function matchesGuestRegion(national,region){
 const data=guestPhoneMetadata[region];if(!data)return false;
 if(!guestPhonePatterns.has(region))guestPhonePatterns.set(region,data.patterns.map(pattern=>new RegExp('^(?:'+pattern+')$')));
 return guestPhonePatterns.get(region).some(pattern=>pattern.test(national));
}
function guestCountryCodes(){
 return Object.fromEntries(Object.entries(guestPhoneMetadata).map(([key,data])=>[key,data.code]));
}
function guestPhoneInternational(value,region=null){
 if(typeof value!=='string'||value.length>40)return '';
 const full=value.trim().replace(/[ ()-]/g,'');
 if(!/^\+[1-9][0-9]{7,14}$/.test(full))return '';
 const digits=full.slice(1);
 const candidates=region?[region]:Object.keys(guestPhoneMetadata);
 for(const key of candidates){
  const data=guestPhoneMetadata[key];
  if(data&&digits.startsWith(data.code)&&matchesGuestRegion(digits.slice(data.code.length),key))return full;
 }
 return '';
}
function guestPhoneFromCountry(region,value){
 const data=guestPhoneMetadata[region];
 if(!data||typeof value!=='string'||value.length>40)return '';
 let raw=value.trim().replace(/[ ()-]/g,'');
 if(raw.startsWith('+'))return guestPhoneInternational(raw,region);
 if(!/^\d+$/.test(raw))return '';
 let result=guestPhoneInternational('+'+data.code+raw,region);
 if(result)return result;
 if(data.prefix){
  const match=raw.match(new RegExp('^(?:'+data.prefix+')'));
  if(match&&match[0].length){
   const replacement=data.transform&&match.slice(1).some(v=>v!==undefined&&v!=='')?data.transform.replace(/\$(\d+)/g,(_,i)=>match[Number(i)]||''):'';
   result=guestPhoneInternational('+'+data.code+replacement+raw.slice(match[0].length),region);
   if(result)return result;
  }
 }
 // Also allow users who paste the full international digits without a plus.
 return guestPhoneInternational('+'+raw,region);
}

 // Guest access is a separate, ephemeral identity choice inside existing step 2.
 let guestMode=false,guestDraft=null,guestCaptcha='',guestWidget=null,guestBusy=false,guestRevision=0,guestIdentityHint=null;
 const guestCodes=guestCountryCodes(),guestOriginalNoValidate=form.noValidate;
 function guestNumber(country,value){return guestPhoneFromCountry(country,value);}
 function guestNode(tag,id,cls,txt){
  const el=document.createElement(tag);if(id)el.id=id;if(cls)el.className=cls;if(txt)el.textContent=txt;return el;
 }
 function guestReset(remove=true){
  guestRevision++;guestMode=false;guestDraft=null;guestCaptcha='';guestBusy=false;form.noValidate=guestOriginalNoValidate;
  try{if(guestWidget!==null)window.turnstile?.remove(guestWidget)}catch{}
  guestWidget=null;if(remove){$('via-guest-panel')?.remove();$('via-access-choice')?.remove();}
  if(guestIdentityHint){guestIdentityHint.node.hidden=guestIdentityHint.wasHidden;guestIdentityHint=null;}
 }
 function guestCaptchaLoad(){
  if(!guestMode||guestWidget!==null||!window.VIA_CONFIG?.turnstileSiteKey)return;
  const revision=guestRevision;
  const render=()=>{
   if(revision!==guestRevision||!guestMode||guestWidget!==null||!$('via-guest-turnstile')||!window.turnstile)return;
   try{guestWidget=window.turnstile.render('#via-guest-turnstile',{language:ViaLanguage.code,
    sitekey:window.VIA_CONFIG.turnstileSiteKey,action:'guest_request',size:$('via-guest-turnstile').clientWidth>=300?'flexible':'compact',
    callback:t=>{if(guestMode&&revision===guestRevision)guestCaptcha=t;},
    'expired-callback':()=>{if(revision===guestRevision)guestCaptcha='';},
    'error-callback':()=>{if(revision===guestRevision)guestCaptcha='';}
   });}catch{guestCaptcha='';}
  };
  if(window.turnstile){render();return;}
  const existing=$('via-turnstile-lib');
  if(existing){existing.addEventListener('load',render,{once:true});return;}
  const script=guestNode('script','via-turnstile-lib');script.src='https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
  script.async=true;script.addEventListener('load',render,{once:true});document.head.appendChild(script);
 }
 function guestRefreshCaptcha(){
  guestCaptcha='';try{if(guestWidget!==null)window.turnstile?.reset(guestWidget);else guestCaptchaLoad();}catch{}
 }
 function guestRegistered(){
  guestReset();draftMode='trip';$('verify-and-book').disabled=false;delete $('verify-and-book').dataset.originalMarkup;remembered();changeStep(2);loadCaptcha();
 }
 function showGuestContact(){
  if(hasSession()||current()||S.isDemo()||!$('phone-first')?.parentNode)return false;
  $('via-access-choice')?.remove();
  guestMode=true;draftMode='guest_contact';form.noValidate=true;
  hidden('known-customer',true);hidden('phone-first',true);hidden('return-form',true);hidden('new-account',true);hidden('turnstile-box',true);
  $('identity-heading').textContent='Viajá como invitado';
  $('identity-description').textContent='Dejanos un contacto para enviarte tu cotización. Sin crear una cuenta.';
  let panel=$('via-guest-panel');
  if(!panel){
   const original=$('phone-first'),originalPhone=$('account-phone');
   const originalLabel=original.querySelector('label[for="account-phone"]')||originalPhone?.closest('label')||original.querySelector('label');
   const copyStyle=(target,source,properties)=>{
    if(!source)return;
    const computed=getComputedStyle(source);
    for(const key of properties){const value=computed.getPropertyValue(key);if(value)target.style.setProperty(key,value);}
   };
   panel=guestNode('div','via-guest-panel',original.className);
   panel.classList.remove('hidden');panel.style.display='block';panel.style.boxSizing='border-box';
   Object.assign(panel.style,{padding:'14px',border:'1px solid #cbded7',borderRadius:'23px',background:'radial-gradient(ellipse at 100% 0%,#e1f3ec 0%,transparent 45%),linear-gradient(150deg,#fff 0%,#f8fcfa 100%)',boxShadow:'0 8px 25px #164b4010',margin:'12px 0 8px'});
   const intro=guestNode('div',null,null);
   Object.assign(intro.style,{display:'flex',alignItems:'center',gap:'10px',padding:'0 0 12px',borderBottom:'1px solid #d9e7e1',marginBottom:'12px'});
   const mark=guestNode('span',null,null,'01');Object.assign(mark.style,{display:'grid',placeItems:'center',width:'38px',height:'38px',flexShrink:'0',borderRadius:'12px',background:'linear-gradient(145deg,#d9f0e5,#a9d8c7)',color:'#165f50',fontWeight:'800',fontSize:'13px'});
   const introText=guestNode('div');const introTitle=guestNode('strong',null,null,'Tu contacto');const introHelp=guestNode('div',null,null,'Solo para coordinar este traslado.');
   Object.assign(introTitle.style,{fontSize:'15px',color:'#184c40'});Object.assign(introHelp.style,{fontSize:'12px',lineHeight:'1.35',color:'#5b756e',marginTop:'3px'});introText.append(introTitle,introHelp);intro.append(mark,introText);panel.append(intro);
   const controlStyle=control=>{
    copyStyle(control,originalPhone,['background-color','border','border-radius','padding','font-size','font-family','color','box-shadow','min-height','height']);
    Object.assign(control.style,{display:'block',width:'100%',minWidth:'0',boxSizing:'border-box'});
    Object.assign(control.style,{height:'48px',minHeight:'48px',padding:'0 12px',background:'#fff',backgroundImage:'linear-gradient(180deg,#fff,#f8fbfa)',border:'1px solid #c9dcd5',borderRadius:'13px',fontSize:'16px',color:'#24473f',boxShadow:'inset 0 1px 3px #143c3410'});
   };
   const field=(label,id,control)=>{
    const wrap=guestNode('div',null,'via-guest-field');wrap.style.marginBottom='10px';
    const title=guestNode('label',null,originalLabel?.className||'',label);title.htmlFor=id;
    copyStyle(title,originalLabel,['color','font-family','font-size','font-weight','letter-spacing','text-transform','line-height']);
    Object.assign(title.style,{display:'block',marginBottom:'6px',textTransform:'uppercase',fontWeight:'600',letterSpacing:'.06em',fontSize:'11px',color:'#55716a'});
    wrap.append(title,control);panel.append(wrap);return wrap;
   };
   const name=guestNode('input','via-guest-name',originalPhone?.className||'');name.type='text';name.autocomplete='name';name.maxLength=100;name.placeholder='Nombre y apellido';controlStyle(name);
   field('Nombre y apellido','via-guest-name',name);
   const country=guestNode('select','via-guest-country',originalPhone?.className||'');country.setAttribute('aria-label','País y prefijo telefónico');country.autocomplete='tel-country-code';controlStyle(country);
   const display=typeof Intl.DisplayNames==='function'?new Intl.DisplayNames([ViaLanguage.locale],{type:'region',fallback:'code'}):null;
   const all=Object.keys(guestCodes).map(k=>({k,label:display?.of(k)||k})).sort((a,b)=>a.label.localeCompare(b.label,ViaLanguage.locale));
   for(const item of [{k:'UY',label:display?.of('UY')||'Uruguay'},...all.filter(x=>x.k!=='UY')]){
    const flag=String.fromCodePoint(...[...item.k].map(c=>127397+c.charCodeAt(0)));
    const option=guestNode('option',null,null,flag+' +'+guestCodes[item.k]+' · '+item.label);option.value=item.k;country.append(option);
   }
   country.value='UY';
   const phone=guestNode('input','via-guest-phone',originalPhone?.className||'');phone.type='tel';phone.inputMode='tel';phone.autocomplete='tel-national';phone.maxLength=30;phone.placeholder='099 123 456';controlStyle(phone);
   country.addEventListener('change',()=>{phone.placeholder=country.value==='UY'?'099 123 456':'Número nacional';});
   const phoneRow=guestNode('div');Object.assign(phoneRow.style,{display:'grid',gridTemplateColumns:'minmax(0,134px) minmax(0,1fr)',gap:'8px',alignItems:'center'});
   country.style.paddingLeft='8px';country.style.paddingRight='3px';country.style.fontSize='12px';
   phoneRow.append(country,phone);field('Teléfono / WhatsApp','via-guest-phone',phoneRow);
   const help=guestNode('p',null,null,'Te contactaremos por este número para enviarte la cotización.');Object.assign(help.style,{fontSize:'12px',lineHeight:'1.5',color:'#67817a',margin:'0 0 12px'});panel.append(help);
   const consent=guestNode('input','via-guest-consent');consent.type='checkbox';consent.style.accentColor='#087c75';Object.assign(consent.style,{width:'17px',height:'17px',margin:'2px 0 0',flexShrink:'0'});
   const label=guestNode('label');label.htmlFor=consent.id;Object.assign(label.style,{display:'flex',gap:'8px',alignItems:'flex-start',fontSize:'12px',lineHeight:'1.5',color:'#49675f',marginBottom:'10px'});
   const consentText=guestNode('span',null,null,'Acepto las condiciones y el tratamiento de mis datos para gestionar esta solicitud.');
   const originalConsent=$('privacy-consent')?.closest('label');if(originalConsent)for(const link of originalConsent.querySelectorAll('a'))consentText.append(document.createTextNode(' '),link.cloneNode(true));
   label.append(consent,consentText);Object.assign(label.style,{padding:'11px 10px',background:'#fff',border:'1px solid #e0eae5',borderRadius:'12px',marginBottom:'12px'});panel.append(label);
   const security=guestNode('div');Object.assign(security.style,{padding:'9px 0 12px',borderTop:'1px solid #dbe8e1',display:'grid',gap:'7px'});
   const securityTitle=guestNode('strong',null,null,'Verificación de seguridad');Object.assign(securityTitle.style,{color:'#27584b',fontSize:'12px',letterSpacing:'.02em'});
   const captcha=guestNode('div','via-guest-turnstile');Object.assign(captcha.style,{width:'100%',minWidth:'0',overflow:'visible'});security.append(securityTitle,captcha);panel.append(security);
   const next=guestNode('button','via-guest-next','primary-btn wizard-next','Continuar con la solicitud →');next.type='button';
   next.addEventListener('click',()=>{
    if(!guestMode||guestBusy||current())return;
    const p=trip(),v=validTrip(p);if(v)return error(v);
    const n=name.value.trim(),tel=guestNumber(country.value,phone.value);
    if(n.length<2||!tel)return error('Completá tu nombre y un teléfono internacional válido.');
    if(!consent.checked)return error('Necesitamos tu consentimiento para gestionar la solicitud.');
    if(!guestCaptcha)return error('Completá la verificación de seguridad.');
    guestDraft={name:n,phone:tel,consent:true};
    draftMode='guest_confirm';
    hidden('verification-group',true);hidden('pin-create-group',true);hidden('booking-confirm',false);hidden('resend-code',true);
    $('verification-heading').textContent='Confirmá tu traslado';
    $('verification-description').textContent='Revisá tus datos. Te contactaremos con la cotización.';
    const summary=$('booking-confirm'),heading=guestNode('strong',null,null,n),contact=guestNode('small',null,null,tel);heading.style.display='block';contact.style.display='block';contact.style.marginTop='4px';const details=guestNode('div');Object.assign(details.style,{marginTop:'12px',paddingTop:'10px',borderTop:'1px solid #dbe8e1',display:'grid',gap:'5px',fontSize:'13px'});for(const t of ['Desde: '+p.origin,'Hasta: '+p.destination,p.date+' · '+p.time])details.append(guestNode('div',null,null,t));summary.replaceChildren(heading,contact,details);
    $('verify-and-book').textContent='Confirmar solicitud →';changeStep(3);
   });
   const login=guestNode('button','via-guest-registered','secondary-btn','Ingresar o registrarme');login.type='button';login.addEventListener('click',guestRegistered);
   Object.assign(next.style,{width:'100%',minHeight:'50px',border:'1px solid #076c62',borderRadius:'15px',background:'linear-gradient(125deg,#159584,#076c62 75%,#06594f)',boxShadow:'0 5px 12px #0b72642b',color:'#fff',fontSize:'15px',whiteSpace:'normal',padding:'10px 12px'});
   Object.assign(login.style,{width:'100%',marginTop:'8px',boxSizing:'border-box',minHeight:'42px',borderRadius:'13px',background:'transparent',border:'1px solid #cbded7',fontSize:'13px',color:'#276a59'});
   panel.append(next,login);$('phone-first').insertAdjacentElement('afterend',panel);
   const stage=original.closest('.wizard-step');const hint=stage&&[...stage.querySelectorAll('p,small,div')].find(el=>el.children.length===0&&ViaLanguage.source(el).trim().startsWith('Tu PIN se puede recuperar por correo verificado.'));
   if(hint){if(!guestIdentityHint)guestIdentityHint={node:hint,wasHidden:hint.hidden};hint.hidden=true;}
  }
  changeStep(2);guestCaptchaLoad();return true;
 }
 function showAccessChoice(){
  if(hasSession()||current()||S.isDemo()||!$('phone-first')?.parentNode)return false;
  guestReset();draftMode='trip';
  for(const id of ['known-customer','phone-first','return-form','new-account','turnstile-box'])hidden(id,true);
  $('identity-heading').textContent='Elegí cómo querés viajar';
  $('identity-description').textContent='Continuá con la opción que prefieras.';
  const original=$('phone-first'),panel=guestNode('div','via-access-choice');
  if(!$('via-access-premium-style')){
   const style=guestNode('style','via-access-premium-style');
   style.textContent=`/* Guest identity choice only: the rest of the reservation wizard is untouched. */
#solicitar:has(#via-access-choice){
 background:radial-gradient(ellipse at 100% 38%,#d9f4ed80,transparent 47%),radial-gradient(ellipse at 0% 95%,#c5e9e5a0,transparent 48%),linear-gradient(155deg,#f7fbfb,#fff 35%,#f2faf8 78%,#dff3ee)!important;
 border-radius:0!important;box-shadow:none!important;
}
#solicitar:has(#via-access-choice) .wizard-top{position:relative!important;padding-top:66px!important;min-height:102px!important;box-sizing:border-box!important;margin-bottom:19px!important;border-bottom:1px solid #ccdedb!important}
#solicitar:has(#via-access-choice) .wizard-top::before{content:"vía traslados";position:absolute;top:12px;left:50%;transform:translateX(-50%);white-space:nowrap;font-size:25px;font-weight:700;letter-spacing:-1.4px;line-height:34px;color:#083d37;padding-left:40px;background:url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 192 192'%3E%3Crect width='192' height='192' rx='44' fill='%23006457'/%3E%3Cpath d='M46 53h26l25 76 25-76h26l-38 101H84L46 53Z' fill='%23ffffff'/%3E%3Ccircle cx='151' cy='146' r='11' fill='%23c6ac79'/%3E%3C/svg%3E") left center/33px 33px no-repeat}
#solicitar:has(#via-access-choice) .wizard-progress{display:flex!important;align-items:center!important;justify-content:flex-end!important;gap:9px!important}
#solicitar:has(#via-access-choice) .wizard-progress>span{font-size:10px!important;letter-spacing:1px!important;white-space:nowrap!important}
#solicitar:has(#via-access-choice) .progress-track{width:clamp(64px,22vw,135px)!important;flex:none!important;margin:0!important;background:#d3ebe5!important}
#solicitar:has(#via-access-choice) .progress-fill{background:linear-gradient(90deg,#0bb39d,#007e74)!important}
#solicitar .wizard-step:has(#via-access-choice) .section-eyebrow,
#solicitar .wizard-step:has(#via-access-choice) .via-help-identity{display:none!important}
#solicitar .wizard-step:has(#via-access-choice) #identity-heading{font-size:clamp(29px,8vw,39px)!important;line-height:1.08!important;color:#083832!important;letter-spacing:-1.3px!important;font-weight:760!important;max-width:12.4ch!important;margin:0 0 8px!important}
#solicitar .wizard-step:has(#via-access-choice) #identity-description{font-size:15px!important;line-height:1.4!important;color:#49666d!important;margin:0 0 20px!important}
#via-access-choice{display:grid!important;gap:15px!important;margin:0!important;box-sizing:border-box!important}
#via-access-choice .via-access-card{
 appearance:none!important;position:relative!important;display:flex!important;flex-direction:column!important;align-items:flex-start!important;justify-content:center!important;isolation:isolate!important;overflow:hidden!important;text-align:left!important;box-sizing:border-box!important;width:100%!important;min-height:181px!important;padding:20px 17px 19px!important;border-radius:23px!important;margin:0!important;cursor:pointer!important;font:inherit!important;line-height:normal!important;white-space:normal!important;transition:transform .18s ease,box-shadow .18s ease,opacity .18s ease!important;
}
#via-access-choice .via-access-card:focus-visible{outline:3px solid #0eafa7!important;outline-offset:3px!important}
#via-access-choice .via-access-card:not(:disabled):active{transform:scale(.985)!important}
#via-access-choice .via-access-card:disabled{opacity:.7!important;cursor:wait!important}
#via-access-choice .via-access-card--account{color:#fff!important;border:1.5px solid #098d83!important;background:radial-gradient(ellipse at 87% 10%,#0d9488 0%,transparent 47%),radial-gradient(ellipse at 15% 104%,#079584 0%,transparent 62%),linear-gradient(135deg,#043f3b,#03564c 52%,#087367)!important;box-shadow:inset 0 0 0 1px #ffffff27,0 8px 17px #075c4e35!important}
#via-access-choice .via-access-card--guest{color:#083832!important;border:1.5px solid #c0dfd6!important;background:radial-gradient(ellipse at 100% 65%,#a9e2d7a8,transparent 64%),linear-gradient(140deg,#f1f7f5,#fff 45%,#c9ebe3)!important;box-shadow:inset 0 0 0 1px #fff,0 7px 18px #23584c20!important}
#via-access-choice .via-access-card::before{content:"";position:absolute;z-index:-1;inset:0 0 0 auto;width:46%;pointer-events:none;background-repeat:no-repeat;background-size:cover;background-position:center;mask-image:linear-gradient(90deg,transparent 0%,#000 16%,#000 96%,transparent 100%);-webkit-mask-image:linear-gradient(90deg,transparent 0%,#000 16%,#000 96%,transparent 100%)}
#via-access-choice .via-access-card--account::before{background-image:url("data:image/webp;base64,UklGRhZUAABXRUJQVlA4IApUAABw1AGdASomAqgCPlUqkkYjoqinpFPqERAKiWVtxJa30eu6PY5GlKm9dVfI3AroppL82PB2Fyvs/+FP9v4YfqH+s9S3+1cWDuZ7AvG1z4/+36Rk+PzY/1fnLY82HtRKvfqz2J/Q9Mf/L5+fGf9X0Q/df6b9D+zP/x+vj9Yf+X3Dv1P/Xfsa/3j0S/1P/Zfs97y3/X9df+P9QX+5f7z//9jn6Fvl0/uR8Pf7kfuL7NP/l7Nzn5+83nt9YKXv5pfGtXj3E/9X/HcmfAU/LP6L/k+SYHBxBmhs7b2nvm2frQEZGmljXZMrXuJN4iiOgKEmE0qmpyH2fo6gCZ+iHLJwTWzYngOVW77/4mKX//vpZv/sAOHH5AIcSL0WmfDEo43ojwpeTW5JYLzH9pk43ImQtYBYHDzRDWEb7Wc/ou3g9gLb8VEXbXjXPcOQhItT5hUpne4/gOJrLmu8ONMHZM/XZx//6nJB5yXmMKPK9Ni89m87VL78bAo3vNanXeu0sDcJaoyVwn/lRCq3ivTiGjbKCx95c1cmod3uzdInXtbW2zjo4+sQvbiHao5s9ZQf8sNYlBrRtQECfi/iz4PV0/3qUqa40Z0EC6XXMAayr0pIWD6milvfKg3IWYezF/hCaNp0KmcLRA0AKCGs1UTRGDPhMqtXsgPNqXbWJcltDqpkmnWD/1Ji57eOpvr24On9oxwo04v3gvR73Bl5eurT/gJXpDhgRrLDZ1UMaVceE1MtMCmyzXIfX12QsEmNXfsi2/azWQNZimc5pjuXmZJrK2DdBb/rJm3eIKu6c7kbRe6y3/woOpKq1mq4JQR2iNlW0JG9CuJ5kS1I8RL2gO8darS1vJ0apzh/riyJtdhyjormn5L5Ud1/QEzbe8ekkGkw3laM/XrC2XBa8rI68wReVXru0zuE5rUUT+d2/q7fflZQ/kD5lm43m6+r8oSWxOhiIjnKH75RZAfdxQ2e9LfROm9oIunvZDjEWhXmHG53b3jhaIaAov9EKNydteLR5iurbHsqWaT5JSm3/xcXnHjHELUKBHK54Nop3xM+42hHLWZrpX5oGm1KZmI0tDFJWJMc4Tt8r+WXsTlESzqJSWcwb+mEF5Uz0BoJP8fM3V7MlK3gjJK2Ew7VPOSolqmhd7Xrn3o02+MeWmr5OLLTwozhDWQ2Sh/p2lwL95pbGfmy52HguIPBstD8xvZJxtVqaRcx819FltYtBG+yuhfM9u0a3Ztylbt554l79PbG2zAUsQfOxGpF0uRi6ywbZj7wSorvGPVk/dkZaQDKQsYkS26VrCcmnAng/ThaqmsSOLbH/9zxkXeFVNGOpyFbYskX+KWOdCO2sC1Z5yarhHIkr0mI85tbPjrSm0Owa0daucvRkU6hhR/N8n6bZcAOKJDqL77MfOfYQnBlodpRt7QNQ1edRR+IDcX+zps8mavha5+N5ZnD08LOF7/P+B7nUPcV+Esk5HBIKWHx6Vv6mg8yrouCfcrQkHx+vPCZSAlhmkNfc18mPpQbh3EiKB31ogpDEJ2Wnqqkj2OxTx/DHjC5ck9gOIk+LwOeRo3wKh76NSSFPq3tpZ/7vR+PZRWlgp3ZBDTI23Y+kaeg+f0xwSm2i86DpjBpVHzY01ovd49s+BBw3VndVDrbAM73VuAV3uvPuA+C/Sg9peFzDC3Iczfvf1Dk0vVXVZ9dU5enveI/qEhuVDbOQvpSQr8mRcw9K0m/6ZfI7OwC95VjAEsA66H6sQpEoYmn7wUGah//B3+NWS5CvFESVYhOI8a6CABTooIA392FITRCUP7Uul5U88LWSmaBsY3N3jI7CPWAGqLMmf0b3mV8osuYTos8HRrTx7BzeDEPpoARNFZ0uAnbG7YQyGohCsNdHjSP/SISyAI8ZsyCkCbXop8EeDlaDufpkal8kBOEjoX+dZKT/9tDj9UkslMNUdaUIgNShsofuMhNEjuUfh0pwrSz/3KUu1FTqYKuEC9JwTYPl0r1oNqjyZQENacTEhbEVnorgGWnT6kX26d+BpieHOZOqPl/sc2KpoJSImoe6YON9wBxiSc6ylDdanWrv93pD59KnbUIbYdWZdbH8WrrpDQY09AEXpVNNjYoqUNxs2b9HMaPOxhul7RbKzzThCKP6iYp3hMINer8UO1yNCyJI4urCnB0aFeQhB1qlcj1Dr/PoPjgbY0ma2eOXZK+MVBxFwQmDNBghOidLHXCKR2kzJANwXJKtdB662uFdc2/3HWR9I2wdGwr7XDvH8b833Uc81VJhdSSJ4wO2AgzJ1GqTlblUo5VayaxevPw+jE2zCTxI367/odeTLv8keHdDSCxY3WvKKdLW//vWANRei5suOJgZzkbyD5JZkUoCv5qMeDS0hSGZjPgVgF0Xix0lqg6GhgrC6VzYlX2gM1sNlwPKT6riFZCjJFt/ekyrG1vj0UC5Xbe0T3cICsxD11bmqB6NwQPAKHYUmQSLbxhoLPB5nhmSoVhRVCI7a/R/iZWzdgbtkQx0/7U+PLw3aP8s3E4Kv/JD5Kj5pVQRrIqEObDzyuaTwB1nPWQXJ+kAWV1Ggc5o1m0b0Mhf3UdL/Uv9NAPnliPtTKG5MLmfz+ymeiMNKfuyQg8CCTagapTSvPQdKBcf5NgJtTlIGKhz+uGvzHwYvVT4lgHeb2C+rVKr/GUTg9CTN5iuzGBtJgL/MODu0OPxpRQ49HqbQCIZvv3GrqH3WjBp15E42wBBWzl4MIC+ZKFqgkB0ZBGhSl2C7+qbnGBwJCVUvWkcnMg7CB1IJXmxhW92HH2H7rIO1nrvESKPdlwV6xuFhy42SpfyhqXt7sF97YMyJiWoLiSPYEd8rBn0lakR//TD4VJmt+4Di2RmQr1Jyc5ygi17bl5a72GMsZsJtLpwY+KcrUHtZgsArnF6x+ck1a5SyBn03LO/jSkNhbOwKhrRU0xnXu0ckg6rPu+QC7vdGBmDr/wGwPTyf8d1ZzxaCXmDB4osz4+Fm3SOZLcPfhcJucswpWrhcelWK7YN5S7alciai3iVnjRTKpP9HP7/+Jf08/hgqP9FCakQWYKMjVSXyNyLB6Ue+Kevyf/5+FAOFtR9wMGcZz2X4Ic/nFj/Y2/5mk96Ot9d/6nyiK+73T8jaWFnQbyld/xSyCAAMzsUlOTXszbmLRTXlNCwz5PMxcCAGBJ/rlHejpgDnPvvZCbW/riXyQk7qrTE04ffdA+OdBIxNZbk4DWzJBZncu+ncnLN5ztCImh92RAEK0aEu//LxvUhzD9Su5ZxrdLiedaP/EStBC5mLYxAakH8ZqN/4mqRCad5Hxujykg1kZ9pJi/i4b0FBg57etE8Ls6QYg/EPK1dRKE0GlCK1/7+Mm7pNgRFsw+mjYgxnFB673K/J3Qq4iz//UKYcuXJO2RsFdDa1/t/Q+futAlxbqV04Kg7ALMRpAj1S85TRGRvKgu3nji17uX12D6xWxtlRyFDs0SIfWVyFivqmnBHY6x+OIWxMEeAAKVkARnmQJEqJmQHHX0+4FyjviWtNBv+Thq4Dt93MQtQyCxgJkroT2ihAes8idNfihuAoR8NfgcH72yPRcK9paGZsSqKg7XfXHAUogFM+gaTa/8tph26kOmg3/T7kJjtcDDd+9ZYqL60Kvv4aTa7y38Zm4OZIZwQ+gbfiv8XsCiZUd6STje5FGMPJQbBxGnX6qttGoNHldQivinfwzuYwWQGR2W97XKD8pnrIPewCmOG5QrCaUv/9p+O3qjg+WmeeGtVLgQvo4MFpmiK2YIenIheqXEK2eW0Xpmuvge8euTN3zRf9CEN17pzWYTL+ugt/SLlkIHJFDwjXw7r9YNkZKPs6+m+z/VTmcxxtbwRlAxl8pZYkbzjjyRh4pnfHY5KwNSCp9oX7PF1o74nfb6Vub+aPIzhWRWNmr3PSPcgs8ztwpDXuog0ofl/FHOODuEIWI5iTXXzCWi7co3N8Mch3RYA5Gz/XupWEEy626UU/L+ePMQtVcfpO8r62v7LJ/97NFTveGCwqUJGHr5wAOHpt6ODRwHi/zna/tYxDGcgUXdvKwanNBjrSEdmhZjUmZfP9xEa1l+rfb1bEU1FPcjQvYpfk+cUevUtUCL4/87q1j9ieLV/kJwdN4OwKcJC0h8nwr/+mpb1+5XhNCrsn0jxpBewmt2v8LZsHHMnu6UVSVE1NHvL4SMIPT2ASpreq1cLIDAlzR6bt08d3H5X4x///+vBahD4MzPygcz+pvGyKlk2c+smUu2aAQ6KJGgtNfcIWJNKktPg+dcSdACXWBOcT8FHaYeoffe+30sB+X/iz9hv2XdtzW3zmwltod911RlRzxBgJfE5/uCg50zOzeEixAbXPHJstvJaWpm9BduuRUXxfTSYFKrTYW/v9QFJP7f7M3Vrn/G5rV+7Ywzs46zz5Px30h5HDT/Yrgprla+U2rs2DU5KHguZo6oS3BKEZGlN2D9m3u+NbUiWtTYNUvv8jO1vvFr0krQT57Xg1ZE9A9H67EyH/tSUKs/Cg4f3F8HL7Fur/+lMYoZ06BsBcuFUmpgeutrgzf1eSjS/Z3wYYqcRuLXrQyHetzjHKzWSlFF2ewK3kgcNWjfw3pQn//m6P42FDj1/4W3IsCpX/e8a2mXE6BNE8nnrY+WGLLV0eBRXl0B57sMeI2GK+Tj5n/zkUVIIAsqGaZn51pSBf/VrMFsl/jJ7/1prQOWak/3CZL4PI3jZtfHXpICm8PJ+2t/j+N/HRF7x+JkNIZ3rtq8yuzqdMKPu6dxfUM8gvIk9ihcMpPHdOjAqSqezQ5vXfeJ3DFICPLGLyij/NVros/5sf4z/kGd1JW0dWKgL//ZZ3//iTp21rxryXuTzKbxL7u9hls1mUPqUGDSiYVUREtamElANh31q/8fkjergdIxX43nK9h33sout1P1/I9wt66PeuyKPs/pIt5bMsoBNWhOSuUncYj7KEkxRVMWmHJ9NgoYu1MCiZ0hSfRr3dyoimPuefbiIGmXgRnwmWxi1F1v/t9l/k8/7CaT3AAA/vl5xeS3iOKwDS/jTcLUtq//n3P/7T/+red64dSGsKSLPwgcW6Da9NN+5AldgeD8M+kZ9oKoJixTPEVzb9wLH5hiKPwv7T0Fs9yMPduyEP3DGwrE36nkb3GTMqGxfKLbKP1aWI55TyBhvkHISKlpJCsgRSsBAHHRN8l5ukRsXSf3xwzvLk9VOfZ2aJ/Rk0G5RnIpbj9ksJFfDyL1rM58w1ejYTuaiJZgOvwknraIlHClnUI6FIOlSStXIpLc6OTiG+OFCLLfs6xlyltmYqwqhGNbQp85hTzVHWENwE/R5i4nua7VUemi0F665WV1/2fwjxMjJTlmhvutU3xhB0mRfQvIN69fLtcQIqya/yxqNvgFww1iUo/TW+eLJAmC0YxPw0bTi0Drfgif911rq5FogIWrqzBfoPEqQvfF6B/iZ0nfsP7MSQZfgy1F3xpdfJZeaW3lSuH84f606gXi85EgjjzGmgamvzxhGGY7OPnswErG9krjh9bH84pAaiYMTHwdP8DZ30kBrjyKgfykSv0mMz6Yh0X0CQHUn4YPMVu8BVo05bWoLfItaKxSkJ7ITRki71c1LD+3YOr/AlkVVdaCcQlqE/6dj1ClWV6nIFWc3VLHUbcRpmNsR0WO5XHGM7u3urodnmHA67AJhc/Z6lydliRocHBWvIq/Z3h7DTp6b0kGD886rN21WfnDWCppET6+aAa6c/jnHX9QJ/j6uDHMppx78I31w5vDOD017uYpu+bd+YYi6BIdy9bp2scw8RxRlEniyfblCr1ILDi9GDvhp9yLFQvk6qhrE9XeDqXi3bGRn8gKcjdrbBbsNPf5/DUh+2nJ/Sc2BUSfAfytcrNLqwrppADz5Mhiwcpyqahw0EQtJ8XLai1ZYNlCpy+h+2hhllcxAanZPfjVBKUiAnXHwwMFbQ/5pERsczyT74lnvmBvvogvqAGUfwKxo0L/Q5ZmAgD3dnp+zCPPUK0FgSeCGXFTRjBxpff55+0j04+YepRig+iy5rx9b9nDXZdgMND6U/itryvtg/P9f5o+emtGiZkQdOX89QWEMlWU3wA5O8FZOzdIA7xeij2rkORMAmitefae9lGfybwHjpUwgZuqIhHn9MgFceqQCt2kl/V02kXp4FMVMomOofibgTzhEr8VjQNMg/ivOeQUttWF0gEYf/dC4LFT3EmBjH8uaK0AA/BO+j3IFxV6Nt/+W9Cs4LfSPa+jYPb662/Jgfu17LuxSjzun0hvxywJJXpqrHi30d/mSS71TOcexvJ//YByWhDvA0ZPsljPczjhF0NCzO+LI7l2FthYadYCyVBRkqP2xy0aQufvIGQkCYpC08q8DpaUU7BbcwyoZQdCgaVI8rjmPsHamBiPEN1wfjASKv23GLoKm396wmLvow0TDbbG2+uivrZwQlGeNS+ZKFqkbxXWqtmnV/ZudXCTie6/+m6naQzTuz6jzmjEwyTTZwzK9js6BH+q+7UInsqWVassxxgGNiJccxZHdDe6pR3rvcXRczbJU3F9S2gKbzKNqfjniDRWR6dIBltaEJQET6pBDJuhbyLmevzTLQ+RsUtwqW5Mk9/FGRhd+FKxYlbejghptcB7/Bvybnb3Ju+LwYI9HnmN8xArjX8NiO/FEefc5tb1EUumlqCbTw9tt8vT54jjjr2tPAUhhHLiYW1x4MKXd5I28wKUM5vRL3LurCV2D3lDFGfslY8LMmG0Zi9hzLK7QcjT53Rj40tEVej31q7tbvjlXnnZnfN/vzl6+aCfDenRsduzVQnat+f44Jq/p6JvGEU56spmBWr80ie5GI1YaOpnUu6eBgYwJ451fsbJp4GhvAE0yyMVg5HSRMnlzxeTnfeCy7xkwbCyQCE3c0g+XSdBwIxQvMcH3ng9cF0xYHA2mLUSeMwn9zw0t2OYzZatcJZkZydeZ5oTILbufnefOsmQrxpYNXAf+mEysQdpAKUmE25SIyEURd1RuCNkAwAV7kzO8XRhlhqyoF6x2GeSwThcmqVZ2U44O4XvE1R8n0hXXE/n1BKpnlGnFh5LiolXbF/080xI78U+U7duAbbLLkoAH2e+i7A5LKn+OhQRaKhlynYIdhPNmmy9W344ntIJfkkvW4l5fIOu+Osr133MoOgfgfVCBU5DDiubXiSn/PxVPYCDGJ8194SPtu5SEI3/2bhQr/NNpckD9cA7z5rD5VyJ/GfSPLMlnImNvK1a9ri3ayCA8emqjejObSKH7HNsp8amTvgRBFctdB+2jx7SkgKuHTFFM4LTvmTCfRa2ap64dvEKF1nUnqKw/J0ccXt3q6cCGia5qmeKkYbDrEhniErXR0DE00VL1LppwCj3A5PRXNiYApMtRdFqw2QD5iDgpNiJqN/oloZaQwL5fzFybSRrMs8cTW66GUmHJvJ2dTuBJutqjxgbiPxPhfA2CAB/MkW6t84COKyA279kKCNNH71sZD60h5GgdZ/ggStXycLOeQ+VC0QSm73Zp7NbatBERSKmDwziYDUTv9WIxxgFB7ANLJL9G2W6wAxGs7zks+/PGR+hUOy86Nnb9BZ0xKx0shqV9Wd2HRm0y74rVg+UWUWHQw5h3+VFu31W6j7kDkSsodvl63NRopDB8J1clB5B1OGUdKMs7DFj0PHYxr6Pfax93i9wFRWFt5wG+DC6XAmIcwvKFn2ZEQG+0S9Gx9zOYsmbjE5/x/ignLgXvu4zV/PLpzp+NOCiB+L3p/lGFKYDjT/RDEoa7mTbWpixY8eww+bSULdqYpX97k/i9cW1JaclzwNorBEmOwqXl0QI4xCF/ELAgpmOOVWObBlyMd7tGeMENRYrtLG+DS+3zsMksltjl4AhuaSTzCTBhwuwGBhCIF8KbFGHQPx1zfc6OCO+VYhVfBPUkJR3xPCon4Klje9S17Mdm9dog/ZhTyP6MZRQUgSTg1TiaV86ujIP3UQvW5pH6Upn9Qo1iULRkNo928mZ8dJuYSmTIfpWLdGOvFQax+CmceB3vb5og8Oh+CHssGH9uFPUFuUou0cyImENPyWsFWXk5jh3Emmdxzg4Mtt2ElrA0M11XSF6SLJWXzBCgoohW4JSkUGBSt9Rhph8yNVrn32iRf6Ahbr1+Vx6X/Oazs1yCACDsoBIzSMcZVDi7jzr603n0CyjkUScXzQyx4cNOUuBZS/tONphsFtaIkXeaoeSaGh7J9+vYSEWB/e2lvE1kcDwDdLCcejbYszBlKuLGfEU5js20bCBlCh6XUWSS69oRPPBdlhY+eBG7ii0KT97NByPbQi+zVxrN5MClXm0qj5fMxWiM/hzO1on9yBcN7NQDkSmW6btIOu4jqN8xH1/X+VuujJbqGk9D0zLd8a6yo675r5eDvtBCsx68BkH9BR8u6kJgmpTtm1JcD9+utEhV9tCY3P2byI2kOaHZ5rApdZ4an6RPKWXQbehEZ9yAZnI01CH2nCBo9OXC/aOKkI6O0ATuKOfzLLCugj+zk/TYeBG1tXhP38IS8Nh52hLIiHhcBYIi3g488m+x3+vVd0adS70+L/zBft3ad+jIhhOn97d0BAWEqD9kpY5XgzVEmwJdqRsAqeE4nwJpEH5qjCEl60geBo/0P9BkU5h3zx5rNfnbQrt2lBE5ft2WjkmP/135EbEHK7UumOfZUQU4WtB3mHkUQCm2yoTC7ZMz3dxdGQ+szlXtjqas5fC5vlVDRD3HJyEE+Nzwq6N2w9Xzb+DoSYEraskteaMcuX3kMOkfkqQvqypFZ0aYHjRckA3KT7fduV+4icDS95gao9eMi0XDH2XDBP8tK8TRn1LiEUucgEn5Kj3RzCcbaUcEQQlewligO3yMFfpvEFI+RzEJwU/B2klIR2RQZKrzm3/4jE6pb+PE/qnm80xCHFH51V2bXZ4zlarmi2cvmizrBTMdSRHy4/FNsQJ9oEDaZ6mvEkv1IXY9ypTLkhJUSDpKnWRTyLAK2JmucP5fhxmXFMkjvqP2CsnCUFylc+xTOaDFht8j19wT45CGN76PJ+vWgFcJ0CwsQXYklSoO8myEN7DM8CPXUXTlt8ICIQ4cW89xheq+mf4S3PinTkIKwnLWtHpfOF2MOVvRL1gB0EcvXYGKkeUrM8P2v6j0UmNZP04IbiKutNVtwBuT2muN40AjTAWtjVRwh4wbe71kSreRxP+WnPAlYz5qdmYE1OtbT12dbkub26wSj2WVIl3gLG80HDra8ndEtcWi3kwh6fPvd+GjMIaDo5pB94tKv3TZ5wegCYXGsWO0t5okjGoIEeLcMVo0MvpdWKIpZ4jcElidWNx1/d+p+KQrV8a+bvEp3WEUevm9Pp5fP4BrknsYqRiWDuZGtmBMu3+XXQy6A6YnzoSwgttCUsAB/osuEfWxGGfqGwsf8Gtzb8zk2VfJm5lDjPVxH0EAlE0nSQ+T1tQjEQe8ORZ4uJsBtlZsu/vDHOe3DnTE0ZDjfzHYGug+BhJw8HOVnBdlMtehdHiYdOzRp8jhgQ+OWGa8TfrdJ8U3e6ldAo+1zsoRPIZaa9YZahJLmQYT66enfJ6V61QINpItbBn0fE+JAbqxFMiJ54Cw1bOLyNrlk6LCBohO0OVU3S88tJa6sCnk8aL+hGzasmk4PFxr8uSFJfqPcltvsKARVKV0TXdJ1fmtZF5JCDEBdAqMhvnCQ4v3k8yeUOLNAlSFA0ry+FWF/GNs9Qgl8GEI2mCMLbxymX1LZ8v9b6KZaJ2kelC/kj2kS78C79b39k56ZeWbJzhUpZC2WLJrVovt+jVi42vfBb8AgPb6vMo7g5afioROoV2/qnhZXMieeQn/IiDMZrX57x+nWkKo+xqI9ChlYlJ8jGS6pBhq1n+CvgvFFCMs54Hpai2pokLehb/N0UD/jdTIjz/nUUl2frt3AH/J35/w9ceTRomlvTy5NjOhUcXhR7fSIdqNESNrh+XcG/VNkJf7uBAWpLnbtkV9JYU2FD13R7BfkCK7txEWPRYEN+g1d+kzYJjqqjEWMKukxYpnN5I6By4xo3ffkFd1X/1ES7LGtdaND+Zi3sny1J3HqpqRoxD3c30ruOY75SSpqKMOusTW/GSQyoq63h97jG1sjupWIEIQv7x0jwviw4Kkk84shiHW5A0Wf4H9xcvCUVlxZo2Pnah0V/srntPM+WeAS0RcYasaG60N/GFErEVbKKYpbAf+v6FT1xqFBz7sPHvPbSeV7YLckV2lbsYtBLqJYGkfx3KR0wLFP+z5Sku5wbAi2gLjtk3eZgxMJorpKRMo20+kyzxwmMDWoD2tPXK1z7t9OrDGjTAzpjMJBBPttL1fbI85QZlL+2xRCpC04O5KC9fSpXufb6siLwi2WXg3RtkqaAyE5FmgxpARhXLMc+ElmfhfMFrZZnvYrSC31jbkMdM7zpwztlmm0hA/IyYN9h9n+6aLmUv8zppO4Otg669pHz+GSOh09yNfy19WRNUGRjnfcR0SjTbTtsGLQmIuK6ea2zmvouNlg78D0QKynbjagnmDx6sB9OcIrTa8bcFHiN4ym/lT/+F6KPgIqIY8i4/fUvmCjqGk/zj8us8zU/1mR+sRuSWYTxThGrmrWbD9cMpcUj2e7zM34yOn4GR4klTSlNVvTnS22gBFCMldOGH+CA6PbDSxxlZp8odfUScN0cK+89l5ZFaZaiDgosIG1tKIQTDH+D6EHXbDffX17Wt8eHPDDF5a6EZSQePfmPRlAyci2sQsGl88/fXugSX3ELFNshVryomqzCVuqbjUQFMZa5GhGT48VedsDR9nCCyHByEZ2W+VcshqxMXc7zoG0aGcZVOOHkHoJzQ1CJK7vff9C7xnUr2WjC3UP4xGOEUBlc3avB3MLLLvhmdEaSXGbi97Td77okWpvytme6J477nppM3+xtM8HffPjbGcDe/pbh7x0ZFA9nnoXK9672fRWwOkALXtfk86B/ZqvhqjnWWR7Ui4IfGSfjmUSoIYm+qMYAdXVQ4g1Lpq/dBLlXeG+iuerRvzt311TXsWDZEATg/b0sH+YVInY1dOyo5/nvHgmw7a4M2R+AAx+jAQ9iekXdht+L0488hzqY/gjxwCrhmKAW/iuuuxpxznHf4ZqS4AA8T/+5B+c3fpBSF9jrzeyeY+nwkGb7QBLFPCAQUhzAUp8NyxdfjWNKusE3n+dr1NI0kXgM5XJrQl4GYIhe7RDVFHPVg/JGPPrEl0RRFyFGnUvv2pNAvG5E1LDGksrxa+P+lJFpsZNWZJetIyAQqhhSNwJi/sPDAcEEhIT5eLNgUlTZFp/7LmfUnJwtaV6UqR3mEJLYcoRjfFkSbGvzzchTEmXOxIuv4Ck3pmG5ZfAVMM9S5YzNc3Xm6os7JDxDdikqPFjc7DdMUOAH50KsmAm0srGEdU9R99tSsb2hSWlN+kPzjuDwz43F2B7okc4w6BbgFDNZCmR5txQ6b7l0OYQEA8VXD41EJT0ucrnQHYOTrkA2oY/5NyoY+FS1VX7pACBulvE8RuuBDJ+7B9S0N/19y2i6Og7UUZOa0kIJKLGkxuXTPSdnAjk1yfTaMPH+r67y97XyU5sqR2OyIdh8bKQ3xFZr10T8pqgCe62UQwVSs/XQ34wiLgP5LCb0x4roPIpBvoHtGueb2/owfNj+84awpOxVBirQd7EGTOhjXbThjrPRbL5yCWQ2HtXxcL+cezcbL6B4phy22pHC60dq16FI+9Qfkl7VGvqUOi0m7wB+DLfLtSojVecWu+wGdspRsk+mvBb956KwZM42bNNcCpCko7PLc0jAYaU16ncpv6aexMINsUmES8LgeYI4JUWgnP6RgevhwGcLoQB26mOJiqP+nKa06IiRrLTDtW7UQfZzJV8lNJktYngML+DFm6wm1pLikzl7ypOiuwTJiHYsj1uU6I3yXNFvijtp+VFMlApnwht3MK7NsENgTIkRDme2NPZvJk9tUuI3JGdB/bzcpI9GCECsX6YVcLZ2kDXqM74hUGi15mMIyU3tmtVDThQPzLkKeBPOr7ezh5D/JTLgQhgRF+ADBUVS71fNPh7TMMwCTHrAuTjmz2ukD+4fNZz3zRB/Mhma7bb2M8xEIznNoJwbOXfux1SqnyqUIAV381UHlnRQ57xaW3wqGEVr9gGDvZJcRGO5ecKFX79oOgalZL2AsnSgO9Rh651LHI2H3Yq6bDdSSI3qfdWlzrf5i8F/FfOYGvK7hpmYn76h4u4eCoq8ZBevV5GgsOFpVZHJGVkItsSguOzMAI/0EBn4OixE2Gjxa8n9B6vSZPfa8/NKRcmuz6mS7IJEcy9/KAT5HGuyRhqOGxjTiZI3foN4SBzDiCaSYUlngWWtQnrYxWB689ncjDAmnym6ojEzH62V9eMGWJjQyvm2G+8XyusMDuN5v26fSOvO2a5WVsOuHEfxtTqAh0Lm7hOFv2OfpYpybFXsO72vmh/sJ2AFBO7W3K0FWq+KOBu919NjLf/XFyqD3pckf3PjrL54X/IzL/OQX8mBMCxlkzSKrerXD5irMEcULubJ1teQDyVdFks7sLDIh2lSrJECI8PJU+N23aLH3CevAq/Q0kHSm7JCk5Im67oIAIuRVvbOEWkzddj6wsnAxTe8SnpOz7yHt8CWkf8dTwIMkZ6xQLNw3uq/3slEway7z9mqZ1k2CPf/OXCxMZfT3Ne7DqlgGs+i55CzjDYrsU4A+FfvSEZxHoODNgbReuA2qVvmUeQjxMMhcRJzLOEWDidX31GwRBr4YAYedZTE7onfPal4KfG5GsraA8WWqH5VC0j43uQvCBt0Bez5XXTDve5PciQJ9p5iHPBJWTh54LypzNBujU/r4P4g6WHnT5kkIvN/za2/hd/wf4Nyq0q9vmBj0NLtb53B0p5QGsauW8P11u6D7hi76ZtipduwTfURtsN5urj6tue5EvBmHeqlo4UliZBG+DAkOUq+FOpSDvmGlalxJM53kl9CJdS+jQoGVIft+v0h72y0rQsM3xFvlbtgvqMnn8jGA27WIV8R0qe/yDOez7bZGCx6u0yo9R3Jiwlk3CUO5JyOF0ziNHvpUS6jHP57JHzDGjwhFpFtXP6DLwYNuLg7tijp/6bdoBWuzzz62f23Wz85+nkndbGbPcwU2o8cgbhIvLdolznIo9bRZm7S+//tbGw5VyZUmkYvh8GMQTMR7IQtBR4aGZ5kBHGrqGhkp8eD6HI+DIEAmXpRFvmbUDveInOtma18tb7qbLlTfN8Er8danF0dkq8vYZEUgKvisFuYG83IJaZ1kwWkTe37KaYgejgkgJA5laLFbWKB9wOi3xaVI7sKCY3aRxqX6t5+X4sM6ekv6ZvfDzVEH9W1y5nnlG6zLJKKomKg3ZsXnOBNpFkbjJxQ5W7nmCAesBPGHorU65hz6atQ6YGz/OaJO1RC8y2F1i9R+QONmcaxJF1MkLcyvk5x0TMjOR9IfTWSAp38xNn6JuP9USy1Rcdq19+7+2jX5tX5uGsT749cAxLZ3EF1do22ZJOPLmZO0alQ7XhPJFN/61/BEqU5sd6gVptlcBVNJ16LGQO02iPYbqG/gpE+oHCNP7gRGEQXSfaJZYiL0gF98ZZuTNP/oi5hnPK4eEGGdcnxEMTgLKWUol7K653vkLvjrE60go0YS28CclRCoj75aZ5LVaMsWty/Deyvc4Zpn5Y+Pro3dcUAqJU2rHQgepPCJl4JOkXAH4RAbjKGLjqJa4qdn5vdN38w4X34IUIG4dgA9GM1pP6Oi3nH/SgNsaSvCG2hCrmcvfZQSekw1qbPx48BP72RNegKjzAQ4+Kr1p7oLtQQQJVxCr5UhAtBpIpAmRuGsTlJv0BFcaXifbH8tYuGffNn3JLWhdcnZNXYfAA368sp6mLN01G5gdwnWqZdsVZJ/uu5PC45MQA9vPB4PD5PJb/6apvoJMNEttVgjyGv84wBrQ4YoyL9diHHwOEMnaGh6CrYGNnNqs5rBpUH2Nf5qH5nVPcoBcmZpxC4dAt0DKyA9tekc4FSA6S5fus5dpdosOKoyevWpAdd/sr7muMfAAsgU9WELv/uVJRG+l4BMjmbom7cn6SbD2nGdUOdOsP4jFaHlB+k5qyiFcFvhxFDfyrRuHHZT8rRE3qs48ARLu+kgcILKv5f9wwcLfTf0dip7Lgu9jXf0/2vlnGnMs9R10KOd6H6fC6VsRt7v6M/uQcSUM57fTx8hIxYVGDGgqzWBsUjXj6YhtQWPDZ3OJaAp7BPh+wLfaSUgSAmQ87H+nEOA6mu+fhKjYJN/Xn/LvQEQbaITnj3lwdGcbB4YDzwJCAAAKcuoOkW+MJP9vA+8cehdVJ163Z4Q6ccN9k8rptNJ2FzjVdiBYIQoZzSL9KnGjLBJxYXAvZTQyIx0bkqFyNCBQaeB10YXf64w7CV/wPDs6YygqbUJYepQa/55YP+vevw09kEcR4hvhgXyTTflCCsEE1wd3YnrDaRV9y4WxlWtaAXYT7VB/FDClhz6H8tOJz4muxZdvyx5rca2f9dfxrYh3Bwo9omjXeisL4l1U7sRI8TrYr4KWmFo71nLb9Cmxqrji/KbBX2X1LndjZ23+8qTWrwHMxcQ8N/bRXIbx8VGqw5ZQT6Jj9hcWb5m+c40LoOOHhnk+GbJhhpJ6dG/Iah0l1DmdbCPXbZwVCCgAbdyXuN6sCsU3jXuQVK79wJLWD/C+uuFyQAdySYHCar+EhBAXHcSqfTY7z18F2ABSA99P7Ovr1IpU5mmWYLUi5XJXF2bvGOsRuxiNdtvHXlY183we3gscGMbRjIaEaSfLPZTiUOBq7hoJ0ChiiuuOy1Z7QWaJSmi0OJU7tk6I9UxIM+X0Qc/Ho0747889knXScD+cfX/S8N4K57Obyi+00bZQXPZXXf/iaKcGILTn9oksDE8Y8LgWxJdfM2E67WEkLf/4HfKNLr2MehLfkKI2mzyCgJu/X/Ij33NQIe7/d2Q9jGVReasduWktq+NMzzHZ7uxZr3hNfducCJWed5/7B5WuN7XnobWPpxKR9xug16W6UO0OXjU3cxYGjj0O0x6JO/0NHnkH+n28z5Ioz7gWjrxtmLznTsi59hnlOq/65Vh/l6cyganKnzmHeGkYNik8vlEGIplVSgLQ9rNXjMBrYG8xhjMt9g08hybmJhQvTleY+tlLhcr/DOe24Hin8jhRRd+/lYTb4nnpzew6dh7GWykqSl437jSJ2evNEO10vgaNUSn94DQr5v0MtX6Cb5Ea4e23YlcwjbVzAlMzDBuCINSaF1BMQmi1EfKdLe9RbvccnFAZ2/Vh6WjvFbVctnsiur/MoRYC6kfc/R3eKAarE6RFs+HxSVR/FhKWBo0zRyd2PUyncMyRf1sadUQZM25uRzuaSy2+VE8geZRgu7DFBuXDQ7pG+6R89eudgD1kA1Cd+SSqQbh70P837Vhd6EeLWbFZhsVLQn+x6r/77sF7SGQI707uZquAef933NxZH97o2iqVGJixDDAtjmvx3QLmxGCsTUdsnnR/tmhfy7OquKuDxgvDCQM0tKdxtbyPH0Hpojq7dzKFy7PB2EmAjnIS8OTKpdvuOTWDUFLgcfVjqIaFN5htEtg6ud99gKRPjL2kv5qaraPrpxDxSYwLq0pYV/W/SKR6/gC/xUwwS6ky7kFwoKH1oc7v8Si+tmfo2N+48Bp2p8+28bMRz386X6nXziyWCieb5+0sxQ3KoJDV+FiFataBAQuq3hHIiBGVtYxjVd12tqg+Q5knMk0hlwR/znqcXUQW9v9X2lYUEb4m2TE964iKYCFFMdfrNPO18c3lKf6L5r/tiD6vt0Yh9teKEo5WmpkCmw1Zw1aGqs8RYytqjxP0wH6ZW7KmGRwCMc/krHTQcaQcCel1VvfRXcOGUy3BcpIhG9OqSNLOtghRrQvjc1UNlOZTWyC29/F6unQDRKOcRKriT/sp0DflsCL+AFgtyzsNs4ow+iNrfxGIEkZBPT2mKWFZuw9LZpVjQCLdrDDUUtk8QFslCbw0KDZsOHAaBse6Sa0k4f97d3Rj7YqmUvloZhlMa5o2L9YAYFb8KymACmNNhtD2VgoiZ0aE8nVCzFFSsqz6UF+BYvIPZeAR9jD0Optk4T6iELaTBVMGHTuog7oDOXA3Vr2woHx7f56SZ3GM9teoOLqE2G0xbB4PuHOj/dwqithGmDWsMKhZ2TxcumUKcu4bfLZIJiEyPFprMwJh/mL0paRGP8sIr1G7wpBneMAHjdIHkD2HxZPL/vCLv6TBkAdmExAPtnAfBRXcCT1WDPmQYYsesaR4lDM1GR1jBRSdEggLgaNIqzUm9TWdm9AKZJzxZjNu8usV1WzlKTkUCNBnARMIqUREm+uGqX4aTWmjU181ucY8JgchoSxZErQyjHnVV/FyWaz+/5wsDETGJrMXBN30g2dT+nBuDgGDhA0OUbJlGX8wJak1gh+vTd8T265UNRtujgOc2XFtjm6PERzMqL89V+wN51Ihg2M1CGWNoVQmlY+LCI7A/pQp5H2s7Qt8afuGP9yyZkqwy9Qkgj0cVR9yktsz9u2bFeL7Gz8qy16nzo9iZWD4luAd2aBHg3EEUQJFjOnZWi9l3Bj/ig9TDfFOUZZgUJURHxTL6JEEN59wR28fDyEI07xfjocGIxtyaw1evQvQCCfhfN5JrmMwn3B7CfV3vci0BXKXZABRfX9af/UQFV15h0lAuW+S6kTzJZ/CVgR26daXjYtQD58c0HlahuPwSVkNl58rkr/Y/B3BDVvFOvianm9Xpo0pZ2mAElro1JJiN8JdbbHozDMR+IYoY3ZZokc7prPyE7nqvwJFGtpbnKoxitNRFV0GPOXt4jKwgp78iL6iThD5/N95qrPODQQJBnC6tXfzh5TijxJrpvM6Mi1x7+sELDNGNpJmu+XLAXs2Hszh+SuupqVb/Jkh6wzE0G5RZd0YRHGdBD7SJx2EhOdJAUdvVFDLeRKqj3BIWGRoX4FCRSG9ccx1k54CDTsP6rwdVftS/lQwl6MQr7HfPLdeRECetyB8cD/EMyN4bhdDr1dyJAesXKA+dCovUzNuf8+jPn7c0KRnlr6SouRDgq5WkkJEmzK7WVwC/W46a5dF0Pfsncnb/2BduSxqNrZ104zcWe3J/T3IBOW6GBF4iMfXujvaNHfcdbZhvn/i+fFBkAIgI7RpSnhaahxw/Du2E6PZYk/gJzAW2kULFsbn/tIIrfdadqdbAXvevw+DZMB28kZtK//fubp6XxDgZVLFsbnJenWon04TEmHHXc1FnVJB8DYCMHU8k8EIvDXBK/9+UpOuXaKCQBjkhaYFtP/s4jvyntx4v9JcPRDjVFCJNJJ8GQPIaxyTcMLuVtWfVzcVBspsGbwmlGE6gaKqUS1zi9NU7k5ef6jcQeQ6MxIaJZgN4esmKKZSmP0FdC9kVvZmk3XozBixzdJZwSVApZycKB1gOsEs96+9gsgE4KJCcx8kuYPfUjt05tlZSRsgEEnaVlpD8L8LYeB45T6DN8u/8Wc6OKeH8sJoOSCrL/dGiKDVZyhI5jaXZKgMzgEBIdzXyBQ3JOhj7zjBgw5Te0HPzrmg/HNG0u8uSGFoM66TH6oGv4RA1YK/AkrpL+NcZ6aE4ijC5W0xvb7Rc5/dowzbRl7f6frS57AoQ8gZdasFkMm2g5EOQwgvxCjoyj94mBhilYc51ENqW3PdhC9q64lKYBHhG5S3ncvsDGSzfAHsLJ4Bm1HMAcehAH3iWWi/Ipk5DbBIdTWyvG+itx0OsR1Kj5l+c5y7U255uBC6h9xMCkoDaMXWJ13LE9cKmicxYN1U1CdIcytkZv2sCry+iJITUp1LYvPP24MfSJ6pazA6M2vHFsDd0XKDVQNyyb5ENHLeqzzsEeGKe8CQnYS4RrbDFa8RN6eeC8ZEMcQ0OCRPrWkp0XZASPyxejwP58UrAYcZ/6FYwBwckzmSBvarp126jmk1NbTBNRTwDjRPHKSzbd7BwokuVhc5WPESkmh2VDXvOTX4jc5Cv2CI6+DhPywYS3Lg46RDqtjXgcshgdEFSIIfhty0j2NTCarIFzh4zLf/jT+3Y4EJDavN2wATvvrIZR5T3kgdIZRJAH0EirIhOy/1eB3nnPgPWeIEoB/nqPEzxRHf0t/eailoDqN4CDTrVjEdce5EdY/U8B8i+B9U2VyaBt68lECIYoibn8BPovXsJiFahtCOy/sU72/2ccRGjW28q0R+NJqmT6EsX+iYdVbnf7042z26cDxK3otlZzTsIn4XM8qxN3rFC7qgYaPV5JPhZO+P2/eSBWvUNsXvaBTE2fc3GdKAXQwBLCsbIMKzVtz+dz49inVlsI6sYn+Q+9wT+Q7HE9wpp29oLCRwAoaQc8AZJ3IG8UjQj4clUakROaGbR7ic67qQiRFCwkqVt0eryOB9tIcNTFzeqUve4UPFgPHbWVRAsakmB1+GIGpUtgMgJI6Hs31YDXERnm70jG0YDxgN11DGXjq5oqDYjvSS9ezay5j5pwrpHldW81bYw5Z/HXi7o/PqEV0H1UfhyfM1T5U5tHDtxQEIbnGPC0b/i6r8OBkvfWrg1SEAAATC2aCQ8Cv94qBZyvsu59hFG2BIg3LXj3Wch2HQFJbUwvLbhu6S+mmCzxiUfURVGQwC8jvvxhV4PNx/1gzH7ChcyftUV/C0/rWGJfo0IPUIYw54DqQ0XdHQo5dJ1uTnZuzJqyLsmVAKt672ILZcJzUQRgG4/1ipFRrHLIv1ffKlDUEBQSqC07yPe8iS63yAAkz15WRsJEsawXATig/dhGPAXFXOLX3VEDs5lRJfVcVT7H3AIEYepAy+DwlhZ4LSLTcOhwY/+Jo1qlv8BlYrfg8DYv3/jHF1GNCCefwNEkqZ+08g0kE6sDSMw3IK+wxyn4bkc97/1dkxh3AIEOubxh96qIrO0ZweupSOx+osrmeXFo4yR8DUG4dS5NJWFP83aaO3Sim577g0fvZB88OicXxZajszyMyX6uqgMFpEy/wux6wjJa+VM41D1CwrxtoRymdNMa2xQR/KEHg5nj5Lvxnj1O7hxGdwSmrIJfoTdNoy0N1w+F/oKVAFLw8nIxH3J2M3d9qG6/OHaqUFEtKBqmrRbG+2PdRHd0JtiH4AdCxB2m7H0A+3wiPybSh6gZI8W/pfs/Y9Yd7wMnx47QyhJyFfetaM+iy8FLHsuyEmnkjS5rAtEi2BIkY0ad2VkWci/xJAMOSNndr7h/TQQjaYEcGg+Vx4D9JGV3d0Qak4ViExTdOBI6Kfa33196dOrBGlyKHsTHVakgveL/GD2LDlbv7WTq7rrytdG8R3a+E93GHTvAli1zwlH3Oq0APFWlEmtSwAowJUoG5e3VbtxM3uFULdnw/TmE/rBsG0Zf8xj2Wp14E0VKO0aCcVaAmz8/HkIhD7FEpT1TihpqJkyyRN8qRJD0amH6NaQJMnN2NPpocUAN8BMcG+1nnc6BCFXieb0THhEdWjDZYiroHEcK3WZCahUeWgDvgLBMmrJd/dMiFjERicDbGtUom5uecKUktlaFu0FcXl3SDzfVylgcaYQ9UuITAcV2QirkghaqYnZOsw7M3yHUAZyiuQ3OPuAVQQyh/rnhDX2LmW+Md65QRGhkbWHmBV0HqJERGtK3mS8FvErZS6lNTXYkFc5ooay9rgn+aGn5E8L4MHpm2NozekG+6O48dhoHv7whHT7u6CrKp+CmS7zELxlDdxdPOWhga/DGUDmiKcpCvxUWpTxpGAc0wg06E8mNHZU0PL5OtXDMzzYI6QiGfK1gEviwHcQNCCeP+nW6AB85YjExDC7JYlJ89VOa++nlg5RJpktYFwBl4toDQFeQcEPWF2RhbCKu8CN93ZDQmLx3m1l/ff0wJdmaQkflAfbZH33C0nPguwiYadesqd/ZxnM50wPhJpB3WFyKtfJCUQzMEyFj5i+BhENMJ8b6/FXnv02fK9cGTo2r5kK2Flc7N4PCv7pc1lzsrtWtwF56YHpeuXtupKLrAJuigMrrLy8YzlPtx3NeS0cwvvx5lq6LpPHc7PmajkLN8FuoJ3K5S3LLte2KzeG3DBIwhk+BDAcZq8/OjzptlRcwER6nO0NBpO1VgyCzzisNYn4i98gqHB9BVz1p22gR5bIul6q63ftRHS4cQ8PlKyS7e4QoMVs1BUjx2QI9+HjbxFbxsR9LJdrsMNZu8d0m6oo+Cwx2GlHaKg6NKc3Dky2UJ3KXFLAXD2baEM2IPB0J3Yyqvb+2Y93WGPA267vG0CfcG53FYs23GCRuUFxtdzB2fA6lCUfxXE7CQ2D8Xm1n+MZIMl09W+pvz8i83rHh3YCQXzEybM75JD5RleKneFZvpR0E8JZ0Rm06HevJn8jIUClv5mKwbSGxJFTXmaoFUjO1lXCcue3XHnfkp1oW9ZUkuzZ3/o1G21118dVV32Q2VQenIBL/t23IXRPkdJrmMeCVkxUt+HxWXr6PrEqUdsR86MwfmOV8idyU/5R+e86bPI6NPPLNgIkW0H7verZmFPBzHkMmVXCD9uINjSY+/uEMwghV1e1FjusUuY3zyASVElTc8VLu+8PJ7NU8aJrb+l9Tz+vFd8JlPs02ZblcIVTxqE3RpcuFYYhsEC5LtlVfXpjsTapZfNwu6ES8ZFlmPsDJ5UtQEr/houe3J4drfcLVkO13ggjLUeHC9GADhvtLLAWulIQUbRRT6nE2a1Ox3Jn8DDpIknKkcf3fztPFZ36MKm3k6rvFlAPFZBvvUYo3TFZAgt3nRDBaMOJJ6vJ0tEXiJSYvWl5pAXQnZ5YTVkP4juySQQDzLZ6eg1OFrynFjqqSbXxqGDqfafdQlThvgHjS232LaGbb2YK5ZAJIXzsMjehQ8oS/fSUF37SRTx4wlW7db0vgk8OTw698D9Aj7c9o2G0ACRycMrEyZHB1+jaOgZGLa2x0kTJX5pRXFRP1qFXAgIsFtxLjIAO080Q9bwtStnqIcxEjSoFW3Gc/cHWLPqiUC+tKQAyX3zR8Ajtq6QcOIyp3sAY/KRNkWmaIAnOZ6nyPktH5Om1XKmxZgmXZs8Y6TviAEjmTZKRiNqRaXimr+epuYOVyHLIYNF+ebR1+KZ+e+tcNXuQLJCvbk1dZqGcQj578520bwU1wwSE5TIwwfKu47W1kcRa/FynEwvvRNH+CtdyLxMgKORdVzZyK/fNpXf/4MHC5WlFg4X8bvI7WnUAAi2Fbq/CeppDRL8TravlAzq4b5KGvqQFoLRuaC0ml0VNUAXdnVZfIkyyVk3IRDbCoL/Qc1BfuKiN/W3F3nmijLi8+xOeZ9wlVoM4fLWa/LJyVxWJ466nDJgxpVsoEbs0O8Xivu0jguIVlZ5kM5HyriH/ZbJUbd2RJCSp1j9TovYu9hsfLuqODkYcTjM6MZo156syc6ejy7YyI41cApjj/k1Xo8fGite3AnysJb6y4yov4nFFSymgWLE+bOEcnVs/2yT0MrtYY9xyytllnkT1chmvDOyVF0fRZj7ZMLHLYjhPPEbKVcs6qgKv2UCYYZlDQFq6ShbYCNMq8JwOTDHh3RIY/dXEvfahQ6b0CptPO9Dz51RyzPj/ZkEkkjJYvKf+Ia2MOhhzbRSCdfRzMgdimXu1643vdTmw8/4rdcSPS6Rbdx4986Jo+qgYZOzSrds46JtBHGYRWlRIB+It0p7iCD19UxDdaqZ87gRQtgYEJq+RrY7g9Pa6/QmS+SNMp8DkSkgZ7DcsxkotX9nkd8Gf/oSuW+J5s0ZsMqAvOl3g9IJoT4Q9SiL7TOF6arERyeLjFjzd8UuGwfrjfaP5aR/mTA5bR0noarhdCPngdW8XGgy5o5LVzrTh9sLIWNShMRCmHFDy0P8wxJ0F9LA8TOkaX/idletPE41mhKcQ0Ji40Fc11JMlr3uwAXKbZvlrLKncJM55VIp8rx2kWs6Zku5T5yVq72Uk8O5/c62ohDGCJL0WpaOKAoI3hT9o2St9fuxMN+bWctmi4eMR/WUzf3f7xerm14XpVq/oC0NDP2XuEsb8Ykp3qAbVSkXqvtMeZReWlTa15eFCmA036AzM+klOvMyPbk49am2W+HmAAS5QnBTDt+x8f1XJqUo/0RLLFDx2Hq9NsAnVRUqlu/7cfwjw9I1BHTfNseRcQus/o14g4CRJaSf3ht+hFh3xQKiiiHhGHEIedOADuCh4LsHGv5HKFkX6vnNKAQEVI8scc2g9SD7FYqdmPfObnmuGF+FqVwfCBs3ur9CBk+UJSprXMIGeSuFDQ9a4lN1kWTlLsqg8zOGmS3EVmYnwVJlIVhLWKSlP0Ar4BlsNglMr721MZqQ6ukQFs5wYFA4M5qk4B4bEjzXd9o3+4+vlZTbrUsxfng6uLiNnm3/nZGZMnwjPM5PBhzw2paZIQzsn31xC1IYCxzzis2IWRSj2ae+D5eo+2LDIv2tUsA03ZG+O+X76D5QjS9owYt7JJrtu5khyk6pzX9bW+hl4HqAtPFk+QiRCO0lf3TdNLlX6apq+9zsQWlPz+Vd8cXbTtVLsCKMzUdEiKv2+1bHwfuzrDenM6iE7El3yyxFI3MjjXZuuok7UCITsUVZmyIPAs7VSFgnuG0QGGM4/zmzWCtnUWKgOACLbOzDJEogHfj5uEUswieH+oYbyplB3lPW/4MDzzaIFCZbmjWw9c/ZP2Cdf3arwzoxVJv6T6sU9Jl6Zbflxpgtm+VGD/UQJpRGkp6EC+sUq9m2IgvG4O9LnT9A3u2TK6xyyq56Lypg9QPJ5u+rH1PepLiM6rZufvvKIiRUyQauwnOSbL/UaL+/WwdLByThkH8gSuOyLgGRbQ22rjWIJshe5155NgqXcEl6IrKQg+ZIycPaopensiWxz5ot9DvK4CtjOYoIlAjsIRg6fVGI6I3gGKEelV1HsnEnry5gKWSi5fNpP3mqU9172Z+e14UxXMbreTtjQ5zB/vEPuPJD2ATyyVOP8kYstk/lOcMusJnM44H+rqENbScR2Irqd37+OqPLcbxLDOtNLSPmk/iTsZhu+HIrPqJtPP3j22sJCbS2WX8pAk3xSiRZ2K+fDZdRqBvH0Nemh+FJHeTwU+5FPR1S6qSiZm16ofiVDytkejM3qrc65qTYA+/XB8IxVsL5tx8Ztw45VyiYkbrG3iEfQAm0aLG6P6aExjTBvzSXFV5lWYt2baFd2tAd3kKvygYV2+/N2WvwHf+/DYVZ/GWdqRrrghAaqPvkk+rRKe//SPrrE5zJTMFcBH5E5FrPnAbROjD26UoRBPKUzWLBNER8xr7pLFjiHORayGOPpHPwNuEZtC+hRS014Pe3kttNM9M9R7/9fGV7Gato3FtDoR0atOaKE8oBFqDVRCXFykoTKxZQdRYGeLqJNTZZOVMUQocw5U5qeiB1V4f5ZYeAzsHEpkV+Kkn4yWgBADFxaqWnioVKyiPS58u0G9/xCk/8NoRnnIMUpdmRMK9A4VGc9hJO7CHc68F6uOe6gdcT77lH19Yu4wY9tdRTxTrL6LzO3gMZou06Y5NwCwhmtCokhAzqjjn2nfRkqKWkO3G4TpipQ34a/XruF9gzYMeYVhlTsoY+RyGA2hf9sf4AcxO0P9+tmBXQHmK1B+c1gpJW+qdXnUMYQJ1Zo8UQu+xniuf8zeyjGKqHvYt0S2L2MPihMOthNfqrdvGPZJ9s7Hvu7hOjaCw2DX2TPPm6rxYLcKmym5YH4S5yLO1/tX67J9gzg78I6ztLVgMBZy6r2eUPi4Xq1/iL1EorQDkYjm/PdKFeKaos5crPX+SGEpdncHiMcmV6YTFMdMqzXt8UAYC9thYO2tH//j7vBGSRN5oyolrlXnN/3NT4VrRKg/N3Ci22Kb8ROZ1v0FnkeTy0Mk+qzC6gxI6CRZxHSWBXLNuEuKrrxjkCVlKf2y5RgCF0dzLryUUY+VfOt2HxhgQMGqsihRb6o0as69IWzjl/sw4mtN6tA6BShX05yKBYh9XrauXR2dSfGLoFMN/tkBavqKuj86zBdi0RNH+3V5CdeXOcYga2AYZpR+KbtKE0LFSZmVG7jKF2z2L9ZOZ5YV9kO1PJ23qsHHgtXLmKSTPowajtRgnMVRaz0EWWmPZiC7nY8VZRiSzDC+noH7B0yanrbTUucQLmEErlu2Sh3Q8/ssCgPKjVui3qdh/b3ZOqS8h3Zi8h3yhQkPXGcGBkoZHRuyIldlQLrrLXzoBbtRRxvUodHcILvh0igF2A6gv8NmY6qh/rZpXq68GBGNnEaZEqp4qTpgbRFMiikvtxR7i/lV3lFrsQEsgMmbCTgKhqUn5SN45bFPRri4L+UbhgiGqB30191pyM470cxGeEw8V+hI/cdyjTUF6iyzukaB5uGrQNx2eX/j6p0C5Jl+ii6bXLB9V+08fIi48ZJcmoc2qwsOLNXYfbZcbtoUUc0xVWzN3ggSm1dsMuATk4Fata3Wy0XMiWNMGJUKkyRjuUR5osr6GjMQ4u/eZgrNK69YILN4RyMWAhPX5PkSLHwOKommoHx5Vk1rdpmVCCOqRJ44dsL219sxxb/9pFwM0DMA3LzJhczEq00V7RAMW31KaLFx2sFmAnYMLldphuTwAxoBd4XTxwl6EyBkJqPDfnFHrSleUoYm1zfGl+tEzIONYNQdmOtMfEH9Xpcf69vnB0TYvHBRVLuN99j7WdUaJJ8wXRkjSrg8DXpoHajtz08L9nhAU4YjPGNFc0vBTPvt0gLWGa7L8U9ZTPCGjB87vhGrbXWBNoYnR11KFyoyKm9ldTEkyzn5EjCIC3pyO3D/sUGwasBfkxJ17wLnEoaceRWfFRrGCmSwBlKv0xts+8SNuRwoTEZNaV7O8hsa4nZvWnjfJTAfaWuj8KIo4bYrL/vTTIrZNpWK5cBlj1hk/YwxpOhdXyr7OxVUAdwKiMAJah8l+/5RLGPFvCO4qqiVIh62NbbA7+K2bAJQ/gcVUaZNiaRAIb22mGY2zVAgxmhmnqkY1uvvHpxeH2gzaGr4lpyfv9fugqC2gbVWgYXzJoNmT7pjZGS/VnEY+GuvUleK/QAIcnFiPpmFVMOIEKvZy+05+55UQAJMj/DSV+Kh2UqdlVS4wNS3QTgkqQV2l/YwbT6DzqUq0CjxOrJ/r9U/GyBDMCtGvKTSZO5gwQhA/fRLjFw03WRDsoUkiqf78OLQkxChGYvuRXDXX+JvfumjCtsipoYbUjyL7I0IvEt7tDWyghcJUExL4LoAetMJ2dqVDcmgE4gcghYCGc3umZrUNCqJHReoQukIYg1HQMizB4fDzWJBegyEDe8dNg5l3AQww3+lFAPTYoYpob7PhWP2gz/fqpviaWpmFBRQLcc/cgcTl3gfFdS6knEnXvi5/T8A435apg+nAaY0G/pi3i2N+Ag3dnTejXwZkVm3yTZLxDwXMULM9RYQVcdWYhLdtNtBwBx3Lob5cuaI9WUlUnhSsdK5JBiz7qiWgOKJQbpjY1njt60msy7gQrx8wqnpghfhZMAt4222IE6b//ME5Zxr/3gEqjlAIkSoldP4oQmOfg3OOMV2uJOqW8aoDNDe/Xj0jhSUmARUYWWton64d3CBsrWj517AEJ8ixnumDEE+o3HxscscQBTkTJZ7QgddOtcr/c15Z7qekQ9tSRXz5XzqB00aKY/YfEMEJ0ldhnLvXIVnPer5cgWZvvs8ZKUl9BPwv4Ey5tbcSs8RDIPJKW4i8bl6YeisLg4g/7+R4GGBPbTAPFrcrIBGheZzoyopqtGDP68awIdYfEVnF+bZIpx3fvsEa0dI9zppUGRVlL2ObQXtljEOZIIWVYjRZwXsb1ni+P49fyRUo7XjUQpDvN7TxE8RPyw8T0L8JZE7kB7EJKYqE514Ynz54Q7RzU/DA9W67bxb+R46rV1ZD9tXc4j4dxgzwh6C1tokux8cLjbQAPo35NTI9djpBwBWfK//TVM8ycZrZe7r4mJsTVUDfi7KdDZQuPfjzTabo9vlKGpcAlMifAD/Y+TemnPRzE+LqUjT5Z50q9uFHcnC+PXeRXai4vAEPEcFMJzpBdHx9lmkshd0iyf0Mh/uf6dRQ3ujpugzwbPiRy9CYj/XlTtaBp/hnAYpDU4vRbDidIy+fJKc/BgaG5Pdxjd828Dq2R27ubXClsKGeGBgVfIZXAB/N1NKAYAzisvDqZUeQ5pMiT4q2mWXYLZwmKdj3qlqJVqt2487XqZJLfEoG2SrzZWBXvfPQFPMAOcuBxSul8+wF08vE/yi2qZvcnk2f+/MaN5aTNMAV/SlESO2JaDjo5dBXuw3GWFvS/1+L2lLj2XZyk44uPvQi22jgMkALx2/z7a4keyVbDEyxIvXPgByv2JnetU4G90gV/UV1a3Mja7EVHcHJHA/ZqD2yY5me9skFId5hKj/qfpJUUt3wzlrefL+O1X1xqJeF33eH+Zd5uDQ6VoCAYOIj7L1QTflrGzmkqP/nqK/V8NoE4rrO7vkBhVKBqV2WB3gV9NGy3ZkLLAYsLU6aYnU2CpBnZ0iCjh255EY+SM2XbGUbqjQ9VQLC3CUf9fHvh7+1/DQJN3DUY6Xf0uvAXyY+3fB/UnekRAma5IMsIFJBRdFVit6VlTpYDyFkXWuSpq8Xe8Siak2wvVU080zEtde4ej2O0qzqB2c9uyrxwEXALLQSwmn2MVIJadX4E1rdGbp6ftm8qwxumRWf03g0tdFVsUjHqkMEV9iY2vHX1Nuge8B3korX4JCVkZnpU4DYOH3WXweJM+XY9vFvft9pbE8e61/0ap1Ay3tsPlJSEFLlOBIN9kn2JIJfK3/fdsa/dDRbA5Ds6VH65rG/Dj/tp1fwoMyP4zAOeDrmGY5H73/EYCKCqOp8LJqFYJ8lCEpPw2H1r/6cYmhe5oqj8Lf2NdK+Ini9DuxWWYz2+NVRHiuHLwtL+Xi0XO1gcFiRJLPmNw3CaLEzI6yYAGWYoHFontfk/9ZtqcY+zc5ISR3nRnxBUWq9ZRiTxgMcqiRMxNhemEno14LIV1JWrJYNU4x3XMW4tk87bQ60EZ5jTnnRmtoRIFDvFKuYCHbAdohWvHbKc31STkN0RS3ucvmuE0Tn40Z3MCq3nuAEAY0H8KzkSMpvtYNctgQR/7ZTo/+MnMrhQ9HuLKiNa61tdrzOLmR5nBd68zOuhDLZAVhvzIajVbILOuQgR8AunrL4EtbzAZcicS6JsIe5nZCB4qeNPn+j6Z05K5STmWbzopAtd3knllG0ri2u/rzZ9+lCRS/PfRLFX3oJVZcIJW9U7pNAILygy8+KNCoaor4DMrNYZWqDtcKmZLg7FSRomqaobNnb6Z8fFur6FbV8AWMy1rYmrpLHykbKBsx+0iaGI86poO6YuuYgnlU6Tc08pP68nCQdA6y5Dtz/yi2DK8xxF6M2gUSl7AYfD+I2VfpslNNFjClhCx9GdtJvh4aS7vQM3+6yTLR8PSZil4gnt0MN5eCRJQauHUI8sh0fgAa0RcddXEdlXF7gGoMGDI0n7+OLTd+q6TU5XmUePLo54QED/ntMbJvsYFeCErU2ym6ISkKYI06V68tLtQqxYOrA8Pn8SUlAfEj6NlvaC8+AQIAKwL3vKGM4VUoR/5l6q6Bl0t8dVy2BZ6X+W72vQ+R/LN2OL6+hEAVB2FMGeb/EsF/UoOZh51k7xL+AwUbnDUiQvmeF0qP3FhmnYsMWQD4MXon2oRkRo4TBF1wOoLrwbBsyopiE3zQxAGu3KChvaiwzOzh8s0kLpTZ/DrwZDlYkYuUZ3n2BiaUWyPGk/girmyf4GhToslg4f9qdgKG36Vm1+op6QSLiOXJAzTF19EMqUgi+1l7Gq5iSRFq757iLNlfZPo4zXdhD7Ia638spsRYu6MvJv/UTWcPahup9cKj8W5pIqy4kqIpeqz5B/gOXR1gZdZC7tzPTDUgvVvF2Lzx78fgAXSBtcdcjH2uZMTMeslv4KoEt2H4bw+woJuAqClb+tR+MdLTCeWCtqX8uHE1fGcAf8Hy4GX2+9jHdVx/IGmLm1wGpK4JEm6IYbNY/pZJGeIdqYLOOJWduyCsd+z71TVU2QvWznQFDiXMo9/2stRF6sGv3gEN5O7vt/cOR1cFadnkSq09RN39u6jUiSNhnkXhvmz8tyt0iFUu5c7C68VRmLV0S7E7hp3ClQbZ2UPCaCyIXVeeOFHQl021tonDHQvB9+ZyOh76hpyvcEVlIIrkiCnfAGPzHAYCSxWSEtE5unluhmSmjzr72Qcnh5I4YmO/sCSV+QARz2PgK1kWFM8iPwNDpIm8tzfEY1+/+UcRH3YYiPbi9JRsNVMOcNhVbbD5AH+XIdhZ0ibRtwtDwI+e/Q/LxdNHGbebN7uns3RRz9bN5X8CHjjuBKCUW5VDM8YEiIl/AYY4ycsrRRtBxTsyHuawBMRmZ6NWN4oKOMXvzVzavH4HH5yxwJgWYuAl+vTMrJPnMS+xpY+OYInTFXOGr9bBum/bzBbMrOtK+eu3W9NQodex8sU2jwyxwpcAWJgirTVOVrQNCgpNrGMDyIxVQDProyCHK+9HwETOhDKJflxBRvijsnVD3lwx3A6u5ZVp/9EoPgtlljWjYrOV49MVl5p3H0LpALygats60whrTuCdFLs95l+L6UuZGwt8dmOWn1/vHRLpeQ1matENzDR18Ewhy0PNQrPgfQA1B5T7HCvxv17hfzV/zKY4Tg7FF9E+sXN2ZCft92lzBcxSh0cZPuFg8FnSfL+tI6JO9uPV+Qr5RNAOOV8/3FmrPoLKCPahqh+g0fpt0eYqMkcAA");background-position:55% 50%}
#via-access-choice .via-access-card--guest::before{width:48%;top:12px;bottom:16px;background-image:url("data:image/webp;base64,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");background-size:contain;background-position:center 41%;mask-image:radial-gradient(ellipse 66% 54% at 55% 48%,#000 47%,#000d 65%,transparent 99%);-webkit-mask-image:radial-gradient(ellipse 66% 54% at 55% 48%,#000 47%,#000d 65%,transparent 99%)}
#via-access-choice .via-access-card::after{content:"";position:absolute;z-index:-1;right:-17%;bottom:-24%;width:76%;height:59%;border-top:1px solid #fafffccc;border-radius:50%;transform:rotate(-24deg);pointer-events:none;background:linear-gradient(175deg,#ffffff25,transparent 58%)}
#via-access-choice .via-access-title{display:block!important;max-width:62%!important;font-size:clamp(20px,5.9vw,28px)!important;line-height:1.12!important;font-weight:770!important;letter-spacing:-.7px!important;color:inherit!important;margin:0 0 7px!important;text-shadow:0 1px 2px #0000000b}
#via-access-choice .via-access-desc{display:block!important;max-width:55%!important;font-size:14px!important;line-height:1.38!important;font-weight:450!important;color:inherit!important;margin:0!important}
#via-access-choice .via-access-card--guest .via-access-desc{color:#49646b!important}
#via-access-choice .via-access-cta{position:relative!important;display:inline-flex!important;align-items:center!important;justify-content:space-between!important;gap:9px!important;min-height:44px!important;max-width:100%!important;box-sizing:border-box!important;font-size:clamp(12px,3.7vw,15px)!important;font-weight:750!important;line-height:1.15!important;white-space:normal!important;letter-spacing:-.2px!important;padding:7px 8px 7px 14px!important;border-radius:999px!important;margin:16px 0 0!important;border:1px solid #ffffffaa!important}
#via-access-choice .via-access-card--account .via-access-cta{color:#083832!important;background:linear-gradient(145deg,#fff,#e6f5f0)!important;box-shadow:0 3px 10px #002f3545!important}
#via-access-choice .via-access-card--guest .via-access-cta{color:#fff!important;background:linear-gradient(150deg,#0b957e,#00594e 72%,#004a40)!important;border-color:#12a890!important;box-shadow:0 5px 11px #0c766b32!important}
#via-access-choice .via-access-arrow{display:grid!important;place-items:center!important;flex-shrink:0!important;width:28px!important;height:28px!important;line-height:1!important;border-radius:50%!important;font-size:20px!important;color:#fff!important;background:linear-gradient(140deg,#087667,#034037)!important}
#via-access-choice .via-access-card--guest .via-access-arrow{background:linear-gradient(145deg,#fff,#d9f0eb)!important;color:#07574e!important}
#via-access-choice .via-access-protection{display:flex!important;align-items:center!important;justify-content:center!important;gap:9px!important;margin:7px 0 4px!important;color:#46676c!important;font-size:13px!important;font-weight:600!important;line-height:1.4!important}
#via-access-choice .via-access-protection img{width:23px!important;height:23px!important}
@media(max-width:345px){#via-access-choice .via-access-card{padding:17px 13px!important;min-height:175px!important}#via-access-choice .via-access-title{font-size:20px!important}#via-access-choice .via-access-desc{font-size:12.5px!important}#via-access-choice .via-access-cta{font-size:12px!important}}
@media(min-width:600px){#via-access-choice{max-width:590px;margin-inline:auto!important}#via-access-choice .via-access-card{min-height:230px!important;padding:25px!important}#via-access-choice .via-access-desc{font-size:16px!important}#via-access-choice .via-access-card::before{width:43%}#via-access-choice .via-access-title{max-width:60%!important}}
@media(prefers-reduced-motion:reduce){#via-access-choice .via-access-card{transition:none!important}}
`;
   document.head.appendChild(style);
  }
  const stage=original.closest('.wizard-step'),hint=stage&&[...stage.querySelectorAll('p,small,div')].find(el=>el.children.length===0&&ViaLanguage.source(el).trim().startsWith('Tu PIN se puede recuperar por correo verificado.'));
  if(hint){if(!guestIdentityHint)guestIdentityHint={node:hint,wasHidden:hint.hidden};hint.hidden=true;}
  function card(id,title,desc,action,guest,handler){
   const button=guestNode('button',id,'via-access-card '+(guest?'via-access-card--guest':'via-access-card--account'));button.type='button';
   const h=guestNode('span',null,'via-access-title',title),d=guestNode('span',null,'via-access-desc',desc);
   const cta=guestNode('span',null,'via-access-cta',action),arrow=guestNode('span',null,'via-access-arrow','→');
   arrow.setAttribute('aria-hidden','true');cta.append(arrow);
   button.setAttribute('aria-label',action);button.append(h,d,cta);button.addEventListener('click',handler);return button;
  }
  const registered=card('via-access-registered','Con mi cuenta','Gestioná tus reservas y próximos viajes.','Ingresar o registrarme',false,guestRegistered);
  const guest=card('via-access-guest','Como invitado','Solicitá tu traslado sin crear una cuenta.','Continuar como invitado',true,async()=>{
   const btn=$('via-access-guest');if(!btn||btn.disabled)return;
   const epoch=identityEpoch,attempt=viaContactAttempt;btn.disabled=true;
   let allow=false;try{allow=await S.guestAccess();}catch{}
   if(epoch!==identityEpoch||attempt!==viaContactAttempt||!panel.isConnected)return;
   if(!allow||current()||hasSession()){guestRegistered();return error('Ahora es necesario ingresar o registrarse. Conservamos tu viaje.');}
   if(!showGuestContact())guestRegistered();
  });
  const protection=guestNode('p',null,'via-access-protection');
  const shield=guestNode('img');shield.alt='';shield.src='data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="%23047e75" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"%3E%3Cpath d="m12 2 9 4v6c0 5-4 9-9 11-5-2-9-6-9-11V6z"/%3E%3Cpath d="m8 12 3 3 5-6"/%3E%3C/svg%3E';
  protection.append(shield,document.createTextNode('Tus datos, protegidos.'));
  panel.append(registered,guest,protection);original.insertAdjacentElement('afterend',panel);
  changeStep(2);return true;
 }
 async function enterContactPolicy(epoch=identityEpoch,attempt=viaContactAttempt){
  let allow=false;try{allow=await S.guestAccess();}catch{}
  if(epoch!==identityEpoch||attempt!==viaContactAttempt)return;
  if(allow&&!current()&&showAccessChoice())return;
  guestReset();remembered();changeStep(2);loadCaptcha();
 }
 async function submitGuest(){
  if(guestBusy||!guestDraft||!guestMode||step!==3)return;
  if(current()){guestRegistered();return error('Ingresá con la cuenta activa para continuar.');}
  const p=trip(),v=validTrip(p);if(v)return error(v);
  if(!guestCaptcha){showGuestContact();guestRefreshCaptcha();return error('La comprobación de seguridad venció. Reintentá.');}
  guestBusy=true;const revision=guestRevision;const confirm=$('verify-and-book');delete confirm.dataset.originalMarkup;onBusy('verify-and-book',true,'Confirmando solicitud…');
  try{
   if(!await S.guestAccess()){guestRegistered();return error('Ahora es necesario registrarse. Conservamos los datos de tu viaje.');}
   if(revision!==guestRevision||!guestMode||step!==3||current())return;
   const result=await S.createGuest({...p,...guestDraft,turnstileToken:guestCaptcha});
   draftCompleted=true;clearDraft();guestReset();window.dispatchEvent(new Event('via:booking-completed'));
   location.href='./reserva.html?id='+encodeURIComponent(result.id);
  }catch(ex){
   if(revision!==guestRevision)return;
   if(!await S.guestAccess()){guestRegistered();return error('Ahora es necesario registrarse. Conservamos los datos de tu viaje.');}
   showGuestContact();guestRefreshCaptcha();error(ex.message||'No fue posible confirmar la solicitud.');
  }finally{if(revision===guestRevision){guestBusy=false;onBusy('verify-and-book',false);delete $('verify-and-book').dataset.originalMarkup;}else {const confirm=$('verify-and-book');confirm.disabled=false;confirm.setAttribute('aria-busy','false');delete confirm.dataset.originalMarkup;}}
 }


 function changeStep(n){
  clearError();step=n;document.body.classList.add('in-booking');
  document.body.classList.toggle('in-identity',n>1);
  document.querySelectorAll('.wizard-step').forEach(el=>el.classList.toggle('hidden',Number(el.dataset.step)!==n));
  $('wizard-progress-label').textContent='PASO '+n+' DE 3';
  $('progress-bar').style.width=(n/3*100)+'%';
  wizard.scrollIntoView({behavior:'smooth',block:'start'});saveDraft();
 }
 function remembered(){
  const person=profile();
  hidden('known-customer',!person);
  if(person){
   $('name').value=person.name||'';$('phone').value=person.phone||'';$('email').value=person.email||'';
   $('known-customer-title').textContent='Hola, '+String(person.name||'').trim().split(/\s+/)[0];
   hidden('phone-first',true);hidden('return-form',true);hidden('new-account',true);hidden('turnstile-box',true);
   $('identity-heading').textContent='Bienvenido de nuevo';
   $('identity-description').textContent='Tu cuenta sigue verificada. Continuá sin repetir tus datos.';
   if(!$('known-next')){
    const button=document.createElement('button');button.type='button';button.id='known-next';
    button.className='primary-btn wizard-next';button.textContent='Continuar con la reserva →';
    $('known-customer').appendChild(button);
    button.addEventListener('click',()=>openConfirmation(false));
   }
  }else{
   hidden('known-customer',true);hidden('phone-first',false);
   hidden('return-form',true);hidden('new-account',true);hidden('turnstile-box',false);
   $('identity-heading').textContent='Tu celular, tu cuenta';
   $('identity-description').textContent='Primero identificamos tu número. Si ya tenés cuenta, no volvés a registrarte.';
  }
 }
 function openConfirmation(reset){
  needsPinReset=!!reset;draftMode='confirm';
  hidden('verification-group',true);hidden('booking-confirm',false);
  hidden('pin-create-group',!needsPinReset);
  $('verification-heading').textContent=needsPinReset?'Recuperá tu PIN':'Confirmá tu traslado';
  $('verification-description').textContent=needsPinReset?
   'Ya verificaste tu correo. Elegí un PIN nuevo y confirmá tu viaje.':
   'Tu cuenta está verificada. Solo falta confirmar la solicitud.';
   const summary=$('booking-confirm'),person=profile();
   summary.replaceChildren();
   if(person){
    const first=String(person.name||'').trim().split(/\s+/)[0].slice(0,40);
    const heading=document.createElement('strong');
    heading.dataset.greeting='1';heading.textContent='Hola, '+first+'. Tu cuenta está verificada.';
    heading.style.display='block';
    const contact=document.createElement('small');
    contact.textContent=[person.phone,person.email].filter(Boolean).join(' · ');
    contact.style.display='block';contact.style.marginTop='4px';contact.style.overflowWrap='anywhere';
    summary.append(heading,contact);
   }else summary.textContent='Cuenta verificada. Confirmá los detalles del traslado.';
  $('verify-and-book').textContent=needsPinReset?'Guardar PIN y solicitar traslado →':'Confirmar solicitud →';
  hidden('resend-code',true);
  changeStep(3);
 }
 function resetCaptcha(){
  turnstileToken='';
  try{if(window.turnstile&&widgetId!==null)window.turnstile.reset(widgetId)}catch{}
 }
 function loadCaptcha(){
  if(S.isDemo()||hasSession()||!window.VIA_CONFIG?.turnstileSiteKey)return;
  hidden('turnstile-box',false);
  const render=()=>{
   if(guestMode||widgetId!==null||!window.turnstile)return;
   widgetId=window.turnstile.render('#turnstile-box',{language:ViaLanguage.code,
    sitekey:window.VIA_CONFIG.turnstileSiteKey,action:'otp',
    callback:t=>{turnstileToken=t;},'expired-callback':()=>{turnstileToken='';},
    'error-callback':()=>{turnstileToken='';}
   });
  };
  if(window.turnstile){render();return}
  const existing=document.getElementById('via-turnstile-lib');if(existing){existing.addEventListener('load',render,{once:true});return;}
  const sc=document.createElement('script');sc.id='via-turnstile-lib';
  sc.src='https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
  sc.async=true;sc.onload=render;document.head.appendChild(sc);
 }
 function beginSignup(){
  clearError();registered=false;draftMode='signup_details';
  hidden('phone-first',true);hidden('return-form',true);hidden('new-account',false);
  $('phone').value=selectedPhone;
  $('identity-heading').textContent='Te damos la bienvenida';
  $('identity-description').textContent='Completá tu registro una sola vez y validá el correo.';
  resetCaptcha();loadCaptcha();saveDraft();
 }
 function beginReturning(data){
  clearError();registered=true;hasPin=!!data.hasPin;draftMode='trip';
  hidden('phone-first',true);hidden('new-account',true);hidden('return-form',false);
  // Primero ofrecé los tres métodos. El PIN requiere configuración previa; la huella, una passkey registrada.
  hidden('pin-login',true);hidden('return-otp',true);
  $('recognized-email').textContent=data.maskedEmail?'Correo vinculado: '+data.maskedEmail:
   'Elegí cómo querés ingresar.';
  $('identity-heading').textContent='Ya conocemos tu cuenta';
  $('identity-description').textContent='Elegí entre huella, PIN personal o código por correo. No repetís el registro.';
  $('return-pin-option').textContent=hasPin?'Ingresar con PIN personal':'Crear mi PIN personal';
  const supported=Boolean(window.ViaPasskeys?.available());
  const passkeyReady=supported&&Boolean(data.hasPasskey);
  const keyButton=$('return-passkey');
  keyButton.disabled=!passkeyReady;
  keyButton.setAttribute('aria-disabled',passkeyReady?'false':'true');
  keyButton.textContent=passkeyReady?'Huella o PIN del teléfono':'Huella: activar después';
  $('passkey-availability').textContent=!supported?
   (location.origin!=='https://viatraslados.com'?'La huella se activa únicamente en viatraslados.com.':'Este navegador no permite el acceso biométrico. Entrá con correo o PIN.'):
   (!data.hasPasskey?'Para activar la huella, primero ingresá por correo; te ofreceremos vincular este dispositivo al confirmar el viaje.':
    'Tu dispositivo ya tiene un acceso seguro registrado.');
  hidden('forgot-pin',!hasPin);
  hidden('turnstile-box',true);feedback('');
 }
 let viaContactAttempt=0;
 $('start-booking').addEventListener('click',()=>{
  guestReset();++viaContactAttempt;onBusy('to-contact',false);
  // Cancel previous draft's transient verification state but keep the real
  // authenticated session, customer profile, PIN/passkeys and account binding.
  ++identityEpoch;
  clearDraft(true);allowDraftCreate=true;draftCompleted=false;draftMode='trip';otpAt=0;otpMasked='';
  grant='';selectedPhone='';verifiedEmail='';signupPayload=null;
  registered=false;hasPin=false;needsPinReset=false;enrolled=false;
  resetCaptcha();
  // Ignore late route estimates from the previous draft and clear cached route key.
  ++routePending;tripLast='';
  routeFeedback('Elegí origen y destino','Mostraremos los kilómetros por carretera.');
  hero.classList.add('hidden');wizard.classList.remove('hidden');changeStep(1);
  scheduleRoute();
 });
  $('wizard-back').addEventListener('click',()=>{
   ++viaContactAttempt;onBusy('to-contact',false);
   ++identityEpoch; // Nunca navegar luego de una validación obsoleta.
   if(guestBusy)return;
   if(guestMode&&step===3){guestDraft=null;showGuestContact();return;}
   if(guestMode)guestReset();
   if(step===1){
    clearDraft();cancelRouteTimer();++routePending;wizard.classList.add('hidden');hero.classList.remove('hidden');
    document.body.classList.remove('in-booking','in-identity');
    // Home is a single viewport. Do not align the hero below the header.
   if(document.activeElement instanceof HTMLElement)document.activeElement.blur();
   const resetHomePosition=()=>{
    if(document.body.classList.contains('in-booking')||hero.classList.contains('hidden'))return;
    window.scrollTo({top:0,left:0,behavior:'instant'});
    if(document.scrollingElement)document.scrollingElement.scrollTop=0;
   };
   resetHomePosition();
   requestAnimationFrame(()=>{resetHomePosition();requestAnimationFrame(resetHomePosition)});
   }else {if(step===3){draftMode=hasSession()?'trip':'signup_details';otpAt=0;signupPayload=null;verifiedEmail=''}else draftMode='trip';changeStep(step===3&&hasSession()?1:step-1);}
  });
  $('to-contact').addEventListener('click',async()=>{
   const p=trip(),v=validTrip(p);if(v)return error(v);
   const epoch=++identityEpoch,before=current()?.sessionToken||null,attempt=++viaContactAttempt;
   onBusy('to-contact',true,'Comprobando tu sesión…');
   try{
    if(before){
     const verified=await revalidateIdentity();
     if(epoch!==identityEpoch||attempt!==viaContactAttempt)return;
     const after=current()?.sessionToken||null;
     if(after&&after!==before)return;
     if(verified&&after===before){
      $('name').value=verified.name;
      $('phone').value=verified.phone;
      $('email').value=verified.email;
      remembered();
      openConfirmation(false); // Paso 2 omitido: el servidor ya validó la sesión.
      return;
     }
    }
    if(epoch!==identityEpoch)return;
    await enterContactPolicy(epoch,attempt);
   }catch{
    if(epoch===identityEpoch){validatedToken=null;guestReset();remembered();changeStep(2);loadCaptcha()}
   }finally{if(attempt===viaContactAttempt)onBusy('to-contact',false)}
  });
  // Initial validation is performed after all wizard/address scripts are installed.
  window.addEventListener('via-customer-session',()=>{
   const next=current()?.sessionToken||null,changed=observedToken!==next;
   const hadVerified=!!validatedToken;
   if(changed){observedToken=next;validatedToken=null;++identityEpoch;if(guestMode){guestReset();draftMode='trip';if(!restoringDraft){remembered();changeStep(2);loadCaptcha();return;}}}
   if(changed&&!restoringDraft){selectedPhone='';grant='';turnstileToken='';if(hadVerified){clearDraft();draftMode='trip'}}
   if(restoringDraft)return;
   if(changed&&hadVerified&&step===3){
    $('booking-confirm')?.replaceChildren();
    remembered();changeStep(2);loadCaptcha();
    return;
   }
   if(step===2&&draftMode==='trip')remembered();
  });
  window.addEventListener('storage',event=>{
   if(event.key!=='via-customer-session-v1')return;
   const next=current()?.sessionToken||null;
   if(next===observedToken)return;
   if(guestMode)guestReset();observedToken=next;validatedToken=null;++identityEpoch;clearDraft();draftMode='trip';
   if(step===3){$('booking-confirm')?.replaceChildren();remembered();changeStep(2);loadCaptcha()}
   else if(step===2)remembered();
  });
 $('forget-customer')?.addEventListener('click',async()=>{
   ++identityEpoch;validatedToken=null;
  clearDraft();draftMode='trip';await S.logout();selectedPhone='';grant='';$('account-phone').value='';
  remembered();loadCaptcha();
 });
 $('change-phone')?.addEventListener('click',()=>{grant='';draftMode='trip';otpAt=0;clearError();hidden('return-form',true);hidden('phone-first',false);hidden('turnstile-box',false);resetCaptcha();loadCaptcha()});
 $('registration-change-phone')?.addEventListener('click',()=>{grant='';draftMode='trip';otpAt=0;clearError();hidden('new-account',true);hidden('phone-first',false);hidden('turnstile-box',false);resetCaptcha();loadCaptcha()});
 $('phone-lookup').addEventListener('click',async()=>{
  const phone=$('account-phone').value.trim();
  const digits=phone.replace(/\D/g,'');
  if(digits.length<8||digits.length>15)return error('Ingresá un número de celular válido.');
  if(!S.isDemo()&&!turnstileToken)return error('Completá la verificación de seguridad.');
  onBusy('phone-lookup',true,'Buscando tu cuenta…');
  try{
   const data=await S.identifyPhone(phone,turnstileToken);
   selectedPhone=phone;grant=data.grant;resetCaptcha();
   if(data.registered)beginReturning(data);else beginSignup();
  }catch(ex){error(ex.message||'No se pudo verificar el número');resetCaptcha()}
  finally{onBusy('phone-lookup',false)}
 });
 $('return-pin-option')?.addEventListener('click',()=>{
  feedback('');
  hidden('return-otp',true);
  if(hasPin){
   hidden('pin-login',false);
   $('return-pin').focus();
  }else{
   hidden('pin-login',true);
   emailForReturning(true); // Registro seguro del PIN luego de verificar el correo.
  }
 });
 $('return-pin-submit')?.addEventListener('click',async()=>{
  const pin=$('return-pin').value.trim();
  if(!/^\d{6}$/.test(pin))return feedback('Ingresá tu PIN de seis cifras.',true);
  onBusy('return-pin-submit',true,'Comprobando PIN…');
  try{
   await S.pinLogin(selectedPhone,pin,grant);validatedToken=current()?.sessionToken||null;remembered();
   openConfirmation(false);
  }catch(ex){feedback(ex.message||'PIN incorrecto. También podés ingresar por correo.',true)}
  finally{onBusy('return-pin-submit',false)}
 });
 $('return-passkey')?.addEventListener('click',async()=>{
  onBusy('return-passkey',true,'Verificando dispositivo…');
  try{await window.ViaPasskeys.signIn(selectedPhone);validatedToken=current()?.sessionToken||null;remembered();openConfirmation(false)}
  catch(ex){
   const message=ex.name==='NotAllowedError'?
    'Se canceló la identificación del teléfono. Podés ingresar con PIN personal o recibir un código por correo.':
    (ex.message||'No se pudo usar la huella. Podés ingresar por correo.');
   feedback(message,true);
  }
  finally{onBusy('return-passkey',false)}
 });
 async function emailForReturning(reset){
  needsPinReset=!!reset;
  onBusy('return-send-code',true,'Enviando código…');
  try{
   const res=await S.startPhoneLogin(selectedPhone,turnstileToken,grant);
   if(!res.sent){feedback('No encontramos una cuenta asociada. Podés registrarte con tu correo.',true);return}
   $('return-otp-info').textContent=S.isDemo()?'DEMO: utilizá 123456.':
    'Código enviado a '+(res.maskedEmail||'tu correo registrado')+'.';
   hidden('return-otp',false);
   if(S.isDemo())$('return-code').value='123456';
   feedback('');resetCaptcha();otpAt=Date.now();otpMasked=res.maskedEmail||'';draftMode='return_otp';saveDraft();
  }catch(ex){feedback(ex.message||'No pudimos enviar el código.',true)}
  finally{onBusy('return-send-code',false)}
 }
 $('return-send-code')?.addEventListener('click',()=>emailForReturning(false));
 $('forgot-pin')?.addEventListener('click',()=>emailForReturning(true));
 $('return-verify')?.addEventListener('click',async()=>{
  const code=$('return-code').value.trim();
  if(!/^\d{6}$/.test(code))return feedback('Ingresá las seis cifras del correo.',true);
  onBusy('return-verify',true,'Validando código…');
  try{await S.finishPhoneLogin(selectedPhone,code);validatedToken=current()?.sessionToken||null;remembered();openConfirmation(needsPinReset)}
  catch(ex){feedback(ex.message||'El código es incorrecto o venció.',true)}
  finally{onBusy('return-verify',false)}
 });
 $('send-code').addEventListener('click',async()=>{
  const p=trip(),email=p.email;
  if(p.name.length<2||!email||email.length>200||!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))
   return error('Completá nombre y correo electrónico válido.');
  if(!$('privacy-consent').checked)return error('Necesitamos tu consentimiento para gestionar la solicitud.');
  if(!S.isDemo()&&!turnstileToken)return error('Completá la verificación de seguridad.');
  onBusy('send-code',true,'Enviando verificación…');
  try{
   const result=await S.startVerification(email,turnstileToken);
   verifiedEmail=result.email;signupPayload={...p,email:result.email};enrolled=false;
   $('email').value=result.email;
   otpAt=Date.now();otpMasked=result.maskedEmail||'';draftMode='signup_otp';signupOTP(otpMasked);
   if(S.isDemo())$('otp-code').value='123456';
   resetCaptcha();changeStep(3);
  }catch(ex){error(ex.message||'No se pudo enviar el correo');resetCaptcha()}
  finally{onBusy('send-code',false)}
 });
 $('resend-code')?.addEventListener('click',()=>{draftMode='signup_details';otpAt=0;signupPayload=null;verifiedEmail='';$('otp-code').value='';$('new-pin').value='';beginSignup();changeStep(2);resetCaptcha();loadCaptcha()});
 form.addEventListener('submit',async event=>{
  event.preventDefault();if(step!==3)return;
  if(guestMode){await submitGuest();return;}
  const p=trip(),v=validTrip(p);if(v)return error(v);
  const button=$('verify-and-book');
  onBusy('verify-and-book',true,'Confirmando solicitud…');
  try{
   if(!hasSession()&&!enrolled){
    const code=$('otp-code').value.trim(),pin=$('new-pin').value.trim();
    if(!/^\d{6}$/.test(code))throw Error('Ingresá las seis cifras del correo.');
    if(!/^\d{6}$/.test(pin))throw Error('Elegí un PIN de seis cifras para tu cuenta.');
    if(!signupPayload)throw Error('Revisá tu registro y pedí un código nuevo.');
    await S.verifyCode(verifiedEmail,code,{name:signupPayload.name,phone:signupPayload.phone});
     validatedToken=current()?.sessionToken||null;
    enrolled=true;
   }
   if(!hasSession())throw Error('Necesitamos verificar tu identidad antes de reservar.');
   if(enrolled||needsPinReset){
    const pin=$('new-pin').value.trim();
    if(!/^\d{6}$/.test(pin))throw Error('Ingresá un PIN nuevo de seis cifras.');
    await S.setPin(pin);
    needsPinReset=false;enrolled=false;
   }
    // La sesión pudo vencer durante la confirmación: revalidar antes de POST.
    if(hasSession()){
     const token=current()?.sessionToken;
     if(!await revalidateIdentity()||current()?.sessionToken!==token){
      validatedToken=null;
      remembered();changeStep(2);loadCaptcha();
      throw Error('Tu sesión no pudo verificarse. Volvé a ingresar antes de solicitar el traslado.');
     }
    }
   const result=await S.create(trip());
   draftCompleted=true;clearDraft();window.dispatchEvent(new Event('via:booking-completed'));
   location.href='./reserva.html?id='+encodeURIComponent(result.id);
  }catch(ex){error(ex.message||'No fue posible confirmar el viaje')}
  finally{onBusy('verify-and-book',false)}
 });
 form.addEventListener('input',e=>{if(draftFields.includes(e.target.id)||e.target.id==='privacy-consent')saveDraft()});
 form.addEventListener('change',e=>{if(draftFields.includes(e.target.id)||e.target.id==='privacy-consent')saveDraft()});
 form.addEventListener('via:address',saveDraft);
 window.addEventListener('pagehide',saveDraft);
 document.addEventListener('visibilitychange',()=>{if(document.hidden)saveDraft()});
 const resume=()=>{if(readDraft())void restoreDraft().catch(()=>{restoringDraft=false;draftMode='trip';changeStep(1);saveDraft()});else void revalidateIdentity().then(()=>{if(step===2&&draftMode==='trip')remembered()}).catch(()=>{})};
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',resume,{once:true});else queueMicrotask(resume);
}

let lastRender='';
const bookingPresentation={
 requested:{kind:'waiting',symbol:'clock',flag:'SIN CONFIRMAR',title:'Recibimos tu solicitud',description:'El conductor está revisando los datos de tu viaje.',next:'Todavía no es una reserva confirmada. Volvé a consultar esta página para ver novedades.'},
 quoted:{kind:'offer',symbol:'document',flag:'ACCIÓN NECESARIA',title:'Tenés una propuesta',description:'El conductor te envió una cotización para este traslado.',next:'Revisá el precio y, si estás de acuerdo, tocá «Aceptar propuesta».'},
 accepted:{kind:'accepted',symbol:'clock',flag:'ACEPTADA · POR CONFIRMAR',title:'Propuesta aceptada',description:'Aceptaste el importe. Esperamos la confirmación final del conductor.',next:'No tenés que hacer nada más. Te mostraremos aquí cuando el viaje quede confirmado.'},
 confirmed:{kind:'success',symbol:'check',flag:'CONFIRMADA',title:'¡Tu reserva está confirmada!',description:'El conductor confirmó tu traslado. Ya tenés tu viaje coordinado.',next:'¡Todo listo! Guardá este enlace para revisar los detalles y cualquier cambio.'},
 en_route:{kind:'moving',symbol:'car',flag:'EN CAMINO',title:'Tu conductor está en camino',description:'El conductor salió hacia el punto de recogida.',next:'Tené tu celular a mano y preparate para el encuentro.'},
 arrived:{kind:'moving',symbol:'pin',flag:'YA LLEGÓ',title:'Tu conductor llegó',description:'El conductor indicó que llegó al lugar acordado.',next:'Dirigite al punto de encuentro indicado en tu reserva.'},
 in_progress:{kind:'moving',symbol:'car',flag:'EN CURSO',title:'Tu traslado está en curso',description:'El viaje ya comenzó.',next:'Podés volver a esta pantalla para consultar el estado.'},
 completed:{kind:'finished',symbol:'check',flag:'FINALIZADO',title:'Tu viaje finalizó',description:'¡Gracias por viajar con Vía Traslados!',next:'Tu traslado está completado. Podés hacer una nueva solicitud cuando quieras.'},
 cancelled:{kind:'cancelled',symbol:'cross',flag:'CANCELADA',title:'Reserva cancelada',description:'Esta solicitud fue cancelada y ya no está activa.',next:'Si todavía necesitás un traslado, podés solicitar uno nuevo.'}
};
const bookingSymbols={
 check:'<path d="m5 12 4 4L19 6" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"/>',
 clock:'<circle cx="12" cy="12" r="8" fill="none" stroke="currentColor" stroke-width="2"/><path d="M12 7v5l3 2" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
 document:'<rect x="5" y="3" width="14" height="18" rx="3" fill="none" stroke="currentColor" stroke-width="2"/><path d="M9 9h6M9 13h6M9 17h3" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
 car:'<path d="M5 11 7 6h10l2 5M4 11h16v7H4zM7 18v2m10-2v2M7.5 14.5h.01m9 0h.01" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>',
 pin:'<path d="M20 10c0 6-8 11-8 11S4 16 4 10a8 8 0 1 1 16 0Z" fill="none" stroke="currentColor" stroke-width="2"/><circle cx="12" cy="10" r="2.5" fill="none" stroke="currentColor" stroke-width="2"/>',
 cross:'<path d="m6 6 12 12M18 6 6 18" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>'
};
function viaDriverCard(b){
 if(!['confirmed','en_route','arrived','in_progress'].includes(b.status))return '';
 const p=b.driverProfile;
 if(!p?.reviewed)return '<section class="via-driver-card via-driver-pending"><h3>Tu conductor</h3><p>La ficha verificada estará disponible cuando se complete la validación.</p></section>';
 const img=(key,label)=>{const raw=p.photos?.[key];return typeof raw==='string'&&/^[A-Za-z0-9+/]+={0,2}$/.test(raw)&&raw.length<=240000?'<button type="button" class="via-profile-photo via-profile-'+key+'" aria-label="'+esc(label)+'"><img alt="'+esc(label)+'" src="data:image/jpeg;base64,'+raw+'"></button>':''};
 return '<section class="via-driver-card" aria-label="Tu conductor"><h3>Tu conductor</h3><div class="via-driver-main"><div class="via-driver-person">'+img('driver','Foto del conductor')+'<div class="via-driver-info"><strong>'+esc(p.name)+'</strong></div></div><div class="via-car-photos">'+(img('front','Foto del vehículo')||img('rear','Foto del vehículo'))+'</div></div><div class="via-driver-bottom"><span>Matrícula</span><b class="via-plate">'+esc(p.plate)+'</b><div><strong>'+esc([p.make,p.model].filter(Boolean).join(' '))+'</strong><small>'+esc(p.color||'')+'</small></div></div></section>';
}
function statusHTML(b){
 const presentation=bookingPresentation[b.status]||bookingPresentation.requested;
 const symbol='<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true" focusable="false">'+bookingSymbols[presentation.symbol]+'</svg>';
 const isRoute=Number(b.route?.distanceKm)>0&&Number(b.route?.durationMinutes)>0;
 const hasPrice=b.price!=null&&Number.isFinite(Number(b.price));
 const metrics=[];
 if(isRoute){
  metrics.push('<div class="via-metric"><small>DISTANCIA</small><strong>'+esc(Number(b.route.distanceKm).toLocaleString(ViaLanguage.locale,{maximumFractionDigits:1}))+' <em>km</em></strong></div>');
  metrics.push('<div class="via-metric"><small>DURACIÓN</small><strong>'+esc(Math.ceil(Number(b.route.durationMinutes)))+' <em>min</em></strong></div>');
 }
 if(hasPrice){
  const priceLabel=b.status==='quoted'?'PROPUESTA':b.status==='accepted'?'ACEPTADO':'IMPORTE';
  metrics.push('<div class="via-metric via-metric--price"><small>'+priceLabel+'</small><strong>$ '+esc(Number(b.price).toLocaleString(ViaLanguage.locale,{maximumFractionDigits:0}))+'</strong><em>UYU</em></div>');
 }
 const metricBlock=metrics.length?
  '<div class="via-trip-metrics" data-metrics="'+metrics.length+'" aria-label="Distancia, duración e importe del viaje">'+metrics.join('')+'</div>'+
  (isRoute?'<p class="via-route-disclaimer">Distancia y tiempo estimados por carretera · Sin tránsito en vivo.</p>':''):
  '<p class="via-route-disclaimer">Distancia y duración pendientes de calcular.</p>';
 const actions=(b.status==='quoted'?'<button type="button" class="primary-btn" id="accept-btn">Aceptar propuesta <span aria-hidden="true">→</span></button>':'')+
  (['requested','quoted','accepted'].includes(b.status)?'<button type="button" class="secondary-btn via-cancel-action" id="cancel-btn">Cancelar</button>':'')+
  '<button type="button" class="secondary-btn via-refresh-action" id="refresh-status">Actualizar estado <span aria-hidden="true">↻</span></button>';
 return '<section class="via-state via-state--'+presentation.kind+'" data-booking-status="'+esc(b.status||'requested')+'" role="status" aria-live="polite" aria-atomic="true">'+
  '<div class="via-state__hero"><span class="via-state__icon">'+symbol+'</span><div class="via-state__heading"><span class="via-state__eyebrow">ESTADO DE TU VIAJE</span><h2>'+esc(presentation.title)+'</h2><p>'+esc(presentation.description)+'</p></div></div>'+
  '<div class="via-state__bottom"><span class="via-state__flag">'+esc(presentation.flag)+'</span><p>'+esc(presentation.next)+'</p></div></section>'+
  '<div class="via-trip-summary" aria-label="Detalles de tu reserva">'+
  '<div class="via-trip-code"><span>RESERVA</span><strong>'+esc(b.id)+'</strong></div>'+
  metricBlock+
  '<div class="via-trip-journey">'+
  '<div class="via-trip-stop via-trip-stop--from"><span class="via-trip-stop__dot" aria-hidden="true"></span><div><small>ORIGEN</small><strong>'+esc(displayAddress(b.origin))+'</strong></div></div>'+
  '<div class="via-trip-stop via-trip-stop--to"><span class="via-trip-stop__dot" aria-hidden="true"></span><div><small>DESTINO</small><strong>'+esc(displayAddress(b.destination))+'</strong></div></div>'+
  '</div>'+
  '<div class="via-trip-facts"><div><small>FECHA Y HORA</small><strong>'+esc(fmtDate(b.date))+' · '+esc(b.time)+'</strong></div>'+
  '<div><small>PERSONAS / VALIJAS</small><strong>'+esc(b.passengers)+' / '+esc(b.bags)+'</strong></div></div>'+
  '<div class="status-actions">'+actions+'</div>'+
  '<p class="status-banner">Este enlace se actualiza mientras está abierto.</p></div>'+viaDriverCard(b);
}

async function initBooking(){const id=new URLSearchParams(location.search).get('id');if(!id){$('status-container').innerHTML='<p>Falta el código de reserva. Volvé a solicitar un viaje.</p>';return}let rendering=false;
 document.addEventListener('via-language',()=>{if(lastRender&&!lastRender.startsWith(ViaLanguage.code))render()});
 async function render(){if(rendering)return;rendering=true;try{const b=await S.get(id);document.getElementById('via-reconnect')?.remove();if(!b){$('status-container').innerHTML='<p>No se encontró la reserva en este dispositivo.</p>';return}const signature=ViaLanguage.code+JSON.stringify(b);if(signature===lastRender)return;lastRender=signature;document.querySelector('.status-card')?.setAttribute('data-current-status',Object.hasOwn(bookingPresentation,b.status)?b.status:'requested');$('status-container').innerHTML=statusHTML(b);document.querySelectorAll('.via-profile-photo').forEach(btn=>btn.addEventListener('click',()=>{const d=document.createElement('dialog');d.className='via-photo-dialog';const image=btn.querySelector('img').cloneNode();const close=document.createElement('button');close.textContent='Cerrar ×';close.onclick=()=>d.close();d.append(image,close);d.addEventListener('close',()=>d.remove());document.body.append(d);d.showModal()}));$('refresh-status')?.addEventListener('click',async()=>{lastRender='';await render()});$('accept-btn')?.addEventListener('click',async()=>{if(!confirm(ViaLanguage.tr('¿Querés aceptar esta propuesta?')))return;try{await S.accept(id);lastRender='';await render()}catch(err){alert(ViaLanguage.translate(err.message))}});$('cancel-btn')?.addEventListener('click',async()=>{if(!confirm(ViaLanguage.tr('¿Querés cancelar esta solicitud?')))return;try{await S.cancel(id);lastRender='';await render()}catch(err){alert(ViaLanguage.translate(err.message))}})}catch(err){const box=$('status-container');if([401,403,404].includes(err.status)){lastRender='';box.textContent='No se pudo acceder a esta reserva. Volvé a ingresar.';}else{let note=document.getElementById('via-reconnect');if(!note){note=document.createElement('p');note.id='via-reconnect';note.setAttribute('role','status');box.prepend(note)}note.textContent='Reconectando…';box.querySelectorAll('.via-driver-card,.via-photo-dialog').forEach(x=>x.remove());document.querySelectorAll('.via-photo-dialog').forEach(x=>x.remove());lastRender='';}}finally{rendering=false}}await render();
 const passkeyBox=$('passkey-setup'),passkeyButton=$('enable-passkey'),passkeyStatus=$('passkey-status');
 // Al abrir el seguimiento, el número de passkeys en localStorage puede estar
 // desactualizado. Consultar la API antes de ofrecer crear otra credencial.
 // Si falla la consulta, NO pedir una nueva clave hasta verificar la sesión.
 if(passkeyBox&&!S.isDemo()&&window.ViaPasskeys?.available()&&S.customer()){
  let refreshed=false;
  try{refreshed=Boolean(await S.resume())}catch{}
  const session=refreshed?S.customer():null;
  if(session&&Number(session.passkeys)>0){
   passkeyBox.classList.add('hidden');
   const heading=passkeyBox.querySelector('h3'),note=passkeyBox.querySelector('p');
   if(heading)heading.textContent='Tu acceso seguro ya está activo';
   if(note)note.textContent='Tu cuenta ya tiene una clave de acceso. Para ingresar la próxima vez elegí Huella o PIN del teléfono.';
   passkeyButton?.classList.add('hidden');
  }else if(session&&Number(session.passkeys)===0){
   passkeyBox.classList.remove('hidden');
   passkeyButton?.addEventListener('click',async()=>{
    passkeyButton.disabled=true;
    passkeyStatus.textContent='Comprobando tu acceso seguro…';
    try{
     // Revalidar justo antes de invocar el registro WebAuthn.
     if(!await S.resume())throw Error('Tu sesión venció. Volvé a ingresar con tu correo o PIN.');
     if(Number(S.customer()?.passkeys)>0){
      throw Object.assign(new Error('Tu cuenta ya tiene una clave de acceso. Usala al ingresar, sin crear otra.'),{name:'AlreadyRegisteredError'});
     }
     passkeyStatus.textContent='Abriendo el acceso seguro del teléfono…';
     await window.ViaPasskeys.enable();
     passkeyStatus.textContent='Listo. En próximos ingresos podés usar tu huella o PIN.';
     passkeyButton.classList.add('hidden');
    }catch(e){
     const already=e.name==='AlreadyRegisteredError'||e.name==='InvalidStateError'||/ya (tiene|tenés)|already registered|already exists/i.test(e.message||'');
     passkeyStatus.textContent=already?
       'Ya existe una clave de acceso para Vía Traslados. No hace falta crear otra; elegí Huella o PIN al ingresar.':
       e.name==='NotAllowedError'?
       'No se activó. Podés seguir reservando con tu correo o PIN.':
       (e.message||'No se pudo activar la huella.');
     if(already)passkeyButton.classList.add('hidden');
    }finally{passkeyButton.disabled=false}
   });
  }
 }
 window.addEventListener('storage',render);window.addEventListener('via-updated',render);window.addEventListener('online',render);document.addEventListener('visibilitychange',()=>{if(!document.hidden)render()});setInterval(render,6000)}
let filter='all',operatorKey='',driverFetchInProgress=false,driverRefreshPending=false;
let driverSnapshots=new Map(),driverFirstLoad=true,driverAlertBooking=null,driverAlertTrigger=null;
const notifiedKey='via-acceptance-notified-v25';
function filtered(rows){
 return rows.filter(x=>filter==='all'||
  (filter==='pending'&&['requested','quoted'].includes(x.status))||
  (filter==='accepted'&&x.status==='accepted')||
  (filter==='upcoming'&&['accepted','confirmed','en_route','arrived','in_progress'].includes(x.status))||
  (filter==='finished'&&['completed','cancelled'].includes(x.status)));
}
function cardHTML(b){
 let actions='';
 if(b.status==='requested'){
  actions='<form class="request-inline-form" data-action="quote" data-id="'+esc(b.id)+'"><label class="field-label" for="price-'+esc(b.id)+'">PRECIO $ UYU</label><input type="number" id="price-'+esc(b.id)+'" name="price" min="1" max="10000000" step="1" placeholder="Importe" required><button type="submit">Cotizar →</button></form>';
 }else{
  const action={accepted:['confirm','Confirmar reserva'],confirmed:['en_route','Salir a recoger'],
   en_route:['arrived','Llegué'],arrived:['in_progress','Iniciar viaje'],in_progress:['completed','Finalizar viaje']}[b.status];
  if(action)actions='<button type="button" class="secondary-btn" data-action="'+action[0]+'" data-id="'+esc(b.id)+'">'+action[1]+'</button>';
 }
 const pill=['confirmed','accepted','en_route','arrived','in_progress'].includes(b.status)?'confirmed':
  ['completed','cancelled'].includes(b.status)?'done':'';
 const price=b.price!=null&&Number.isFinite(Number(b.price))?'<p><strong>Propuesta: $ '+esc(Number(b.price).toLocaleString(ViaLanguage.locale))+' UYU</strong></p>':'';
 const km=Number(b.route?.distanceKm);
 return '<article class="request-card" id="driver-booking-'+esc(b.id)+'" data-booking-id="'+esc(b.id)+'" data-status="'+esc(b.status)+'">'+
  '<div><div class="request-head"><span class="pill '+pill+'">'+esc(labels[b.status]||b.status)+'</span><span>· '+esc(fmtDate(b.date))+' '+esc(b.time)+'</span></div>'+
  '<h3>'+esc(displayAddress(b.origin))+' → '+esc(displayAddress(b.destination))+'</h3>'+
  '<p>Pasajero: <strong>'+esc(b.name)+'</strong> · '+esc(b.phone)+' · '+esc(b.passengers)+' persona(s) · '+esc(b.bags)+' valija(s)</p>'+
  (b.notes?'<p>Nota: '+esc(b.notes)+'</p>':'')+price+
  (Number.isFinite(km)&&km>0?'<p>'+esc(km.toLocaleString(ViaLanguage.locale,{maximumFractionDigits:1}))+' km estimados</p>':'')+
  '<p style="font-size:10px;color:#9daaa3">'+esc(b.id)+'</p></div><div class="request-actions">'+actions+'</div></article>';
}
function driverAcknowledged(){
 try{const arr=JSON.parse(localStorage.getItem(notifiedKey)||'[]');return new Set(Array.isArray(arr)?arr.slice(-120):[])}
 catch{return new Set()}
}
function rememberDriverAlert(id){
 try{const ids=driverAcknowledged();ids.add(String(id));localStorage.setItem(notifiedKey,JSON.stringify([...ids].slice(-120)))}catch{}
}
function closeDriverSheet(){
 $('driver-accept-alert')?.classList.add('hidden');
 driverAlertBooking=null;
 if(driverAlertTrigger?.isConnected)driverAlertTrigger.focus({preventScroll:true});
 driverAlertTrigger=null;
}
function focusAcceptedBooking(){
 const b=driverAlertBooking;
 closeDriverSheet();
 if(!b)return;
 filter='accepted';
 document.querySelectorAll('.filter').forEach(btn=>btn.classList.toggle('active',btn.dataset.filter==='accepted'));
 renderDriver().then(()=>{
  const card=[...document.querySelectorAll('.request-card')].find(node=>node.dataset.bookingId===b.id);
  if(card){card.scrollIntoView({block:'center',behavior:'smooth'});card.setAttribute('tabindex','-1');card.focus({preventScroll:true})}
 });
}
function displayAcceptedSheet(b){
 if(!b||b.status!=='accepted'||!$('driver-accept-alert'))return;
 driverAlertBooking=b;
 driverAlertTrigger=document.activeElement instanceof HTMLElement?document.activeElement:null;
 const first=String(b.name||'El pasajero').trim().split(/\s+/)[0]||'El pasajero';
 $('driver-alert-description').textContent=first+' aceptó tu propuesta.';
 const origin=String(b.origin||'').split(',')[0].trim(),dest=String(b.destination||'').split(',')[0].trim();
 $('driver-alert-route').textContent=origin+' → '+dest;
 $('driver-alert-price').textContent=b.price!=null&&Number.isFinite(Number(b.price))?
  '$ '+Number(b.price).toLocaleString(ViaLanguage.locale)+' UYU':'';
 $('driver-accept-alert').classList.remove('hidden');
 $('driver-accept-alert').querySelector('.via-driver-sheet')?.focus({preventScroll:true});
 if(document.hidden&&'Notification' in window&&Notification.permission==='granted'){
  try{
   const notice=new Notification('Vía Traslados · Presupuesto aceptado',{
    body:'El pasajero aceptó una propuesta. Falta tu confirmación.',
    tag:'via-accepted-'+b.id,icon:'./icon.svg'});
   notice.onclick=()=>{window.focus();notice.close();focusAcceptedBooking()};
  }catch{}
 }
}
function updateDriverAcceptance(rows){
 const accepted=rows.filter(b=>b.status==='accepted');
 const badge=$('driver-new-acceptances');
 badge?.classList.toggle('hidden',accepted.length===0);
 if(badge)badge.textContent=accepted.length===1?'1 aceptación pendiente':accepted.length+' aceptaciones pendientes';
 const permission=$('driver-enable-alerts');
 if(permission)permission.classList.toggle('hidden',S.isDemo()||!('Notification'in window)||Notification.permission!=='default');
 const acknowledged=driverAcknowledged();
 const fresh=accepted.filter(b=>{
  if(acknowledged.has(String(b.id)))return false;
  const previous=driverSnapshots.get(b.id);
  if(previous&&previous!=='accepted')return true;
  if(driverFirstLoad){
   const raw=String(b.updated_at||'').trim();
   const timestamp=Date.parse(raw.includes('T')||raw.endsWith('Z')?raw:raw.replace(' ','T')+'Z');
   return Number.isFinite(timestamp)&&Date.now()-timestamp<4*3600000&&Date.now()>=timestamp-120000;
  }
  return !previous;
 }).sort((a,b)=>String(b.updated_at||'').localeCompare(String(a.updated_at||'')));
 for(const b of rows)driverSnapshots.set(b.id,b.status);
 driverFirstLoad=false;
 if(fresh.length){
  const next=fresh[0];
  rememberDriverAlert(next.id);
  if(!driverAlertBooking)displayAcceptedSheet(next);
 }
 if(driverAlertBooking&&!accepted.some(x=>x.id===driverAlertBooking.id))closeDriverSheet();
}
async function renderDriver(){
 if(driverFetchInProgress){driverRefreshPending=true;return}
 driverFetchInProgress=true;
 try{
  const rows=await S.list(operatorKey);
  $('driver-error').classList.add('hidden');
  $('stat-total').textContent=rows.length;
  $('stat-pending').textContent=rows.filter(x=>x.status==='requested').length;
  $('stat-confirmed').textContent=rows.filter(x=>['confirmed','en_route','arrived','in_progress'].includes(x.status)).length;
  updateDriverAcceptance(rows);
  const rs=filtered(rows);
  $('requests-list').innerHTML=rs.length?rs.map(cardHTML).join(''):
   '<div class="empty"><span class="empty-icon">◇</span><h3>Sin solicitudes en esta vista</h3><p>Las reservas aparecerán aquí cuando haya novedades.</p></div>';
 }catch(err){
  if(/acceso|clave|auth|401/i.test(err.message)){
   $('driver-content').classList.add('hidden');$('driver-auth').classList.remove('hidden');
   sessionStorage.removeItem('via-operator-key');operatorKey='';closeDriverSheet();
  }else errorPlace('driver-error',err.message);
 }finally{
  driverFetchInProgress=false;
  if(driverRefreshPending){driverRefreshPending=false;queueMicrotask(renderDriver)}
 }
}
function initDriver(){
 $('today-chip').textContent=new Date().toLocaleDateString(ViaLanguage.locale,{weekday:'long',day:'numeric',month:'long'});
 if(!S.isDemo()){
  operatorKey=sessionStorage.getItem('via-operator-key')||'';
  if(!operatorKey){$('driver-content').classList.add('hidden');$('driver-auth').classList.remove('hidden')}
 }
 $('auth-form').addEventListener('submit',async e=>{
  e.preventDefault();operatorKey=$('driver-key').value.trim();
  sessionStorage.setItem('via-operator-key',operatorKey);
  driverFirstLoad=true;driverSnapshots=new Map();
  $('driver-auth').classList.add('hidden');$('driver-content').classList.remove('hidden');
  await renderDriver();
 });
 $('refresh-btn').addEventListener('click',renderDriver);
 document.querySelectorAll('.filter').forEach(b=>b.addEventListener('click',()=>{
  filter=b.dataset.filter;
  document.querySelectorAll('.filter').forEach(c=>c.classList.toggle('active',b===c));
  renderDriver();
 }));
 $('driver-new-acceptances')?.addEventListener('click',()=>{
  filter='accepted';
  document.querySelectorAll('.filter').forEach(c=>c.classList.toggle('active',c.dataset.filter==='accepted'));
  renderDriver();
  $('requests-list').scrollIntoView({behavior:'smooth',block:'start'});
 });
 $('driver-enable-alerts')?.addEventListener('click',async()=>{
  if(!('Notification'in window))return;
  const state=await Notification.requestPermission();
  $('driver-enable-alerts').classList.toggle('hidden',state!=='default');
 });
 $('driver-alert-close')?.addEventListener('click',closeDriverSheet);
 $('driver-accept-alert')?.addEventListener('click',e=>{
  if(e.target===$('driver-accept-alert'))closeDriverSheet();
 });
 $('driver-alert-open')?.addEventListener('click',focusAcceptedBooking);
 $('driver-alert-confirm')?.addEventListener('click',()=>{
  const id=driverAlertBooking?.id;
  focusAcceptedBooking();
  if(!id)return;
  setTimeout(()=>{
   const card=[...document.querySelectorAll('.request-card')].find(node=>node.dataset.bookingId===id);
   const button=card?.querySelector('button[data-action="confirm"]');
   if(button){button.focus({preventScroll:true});button.scrollIntoView({behavior:'smooth',block:'center'})}
  },180);
 });
 document.addEventListener('keydown',e=>{
  if(e.key==='Escape'&&!$('driver-accept-alert')?.classList.contains('hidden'))closeDriverSheet();
 });
 $('requests-list').addEventListener('submit',async e=>{
  const form=e.target.closest('form[data-action="quote"]');if(!form)return;
  e.preventDefault();
  const price=Number(new FormData(form).get('price'));
  if(!Number.isInteger(price)||price<1)return;
  try{await S.operatorUpdate(form.dataset.id,{status:'quoted',price},operatorKey);await renderDriver()}
  catch(err){errorPlace('driver-error',err.message)}
 });
 $('requests-list').addEventListener('click',async e=>{
  const button=e.target.closest('button[data-action]');if(!button)return;
  const status=button.dataset.action;
  if(!['confirm','en_route','arrived','in_progress','completed'].includes(status))return;
  try{
   await S.operatorUpdate(button.dataset.id,{status:status==='confirm'?'confirmed':status},operatorKey);
   // Una reserva confirmada deja de pertenecer a «Aceptadas». Mostrarla en «Próximas»,
   // para que no parezca que desapareció tras confirmar el conductor.
   if(status==='confirm'&&filter==='accepted'){
    filter='upcoming';
    document.querySelectorAll('.filter').forEach(item=>item.classList.toggle('active',item.dataset.filter==='upcoming'));
   }
   await renderDriver();
  }catch(err){errorPlace('driver-error',err.message)}
 });
 if(S.isDemo()||operatorKey)renderDriver();
 window.addEventListener('storage',()=>{if(S.isDemo()||operatorKey)renderDriver()});
 window.addEventListener('via-updated',()=>{if(S.isDemo()||operatorKey)renderDriver()});
 document.addEventListener('visibilitychange',()=>{if(!document.hidden&&(S.isDemo()||operatorKey))renderDriver()});
 setInterval(()=>{if((S.isDemo()||operatorKey)&&!document.hidden)renderDriver()},12000);
}
async function initMine(){
 const container=$('mine-list'),login=$('mine-login-card'),welcome=$('mine-welcome');
 const tabs=$('mine-tabs'),more=$('mine-more');
 if(S.isDemo()){
  const thumb=$('mine-login-passkey');if(thumb)thumb.hidden=true;
  const row=document.querySelector('.mine-login-actions');if(row)row.style.gridTemplateColumns='1fr';
 }
 if(!container)return;
 let captchaToken='',turnstileLoaded=false,mineTab='active',mineLimit=5,mineRows=[];
 const note=message=>{const el=$('mine-login-feedback');if(el)el.textContent=message||''};
 const archived=new Set(['completed','cancelled']);
 const shortPlace=value=>{
  const full=String(value||'').trim();
  if(/aeropuerto internacional de carrasco/i.test(full))return 'Aeropuerto de Carrasco';
  const parts=full.split(',').map(x=>x.trim()).filter(Boolean);
  if(parts.length<2)return full;
  const street=parts[0].replace(/^(?:AVENIDA|AV\.)\s+/i,'Av. ');
  const locality=parts[1].replace(/^MONTEVIDEO$/i,'Montevideo');
  return street+', '+locality;
 };
 const palette=status=>status==='accepted'?'accepted':
  status==='confirmed'?'confirmed':
  ['en_route','arrived','in_progress'].includes(status)?'moving':
  status==='completed'?'finished':status==='cancelled'?'cancelled':'quoted';
 const item=b=>{
  const historic=archived.has(b.status);
  const origin=String(b.origin||''),destination=String(b.destination||'');
  const price=Number(b.price),hasPrice=b.price!=null&&Number.isFinite(price);
  const km=Number(b.route?.distanceKm);
  const label=b.status==='accepted'?'Oferta aceptada':b.status==='confirmed'?'Reserva confirmada':
   (labels[b.status]||'Solicitud recibida');
  return '<a class="via-booking-card '+(historic?'via-booking-card--history':'')+'" href="./reserva.html?id='+encodeURIComponent(String(b.id||''))+'" aria-label="'+esc(label+' · '+origin+' a '+destination)+'">'+
   '<div class="via-booking-card__top"><span class="via-status-chip via-status-chip--'+palette(b.status)+'">'+esc(label)+'</span><span class="via-booking-card__arrow" aria-hidden="true">→</span></div>'+
   '<div class="via-booking-card__route"><span class="via-booking-card__location" title="'+esc(origin)+'">'+esc(shortPlace(origin))+'</span><span class="via-booking-card__route-symbol" aria-hidden="true">→</span><span class="via-booking-card__location" title="'+esc(destination)+'">'+esc(shortPlace(destination))+'</span></div>'+
   '<div class="via-booking-card__bottom"><span>'+esc(fmtDate(b.date))+' · '+esc(b.time)+
   (Number.isFinite(km)&&km>0?' · '+esc(km.toLocaleString(ViaLanguage.locale,{maximumFractionDigits:1}))+' km':'')+
   '</span>'+(hasPrice?'<strong class="via-booking-card__price">$ '+esc(price.toLocaleString(ViaLanguage.locale,{maximumFractionDigits:0}))+'</strong>':'')+'</div></a>';
 };
 const displayRows=()=>{
  const active=mineRows.filter(b=>!archived.has(b.status));
  const history=mineRows.filter(b=>archived.has(b.status));
  $('mine-count-active').textContent=active.length;
  $('mine-count-history').textContent=history.length;
  const priority=s=>({accepted:0,confirmed:1,quoted:2,requested:3,en_route:4,arrived:5,in_progress:6})[s]??7;
  active.sort((a,b)=>priority(a.status)-priority(b.status)||
   String(a.date||'').localeCompare(String(b.date||''))||String(a.time||'').localeCompare(String(b.time||'')));
  history.sort((a,b)=>String(b.date||'').localeCompare(String(a.date||''))||String(b.time||'').localeCompare(String(a.time||'')));
  const selected=mineTab==='active'?active:history;
  const page=selected.slice(0,mineLimit);
  container.innerHTML=page.length?page.map(item).join(''):
    '<div class="via-mine-empty"><strong>'+(mineTab==='active'?'No tenés reservas activas':'Todavía no hay historial')+'</strong><span>'+
    (mineTab==='active'?'Cuando solicites un nuevo viaje, aparecerá aquí.':'Las reservas finalizadas o canceladas aparecerán aquí.')+'</span></div>';
  more?.classList.toggle('hidden',selected.length<=mineLimit);
  for(const name of ['active','history']){
   const tab=$('mine-tab-'+name);
   tab?.classList.toggle('is-active',mineTab===name);
   tab?.setAttribute('aria-pressed',String(mineTab===name));
  }
 };
 for(const name of ['active','history'])$('mine-tab-'+name)?.addEventListener('click',()=>{
  mineTab=name;mineLimit=5;displayRows();
 });
 more?.addEventListener('click',()=>{mineLimit+=5;displayRows()});
 let mineDrawEpoch=0,authMode=(new URLSearchParams(window.location.search).get('accion')==='registro'?'signup':'choice'),signupMode=authMode==='signup',signupEmail='',signupCaptchaToken='',signupCaptchaReady=false,signupGeneration=0;
 let mineVerifiedToken=null,mineValidatingToken=null,mineAuthEpoch=0,mineChecking=false;
 async function refreshMineIdentity(){
  const epoch=++mineAuthEpoch,token=S.customer()?.sessionToken||null;
  mineVerifiedToken=null;mineValidatingToken=token;mineChecking=!!token;
  // Vaciar datos de la cuenta anterior antes de esperar una respuesta.
  mineRows=[];container.textContent='';tabs?.classList.add('hidden');more?.classList.add('hidden');
  await draw();
  if(epoch!==mineAuthEpoch||!token)return;
  let profile=null;
  try{profile=await S.resume()}catch{}
  if(epoch!==mineAuthEpoch)return;
  mineValidatingToken=null;mineChecking=false;
  if(profile&&S.customer()?.sessionToken===token)mineVerifiedToken=token;
  await draw();
  if(!mineVerifiedToken)turnstile();
 }
 async function draw(){
  const seq=++mineDrawEpoch,account=S.customer();
  const person=account?.sessionToken===mineVerifiedToken?account.profile:null;
  const state=$('mine-session-status');
  state?.classList.toggle('hidden',!mineChecking);
  if(state)state.textContent=mineChecking?'Comprobando tu sesión…':'';
  login?.classList.toggle('hidden',mineChecking||!!person||authMode!=='login');
  $('mine-signup-card')?.classList.toggle('hidden',mineChecking||!!person||authMode!=='signup');
  welcome?.classList.toggle('hidden',!person);
  $('mine-identity-choice')?.classList.toggle('hidden',mineChecking||!!person);
  $('mine-entry-hero')?.classList.toggle('hidden',mineChecking||!!person||authMode!=='choice');
  $('mine-existing')?.classList.toggle('is-selected',!person&&authMode==='login');
  $('mine-new')?.classList.toggle('is-selected',!person&&authMode==='signup');
  $('mine-existing')?.setAttribute('aria-pressed',String(!person&&authMode==='login'));
  $('mine-new')?.setAttribute('aria-pressed',String(!person&&authMode==='signup'));
  container.classList.toggle('hidden',!person);
  if(!person){
   mineRows=[];tabs?.classList.add('hidden');more?.classList.add('hidden');
   $('mine-greeting').textContent='';
   container.textContent='';
   return;
  }
  const first=String(person.name||'').trim().split(/\s+/)[0]||'';
  $('mine-greeting').textContent=first?'Hola, '+first:'Tu cuenta';
  try{
   const rows=await S.mine();
   if(seq!==mineDrawEpoch)return;
   if(S.customer()?.sessionToken!==account.sessionToken){void refreshMineIdentity();return}
   mineRows=Array.isArray(rows)?rows:[];
   tabs?.classList.remove('hidden');displayRows();
  }catch(e){
   if(seq===mineDrawEpoch&&S.customer()?.sessionToken===account.sessionToken)
    container.textContent='No pudimos consultar tus viajes. Revisá tu conexión e intentá ingresar de nuevo.';
  }
 }
 function turnstile(){
  if(S.isDemo()||mineVerifiedToken||mineChecking||turnstileLoaded||!window.VIA_CONFIG?.turnstileSiteKey)return;
  turnstileLoaded=true;
  const box=$('mine-turnstile');box?.classList.remove('hidden');
  const show=()=>{
   if(!window.turnstile||!box)return;
   window.turnstile.render('#mine-turnstile',{language:ViaLanguage.code,sitekey:window.VIA_CONFIG.turnstileSiteKey,
    action:'otp',callback:value=>{captchaToken=value},'expired-callback':()=>{captchaToken=''}});
  };
  if(window.turnstile){show();return}
  const js=document.createElement('script');
  js.src='https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
  js.async=true;js.defer=true;js.onload=show;document.head.appendChild(js);
 }
 $('mine-login-passkey')?.addEventListener('click',async()=>{
  const button=$('mine-login-passkey');button.disabled=true;note('Abriendo la identificación del teléfono…');
  try{
   await window.ViaPasskeys.signIn($('mine-login-phone').value);
   note('');await draw();
  }catch(e){note(e.message||'No pudimos identificarte con huella. Podés recibir el código por correo.')}
  finally{button.disabled=false}
 });
 $('mine-login-send')?.addEventListener('click',async()=>{
  if(!S.isDemo()&&!captchaToken){note('Completá la comprobación de seguridad para enviar el correo.');return}
  const button=$('mine-login-send');button.disabled=true;note('Verificando tu celular…');
  try{
   const result=await S.startPhoneLogin($('mine-login-phone').value,captchaToken);
   if(!result.sent){note(result.message||'Si es tu primera visita, solicitá un traslado y verificá tu correo.');return}
   $('mine-login-verify').classList.remove('hidden');
   if(S.isDemo())$('mine-login-code').value='123456';
   note(S.isDemo()?'DEMO: usá el código 123456. No se envió ningún correo.':'Código enviado a '+(result.maskedEmail||'tu correo asociado')+'.');
   captchaToken='';
  }catch(e){note(e.message||'No pudimos enviar el código.')}
  finally{button.disabled=false}
 });
 $('mine-login-confirm')?.addEventListener('click',async()=>{
  const button=$('mine-login-confirm');button.disabled=true;note('Verificando…');
  try{
   await S.finishPhoneLogin($('mine-login-phone').value,$('mine-login-code').value.trim());
   note('');await draw();
  }catch(e){note(e.message||'Código inválido o vencido.')}
  finally{button.disabled=false}
 });
 $('mine-logout')?.addEventListener('click',async()=>{
  const button=$('mine-logout');button.disabled=true;
  authMode='choice';signupMode=false;signupGeneration++;
  const revoke=S.logout();
  $('mine-login-phone').value='';
  $('mine-login-code').value='';
  $('mine-login-verify')?.classList.add('hidden');
  $('mine-greeting').textContent='';
  mineTab='active';mineLimit=5;mineRows=[];
  await draw();
  try{await revoke}finally{
   note('');
   turnstileLoaded=false;turnstile();button.disabled=false;
  }
 });
 function signupMessage(message){$('mine-signup-feedback').textContent=message||'';}
 function signupCaptcha(){
  const key=window.VIA_CONFIG?.turnstileSiteKey;
  if(!key||signupCaptchaReady||S.isDemo())return;
  signupCaptchaReady=true;
  const render=()=>{if(!window.turnstile)return;window.turnstile.render('#mine-signup-turnstile',{language:ViaLanguage.code,sitekey:key,action:'otp',callback:t=>{signupCaptchaToken=t},'expired-callback':()=>{signupCaptchaToken=''}})};
  if(window.turnstile){render();return}
  const js=document.createElement('script');js.src='https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
  js.async=true;js.defer=true;js.onload=render;document.head.appendChild(js);
 }
 $('mine-existing')?.addEventListener('click',async()=>{authMode='login';signupMode=false;signupGeneration++;signupMessage('');note('');await draw();$('mine-login-phone')?.focus({preventScroll:true})});
 $('mine-new')?.addEventListener('click',async()=>{authMode='signup';signupMode=true;signupGeneration++;note('');await draw();signupCaptcha();});
 $('mine-signup-send')?.addEventListener('click',async()=>{
  const name=$('mine-signup-name').value.trim(),phone=$('mine-signup-phone').value.trim(),email=$('mine-signup-email').value.trim().toLowerCase();
  if(name.length<2||!/^\+?[\d\s()\-]{7,30}$/.test(phone)||!/^\S+@\S+\.\S+$/.test(email)){signupMessage('Completá nombre, celular y correo válidos.');return;}
  if(window.VIA_CONFIG?.turnstileSiteKey&&!signupCaptchaToken){signupMessage('Completá la verificación de seguridad.');return;}
  const generation=++signupGeneration,button=$('mine-signup-send');button.disabled=true;
  signupMessage('Enviando el código de verificación…');
  try{
   const result=await S.startVerification(email,signupCaptchaToken);
   if(generation!==signupGeneration||!signupMode)return;
   signupEmail=(result.email||email).toLowerCase();
   $('mine-signup-verify').classList.remove('hidden');
   signupMessage('Revisá el correo y escribí el código de seis cifras.');
  }catch(e){if(generation===signupGeneration)signupMessage(e.message||'No se pudo enviar el código.');}
  finally{button.disabled=false}
 });
 $('mine-signup-confirm')?.addEventListener('click',async()=>{
  const code=$('mine-signup-code').value.trim();
  if(!/^\d{6}$/.test(code)){signupMessage('Ingresá las seis cifras del correo.');return}
  const generation=signupGeneration,button=$('mine-signup-confirm');button.disabled=true;
  const profile={name:$('mine-signup-name').value.trim(),phone:$('mine-signup-phone').value.trim()};
  signupMessage('Verificando tu nueva cuenta…');
  try{
   await S.verifyCode(signupEmail,code,profile);
   if(generation!==signupGeneration||!signupMode)return;
   if(!S.customer())throw Error('No se pudo completar el registro.');
   $('mine-signup-code').value='';signupEmail='';authMode='choice';signupMode=false;signupGeneration++;
   signupMessage('');await draw();
  }catch(e){if(generation===signupGeneration)signupMessage(e.message||'El código no fue aceptado.');}
  finally{button.disabled=false}
 });
 window.addEventListener('via-customer-session',()=>{
  const token=S.customer()?.sessionToken||null;
  if(token){authMode='choice';signupMode=false;}
  // resume actualiza el perfil y emite este mismo evento: evitar recursión.
  if(token&&token===mineValidatingToken)return;
  if(token&&token===mineVerifiedToken){void draw();return}
  void refreshMineIdentity();
 });
 window.addEventListener('storage',event=>{
  if(event.key===null||event.key==='via-customer-session-v1')void refreshMineIdentity();
 });
 await refreshMineIdentity();
 turnstile();
}

const page=document.body.dataset.page;if(page==='passenger')initPassenger();if(page==='booking')initBooking();if(page==='mine')initMine();if(page==='driver')initDriver();if('serviceWorker'in navigator)navigator.serviceWorker.register('./sw.js',{updateViaCache:'none'}).then(reg=>{
 let lastCheck=Date.now();
 document.addEventListener('visibilitychange',()=>{if(!document.hidden&&Date.now()-lastCheck>60000){lastCheck=Date.now();reg.update().catch(()=>{})}});
}).catch(()=>{});
})();

// VIA V31.2: accessible, local in-page notice; no new API or data collection.
(()=>{function init(){
 const host=document.getElementById('status-container');if(!host||host.dataset.viaArrivalWatcher)return;
 host.dataset.viaArrivalWatcher='1';const id=new URLSearchParams(location.search).get('id');if(!id||!/^[A-Za-z0-9_-]{5,100}$/.test(id))return;
 let current='',seen=new Set();const copies={en_route:['Tu conductor está en camino','Se dirige al punto de recogida acordado.'],arrived:['¡Tu conductor llegó!','Ya está en el punto de recogida. Podés acercarte al lugar acordado.']};
 const key=s=>'via-trip-status:'+id+':'+s;
 const acknowledged=s=>{try{return sessionStorage.getItem(key(s))==='1'||seen.has(s)}catch{return seen.has(s)}};
 const remove=()=>document.getElementById('via-pickup-notice')?.remove();
 function update(){
  const status=host.querySelector('[data-booking-status]')?.getAttribute('data-booking-status')||'';
  if(status===current)return;current=status;remove();if(!copies[status]||acknowledged(status))return;
  const panel=document.createElement('aside');panel.id='via-pickup-notice';panel.className='via-pickup-notice';panel.setAttribute('role','alert');
  const icon=document.createElement('span');icon.className='via-pickup-notice-icon';icon.setAttribute('aria-hidden','true');icon.textContent=status==='arrived'?'✓':'→';
  const body=document.createElement('div');const title=document.createElement('strong');title.textContent=copies[status][0];const detail=document.createElement('p');detail.textContent=copies[status][1];body.append(title,detail);
  const close=document.createElement('button');close.type='button';close.textContent='Entendido';close.addEventListener('click',()=>{seen.add(status);try{sessionStorage.setItem(key(status),'1')}catch{}remove();});
  panel.append(icon,body,close);document.body.append(panel);
 }
 new MutationObserver(update).observe(host,{childList:true,subtree:true,attributes:true,attributeFilter:['data-booking-status']});update();
}if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();})();