// Synthetic-only browser regression for the captured WEB 1.2.4 package.
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {existsSync, mkdirSync, readFileSync} from 'node:fs';
import {join, resolve} from 'node:path';

const {chromium, webkit} = createRequire(import.meta.url)('playwright');
const root = resolve(process.argv[2] || '');
const screenshots = resolve(process.argv[3] || '/tmp/via-mine-screenshots');
assert(existsSync(join(root, 'mis-reservas-agrupadas-qa.html')), 'Prepare the QA candidate first');
mkdirSync(screenshots, {recursive:true});
const rows = [
 {id:'VIA-SYN-1',status:'confirmed',date:'2028-01-02',time:'12:00'},
 {id:'VIA-SYN-2',status:'accepted',date:'2027-12-31',time:'09:00'},
 {id:'VIA-SYN-3',status:'requested',date:'2028-01-03T02:00:00Z',time:'10:00'},
 {id:'VIA-SYN-4',status:'confirmed',date:'2028-02-01',time:'11:00'},
 {id:'VIA-SYN-5',status:'quoted',date:'2027-12-27',time:'12:00'},
 {id:'VIA-SYN-6',status:'confirmed',date:'2028-01-04',time:'12:00'},
 {id:'VIA-SYN-7',status:'requested',date:null,time:''},
 {id:'VIA-SYN-8',status:'requested',date:'2028-02-31',time:''},
 {id:'VIA-SYN-H1',status:'completed',date:'2027-12-31',time:'10:00',completedAt:'2028-02-03T12:00:00Z'},
 {id:'VIA-SYN-H2',status:'cancelled',date:'2028-01-03',time:'12:00'}
].map(row => ({origin:'Origen sintético',destination:'Destino sintético',...row}));
const mime = {'.html':'text/html','.js':'application/javascript','.css':'text/css','.json':'application/json','.svg':'image/svg+xml','.webp':'image/webp','.png':'image/png','.jpg':'image/jpeg'};
const ext = file => file.slice(file.lastIndexOf('.'));
const profile = {name:'Pasajero sintético',email:'synthetic@example.invalid',phone:'099000000'};
const errors = [];
let apiRows = rows;
let denied = false;
let blocked = 0;
const missing = new Set();
const missingResponses = [];

