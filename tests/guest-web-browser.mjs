// Browser QA against public read-only assets; all page requests, including
// every API POST, are intercepted. No production booking or CAPTCHA is sent.
import fs from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {chromium} from 'playwright';
const require=createRequire(import.meta.url);
const {prepare}=require('../scripts/via-guest-web-patch.cjs');
const host='https://viatraslados.com';
const baseline='https://5cea6598-via-traslados-web-prod.marcelof-gx.workers.dev';
const root=path.resolve(process.argv[2]||'guest-qa');
fs.mkdirSync(root,{recursive:true});
const original=path.join(root,'source'),patched=path.join(root,'candidate');
fs.mkdirSync(original);
const downloaded=new Map();
async function asset(url){
 const u=new URL(url,host);
 assert.equal(u.origin,host);
 assert(!u.pathname.startsWith('/api/'));
 const key=u.pathname;
 if(!downloaded.has(key)){
  let dest=new URL(key,['/app.js','/store.js','/sw.js'].includes(key)?baseline:host),res;
  for(let i=0;i<5;i++){
   assert([host,baseline].includes(dest.origin));assert(!dest.pathname.startsWith('/api/'));
   res=await fetch(dest,{headers:{'Cache-Control':'no-cache','User-Agent':'Via-QA/1.0'},redirect:'manual',signal:AbortSignal.timeout(20000)});
   if(![301,302,303,307,308].includes(res.status))break;
   const next=res.headers.get('location');assert(next,'redirect without location');dest=new URL(next,dest);
  }
  if(!res.ok)throw Error('Asset HTTP '+res.status+' '+key);
  downloaded.set(key,{body:Buffer.from(await res.arrayBuffer()),contentType:res.headers.get('content-type')||'application/octet-stream'});
 }
 return downloaded.get(key);
}
for(const name of ['app.js','store.js','sw.js','index.html'])fs.writeFileSync(path.join(original,name),(await asset('/'+name)).body);
console.log('PATCH_HASHES',prepare(original,patched));
for(const name of ['app.js','store.js','sw.js'])require('node:child_process').execFileSync(process.execPath,['--check',path.join(patched,name)]);
const browser=await chromium.launch({headless:true});
async function setup({candidate,allow=true,revoke=false}){
 let allowGuest=allow,calls=[],pageErrors=[];
 const context=await browser.newContext({viewport:{width:384,height:823},deviceScaleFactor:2,isMobile:true,hasTouch:true,locale:'es-UY',timezoneId:'America/Montevideo',serviceWorkers:'block'});
 const page=await context.newPage();
 page.on('pageerror',e=>pageErrors.push(String(e)));
 const json=(route,data,status=200)=>route.fulfill({status,contentType:'application/json',headers:{'access-control-allow-origin':host,'access-control-allow-headers':'Content-Type,Authorization,X-Booking-Token,X-Verification-Token','access-control-allow-methods':'GET,POST,PATCH,OPTIONS'},body:JSON.stringify(data)});
 await page.route('**/*',async route=>{
  const req=route.request(),u=new URL(req.url()),method=req.method();
  if(req.method()==='OPTIONS')return json(route,{});
  if(u.hostname==='challenges.cloudflare.com'&&u.pathname.includes('/api.js')){
   return route.fulfill({contentType:'application/javascript',body:`window.turnstile={render:(s,o)=>{setTimeout(()=>o.callback('synthetic-qa-token'),20);return 1},remove:()=>{},reset:()=>{}};`});
  }
  if(u.pathname.startsWith('/api/')){
   calls.push({method,path:u.pathname,body:req.postDataJSON?.()});
   if(u.pathname==='/api/public/status')return json(route,{enabled:true});
   if(u.pathname==='/api/public/passenger-access')return json(route,{guestAllowed:allowGuest});
   if(u.pathname==='/api/public/route-preview')return json(route,{distanceKm:18.5,durationMinutes:26});
   if(u.pathname==='/api/health')return json(route,{ok:true,otpAvailable:true});
   if(u.pathname==='/api/requests/guest'&&method==='POST'){
    if(!allowGuest)return json(route,{error:'Registro requerido'},403);
    return json(route,{id:'VIA-TEST-GUEST',access_token:'a'.repeat(64),status:'requested',guest:true,phoneVerified:false},201);
   }
   if(u.pathname==='/api/requests/VIA-TEST-GUEST')return json(route,{id:'VIA-TEST-GUEST',origin:'Montevideo Shopping',destination:'Aeropuerto Internacional de Carrasco',date:'2027-01-20',time:'14:30',status:'requested',passengers:1,bags:0});
   return json(route,{error:'Mock: operación no prevista'},404);
  }
  if(u.origin!==host||method!=='GET')return route.abort();
  if(u.pathname==='/'||u.pathname==='/index.html')return route.fulfill({contentType:'text/html',body:fs.readFileSync(path.join(original,'index.html'))});
  const name=u.pathname.slice(1);
  if(candidate&&['app.js','store.js','sw.js'].includes(name))return route.fulfill({contentType:'application/javascript',body:fs.readFileSync(path.join(patched,name))});
  if(!/\.(?:js|mjs|css|html|json|webmanifest|svg|png|jpe?g|webp|woff2?|ico)$/i.test(u.pathname))return route.abort();
  try{const a=await asset(u.href);return route.fulfill(a);}catch{return route.abort();}
 });
 await page.goto(host+'/',{waitUntil:'domcontentloaded'});
 await page.locator('#start-booking').click();
 await page.locator('#origin').fill('Montevideo Shopping');
 await page.locator('#destination').fill('Aeropuerto Internacional de Carrasco');
 const tomorrow=new Date(Date.now()+86400000*3).toISOString().slice(0,10);
 await page.locator('#date').evaluate((e,v)=>{e.value=v;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));},tomorrow);
 await page.locator('#time').evaluate(e=>{e.value='14:30';e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));});
 await page.locator('#to-contact').click();
 await page.waitForFunction(()=>document.querySelector('#wizard-progress-label')?.textContent==='PASO 2 DE 3');
 return {context,page,calls,pageErrors,revoke:()=>{allowGuest=false;}};
}
try{
 const b=await setup({candidate:false,allow:false});const c=await setup({candidate:true,allow:false});
 for(const x of [b,c]){
  assert.equal(await x.page.locator('#phone-first').isVisible(),true);
  assert.equal(await x.page.locator('#via-guest-panel').count(),0);
  assert.equal(await x.page.locator('#via-access-choice').count(),0);
  assert.equal(await x.page.locator('#identity-heading').textContent(),'Tu celular, tu cuenta');
 }
 // Compare the actual DOM's existing step-2 markup, not a reconstructed design.
 const old=await b.page.locator('.wizard-step[data-step="2"]').evaluate(e=>e.outerHTML);
 const now=await c.page.locator('.wizard-step[data-step="2"]').evaluate(e=>e.outerHTML);
 assert.equal(now,old,'registered step DOM changed');
 await b.page.screenshot({path:path.join(root,'secure-baseline.png')});await c.page.screenshot({path:path.join(root,'secure-candidate.png')});
 await b.context.close();await c.context.close();
 const reg=await setup({candidate:true,allow:true});
 assert.equal(await reg.page.locator('#via-access-registered').isVisible(),true);
 assert.equal(await reg.page.locator('#via-access-guest').isVisible(),true);
 assert.equal(await reg.page.locator('#via-guest-panel').count(),0);
 await reg.page.screenshot({path:path.join(root,'access-choice.png')});
 await reg.page.locator('#via-access-registered').click();
 assert.equal(await reg.page.locator('#phone-first').isVisible(),true);
 assert.equal(await reg.page.locator('#via-access-choice').count(),0);
 await reg.context.close();
 const x=await setup({candidate:true,allow:true});
 await x.page.locator('#via-access-guest').click();
 await x.page.locator('#via-guest-name').fill('Persona de prueba');
 await x.page.locator('#via-guest-country').selectOption('AR');
 await x.page.locator('#via-guest-phone').fill('011 15 1234 5678');
 await x.page.locator('#via-guest-consent').check();
 const visual=await x.page.locator('#via-guest-name').evaluate(el=>{const s=getComputedStyle(el);return {height:el.getBoundingClientRect().height,radius:parseFloat(s.borderTopLeftRadius),width:el.getBoundingClientRect().width};});
 assert(visual.height>=36&&visual.radius>=6&&visual.width>=180,'Guest input must match the established mobile form controls');
 await x.page.waitForTimeout(200);
 await x.page.screenshot({path:path.join(root,'guest-contact.png')});
 await x.page.locator('#via-guest-next').click();
 await x.page.waitForFunction(()=>document.querySelector('#wizard-progress-label')?.textContent==='PASO 3 DE 3');
 await x.page.screenshot({path:path.join(root,'guest-confirm.png')});
 await x.page.locator('#verify-and-book').click();
 await x.page.waitForURL('**/reserva.html?id=VIA-TEST-GUEST');
 const posts=x.calls.filter(q=>q.method==='POST'&&q.path==='/api/requests/guest');
 assert.equal(posts.length,1);assert.equal(posts[0].body.phone,'+5491112345678');assert.equal(posts[0].body.name,'Persona de prueba');assert(!Object.hasOwn(posts[0].body,'email'));
 assert.equal(x.pageErrors.length,0,x.pageErrors.join('\n'));await x.context.close();
 const denied=await setup({candidate:true,allow:true});
 denied.revoke();await denied.page.locator('#via-access-guest').click();
 await denied.page.locator('#phone-first').waitFor({state:'visible'});
 assert.equal(await denied.page.locator('#via-guest-panel').count(),0);
 await denied.context.close();
 const r=await setup({candidate:true,allow:true});
 await r.page.locator('#via-access-guest').click();
 await r.page.locator('#via-guest-name').fill('Persona de prueba');
 await r.page.locator('#via-guest-phone').fill('099 123 456');
 await r.page.locator('#via-guest-consent').check();await r.page.waitForTimeout(200);
 await r.page.locator('#via-guest-next').click();r.revoke();await r.page.locator('#verify-and-book').click();
 await r.page.waitForFunction(()=>document.querySelector('#wizard-progress-label')?.textContent==='PASO 2 DE 3'&&!document.querySelector('#via-guest-panel'));
 assert(!r.calls.some(q=>q.method==='POST'&&q.path==='/api/requests/guest'));
 assert.equal(r.pageErrors.length,0,r.pageErrors.join('\n'));await r.context.close();
 console.log('GUEST_WEB_ISOLATED_BROWSER_OK');
}finally{await browser.close();}
