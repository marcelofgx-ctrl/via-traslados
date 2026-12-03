import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
const root=process.argv[2],browser=await chromium.launch({headless:true});
try{
 for(const width of [320,360,393,430])for(const colorScheme of ['light','dark']){
  const c=await browser.newContext({viewport:{width,height:844},isMobile:true,hasTouch:true,colorScheme,locale:'es-UY',timezoneId:'America/Montevideo'});
  await c.route('**/*',async route=>{
   const u=new URL(route.request().url());if(u.origin!=='https://hint.test')return route.abort();
   const n=u.pathname==='/'?'index.html':u.pathname.slice(1),p=path.join(root,n);
   if(!fs.existsSync(p)||!fs.statSync(p).isFile())return route.fulfill({status:404,body:''});
   const mime=n.endsWith('.html')?'text/html':n.endsWith('.js')||n.endsWith('.mjs')?'application/javascript':n.endsWith('.css')?'text/css':n.endsWith('.svg')?'image/svg+xml':undefined;
   return route.fulfill({path:p,...(mime?{contentType:mime}:{})});
  });
  const p=await c.newPage();await p.goto('https://hint.test/',{waitUntil:'domcontentloaded'});
  const time=p.locator('#home-time'),date=p.locator('#home-date');
  await p.locator('#home-time + *').count();
  await date.evaluate(e=>{e.value='2030-12-04';e.dispatchEvent(new Event('change',{bubbles:true}))});
  await time.evaluate(e=>{e.value='10:05';e.dispatchEvent(new Event('input',{bubbles:true}))});
  for(const [id,value] of [['home-date','04/12/2030'],['home-time','10:05']]){
   const output=p.locator('#'+id+'').locator('..').locator('.via-home-value-readout');
   await output.waitFor({state:'visible'});assert.equal(await output.textContent(),value);
   const geometry=await output.evaluate(e=>{const r=document.createRange();r.selectNodeContents(e);const a=r.getBoundingClientRect(),b=e.getBoundingClientRect();return {text:a.width,available:b.width,overflow:Math.max(a.right-b.right,b.left-a.left,a.width-b.width),font:getComputedStyle(e).fontSize}});
   console.log('DATE_TIME_LAYOUT',JSON.stringify({width,colorScheme,id,...geometry}));
   assert(geometry.overflow<=1,'date/time text clipped '+JSON.stringify(geometry));
  }
  const card=p.locator('.via-home-time-card');
  assert.equal(await card.locator('> svg').count(),1);
  assert(await card.locator('> svg').isVisible(),'original left clock must be visible');
  assert(!(await card.locator('.via-clock-trigger').isVisible()),'right clock must be hidden');
  const icon=await card.locator('> svg').boundingBox(),box=await card.boundingBox();
  assert(icon&&box&&icon.x-box.x<16,'clock must be on left');
  await card.locator('strong').click();await p.locator('.via-hour-dialog[open] .via-clock-face').waitFor({state:'visible'});
  await p.locator('.via-hour-dialog [data-action=cancel]').last().click();
  await time.click();await p.locator('.via-hour-dialog[open] .via-clock-face').waitFor({state:'visible'});
  await p.locator('.via-hour-dialog [data-part=h]').evaluate(e=>e.value='23');
  await p.locator('.via-hour-dialog [data-part=m]').evaluate(e=>e.value='47');
  await p.locator('.via-hour-dialog [data-action=confirm]').click();
  assert.equal(await time.inputValue(),'23:47');assert.equal(await time.locator('..').locator('.via-home-value-readout').textContent(),'23:47');
  await time.evaluate(e=>e.value='08:09');await p.waitForFunction(()=>document.querySelector('#home-time').parentElement.querySelector('.via-home-value-readout').textContent==='08:09');
  await c.close();
 }
 console.log('HOME_DATE_TIME_OK: full date and HH:mm, no clipping, single left clock, entire card opens, original clock confirmation, programmatic recovery, light/dark, 320-430px');
}finally{await browser.close()}
