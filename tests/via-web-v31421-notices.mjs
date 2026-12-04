import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {createHash} from 'node:crypto';
const root=process.argv[2],browser=await chromium.launch({headless:true});
const css=fs.readFileSync(path.join(root,'via-passenger-notifications-v31421.css'),'utf8'),js=fs.readFileSync(path.join(root,'via-passenger-notifications-v31421.js'),'utf8');
try{
for(const width of [320,390,430])for(const colorScheme of ['light','dark']){
 const c=await browser.newContext({viewport:{width,height:844},isMobile:true,hasTouch:true,colorScheme});
 await c.addInitScript(()=>{window.geoCalls=0;Object.defineProperty(navigator,'geolocation',{value:{getCurrentPosition(){window.geoCalls++},watchPosition(){window.geoCalls++}}})});
 await c.route('**/*',async route=>{
  const u=new URL(route.request().url());if(u.origin!=='https://hint.test')return route.abort();
  const n=u.pathname==='/'?'index.html':u.pathname.slice(1),p=path.join(root,n);
  if(!fs.existsSync(p)||!fs.statSync(p).isFile())return route.fulfill({status:404,body:''});
  const mime=n.endsWith('.html')?'text/html':n.endsWith('.js')?'application/javascript':n.endsWith('.css')?'text/css':n.endsWith('.svg')?'image/svg+xml':undefined;
  return route.fulfill({path:p,...(mime?{contentType:mime}:{})});
 });
 const p=await c.newPage();await p.clock.install();
 await p.goto('https://hint.test/',{waitUntil:'domcontentloaded'});
 const h=p.locator('#via-home-location-hint-v31411'),v=p.locator('#via-visible-web-version'),g=p.locator('#location-shortcut');
 await h.waitFor({state:'visible'});assert.equal(await h.textContent(),'Mi ubicación');assert.equal(await v.textContent(),'V31.4.21');
 assert.equal(await h.evaluate(e=>getComputedStyle(e).backgroundColor),'rgb(65, 127, 169)');
 assert.equal(await h.locator('.via-hint-text').evaluate(e=>getComputedStyle(e).animationName),'via-hint-text-pulse');
 const hr=await h.boundingBox(),br=await g.boundingBox(),ar=await h.locator('.via-hint-pointer').boundingBox();
 assert(hr&&br&&ar&&hr.y+hr.height<br.y&&hr.x>=0&&hr.x+hr.width<=width+1&&Math.abs(ar.x+ar.width/2-br.x-br.width/2)<=2);
 await p.clock.runFor(5400);await h.waitFor({state:'detached'});
 await p.clock.runFor(5100);await h.waitFor({state:'visible'});
 await p.evaluate(()=>document.body.dispatchEvent(new Event('pointerdown',{bubbles:true})));
 await p.clock.runFor(250);await h.waitFor({state:'detached'});
 await p.clock.runFor(4800);assert.equal(await h.count(),0);
 await p.clock.runFor(500);await h.waitFor({state:'visible'});
 assert.equal(await p.evaluate(()=>window.geoCalls),0);
 await c.close();
}
console.log('LOCATION_BLUE_IDLE_OK: computed blue, pointer above compass, 5-second cycle, interaction, no GPS, six layouts');
const k='via-passenger-notices-v1:'+createHash('sha256').update('a').digest('hex'),id='VIA-TEST-001',id2='VIA-TEST-002';
const sig=(status,price='')=>JSON.stringify([status,status==='quoted'?String(price):'']);
for(const colorScheme of ['light','dark']){
 const c=await browser.newContext({viewport:{width:360,height:800},isMobile:true,hasTouch:true,colorScheme});
 const now=Date.now(),events=['quoted','accepted','confirmed','en_route','arrived','in_progress','completed'].map((status,i)=>({id,status,signature:sig(status,status==='quoted'?850:''),at:now+i,read:false,reminders:0,nextReminderAt:now+100000})).reverse();
 const seeded={snap:{[id]:{signature:sig('completed'),at:now}},events};
 await c.addInitScript(({k,seeded})=>{if(!localStorage.getItem(k))localStorage.setItem(k,JSON.stringify(seeded))},{k,seeded});
 const html='<html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>.reference-tabs{position:fixed;bottom:0;display:flex;width:100%;height:60px}.reference-tabs a{flex:1;text-align:center}.alert-dot{display:block}</style><link rel="stylesheet" href="/n.css"></head><body data-page="passenger"><a class="alert-link">Campana<span class="alert-dot">7</span></a><main id="inicio">Inicio</main><nav class="reference-tabs"><a>Inicio</a><a>Reservas</a><a>Servicios</a><a>Mi cuenta</a></nav><script>window.rows=[{id:"VIA-TEST-001",status:"completed"}];window.vibrations=0;Object.defineProperty(navigator,"vibrate",{value:()=>{window.vibrations++}});window.ViaStore={isDemo:()=>false,customer:()=>({profile:{id:"A"}}),mine:async()=>window.rows};</script><script src="/n.js"></script></body></html>';
 await c.route('https://notice.test/**',r=>{const n=new URL(r.request().url()).pathname;return r.fulfill({contentType:n==='/n.js'?'application/javascript; charset=utf-8':n==='/n.css'?'text/css; charset=utf-8':'text/html; charset=utf-8',body:n==='/n.js'?js:n==='/n.css'?css:html})});
 const p=await c.newPage();await p.goto('https://notice.test/');
 const bell=p.locator('.alert-link'),nav=p.locator('.reference-tabs a').nth(1),toast=p.locator('.via-pn-toast');
 await p.waitForFunction(()=>document.querySelector('.alert-link .via-pn-badge')?.textContent==='1');
 assert.equal(await nav.locator('.via-pn-badge').textContent(),'1');
 assert(!(await bell.locator('.alert-dot').isVisible()));
 assert.equal(await p.evaluate(k=>JSON.parse(localStorage[k]).events.length,k),7);
 assert.equal(await p.evaluate(k=>JSON.parse(localStorage[k]).events.filter(e=>!e.read).length,k),1);
 await p.evaluate(()=>{window.rows.push({id:'VIA-TEST-002',status:'quoted',price:850});window.dispatchEvent(new Event('pageshow'))});
 await p.waitForFunction(()=>document.querySelector('.alert-link .via-pn-badge')?.textContent==='2');
 await toast.waitFor({state:'visible'});assert.equal(await toast.getAttribute('data-pn-state'),'quoted');
 assert.equal(await toast.locator('.via-pn-action').evaluate(e=>getComputedStyle(e).backgroundColor),'rgb(40, 93, 128)');
 assert.equal(await p.evaluate(()=>window.vibrations),1);
 for(const status of ['accepted','confirmed','en_route','arrived','in_progress','completed','cancelled']){
  await p.evaluate(status=>{window.rows[1].status=status;window.dispatchEvent(new Event('pageshow'))},status);
  await p.waitForFunction(status=>document.querySelector('.via-pn-toast').dataset.pnState===status,status);
  assert.equal(await bell.locator('.via-pn-badge').textContent(),'2');
  assert.equal(await nav.locator('.via-pn-badge').textContent(),'2');
 }
 await bell.click();await p.locator('.via-pn-panel[open]').waitFor();await p.locator('.via-pn-all').click();
 assert(!(await bell.locator('.via-pn-badge').isVisible()));assert(!(await nav.locator('.via-pn-badge').isVisible()));assert(!(await bell.locator('.alert-dot').isVisible()));
 assert.equal(await p.evaluate(k=>JSON.parse(localStorage[k]).events.length,k),15);
 await p.reload();await p.waitForFunction(()=>document.querySelector('.alert-link .via-pn-badge')?.hidden===true);assert(!(await bell.locator('.alert-dot').isVisible()));
 await c.close();
}
console.log('NOTICES_DEDUP_BLUE_OK: seven old events -> one, two reservations -> two, transitions do not grow count, read persists, original history preserved, light/dark');
}finally{await browser.close()}
