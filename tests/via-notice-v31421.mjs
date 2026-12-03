import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
const root=process.argv[2],browser=await chromium.launch({headless:true});
const assetVersion=fs.existsSync(path.join(root,'via-passenger-notifications-v31417.js'))?'31417':fs.existsSync(path.join(root,'via-passenger-notifications-v31416.js'))?'31416':'31415';const js=fs.readFileSync(path.join(root,'via-passenger-notifications-v'+assetVersion+'.js'),'utf8'),css=fs.readFileSync(path.join(root,'via-passenger-notifications-v'+assetVersion+'.css'),'utf8');
const html='<html><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1"><style>.reference-tabs{position:fixed;bottom:0;display:flex;width:100%;height:60px}.reference-tabs a{flex:1;text-align:center}</style><link rel="stylesheet" href="/n.css"></head><body data-page="passenger"><a class="alert-link" href="/mis-reservas.html">Campana</a><main id="inicio">Inicio</main><nav class="reference-tabs"><a>Inicio</a><a href="/mis-reservas.html">Reservas</a><a>Servicios</a><a>Mi cuenta</a></nav><script>window.account="A";window.rows=[{id:"VIA-TEST-A",status:"requested"}];window.vibrations=0;window.timeOffset=0;const realNow=Date.now.bind(Date);Date.now=()=>realNow()+window.timeOffset;Object.defineProperty(navigator,"vibrate",{value:()=>{window.vibrations++}});window.ViaStore={isDemo:()=>false,customer:()=>window.account?{profile:{id:window.account}}:null,mine:async()=>window.rows};</script><script src="/n.js"></script></body></html>';
try{
for(const colorScheme of ['light','dark']){
const c=await browser.newContext({viewport:{width:360,height:800},isMobile:true,hasTouch:true,colorScheme});
await c.route('https://notice.test/**',r=>{const n=new URL(r.request().url()).pathname;return r.fulfill({contentType:n==='/n.js'?'application/javascript; charset=utf-8':n==='/n.css'?'text/css; charset=utf-8':'text/html; charset=utf-8',body:n==='/n.js'?js:n==='/n.css'?css:html})});
const p=await c.newPage();await p.goto('https://notice.test/');
await p.waitForFunction(()=>Object.keys(localStorage).some(k=>k.startsWith('via-passenger-notices-v1:')));
const nav=p.locator('.reference-tabs a').nth(1),bell=p.locator('.alert-link'),toast=p.locator('.via-pn-toast');
assert(!(await nav.locator('.via-pn-badge').isVisible()));assert(!(await bell.locator('.via-pn-badge').isVisible()));
await p.evaluate(()=>{window.rows=[{id:'VIA-TEST-A',status:'quoted',price:850}];window.dispatchEvent(new Event('pageshow'))});
await toast.waitFor({state:'visible'});assert.match(await toast.textContent(),/nueva propuesta/i);assert(await toast.locator('.via-pn-kicker').isVisible());assert(await toast.locator('.via-pn-symbol svg').isVisible());assert(await toast.locator('.via-pn-foot .via-pn-action').isVisible());const action=toast.locator('.via-pn-action');assert.equal(await action.locator('svg').count(),0);assert.equal(await action.evaluate(e=>getComputedStyle(e).justifyContent),'center');assert.equal(await action.evaluate(e=>getComputedStyle(e).minHeight),'44px');assert.equal(await action.evaluate(e=>Math.abs(e.getBoundingClientRect().width-e.parentElement.getBoundingClientRect().width)<1),true);assert.equal(await toast.locator('.via-pn-status').count(),0);assert(await toast.locator('.via-pn-toast-close svg').isVisible());
assert.equal(await nav.locator('.via-pn-badge').textContent(),'1');assert.equal(await bell.locator('.via-pn-badge').textContent(),'1');
assert.equal(await nav.locator('.via-pn-badge').evaluate(e=>getComputedStyle(e).height),'14px');
assert.equal(await nav.getAttribute('data-pn-state'),'quoted');assert.equal(await bell.getAttribute('data-pn-state'),'quoted');assert.equal(await toast.getAttribute('data-pn-state'),'quoted');assert.notEqual(await nav.evaluate(e=>getComputedStyle(e).backgroundColor),'rgba(0, 0, 0, 0)');assert.equal(await nav.evaluate(e=>getComputedStyle(e).color),await toast.locator('.via-pn-symbol').evaluate(e=>getComputedStyle(e).color));
assert(await toast.locator('.via-pn-progress').isVisible());assert.equal(await toast.evaluate(e=>getComputedStyle(e).animationName),'via-pn-enter');await p.waitForTimeout(450);
const r=await toast.boundingBox(),n=await nav.boundingBox();assert(r&&n&&r.x>=0&&r.x+r.width<=360&&r.y+r.height<n.y);
assert.equal(await p.evaluate(()=>window.vibrations),1);
await p.evaluate(()=>window.dispatchEvent(new Event('pageshow')));await p.waitForTimeout(300);assert.equal(await p.evaluate(()=>window.vibrations),1);
await p.locator('.via-pn-toast-close').click();await toast.waitFor({state:'hidden'});assert(!(await nav.locator('.via-pn-badge').isVisible()));await p.evaluate(()=>{window.timeOffset+=61000;window.dispatchEvent(new Event('pageshow'))});await p.waitForTimeout(400);assert.equal(await p.evaluate(()=>window.vibrations),1);assert(!(await toast.isVisible()));
await bell.click();await p.locator('.via-pn-panel[open]').waitFor();assert.match(await p.locator('.via-pn-panel').textContent(),/nueva propuesta/i);
assert(!(await nav.locator('.via-pn-badge').isVisible()));await p.locator('.via-pn-close').click();
await p.evaluate(()=>{window.rows=[{id:'VIA-TEST-A',status:'confirmed'}];window.dispatchEvent(new Event('pageshow'))});await toast.waitFor({state:'visible'});assert.match(await toast.textContent(),/confirmada/i);assert.equal(await nav.getAttribute('data-pn-state'),'confirmed');assert.equal(await toast.getAttribute('data-pn-state'),'confirmed');
await p.evaluate(()=>{window.account='B';window.rows=[];window.dispatchEvent(new Event('via-customer-session'))});await p.waitForFunction(()=>document.querySelector('.reference-tabs .via-pn-badge').hidden);assert(!(await toast.isVisible()));
await bell.click();await p.locator('.via-pn-panel[open]').waitFor();assert.match(await p.locator('.via-pn-panel').textContent(),/Estás al día/);await p.locator('.via-pn-close').click();
await p.evaluate(()=>{window.account='A';window.rows=[{id:'VIA-TEST-A',status:'confirmed'}];window.dispatchEvent(new Event('via-customer-session'))});await p.waitForFunction(()=>!document.querySelector('.reference-tabs .via-pn-badge').hidden);assert.equal(await nav.locator('.via-pn-badge').textContent(),'1');
await p.evaluate(()=>{window.rows=[{id:'VIA-TEST-NEW',status:'requested'}];window.dispatchEvent(new Event('pageshow'))});await p.waitForFunction(()=>document.querySelector('.reference-tabs .via-pn-badge').hidden);assert(!(await bell.locator('.via-pn-badge').isVisible()));
await p.evaluate(()=>{window.rows=[{id:'VIA-TEST-NEW',status:'quoted',price:950}];window.dispatchEvent(new Event('pageshow'))});await toast.waitFor({state:'visible'});assert.equal(await nav.locator('.via-pn-badge').textContent(),'1');
for(const status of ['accepted','confirmed','en_route','arrived','in_progress','completed','cancelled']){await p.evaluate(status=>{window.rows=[{id:'VIA-TEST-NEW',status}];window.dispatchEvent(new Event('pageshow'))},status);await p.waitForFunction(status=>document.querySelector('.via-pn-toast').dataset.pnState===status,status);assert.equal(await nav.locator('.via-pn-badge').textContent(),'1');assert.equal(await bell.locator('.via-pn-badge').textContent(),'1');assert.equal(await nav.getAttribute('data-pn-state'),status);assert.equal(await bell.getAttribute('data-pn-state'),status);assert.equal(await nav.evaluate(e=>getComputedStyle(e).color),await toast.locator('.via-pn-symbol').evaluate(e=>getComputedStyle(e).color));}
await toast.waitFor({state:'hidden',timeout:10000});assert(await nav.locator('.via-pn-badge').isVisible());
// Auto-hide is not acknowledgement. Cancelled repeats at 30s, without increasing the counter.
const beforeRepeat=await p.evaluate(()=>window.vibrations),countBefore=await nav.locator('.via-pn-badge').textContent();
await p.evaluate(()=>{window.timeOffset+=31000;window.dispatchEvent(new Event('pageshow'))});
await toast.waitFor({state:'visible'});assert.match(await toast.textContent(),/recordatorio/i);
assert.equal(await p.evaluate(()=>window.vibrations),beforeRepeat+1);assert.equal(await nav.locator('.via-pn-badge').textContent(),countBefore);
await p.evaluate(()=>window.dispatchEvent(new Event('pageshow')));await p.waitForTimeout(300);assert.equal(await p.evaluate(()=>window.vibrations),beforeRepeat+1);
await p.locator('.via-pn-toast-close').click();await toast.waitFor({state:'hidden'});
await p.evaluate(()=>{window.timeOffset+=180000;window.dispatchEvent(new Event('pageshow'))});await p.waitForTimeout(400);assert.equal(await p.evaluate(()=>window.vibrations),beforeRepeat+1);
await p.evaluate(()=>{window.account=null;window.dispatchEvent(new Event('via-customer-session'))});await p.waitForFunction(()=>document.querySelector('.reference-tabs .via-pn-badge').hidden);
await c.close();
}
console.log('PASSENGER_NOTICES_OK: authenticated state changes, badges, toast, vibration, history, bounded reminders, explicit acknowledgement, no duplicate count, per-account unread persistence, logout, light/dark');
}finally{await browser.close()}
