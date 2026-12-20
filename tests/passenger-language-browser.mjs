// Exercise the public UI, never send a form or a booking token to a server.
import { chromium } from 'playwright';
import assert from 'node:assert/strict';
import {existsSync} from 'node:fs';
const host=process.argv[2],local=host==='http://127.0.0.1:9981';
assert(local||/^https:\/\/(viatraslados\.com|[0-9a-f]{8}-via-traslados-web-prod\.marcelof-gx\.workers\.dev)$/.test(host));
const browser=await chromium.launch(local?{executablePath:process.env.LOCAL_CHROME}:{});
const errors=[],dialogs=[],requests=[],id='VIA-TEST-LANG',token='gq1.1893456000.'+'a'.repeat(64);
try {
 const page=await browser.newPage({viewport:{width:384,height:823},isMobile:true,hasTouch:true,locale:'es-UY',serviceWorkers:'block'});
 page.setDefaultTimeout(9000);
 page.on('pageerror',e=>errors.push(e.message));
 page.on('dialog',d=>{dialogs.push(d.message());return d.accept()});
 await page.addInitScript(()=>{window.turnstile={render:(box,config)=>{config.callback('synthetic');return 7},remove(){},reset(){}}});
 let status='quoted';
 await page.route('**/*',route=>{
   const req=route.request(),u=new URL(req.url());
   const reply=(data,code=200)=>route.fulfill({status:code,json:data,headers:{'Access-Control-Allow-Origin':host,'Access-Control-Allow-Headers':'Content-Type, Accept-Language, Authorization, X-Booking-Token','Access-Control-Allow-Methods':'GET,POST,OPTIONS'}});
   if(req.method()==='OPTIONS')return reply({});
   if(u.pathname.startsWith('/api/')){
     if(u.pathname==='/api/requests/'+id||u.pathname==='/api/requests/'+id+'/accept'){
       requests.push(req.headers());
       if(u.pathname.endsWith('/accept'))status='accepted';
       return reply({id,status,origin:'Destino',destination:'Puerto de Montevideo',date:'2028-01-21',time:'14:35',price:1590,passengers:2,bags:1,route:{distanceKm:4.5,durationMinutes:18},canReschedule:true,scheduleRevision:1});
     }
     if(u.pathname==='/api/public/passenger-access')return reply({guestAllowed:true});
     if(u.pathname==='/api/public/status')return reply({enabled:true});
     if(u.pathname==='/api/health')return reply({ok:true});
     return reply({error:'Synthetic'},404);
   }
   if(u.origin!==host||req.method()!=='GET')return route.abort();
   if(!local)return route.continue();
   const path='localized'+(u.pathname==='/'?'/index.html':u.pathname);
   return existsSync(path)?route.fulfill({path}):route.abort();
 });
 const open=async path=>{await page.goto(host+path,{waitUntil:'domcontentloaded',timeout:45000});await page.locator('[data-via-lang=pt]').waitFor({state:'attached'})};
 const choose=async code=>{await page.locator('[data-via-lang='+code+']').click();assert.equal(await page.locator('[aria-pressed=true][data-via-lang]').innerText(),({es:'ESP',en:'ENG',pt:'POR'})[code])};
 await open('/');
 // Verify real geometry and flag artwork at narrow mobile and desktop widths.
 for(const width of [320,360,384,412,1280]){
  await page.setViewportSize({width,height:823});
  const layout=await page.evaluate(()=>{
   const h=document.querySelector('.premium-header.design-header'), control=h.querySelector('.via123-languages');
   const rect=e=>{const r=e.getBoundingClientRect();return {left:r.left,right:r.right,top:r.top,bottom:r.bottom,width:r.width,height:r.height}};
   return {viewport:document.documentElement.clientWidth,header:rect(h),brand:rect(h.querySelector('.premium-brand')),bell:rect(h.querySelector('.alert-link')),menu:rect(h.querySelector('#menu-toggle')),control:rect(control),buttons:[...control.querySelectorAll('button')].map(b=>({label:b.innerText,rect:rect(b),flag:getComputedStyle(b,'::before').backgroundImage,active:getComputedStyle(b).backgroundImage})),active:control.querySelectorAll('[aria-pressed=true]').length}
  });
  assert.equal(layout.active,1);
  assert.deepEqual(layout.buttons.map(b=>b.label),['ESP','ENG','POR']);
  assert(layout.control.left>=0&&layout.control.right<=layout.viewport+1,JSON.stringify(layout));
  const noOverlap=(a,b)=>a.right<=b.left+1||b.right<=a.left+1||a.bottom<=b.top+1||b.bottom<=a.top+1;
  for(const item of [layout.brand,layout.bell,layout.menu])assert(noOverlap(item,layout.control),JSON.stringify(layout));
  for(const b of layout.buttons)assert(b.rect.width>=29&&b.rect.height>=32&&b.flag.includes('data:image/svg+xml'),JSON.stringify(b));
  assert(layout.buttons.some(b=>b.active.includes('linear-gradient')));
 }
 await page.setViewportSize({width:384,height:823});
 await page.locator('#home-origin').fill('Calle Origen 123');
 for(const [code,label] of [['en','Request a ride'],['pt','Solicitar traslado'],['es','Solicitar traslado'],['en','Request a ride']]){
  await choose(code);
  assert((await page.locator('#start-booking').innerText()).includes(label));
  assert.equal(await page.locator('#home-origin').inputValue(),'Calle Origen 123');
 }
 await page.locator('#home-origin').fill('');
 await page.locator('#home-date').evaluate(el=>el.click());
 await page.locator('.via-date-dialog[open]').waitFor();
 assert.equal(await page.locator('#via-date-title').innerText(),'Pickup date');
 assert.equal(await page.locator('.via-date-week').textContent(),'MTWTFSS');
 await page.locator('[data-date-action=cancel]').first().click();
 await page.locator('#start-booking').click();
 await page.locator('#origin').waitFor({state:'visible'});
 await page.locator('#to-contact').click();
 await page.getByText('Choose two different addresses.',{exact:true}).first().waitFor();
 await page.locator('#origin').fill('Calle Origen 123');
 await page.locator('#destination').fill('Calle Destino 456');
 await page.locator('#to-contact').click();
 await page.locator('#via-access-guest').waitFor();
 await page.locator('#via-access-guest').click();
 await page.locator('#via-guest-name').waitFor();
 assert.equal(await page.locator('#via-guest-country').inputValue(),'UY');
 await page.locator('#via-guest-next').click();
 await page.getByText('Enter your name and a valid international phone number.',{exact:true}).first().waitFor();
 await page.locator('#via-guest-name').fill('Test Passenger');
 await page.locator('#via-guest-phone').fill('099123456');
 await page.locator('#via-guest-consent').check();
 await page.locator('#via-guest-next').click();
 await page.getByText('Confirm request →',{exact:true}).first().waitFor();
 assert((await page.locator('#booking-confirm').innerText()).includes('From · Calle Origen 123'));
 await open('/mis-reservas.html');
 assert.equal(await page.locator('html').getAttribute('lang'),'en-GB');
 await page.locator('#mine-new').click();
 await page.locator('#mine-signup-name').fill('Test Passenger');
 assert.equal(await page.locator('#mine-signup-name').getAttribute('placeholder'),'Full name');
 await choose('pt');
 assert.equal(await page.locator('#mine-signup-name').inputValue(),'Test Passenger');
 assert.equal(await page.locator('#mine-signup-name').getAttribute('placeholder'),'Nome completo');
 await page.locator('#mine-existing').click();
 await page.locator('#mine-login-phone').waitFor();
 await open('/privacidad-seguridad.html');
 assert.equal(await page.locator('html').getAttribute('lang'),'pt-BR');
 await open('/reserva.html?id='+id+'&lang=en#gq='+token);
 await page.locator('#accept-btn').waitFor({state:'visible'});
 assert(!page.url().includes(token));
 await choose('pt');
 await page.waitForFunction(()=>document.documentElement.lang==='pt-BR'&&document.querySelector('.via-trip-facts')?.textContent.includes('jan.'));
 assert.equal(await page.locator('.via-trip-stop--from strong').innerText(),'Destino');
 await page.locator('#accept-btn').click();
 await page.waitForFunction(()=>document.body.textContent.includes('Proposta aceita'));
 assert.deepEqual(dialogs,['Deseja aceitar esta proposta?']);
 assert(requests.length>=3&&requests.every(r=>r['x-booking-token']===token&&!r.authorization));
 assert(requests.some(r=>r['accept-language']==='pt-BR'));
 await choose('en');
 await page.waitForFunction(()=>document.body.textContent.includes('Quote accepted'));
 status='requested';
 await page.reload({waitUntil:'domcontentloaded'});
 await page.locator('.via-schedule-edit').waitFor({state:'visible'});
 await page.locator('.via-schedule-edit').click();
 await page.locator('#via-schedule-title').waitFor();
 assert.equal(await page.locator('.via-schedule-save').innerText(),'Save changes');
 await page.locator('.via-schedule-cancel').click();
 const titles=[
  ['confirmed','Your booking is confirmed!','Sua reserva está confirmada!'],
  ['en_route','Your driver is on the way','Seu motorista está a caminho'],
  ['arrived','Your driver has arrived','Seu motorista chegou'],
  ['in_progress','Your ride is in progress','Seu traslado está em andamento'],
  ['completed','Your ride is complete','Sua viagem terminou'],
  ['cancelled','Booking canceled','Reserva cancelada']
 ];
 for(const code of ['en','pt']){
 await choose(code);
 await page.waitForFunction(code=>document.querySelector('.via-trip-facts strong')?.textContent.includes(code==='en'?'Jan':'jan.'),code);
 for(const [state,en,pt] of titles){
   status=state;
   await page.locator('#refresh-status').click();
   await page.waitForFunction(([en,pt])=>document.querySelector('#status-container')?.textContent.includes(ViaLanguage.code==='pt'?pt:en),[en,pt]);
 }
 }
 assert.deepEqual(errors,[]);
 console.log('PASS ES/EN/PT persistence, booking form, account, privacy, guest tracking, approval and schedule',host);
} finally {await browser.close()}
