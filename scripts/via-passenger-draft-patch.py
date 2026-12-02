import pathlib,sys,re
root=pathlib.Path(sys.argv[1])
p=root/'app.js';s=p.read_text()
def replace(old,new):
 global s
 assert s.count(old)==1,repr(old[:100])
 s=s.replace(old,new,1)
replace(" let registered=false,hasPin=false,needsPinReset=false,enrolled=false,tripLast='',routePending=0;", """ let registered=false,hasPin=false,needsPinReset=false,enrolled=false,tripLast='',routePending=0;
 const DRAFT_KEY='via-passenger-draft-v1',DRAFT_TTL=30*60*1000,OTP_TTL=10*60*1000;
 const draftFields=['origin','destination','date','time','passengers','bags','notes','name','phone','email','account-phone'];
 let draftMode='trip',otpAt=0,otpMasked='',restoringDraft=false,draftCompleted=false;
 function clearDraft(){try{sessionStorage.removeItem(DRAFT_KEY)}catch{}}
 function readDraft(){
  try{
   const d=JSON.parse(sessionStorage.getItem(DRAFT_KEY)||'null'),age=Date.now()-d?.savedAt;
   if(!d||d.v!==1||!Number.isFinite(age)||age<0||age>DRAFT_TTL||![1,2,3].includes(d.step)||!d.fields||typeof d.fields!=='object'){clearDraft();return null}
   return d;
  }catch{clearDraft();return null}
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
   // Same-tab recovery only. Never store OTP, PIN, verification grants or session tokens.
   sessionStorage.setItem(DRAFT_KEY,JSON.stringify({v:1,savedAt:Date.now(),step,mode:draftMode,fields,points,consent:!!$('privacy-consent')?.checked,otpAt,otpMasked,selectedPhone,verifiedEmail,needsPinReset:!!needsPinReset,hasPin:!!hasPin}));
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
   const sameAccount=person=>person&&String(person.email||'').trim().toLowerCase()===String(d.fields.email||'').trim().toLowerCase()&&String(person.phone||'').replace(/\\D/g,'').replace(/^598/,'0')===String(d.fields.phone||'').replace(/\\D/g,'').replace(/^598/,'0');
   // An already verified session must still be revalidated against the API.
   if(d.mode==='confirm'||d.mode==='signup_otp'){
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
    if(d.mode==='signup_otp'&&fresh&&d.consent===true&&d.verifiedEmail===d.fields.email&&/^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$/.test(d.verifiedEmail)&&String(d.fields.name||'').trim().length>=2&&selectedPhone.replace(/\\D/g,'').length>=8){
     verifiedEmail=d.verifiedEmail;signupPayload={name:d.fields.name,phone:selectedPhone,email:verifiedEmail};
     otpAt=d.otpAt;otpMasked=String(d.otpMasked||'').slice(0,200);draftMode='signup_otp';
     signupOTP(otpMasked);changeStep(3);return;
    }
    draftMode='signup_details';changeStep(2);loadCaptcha();
    if(d.mode==='signup_otp')error('El código anterior venció. Solicitá otro; conservamos los datos de tu viaje.');
    return;
   }
   if(d.mode==='return_otp'&&fresh&&selectedPhone.replace(/\\D/g,'').length>=8){
    beginReturning({hasPin:d.hasPin===true,maskedEmail:String(d.otpMasked||'')});
    needsPinReset=d.needsPinReset===true;otpAt=d.otpAt;otpMasked=String(d.otpMasked||'').slice(0,200);draftMode='return_otp';
    $('return-otp-info').textContent='Código enviado a '+(otpMasked||'tu correo registrado')+'.';
    hidden('return-otp',false);changeStep(2);return;
   }
   draftMode='trip';changeStep(d.step===1?1:2);
   if(d.step!==1){remembered();loadCaptcha()}
   if(d.mode==='return_otp')error('El código anterior venció. Identificá tu celular y solicitá otro; conservamos el viaje.');
  }finally{
   restoringDraft=false;saveDraft();scheduleRoute();
  }
 }
 """.replace('/\\\\D/g','/\\D/g').replace('/^[^\\\\s@]+@[^\\\\s@]+\\\\.[^\\\\s@]+$/','/^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$/'))
