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
   try{guestWidget=window.turnstile.render('#via-guest-turnstile',{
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
   const display=typeof Intl.DisplayNames==='function'?new Intl.DisplayNames(['es'],{type:'region',fallback:'code'}):null;
   const all=Object.keys(guestCodes).map(k=>({k,label:display?.of(k)||k})).sort((a,b)=>a.label.localeCompare(b.label,'es'));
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
   const stage=original.closest('.wizard-step');const hint=stage&&[...stage.querySelectorAll('p,small,div')].find(el=>el.children.length===0&&el.textContent.trim().startsWith('Tu PIN se puede recuperar por correo verificado.'));
   if(hint){if(!guestIdentityHint)guestIdentityHint={node:hint,wasHidden:hint.hidden};hint.hidden=true;}
  }
  changeStep(2);guestCaptchaLoad();return true;
 }
 function showAccessChoice(){
  if(hasSession()||current()||S.isDemo()||!$('phone-first')?.parentNode)return false;
  guestReset();draftMode='trip';
  for(const id of ['known-customer','phone-first','return-form','new-account','turnstile-box'])hidden(id,true);
  $('identity-heading').textContent='¿Cómo querés continuar?';
  $('identity-description').textContent='Elegí cómo solicitar tu traslado.';
  const original=$('phone-first'),panel=guestNode('div','via-access-choice');
  Object.assign(panel.style,{display:'grid',gap:'12px',margin:'12px 0',boxSizing:'border-box'});
  const stage=original.closest('.wizard-step'),hint=stage&&[...stage.querySelectorAll('p,small,div')].find(el=>el.children.length===0&&el.textContent.trim().startsWith('Tu PIN se puede recuperar por correo verificado.'));
  if(hint){if(!guestIdentityHint)guestIdentityHint={node:hint,wasHidden:hint.hidden};hint.hidden=true;}
  function card(id,title,desc,action,guest,handler){
   const box=guestNode('div',null,'via-access-card');
   Object.assign(box.style,{display:'grid',gap:'10px',padding:'16px',borderRadius:'20px',border:'1px solid '+(guest?'#ddcaa5':'#a8d6cb'),background:guest?'linear-gradient(145deg,#fffdfa,#f8f0df)':'linear-gradient(145deg,#f4fbf9,#e5f4ee)',color:guest?'#73572d':'#164b40'});
   const h=guestNode('strong',null,null,title);h.style.fontSize='19px';
   const d=guestNode('p',null,null,desc);Object.assign(d.style,{margin:'0',fontSize:'14px',lineHeight:'1.45'});
   const button=guestNode('button',id,'primary-btn wizard-next',action);button.type='button';
   Object.assign(button.style,{width:'100%',boxSizing:'border-box',background:guest?'#83632e':'#076e66',color:'#fff',border:'0',borderRadius:'12px',minHeight:'48px',whiteSpace:'normal'});
   button.addEventListener('click',handler);box.append(h,d,button);return box;
  }
  const registered=card('via-access-registered','Viajar con mi cuenta','Gestioná tus reservas y próximos viajes.','Ingresar o registrarme →',false,guestRegistered);
  const guest=card('via-access-guest','Viajar como invitado','Sin crear una cuenta, sin código de correo ni PIN.','Continuar como invitado →',true,async()=>{
   const btn=$('via-access-guest');if(!btn||btn.disabled)return;
   const epoch=identityEpoch,attempt=viaContactAttempt;btn.disabled=true;
   let allow=false;try{allow=await S.guestAccess();}catch{}
   if(epoch!==identityEpoch||attempt!==viaContactAttempt||!panel.isConnected)return;
   if(!allow||current()||hasSession()){guestRegistered();return error('Ahora es necesario ingresar o registrarse. Conservamos tu viaje.');}
   if(!showGuestContact())guestRegistered();
  });
  panel.append(registered,guest);original.insertAdjacentElement('afterend',panel);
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
