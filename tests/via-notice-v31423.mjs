import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';import path from 'node:path';
const root=process.argv[2],js=fs.readFileSync(path.join(root,'via-passenger-notifications-v31423.js'),'utf8'),css=fs.readFileSync(path.join(root,'via-passenger-notifications-v31423.css'),'utf8');
const browser=await chromium.launch({headless:true});
try{for(const width of [320,393,430])for(const colorScheme of ['light','dark']){
 const p=await browser.newPage({viewport:{width,height:800},isMobile:true,hasTouch:true,colorScheme});
 await p.route('https://notice.test/**',r=>{const n=new URL(r.request().url()).pathname.slice(1)||'index.html';if(n==='index.html')return r.fulfill({contentType:'text/html',body:fs.readFileSync(path.join(root,n),'utf8').replace(/<script\b[^>]*>[\s\S]*?<\/script>/gi,'')});return r.abort()});
 await p.goto('https://notice.test/');for(const name of fs.readdirSync(root).filter(n=>n.endsWith('.css')&&!n.startsWith('via-passenger-notifications')&&!n.startsWith('via-schedule')))await p.addStyleTag({content:fs.readFileSync(path.join(root,name),'utf8')});await p.addStyleTag({content:css});
 await p.evaluate(()=>{window.rows=[{id:'VIA-A',status:'requested'},{id:'VIA-B',status:'confirmed'},{id:'VIA-C',status:'confirmed'}];window.ViaStore={isDemo:()=>false,customer:()=>({profile:{id:'synthetic'}}),mine:async()=>window.rows}});
 await p.addScriptTag({content:js});
 const nav=p.locator('.reference-tabs .via-pn-badge'),bell=p.locator('.alert-link .via-pn-badge');
 await p.waitForFunction(()=>document.querySelector('.reference-tabs .via-pn-badge')?.textContent==='3');
 assert(!(await bell.isVisible()));
 const inside=async()=>{const badge=await nav.boundingBox(),tab=await nav.locator('..').boundingBox();assert(badge&&tab&&badge.x>=tab.x&&badge.x+badge.width<=tab.x+tab.width&&badge.y>=tab.y&&badge.y+badge.height<=tab.y+tab.height,JSON.stringify({badge,tab}));};await inside();
 await p.evaluate(()=>{window.rows=[{id:'VIA-A',status:'requested'},{id:'VIA-B',status:'completed'},{id:'VIA-C',status:'completed'}];window.dispatchEvent(new Event('pageshow'))});
 await p.waitForFunction(()=>document.querySelector('.reference-tabs .via-pn-badge')?.textContent==='1'&&document.querySelector('.alert-link .via-pn-badge')?.textContent==='2');
 await p.locator('.alert-link').click();const panel=p.locator('.via-pn-panel');await panel.waitFor({state:'visible'});
 assert.equal(await panel.locator('.via-pn-item').count(),2);
 assert.match(await panel.textContent(),/VIA-B/);assert.match(await panel.textContent(),/VIA-C/);
 const box=await panel.boundingBox();assert(box.width<=width-20&&box.height<=380);await inside();
 for(const card of await panel.locator('.via-pn-item').all()){const r=await card.boundingBox();assert(r.height<=125,JSON.stringify(r))}
 await panel.locator('.via-pn-all').click();assert(!(await bell.isVisible()));assert.equal(await nav.textContent(),'1');await inside();assert(!(await panel.locator('.via-pn-history').getAttribute('open')));assert.match(await panel.textContent(),/Estás al día/);
 await panel.locator('.via-pn-close').click();
 await p.evaluate(()=>{window.rows=[{id:'VIA-A',status:'quoted',price:850},{id:'VIA-B',status:'completed'},{id:'VIA-C',status:'completed'}];window.dispatchEvent(new Event('pageshow'))});
 await p.waitForFunction(()=>!document.querySelector('.alert-link .via-pn-badge')?.hidden);
 assert.equal(await bell.textContent(),'1');assert.equal(await nav.textContent(),'1');
 await p.close();
}console.log('V31422_NOTICE_OK: independent active/unread badges, compact panel, history, account-specific events, six layouts')}finally{await browser.close()}