async function exercise(engine, width, height) {
 const browser = await (engine === 'chromium' ? chromium.launch({executablePath:process.env.LOCAL_CHROME || '/usr/bin/chromium',args:['--no-sandbox']}) : webkit.launch());
 const context = await browser.newContext({viewport:{width,height},isMobile:true,hasTouch:true,locale:'es-UY',serviceWorkers:'block'});
 await context.route('**/*', async route => {
  const request = route.request(), url = new URL(request.url());
  if(url.pathname.startsWith('/api/')) {
   const headers = {'Access-Control-Allow-Origin':'https://fixture.invalid','Access-Control-Allow-Headers':'Content-Type, Accept-Language, Authorization','Access-Control-Allow-Methods':'GET,POST,OPTIONS'};
   if(request.method() === 'OPTIONS') return route.fulfill({status:200,headers,json:{}});
   if(url.pathname === '/api/customer/me') return route.fulfill({status:denied?401:200,headers,json:denied?{error:'synthetic'}:{profile}});
   if(url.pathname === '/api/customer/bookings') return route.fulfill({status:200,headers,json:apiRows});
   return route.fulfill({status:404,headers,json:{error:'synthetic'}});
  }
  if(url.origin !== 'https://fixture.invalid' || request.method() !== 'GET') { blocked++; return route.abort(); }
  const name = decodeURIComponent(url.pathname).replace(/^\/+/, '');
  const path = resolve(root, name);
  if(!path.startsWith(root+'/') || !existsSync(path)) {
   missing.add(name);
   if(name.startsWith('mine-')) missingResponses.push({reference:url.pathname.slice(1)+url.search,status:404});
   return route.fulfill({status:404,body:''});
  }
  return route.fulfill({status:200,contentType:mime[ext(path)] || 'application/octet-stream',body:readFileSync(path)});
 });
 await context.addInitScript(p => localStorage.setItem('via-customer-session-v1', JSON.stringify({
  sessionToken:'a'.repeat(64),expiresAt:Math.floor(Date.now()/1000)+3600,profile:p
 })), profile);
 const page = await context.newPage();
 page.on('pageerror', e => errors.push(e.message));
 try {
  await page.goto('https://fixture.invalid/mis-reservas-agrupadas-qa.html', {waitUntil:'domcontentloaded'});
  await page.locator('#mine-tab-active:not(.hidden)').waitFor();
  await page.waitForFunction(() => document.querySelectorAll('.via-booking-card').length === 5);
  assert.equal(await page.locator('[data-group=flat]').getAttribute('aria-pressed'),'true');
  assert.equal(await page.locator('.via-booking-card').first().getAttribute('href'),'./reserva.html?id=VIA-SYN-2');
  await page.locator('[data-group=week]').click();
  assert.equal(await page.locator('details.via-mine-group').count(),2);
  assert.match(await page.locator('details summary').first().innerText(),/2027/);
  assert.equal(await page.locator('details .via-booking-card').count(),5);
  await page.locator('details summary').first().click();
  assert.equal(await page.locator('details').first().getAttribute('open'),null);
  await page.locator('#mine-more').click();
  assert.equal(await page.locator('.via-booking-card').count(),8);
  assert.equal(await page.locator('details').first().getAttribute('open'),null);
  assert.match(await page.locator('details summary').last().innerText(),/Sin fecha programada/);
  const ids = await page.locator('.via-booking-card').evaluateAll(cards => cards.map(c=>c.getAttribute('href')));
  assert.equal(new Set(ids).size,8);
  assert.deepEqual(ids.slice(0,4),['VIA-SYN-5','VIA-SYN-2','VIA-SYN-3','VIA-SYN-1'].map(id=>'./reserva.html?id='+id));
  assert(!await page.locator('#mine-list').innerText().then(s=>s.includes('Invalid Date')));
  await page.locator('[data-group=month]').click();
  assert.match((await page.locator('details summary').first().innerText()).toLowerCase(),/diciembre/);
  await page.locator('#mine-tab-history').click();
  assert.equal(await page.locator('.via-booking-card').count(),2);
  assert.match((await page.locator('details summary').first().innerText()).toLowerCase(),/enero/);
  assert.match((await page.locator('details summary').last().innerText()).toLowerCase(),/diciembre/);
  for(const [language,label,month] of [['en','Group bookings','january'],['pt','Agrupar reservas','janeiro'],['es','Agrupar reservas','enero']]) {
   await page.locator(`[data-via-lang=${language}]`).click();
   assert.equal(await page.locator('.via-mine-grouping > span').innerText(),label);
   assert.match((await page.locator('details summary').first().innerText()).toLowerCase(),new RegExp(month));
  }
  await page.locator('#mine-tab-active').click();
  await page.locator('[data-group=week]').click();
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1), `${engine} ${width}px overflow`);
  await page.screenshot({path:join(screenshots,`${engine}-${width}.png`),fullPage:true});
  if(width === 390) {
   apiRows = [];
   await page.reload({waitUntil:'domcontentloaded'});
   await page.locator('.via-mine-empty').waitFor();
   assert.equal(await page.locator('details.via-mine-group').count(),0);
   apiRows = rows; denied = true;
   await page.reload({waitUntil:'domcontentloaded'});
   await page.locator('#mine-identity-choice:not(.hidden)').waitFor();
   assert.equal(await page.locator('.via-booking-card').count(),0);
   denied = false;
  }
 } finally { await context.close(); await browser.close(); }
}
for(const [engine,width,height] of [
 ['chromium',360,800],['chromium',390,844],['chromium',412,915],
 ['webkit',375,812],['webkit',390,844],['webkit',430,932]
]) {
 await exercise(engine,width,height);
 console.log(`PASS ${engine} ${width}x${height}`);
}
assert.deepEqual(errors,[]);
assert.deepEqual([...missing].filter(name=>name.startsWith('mine-')).sort(),[
 'mine-brand-v2919.css','mine-guest-v2918.css','mine-guest-v2918.js',
 'mine-identity-v291.css','mine-premium-v2917.css','mine-premium-v2917.js',
 'mine-v29110-theme.css','mine-v29110-theme.js','mine-v29111-fidelity.css',
 'mine-v29112-cohesion.css','mine-v29112-cohesion.js','mine-v29113-inicio.css'
].sort());
const expectedMissing = [
 'mine-brand-v2919.css?v=1','mine-guest-v2918.css?v=1','mine-guest-v2918.js?v=1',
 'mine-identity-v291.css?v=2','mine-premium-v2917.css?v=1','mine-premium-v2917.js?v=1',
 'mine-v29110-theme.css?v=1','mine-v29110-theme.js?v=1','mine-v29111-fidelity.css?v=1',
 'mine-v29112-cohesion.css?v=1','mine-v29112-cohesion.js?v=1','mine-v29113-inicio.css?v=1'
];
assert.deepEqual([...new Set(missingResponses.map(item=>item.reference))].sort(),expectedMissing.sort());
assert(missingResponses.length >= expectedMissing.length);
assert(missingResponses.every(item=>item.status===404));
console.log(`Synthetic browser QA complete; blocked external requests: ${blocked}`);
