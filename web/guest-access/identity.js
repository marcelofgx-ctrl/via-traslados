 // Guest access is a separate, ephemeral identity choice inside existing step 2.
 let guestMode=false,guestDraft=null,guestCaptcha='',guestWidget=null,guestBusy=false,guestRevision=0;
 const guestCodes=Object.fromEntries('AD:376 AE:971 AF:93 AG:1 AI:1 AL:355 AM:374 AO:244 AR:54 AS:1 AT:43 AU:61 AW:297 AX:358 AZ:994 BA:387 BB:1 BD:880 BE:32 BF:226 BG:359 BH:973 BI:257 BJ:229 BL:590 BM:1 BN:673 BO:591 BQ:599 BR:55 BS:1 BT:975 BW:267 BY:375 BZ:501 CA:1 CC:61 CD:243 CF:236 CG:242 CH:41 CI:225 CK:682 CL:56 CM:237 CN:86 CO:57 CR:506 CU:53 CV:238 CW:599 CX:61 CY:357 CZ:420 DE:49 DJ:253 DK:45 DM:1 DO:1 DZ:213 EC:593 EE:372 EG:20 EH:212 ER:291 ES:34 ET:251 FI:358 FJ:679 FK:500 FM:691 FO:298 FR:33 GA:241 GB:44 GD:1 GE:995 GF:594 GG:44 GH:233 GI:350 GL:299 GM:220 GN:224 GP:590 GQ:240 GR:30 GT:502 GU:1 GW:245 GY:592 HK:852 HN:504 HR:385 HT:509 HU:36 ID:62 IE:353 IL:972 IM:44 IN:91 IO:246 IQ:964 IR:98 IS:354 IT:39 JE:44 JM:1 JO:962 JP:81 KE:254 KG:996 KH:855 KI:686 KM:269 KN:1 KP:850 KR:82 KW:965 KY:1 KZ:7 LA:856 LB:961 LC:1 LI:423 LK:94 LR:231 LS:266 LT:370 LU:352 LV:371 LY:218 MA:212 MC:377 MD:373 ME:382 MF:590 MG:261 MH:692 MK:389 ML:223 MN:976 MO:853 MP:1 MQ:596 MR:222 MS:1 MT:356 MU:230 MV:960 MW:265 MX:52 MY:60 MZ:258 NA:264 NC:687 NE:227 NF:672 NG:234 NI:505 NL:31 NO:47 NP:977 NR:674 NU:683 NZ:64 OM:968 PA:507 PE:51 PF:689 PG:675 PH:63 PK:92 PL:48 PM:508 PN:64 PR:1 PS:970 PT:351 PW:680 PY:595 QA:974 RE:262 RO:40 RS:381 RU:7 RW:250 SA:966 SB:677 SC:248 SD:249 SE:46 SG:65 SH:290 SI:386 SJ:47 SK:421 SL:232 SM:378 SN:221 SO:252 SR:597 SS:211 ST:239 SV:503 SX:1 SY:963 SZ:268 TC:1 TD:235 TG:228 TH:66 TJ:992 TK:690 TL:670 TM:993 TN:216 TO:676 TR:90 TT:1 TV:688 TW:886 TZ:255 UA:380 UG:256 US:1 UY:598 UZ:998 VA:39 VC:1 VE:58 VG:1 VI:1 VN:84 VU:678 WF:681 WS:685 XK:383 YE:967 YT:262 ZA:27 ZM:260 ZW:263'.split(' ').map(v=>v.split(':')));
 function guestNumber(country,value){
  const code=guestCodes[country],raw=String(value||'').trim().replace(/[ ()-]/g,'');
  if(!code||!/^\+?[0-9]+$/.test(raw))return '';
  if(country==='UY'&&!raw.startsWith('+'))value=raw.replace(/^0/,'');else value=raw;
  const full=value.startsWith('+')?value:'+'+code+value;
  if(!full.startsWith('+'+code)||!/^\+[1-9][0-9]{7,14}$/.test(full))return '';
  if(country==='UY'&&!/^\+598[249][0-9]{7}$/.test(full))return '';
  return full;
 }
 function guestNode(tag,id,cls,txt){
  const el=document.createElement(tag);if(id)el.id=id;if(cls)el.className=cls;if(txt)el.textContent=txt;return el;
 }
 function guestReset(remove=true){
  guestRevision++;guestMode=false;guestDraft=null;guestCaptcha='';guestBusy=false;
  try{if(guestWidget!==null)window.turnstile?.remove(guestWidget)}catch{}
  guestWidget=null;if(remove)$('via-guest-panel')?.remove();
 }
 function guestCaptchaLoad(){
  if(!guestMode||guestWidget!==null||!window.VIA_CONFIG?.turnstileSiteKey)return;
  const revision=guestRevision;
  const render=()=>{
   if(revision!==guestRevision||!guestMode||guestWidget!==null||!$('via-guest-turnstile')||!window.turnstile)return;
   try{guestWidget=window.turnstile.render('#via-guest-turnstile',{
    sitekey:window.VIA_CONFIG.turnstileSiteKey,action:'guest_request',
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
  guestReset();draftMode='trip';remembered();changeStep(2);loadCaptcha();
 }
 function showGuestContact(){
  if(hasSession()||current()||S.isDemo()||!$('phone-first')?.parentNode)return false;
  guestMode=true;draftMode='trip';
  hidden('known-customer',true);hidden('phone-first',true);hidden('return-form',true);hidden('new-account',true);hidden('turnstile-box',true);
  $('identity-heading').textContent='Tus datos de contacto';
  $('identity-description').textContent='No necesitás crear una cuenta para pedir esta cotización.';
  let panel=$('via-guest-panel');
  if(!panel){
   panel=guestNode('div','via-guest-panel');
   const field=(label,id,control)=>{const wrap=guestNode('label',null,'field');const title=guestNode('span',null,null,label);wrap.htmlFor=id;wrap.append(title,control);panel.append(wrap);};
   const name=guestNode('input','via-guest-name');name.type='text';name.autocomplete='name';name.maxLength=100;name.placeholder='Nombre y apellido';
   field('Nombre y apellido','via-guest-name',name);
   const country=guestNode('select','via-guest-country');country.setAttribute('aria-label','País y prefijo telefónico');
   const display=typeof Intl.DisplayNames==='function'?new Intl.DisplayNames(['es'],{type:'region',fallback:'code'}):null;
   const all=Object.keys(guestCodes).map(k=>({k,label:display?.of(k)||k})).sort((a,b)=>a.label.localeCompare(b.label,'es'));
   for(const item of [{k:'UY',label:display?.of('UY')||'Uruguay'},...all.filter(x=>x.k!=='UY')]){
    const flag=String.fromCodePoint(...[...item.k].map(c=>127397+c.charCodeAt(0)));
    const option=guestNode('option',null,null,flag+' '+item.label+' (+'+guestCodes[item.k]+')');option.value=item.k;country.append(option);
   }
   country.value='UY';field('País y prefijo','via-guest-country',country);
   const phone=guestNode('input','via-guest-phone');phone.type='tel';phone.inputMode='tel';phone.autocomplete='tel-national';phone.maxLength=30;phone.placeholder='099 123 456';
   country.addEventListener('change',()=>{phone.placeholder=country.value==='UY'?'099 123 456':'Número con código de área, sin prefijo del país';});
   field('Teléfono / WhatsApp','via-guest-phone',phone);
   const consent=guestNode('input','via-guest-consent');consent.type='checkbox';
   const label=guestNode('label',null,'field');label.htmlFor=consent.id;label.append(consent,document.createTextNode(' Acepto las condiciones y el tratamiento de mis datos para gestionar esta solicitud.'));
   const originalConsent=$('privacy-consent')?.closest('label');if(originalConsent)for(const link of originalConsent.querySelectorAll('a'))label.append(document.createTextNode(' '),link.cloneNode(true));
   panel.append(label,guestNode('div','via-guest-turnstile'));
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
    const summary=$('booking-confirm');summary.replaceChildren(guestNode('strong',null,null,n),guestNode('small',null,null,tel));
    $('verify-and-book').textContent='Confirmar solicitud →';changeStep(3);
   });
   const login=guestNode('button','via-guest-registered','secondary-btn','Ingresar o registrarme');login.type='button';login.addEventListener('click',guestRegistered);
   panel.append(next,login);$('phone-first').insertAdjacentElement('afterend',panel);
  }
  changeStep(2);guestCaptchaLoad();return true;
 }
 async function enterContactPolicy(epoch=identityEpoch,attempt=viaContactAttempt){
  let allow=false;try{allow=await S.guestAccess();}catch{}
  if(epoch!==identityEpoch||attempt!==viaContactAttempt)return;
  if(allow&&!current()&&showGuestContact())return;
  guestReset();remembered();changeStep(2);loadCaptcha();
 }
 async function submitGuest(){
  if(guestBusy||!guestDraft)return;
  if(current()){guestRegistered();return error('Ingresá con la cuenta activa para continuar.');}
  const p=trip(),v=validTrip(p);if(v)return error(v);
  if(!guestCaptcha){showGuestContact();guestRefreshCaptcha();return error('La comprobación de seguridad venció. Reintentá.');}
  guestBusy=true;const revision=guestRevision;onBusy('verify-and-book',true,'Confirmando solicitud…');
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
  }finally{guestBusy=false;onBusy('verify-and-book',false);}
 }
