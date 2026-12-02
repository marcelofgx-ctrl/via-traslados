import pathlib,sys
root=pathlib.Path(sys.argv[1])
p=root/'app.js';s=p.read_text()
def replace(old,new):
 global s
 assert s.count(old)==1,repr(old[:120])
 s=s.replace(old,new,1)
replace("const DRAFT_KEY='via-passenger-draft-v1',DRAFT_TTL=30*60*1000,OTP_TTL=10*60*1000;","const DRAFT_KEY='via-passenger-draft-v2',DRAFT_TTL=30*60*1000,OTP_TTL=10*60*1000;")
replace(" function clearDraft(){try{sessionStorage.removeItem(DRAFT_KEY)}catch{}}\n function readDraft(){\n  try{\n   const d=JSON.parse(sessionStorage.getItem(DRAFT_KEY)||'null'),age=Date.now()-d?.savedAt;\n   if(!d||d.v!==1||!Number.isFinite(age)||age<0||age>DRAFT_TTL||![1,2,3].includes(d.step)||!d.fields||typeof d.fields!=='object'){clearDraft();return null}\n   return d;\n  }catch{clearDraft();return null}\n }", """ // A standalone PWA can be restarted in a different browsing context, with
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
 }""")
replace("   // Same-tab recovery only. Never store OTP, PIN, verification grants or session tokens.\n   sessionStorage.setItem(DRAFT_KEY,JSON.stringify({v:1,savedAt:Date.now(),step,mode:draftMode,fields,points,consent:!!$('privacy-consent')?.checked,otpAt,otpMasked,selectedPhone,verifiedEmail,needsPinReset:!!needsPinReset,hasPin:!!hasPin}));", """   // Do not resurrect completed or cancelled drafts from a suspended old page.
   const existing=storedDraft();
   if(!allowDraftCreate&&(!draftOwned||existing?.owner!==draftOwner))return;
   const savedAt=Date.now();
   // Never store OTP, PIN, verification grants or session tokens.
   draftStorage?.setItem(DRAFT_KEY,JSON.stringify({v:2,owner:draftOwner,savedAt,step,mode:draftMode,fields,points,consent:!!$('privacy-consent')?.checked,otpAt,otpMasked,selectedPhone,verifiedEmail,needsPinReset:!!needsPinReset,hasPin:!!hasPin}));
   draftOwned=true;allowDraftCreate=false;armDraftExpiry(savedAt);""")
replace("  restoringDraft=true;\n  try{","  restoringDraft=true;\n  try{\n   // Claim recovery before asynchronous identity validation. The older page cannot overwrite it.\n   draftStorage?.setItem(DRAFT_KEY,JSON.stringify({...d,owner:draftOwner,v:2}));draftOwned=true;allowDraftCreate=false;armDraftExpiry(d.savedAt);")
replace("clearDraft();draftCompleted=false;draftMode='trip';otpAt=0;otpMasked='';","clearDraft(true);allowDraftCreate=true;draftCompleted=false;draftMode='trip';otpAt=0;otpMasked='';")
# Explicit cancellation and logout clear the draft; only its current owner can clear it.
# On a later activation check the SW without reloading or disrupting OTP.
replace("if('serviceWorker'in navigator)navigator.serviceWorker.register('./sw.js').catch(()=>{});", """if('serviceWorker'in navigator)navigator.serviceWorker.register('./sw.js',{updateViaCache:'none'}).then(reg=>{
 let lastCheck=Date.now();
 document.addEventListener('visibilitychange',()=>{if(!document.hidden&&Date.now()-lastCheck>60000){lastCheck=Date.now();reg.update().catch(()=>{})}});
}).catch(()=>{});""")
# A resumed returning-user OTP has no grant by design. Its verify endpoint only requires phone + code.
# Prevent use of stale persisted identity if the active customer has changed.
replace("if(d.mode==='confirm'||d.mode==='signup_otp'){","if(d.mode==='confirm'||d.mode==='signup_otp'||d.mode==='signup_details'||d.mode==='return_otp'){")
replace("    if(sameAccount(person)){","    if(person&&d.mode==='return_otp'&&String(person.phone||'').replace(/\\D/g,'').replace(/^598/,'0')===selectedPhone.replace(/\\D/g,'').replace(/^598/,'0')){\n     remembered();openConfirmation(d.needsPinReset===true);return;\n    }\n    if(sameAccount(person)){") if False else None
# Keep previous identity checks; a returning draft with a real session simply reauthenticates if needed.
p.write_text(s)
p=root/'sw.js';s=p.read_text()
old='fetch(e.request).then(r=>'
new="fetch(e.request,{cache:e.request.mode==='navigate'||['/app.js','/reference.js','/index.html'].includes(url.pathname)?'no-store':'default'}).then(r=>"
assert s.count(old)==1;s=s.replace(old,new,1)
p.write_text(s)
