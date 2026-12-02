import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
const root=process.argv[2];
const html=fs.readFileSync(root+'/index.html','utf8').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'').replace(/<link\b[^>]*>/gi,'')+
 '<script src="/app.js"></script><script src="/reference.js"></script><script src="/address-autocomplete.js"></script>';
const browser=await chromium.launch({headless:true});
try{
 const options={viewport:{width:390,height:844},isMobile:true,hasTouch:true};
 let context,page;
 async function setup(storageState){
 context=await browser.newContext({...options,...(storageState?{storageState}:{})});
 await context.route('**/*',async r=>{
  const url=new URL(r.request().url());
  if(url.origin!=='https://resume.test')return r.abort();
  const name=url.pathname.slice(1);
  if(['app.js','reference.js','address-autocomplete.js'].includes(name))return r.fulfill({contentType:'application/javascript',body:fs.readFileSync(root+'/'+name)});
  return r.fulfill({contentType:'text/html',body:html});
 });
 await context.addInitScript(()=>{
  window.VIA_CONFIG={demo:false};
  let account=null;
  window.ViaStore={isDemo:()=>true,customer:()=>account,resume:async()=>account?.profile||null,
   estimateRoute:async()=>({distanceKm:8.5,durationMinutes:17}),
   identifyPhone:async()=>({registered:false,grant:'TEST_SECRET_GRANT'}),
   startVerification:async email=>{localStorage.setItem('test-sends',String(Number(localStorage.getItem('test-sends')||0)+1));return{email,maskedEmail:'qa•••@example.invalid'}},
   verifyCode:async(email,code,p)=>{if(code!=='654321')throw Error('Incorrecto');account={sessionToken:'TEST_SESSION_TOKEN',profile:{...p,email}};window.dispatchEvent(new Event('via-customer-session'));},
   setPin:async pin=>{if(pin!=='147258')throw Error('PIN incorrecto')},
   create:async p=>{sessionStorage.setItem('test-created',JSON.stringify({origin:p.origin,destination:p.destination,originLocation:p.originLocation,destinationLocation:p.destinationLocation,date:p.date,time:p.time,passengers:p.passengers,bags:p.bags,notes:p.notes}));return{id:'VIA-FAKE-ONLY'}},
   logout:async()=>{account=null}
  };
 });
 page=await context.newPage();
 }
 await setup();
 const val=id=>page.locator('#'+id);
 const step=async n=>assert.match(await val('wizard-progress-label').textContent(),new RegExp('PASO '+n+' DE 3'));
 const open=async()=>{
  await page.goto('https://resume.test/');
  await page.evaluate(()=>{
   ViaAddress.set('home-origin',{label:'Origen QA 123',lat:-34.8,lng:-56.1,accuracy:'exact'});
   ViaAddress.set('home-destination',{label:'Destino QA 456',lat:-34.9,lng:-56.2,accuracy:'exact'});
   document.getElementById('home-date').value=new Date(Date.now()+86400000*2).toISOString().slice(0,10);
   document.getElementById('home-time').value='13:40';
   document.getElementById('start-booking').click();
  });
  await step(1);
  await page.evaluate(()=>{const n=document.getElementById('notes');n.value='Equipaje de prueba';n.dispatchEvent(new Event('input',{bubbles:true}));});
  await val('bags').selectOption('3');
  await val('to-contact').click();
  await step(2);
  await val('account-phone').fill('099000001');
  await val('phone-lookup').click();
  await val('name').fill('Persona QA');
  await val('email').fill('qa@example.invalid');
  await val('privacy-consent').check();
  await val('send-code').click();
  await step(3);
 };
 await open();
 await val('otp-code').fill('654321');await val('new-pin').fill('147258');
 const draft=await page.evaluate(()=>localStorage.getItem('via-passenger-draft-v2'));
 assert(draft&&!draft.includes('654321')&&!draft.includes('147258')&&!draft.includes('TEST_SECRET_GRANT'));
 // BFCache regression: previously reference.js cleared the wizard here.
 await page.evaluate(()=>dispatchEvent(new PageTransitionEvent('pageshow',{persisted:true})));
 assert.equal(await val('origin').inputValue(),'Origen QA 123');await step(3);
 // Simulate Android discarding/reloading the same tab while Gmail is open.
 await page.reload();
 await page.waitForFunction(()=>document.querySelector('#wizard-progress-label').textContent.includes('PASO 3'));
 assert.equal(await val('origin').inputValue(),'Origen QA 123');
 assert.equal(await val('destination').inputValue(),'Destino QA 456');
 assert.equal(await val('notes').inputValue(),'Equipaje de prueba');
 assert.equal(await val('bags').inputValue(),'3');
 assert.equal(await val('time').inputValue(),'13:40');
 assert.equal(await val('otp-code').inputValue(),'');assert.equal(await val('new-pin').inputValue(),'');
 assert.equal(await page.evaluate(()=>ViaAddress.get('origin').lat),-34.8);
 assert.equal(await page.evaluate(()=>ViaAddress.get('destination').lng),-56.2);
 assert.equal(await page.evaluate(()=>localStorage.getItem('test-sends')),'1');
 // A new PWA window must recover without the old sessionStorage or JS process.
 const oldPage=page;
 await oldPage.evaluate(()=>sessionStorage.setItem('old-context-only','1'));
 page=await context.newPage();await page.goto('https://resume.test/');
 await page.waitForFunction(()=>document.querySelector('#wizard-progress-label').textContent.includes('PASO 3'));
 assert.equal(await page.evaluate(()=>sessionStorage.getItem('old-context-only')),null);
 assert.equal(await val('origin').inputValue(),'Origen QA 123');
 const beforeOwner=await page.evaluate(()=>JSON.parse(localStorage.getItem('via-passenger-draft-v2')).owner);
 await oldPage.evaluate(()=>{const n=document.getElementById('notes');n.value='STALE_OLD_PAGE';n.dispatchEvent(new Event('input',{bubbles:true}));dispatchEvent(new PageTransitionEvent('pagehide'))});
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('via-passenger-draft-v2')).owner),beforeOwner);
 assert.equal(await page.evaluate(()=>JSON.parse(localStorage.getItem('via-passenger-draft-v2')).fields.notes),'Equipaje de prueba');
 // Simulate process death, retaining only the origin's durable storage.
 const disk=await context.storageState();await context.close();await setup(disk);
 await page.goto('https://resume.test/');
 await page.waitForFunction(()=>document.querySelector('#wizard-progress-label').textContent.includes('PASO 3'));
 assert.equal(await val('origin').inputValue(),'Origen QA 123');
 assert.equal(await val('destination').inputValue(),'Destino QA 456');
 assert.equal(await val('notes').inputValue(),'Equipaje de prueba');
 assert.equal(await val('otp-code').inputValue(),'');assert.equal(await val('new-pin').inputValue(),'');
 assert.equal(await page.evaluate(()=>ViaAddress.get('origin').lat),-34.8);
 assert.equal(await page.evaluate(()=>localStorage.getItem('test-sends')),'1');
 console.log('PWA_COLD_RESUME_OK: new window, new browser context, no session storage, stale writer blocked');
 // Expiration must never be extended by a reload.
 await page.clock.setFixedTime(new Date(Date.now()+11*60*1000));
 await page.reload();await page.waitForFunction(()=>document.querySelector('#wizard-progress-label').textContent.includes('PASO 2'));
 assert.match(await val('form-result').textContent(),/venció/);
 assert.equal(await val('origin').inputValue(),'Origen QA 123');
 await val('send-code').click();await step(3);
 await val('otp-code').fill('654321');await val('new-pin').fill('147258');
 await page.evaluate(()=>document.getElementById('booking-form').dispatchEvent(new Event('submit',{cancelable:true,bubbles:true})));
 await page.waitForURL('**/reserva.html?id=VIA-FAKE-ONLY');
 assert.equal(await page.evaluate(()=>localStorage.getItem('via-passenger-draft-v2')),null);
 const created=await page.evaluate(()=>JSON.parse(sessionStorage.getItem('test-created')));
 assert.equal(created.originLocation.lat,-34.8);assert.equal(created.bags,3);
 // A fresh launch after successful reservation must not resurrect the draft.
 const done=await context.storageState();await context.close();await setup(done);
 await page.goto('https://resume.test/');
 assert.equal(await page.evaluate(()=>localStorage.getItem('via-passenger-draft-v2')),null);
 assert.equal(await val('solicitar').evaluate(e=>e.classList.contains('hidden')),true);
 console.log('PASSENGER_RESUME_OK: BFCache, reload, coordinates, no secret storage, OTP expiration, resend and successful creation cleanup');
}finally{await browser.close()}
