import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
const root=process.argv[2],browser=await chromium.launch({headless:true});
try {
 for(const width of [320,390,430]){
  const c=await browser.newContext({viewport:{width,height:844},isMobile:true,hasTouch:true});
  await c.addInitScript(()=>{window.geoCalls=0;Object.defineProperty(navigator,'geolocation',{value:{getCurrentPosition(){window.geoCalls++},watchPosition(){window.geoCalls++}}})});
  await c.route('**/*',async route=>{
   const u=new URL(route.request().url());
   if(u.origin!=='https://hint.test')return route.abort();
   const n=u.pathname==='/'?'index.html':u.pathname.slice(1),p=path.join(root,n);
   if(!fs.existsSync(p)||!fs.statSync(p).isFile())return route.fulfill({status:404,body:''});
   const mime=n.endsWith('.html')?'text/html':n.endsWith('.js')||n.endsWith('.mjs')?'application/javascript':n.endsWith('.css')?'text/css':n.endsWith('.svg')?'image/svg+xml':undefined;
   return route.fulfill({path:p,...(mime?{contentType:mime}:{})});
  });
  const p=await c.newPage();await p.clock.install();
  await p.goto('https://hint.test/',{waitUntil:'domcontentloaded'});
  const h=p.locator('#via-home-location-hint-v31411'),v=p.locator('#via-visible-web-version');
  await h.waitFor({state:'visible'});assert.equal(await h.textContent(),'Mi ubicación');assert.equal(await v.textContent(),(process.argv[3]||'V31.4.12'));assert(await v.isVisible());
  const hr=await h.boundingBox(),br=await p.locator('#location-shortcut').boundingBox();
  assert(hr&&br&&hr.x>=0&&hr.x+hr.width<=width&&Math.abs(hr.x+hr.width/2-(br.x+br.width/2))<40,'hint must point to GPS and fit viewport');
  async function assertPointer(){
   // Measure both elements in the same browser task, not in separate animation frames.
   const geometry=await p.evaluate(()=>{
    const a=document.querySelector('#via-home-location-hint-v31411 .via-hint-pointer'),g=document.querySelector('#location-shortcut');
    if(!a||!g)return null;
    const ar=a.getBoundingClientRect(),gr=g.getBoundingClientRect();
    return {arrow:ar.x+ar.width/2,gps:gr.x+gr.width/2,transform:getComputedStyle(g).transform,transition:getComputedStyle(g).transitionProperty};
   });
   assert(geometry&&Math.abs(geometry.arrow-geometry.gps)<=2,'pointer must target exact compass center '+JSON.stringify({width,geometry}));
  }
  await assertPointer();assert.equal(await h.evaluate(e=>getComputedStyle(e).backgroundColor),'rgb(65, 127, 169)');
  // Simulate late mobile layout changes: shift compass left without resize or scroll.
  await p.locator('#location-shortcut').evaluate(e=>e.style.setProperty('transform','translateX(-32px)','important'));
  await p.clock.runFor(100);await assertPointer();
  await p.locator('#location-shortcut').evaluate(e=>e.style.removeProperty('transform'));
  await p.clock.runFor(100);await assertPointer();
  assert.equal(await h.evaluate(e=>getComputedStyle(e).pointerEvents),'none');
  assert.equal(await p.evaluate(()=>window.geoCalls),0);
  await p.clock.fastForward(4600);assert(await h.isVisible());
  await p.clock.fastForward(700);await h.waitFor({state:'detached'});
  assert.equal(await p.evaluate(()=>window.geoCalls),0);
  await p.clock.runFor(5400);await h.waitFor({state:'visible'});await p.reload({waitUntil:'domcontentloaded'});await h.waitFor({state:'visible'});
  assert.equal(await p.evaluate(()=>window.geoCalls),0);await c.close();
 }
 console.log('LOCATION_HINT_OK: 320/390/430px, reload, five seconds, no automatic GPS');
}finally{await browser.close()}
