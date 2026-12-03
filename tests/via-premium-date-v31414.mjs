import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
const root=process.argv[2],browser=await chromium.launch({headless:true});
try{
 for(const width of [320,393,430])for(const colorScheme of ['light','dark']){
  const c=await browser.newContext({viewport:{width,height:844},isMobile:true,hasTouch:true,colorScheme,locale:'es-UY',timezoneId:'America/Montevideo'});
  await c.route('**/*',async route=>{
   const u=new URL(route.request().url());if(u.origin!=='https://hint.test')return route.abort();
   const n=u.pathname==='/'?'index.html':u.pathname.slice(1),p=path.join(root,n);
   if(!fs.existsSync(p)||!fs.statSync(p).isFile())return route.fulfill({status:404,body:''});
   const mime=n.endsWith('.html')?'text/html':n.endsWith('.js')||n.endsWith('.mjs')?'application/javascript':n.endsWith('.css')?'text/css':n.endsWith('.svg')?'image/svg+xml':undefined;
   return route.fulfill({path:p,...(mime?{contentType:mime}:{})});
  });
  const p=await c.newPage();await p.goto('https://hint.test/',{waitUntil:'domcontentloaded'});
  for(const id of ['home-passengers','passengers'])assert.deepEqual(await p.locator('#'+id+' option').evaluateAll(es=>es.map(e=>e.value)),['1','2','3','4']);
  await p.locator('#home-passengers').selectOption('4');
  assert.equal(await p.locator('#home-passengers').inputValue(),'4');
  const d=p.locator('#home-date'),modal=p.locator('.via-date-dialog');
  await d.evaluate(e=>{e.value='2030-12-04';e.min='2030-12-03';e.max='2031-01-20';e.dispatchEvent(new Event('change',{bubbles:true}))});
  await p.locator('.via-home-date-card strong').click();await modal.waitFor({state:'visible'});
  assert.equal(await modal.locator('button[data-date="2030-12-01"]').isDisabled(),true);
  assert.equal(await modal.locator('[data-date-action=prev]').isDisabled(),true);
  const b=await modal.boundingBox();assert(b&&b.x>=0&&b.x+b.width<=width,'calendar fits viewport');
  await modal.locator('[data-date-action=next]').click();
  assert.equal(await modal.locator('[data-date-action=next]').isDisabled(),true);
  assert.equal(await modal.locator('button[data-date="2031-01-21"]').isDisabled(),true);
  await modal.locator('button[data-date="2031-01-17"]').click();
  await modal.locator('[data-date-action=confirm]').click();
  assert.equal(await d.inputValue(),'2031-01-17');
  assert.equal(await d.locator('..').locator('.via-home-value-readout').textContent(),'17/01/2031');
  await d.click();await modal.waitFor({state:'visible'});
  await modal.locator('button[data-date="2031-01-18"]').click();
  await modal.locator('[data-date-action=cancel]').last().click();
  assert.equal(await d.inputValue(),'2031-01-17');
  assert.equal(await p.locator('#date').getAttribute('aria-haspopup'),'dialog');
  await c.close();
 }
 console.log('PREMIUM_CALENDAR_CAPACITY_OK: 1-4 both selectors, month navigation, min/max, confirm/cancel, full date, six mobile layouts');
}finally{await browser.close()}