replace("  wizard.scrollIntoView({behavior:'smooth',block:'start'});","  wizard.scrollIntoView({behavior:'smooth',block:'start'});saveDraft();")
replace("  needsPinReset=!!reset;\n  hidden('verification-group',true);","  needsPinReset=!!reset;draftMode='confirm';\n  hidden('verification-group',true);")
replace("  clearError();registered=false;\n  hidden('phone-first'","  clearError();registered=false;draftMode='signup_details';\n  hidden('phone-first'")
replace("  resetCaptcha();loadCaptcha();\n }\n function beginReturning","  resetCaptcha();loadCaptcha();saveDraft();\n }\n function beginReturning")
replace("  clearError();registered=true;hasPin=!!data.hasPin;","  clearError();registered=true;hasPin=!!data.hasPin;draftMode='trip';")
replace("  ++identityEpoch;\n  grant='';selectedPhone='';verifiedEmail='';signupPayload=null;","  ++identityEpoch;\n  clearDraft();draftCompleted=false;draftMode='trip';otpAt=0;otpMasked='';\n  grant='';selectedPhone='';verifiedEmail='';signupPayload=null;")
replace("    cancelRouteTimer();++routePending;wizard.classList.add('hidden');hero.classList.remove('hidden');","    clearDraft();cancelRouteTimer();++routePending;wizard.classList.add('hidden');hero.classList.remove('hidden');")
replace("   }else changeStep(step===3&&hasSession()?1:step-1);","   }else {if(step===3){draftMode=hasSession()?'trip':'signup_details';otpAt=0;signupPayload=null;verifiedEmail=''}else draftMode='trip';changeStep(step===3&&hasSession()?1:step-1);}")
replace("  void revalidateIdentity().then(()=>{if(step===2)remembered()}).catch(()=>{});","  // Initial validation is performed after all wizard/address scripts are installed.")
replace("   selectedPhone='';grant='';turnstileToken='';\n   if(changed&&hadVerified&&step===3)","   if(changed&&!restoringDraft){selectedPhone='';grant='';turnstileToken='';if(hadVerified){clearDraft();draftMode='trip'}}\n   if(restoringDraft)return;\n   if(changed&&hadVerified&&step===3)")
replace("   if(step===2)remembered();\n  });\n  window.addEventListener('storage'","   if(step===2&&draftMode==='trip')remembered();\n  });\n  window.addEventListener('storage'")
replace("   observedToken=next;validatedToken=null;++identityEpoch;\n   if(step===3)","   observedToken=next;validatedToken=null;++identityEpoch;clearDraft();draftMode='trip';\n   if(step===3)")
replace("  await S.logout();selectedPhone='';grant='';$('account-phone').value='';","  clearDraft();draftMode='trip';await S.logout();selectedPhone='';grant='';$('account-phone').value='';")
replace("()=>{grant='';clearError();hidden('return-form'","()=>{grant='';draftMode='trip';otpAt=0;clearError();hidden('return-form'")
replace("()=>{grant='';clearError();hidden('new-account'","()=>{grant='';draftMode='trip';otpAt=0;clearError();hidden('new-account'")
replace("   feedback('');resetCaptcha();\n  }catch(ex){feedback(ex.message||'No pudimos enviar el código.',true)}","   feedback('');resetCaptcha();otpAt=Date.now();otpMasked=res.maskedEmail||'';draftMode='return_otp';saveDraft();\n  }catch(ex){feedback(ex.message||'No pudimos enviar el código.',true)}")
old="""   $('verification-heading').textContent='Validá tu correo';
   $('verification-description').textContent='Enviamos un código a '+result.maskedEmail+'.';
   $('otp-guidance').textContent=S.isDemo()?'DEMO: ingresá 123456.':'El código vence en diez minutos y es personal.';
   if(S.isDemo())$('otp-code').value='123456';
   hidden('verification-group',false);hidden('pin-create-group',false);
   hidden('booking-confirm',true);hidden('resend-code',false);
   $('verify-and-book').textContent='Crear cuenta y solicitar traslado →';"""
replace(old,"""   $('email').value=result.email;
   otpAt=Date.now();otpMasked=result.maskedEmail||'';draftMode='signup_otp';signupOTP(otpMasked);
   if(S.isDemo())$('otp-code').value='123456';""")
replace("()=>{changeStep(2);resetCaptcha();loadCaptcha()});","()=>{draftMode='signup_details';otpAt=0;signupPayload=null;verifiedEmail='';$('otp-code').value='';$('new-pin').value='';beginSignup();changeStep(2);resetCaptcha();loadCaptcha()});")
replace("   location.href='./reserva.html?id='+encodeURIComponent(result.id);","   draftCompleted=true;clearDraft();window.dispatchEvent(new Event('via:booking-completed'));\n   location.href='./reserva.html?id='+encodeURIComponent(result.id);")
replace("  finally{onBusy('verify-and-book',false)}\n });\n}","""  finally{onBusy('verify-and-book',false)}
 });
 form.addEventListener('input',e=>{if(draftFields.includes(e.target.id)||e.target.id==='privacy-consent')saveDraft()});
 form.addEventListener('change',e=>{if(draftFields.includes(e.target.id)||e.target.id==='privacy-consent')saveDraft()});
 form.addEventListener('via:address',saveDraft);
 window.addEventListener('pagehide',saveDraft);
 document.addEventListener('visibilitychange',()=>{if(document.hidden)saveDraft()});
 const resume=()=>{if(readDraft())void restoreDraft().catch(()=>{restoringDraft=false;draftMode='trip';changeStep(1);saveDraft()});else void revalidateIdentity().then(()=>{if(step===2&&draftMode==='trip')remembered()}).catch(()=>{})};
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',resume,{once:true});else queueMicrotask(resume);
}""")
p.write_text(s)
p=root/'reference.js';s=p.read_text()
old="""window.addEventListener('pageshow',event=>{
 if(!event.persisted||!hadOpenedBooking)return;
 hadOpenedBooking=false;clearRestoredHomeDraft();
});"""
new="""let bookingCompleted=false;
window.addEventListener('via:booking-completed',()=>{bookingCompleted=true});
window.addEventListener('pageshow',event=>{
 if(!event.persisted||!hadOpenedBooking)return;
 const wizard=$('solicitar');
 // BFCache is a resume, not a new journey. Preserve the in-progress verification.
 if(!bookingCompleted&&wizard&&!wizard.classList.contains('hidden'))return;
 hadOpenedBooking=false;clearRestoredHomeDraft();
 if(bookingCompleted){wizard?.classList.add('hidden');$('inicio')?.classList.remove('hidden');document.body.classList.remove('in-booking','in-identity');bookingCompleted=false}
});"""
assert s.count(old)==1;s=s.replace(old,new)
s=s.replace(" hadOpenedBooking=true;"," hadOpenedBooking=true;bookingCompleted=false;",1);p.write_text(s)
