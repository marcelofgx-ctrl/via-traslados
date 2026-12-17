 // Guest access is a separate, ephemeral identity choice inside existing step 2.
 let guestMode=false,guestDraft=null,guestCaptcha='',guestWidget=null,guestBusy=false,guestRevision=0;
 const guestCodes=guestCountryCodes(),guestOriginalNoValidate=form.noValidate;
 function guestNumber(country,value){return guestPhoneFromCountry(country,value);}
 function guestNode(tag,id,cls,txt){
  const el=document.createElement(tag);if(id)el.id=id;if(cls)el.className=cls;if(txt)el.textContent=txt;return el;
 }
 function guestReset(remove=true){
  guestRevision++;guestMode=false;guestDraft=null;guestCaptcha='';guestBusy=false;form.noValidate=guestOriginalNoValidate;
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
  guestReset();draftMode='trip';$('verify-and-book').disabled=false;delete $('verify-and-book').dataset.originalMarkup;remembered();changeStep(2);loadCaptcha();
 }
 function showGuestContact(){
  if(hasSession()||current()||S.isDemo()||!$('phone-first')?.parentNode)return false;
  guestMode=true;draftMode='guest_contact';form.noValidate=true;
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
   country.addEventListener('change',()=>{phone.placeholder=country.value==='UY'?'099 123 456':'Número nacional con código de área';});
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
    const summary=$('booking-confirm'),heading=guestNode('strong',null,null,n),contact=guestNode('small',null,null,tel);heading.style.display='block';contact.style.display='block';contact.style.marginTop='4px';summary.replaceChildren(heading,contact);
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
