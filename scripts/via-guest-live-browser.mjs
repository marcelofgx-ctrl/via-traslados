// Real navigation on the staged or active passenger Web; never submit a booking.
import { chromium } from 'playwright';
import assert from 'node:assert/strict';
const host=process.argv[2];
assert(/^https:\/\/(?:viatraslados\.com|[a-f0-9]{8}-via-traslados-web-prod\.marcelof-gx\.workers\.dev)$/.test(host));
const browser=await chromium.launch({headless:true});
try {
 for(const opts of [{viewport:{width:384,height:823},isMobile:true,hasTouch:true},{viewport:{width:1280,height:900}}]){
  const ctx=await browser.newContext({...opts,locale:'es-UY',acceptDownloads:false,serviceWorkers:'block'});
  let page=await ctx.newPage(),downloads=0,errors=[];
  page.on('download',()=>downloads++);page.on('pageerror',e=>errors.push(String(e)));
  await page.route('**/*',route=>['GET','HEAD','OPTIONS'].includes(route.request().method())?route.continue():route.abort());
  const response=await page.goto(host+'/',{waitUntil:'domcontentloaded',timeout:45000});
  assert.equal(response.status(),200);assert(response.headers()['content-type'].includes('text/html'));
  assert(!/attachment/i.test(response.headers()['content-disposition']||''));
  await page.locator('#start-booking').waitFor({state:'visible',timeout:15000});
  await page.waitForFunction(()=>typeof window.ViaStore?.guestAccess==='function'&&typeof window.ViaStore?.createGuest==='function',null,{timeout:15000});
  await page.locator('#start-booking').click();
  await page.locator('#origin').waitFor({state:'visible',timeout:15000});
  assert.equal(downloads,0);assert.equal(errors.length,0,errors.join('\n'));
  await ctx.close();
 }
 console.log('WEB_REAL_BROWSER_NAVIGATION_OK',host);
} finally {await browser.close();}
