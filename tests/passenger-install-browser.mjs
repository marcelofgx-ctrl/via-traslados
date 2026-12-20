// Real passenger markup with simulated clocks, platform signals and install choices.
// No booking submissions or account actions. Local mode uses only pre-staged public files.
import { chromium } from 'playwright';
import { existsSync } from 'node:fs';
import assert from 'node:assert/strict';
const host = process.argv[2];
const local = host === 'http://127.0.0.1:9981';
assert(local || /^https:\/\/(?:viatraslados\.com|[a-f0-9]{8}-via-traslados-web-prod\.marcelof-gx\.workers\.dev)$/.test(host));
const browser = await chromium.launch(local ? {executablePath:process.env.LOCAL_CHROME} : {});
const android = 'Mozilla/5.0 (Linux; Android 16; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36';
const iphone = 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1';
const errors = [];
async function open(platform, width=384, height=823) {
  const mobile = platform !== 'desktop';
  const p = await browser.newPage({viewport:{width,height},isMobile:mobile,hasTouch:mobile,
    userAgent:platform==='iphone'?iphone:mobile?android:undefined, locale:'es-UY',serviceWorkers:'block'});
  p.setDefaultTimeout(7500);
  p.on('pageerror', e=>errors.push(e.message));
  await p.route('**/*', route=>{
    const req=route.request(), url = new URL(req.url());
    if (!['GET','HEAD'].includes(req.method()) || url.origin !== host || url.pathname.startsWith('/api/')) return route.abort();
    if (!local) return route.continue();
    const path='localized'+(url.pathname==='/'?'/index.html':url.pathname);
    return existsSync(path) ? route.fulfill({path}) : route.abort();
  });
  await p.addInitScript(platform=>{
    if(platform==='standalone') Object.defineProperty(navigator,'standalone',{value:true});
    if(platform==='related') Object.defineProperty(navigator,'getInstalledRelatedApps',{value:async()=>[
      {platform:'webapp',url:location.origin+'/manifest.webmanifest'}
    ]});
    window.installCalls=0;
    window.simulatePrompt=outcome=>{
      const event=new Event('beforeinstallprompt',{cancelable:true});
      event.prompt=async()=>{ window.installCalls++; return {outcome}; };
      return !window.dispatchEvent(event);
    };
  }, platform);
  await p.clock.install();
  await p.goto(host+'/',{waitUntil:'domcontentloaded',timeout:45000});
  assert.equal(await p.locator('#via-visible-web-version').innerText(),'V1.2.5');
  assert.equal(await p.locator('meta[name=via-release-version]').getAttribute('content'),'1.2.5');
  return p;
}
async function visible(p,yes) {
  assert.equal(await p.locator('#via-install').isVisible(),yes,'Unexpected install bubble visibility');
  if (!yes) return;
  const safe = await p.evaluate(()=>{
    const b = document.querySelector('#via-install').getBoundingClientRect();
    return b.x>=0 && b.right<=innerWidth+1 && b.y>=0 && b.bottom<=innerHeight
      && [...document.querySelectorAll('#inicio .reference-booking,.reference-tabs,.premium-header,.via120-photo-credit,#via-visible-web-version')]
        .every(el=>{ const r=el.getBoundingClientRect(); return b.top>=r.bottom || b.bottom<=r.top; });
  });
  assert(safe,'Install offer overlaps a booking control or link');
}
async function advance(p,ms,yes) { await p.clock.fastForward(ms); await visible(p,yes); }
try {
  const p=await open('android');
  const manifest=await p.evaluate(async()=> (await fetch(document.querySelector('link[rel=manifest]').href)).json());
  assert.equal(manifest.name,'Vía Traslados');
  assert.equal(manifest.start_url,'./index.html');
  assert.deepEqual(manifest.icons.map(i=>i.sizes),['192x192','512x512']);
  for (const i of manifest.icons) {
    const size=await p.evaluate(async src=>{const img=new Image();img.src=src;await img.decode();return img.naturalWidth+'x'+img.naturalHeight;},i.src);
    assert.equal(size,i.sizes);
  }
  assert(await p.evaluate(()=>window.simulatePrompt('dismissed')));
  await advance(p,25000,false);
  await advance(p,6000,true);
  assert.equal(await p.evaluate(()=>window.installCalls),0);
  await p.locator('#via-install #close').click();
  await advance(p,295000,false);
  await advance(p,6000,true);
  await p.locator('#via-install #install').click();
  assert.equal(await p.evaluate(()=>window.installCalls),1);
  await visible(p,false);
  await p.reload({waitUntil:'domcontentloaded'});
  await advance(p,40000,false);
  await p.evaluate(()=>window.simulatePrompt('accepted'));
  await advance(p,262000,true);
  await p.locator('#via-install #install').click();
  await advance(p,305000,false);
  await p.close();
  console.log('PASS native prompt requires a tap, dismissal, five-minute delay, reload and acceptance');

  const small=await open('android',320,640);
  await advance(small,31000,true);
  await small.locator('#via-install #install').click();
  await visible(small,true);
  assert.match(await small.locator('#via-install p').innerText(),/menú/);
  await small.locator('#via-install #never').click();
  await small.reload({waitUntil:'domcontentloaded'});
  await advance(small,620000,false);
  await small.close();

  const ios=await open('iphone',390,844);
  await advance(ios,31000,true);
  await ios.locator('#via-install #install').click();
  assert.match(await ios.locator('#via-install p').innerText(),/Safari.*Compartir/);
  await ios.evaluate(()=>window.dispatchEvent(new Event('appinstalled')));
  await advance(ios,315000,false);
  await ios.close();
  console.log('PASS small-screen manual help, persistent opt-out, iPhone guide and appinstalled');

  const pt=await open('android',384,823);
  await pt.locator('[data-via-lang=pt]').click();
  await advance(pt,31000,true);
  assert.equal(await pt.locator('#via-install #install').innerText(),'Como instalar');
  await pt.locator('#via-install #install').click();
  assert.match(await pt.locator('#via-install p').innerText(),/menu/i);
  await pt.close();
  console.log('PASS Portuguese installation help');
  const q=await open('android',360,740);
  await q.locator('[data-via-lang=en]').click();
  await q.locator('#home-origin').focus();
  await advance(q,32000,false);
  await q.locator('#home-origin').blur();
  await advance(q,12000,true);
  assert.equal(await q.locator('#via-install #install').innerText(),'How to install');
  await advance(q,17000,false);
  await q.locator('#menu-toggle').click();
  await advance(q,310000,false);
  await q.locator('#menu-toggle').click();
  await advance(q,12000,true);
  await q.locator('#start-booking').click();
  await q.locator('#origin').waitFor({state:'visible'});
  await advance(q,310000,false);
  await q.close();
  console.log('PASS English, focused field, timeout, menu, quote form');
  for (const platform of ['standalone','related','desktop']) {
    const tab=await open(platform);
    await advance(tab,31000,false);
    await tab.close();
  }
  assert.deepEqual(errors,[]);
  console.log('PASS installed and desktop suppression',host);
} finally { await browser.close(); }
