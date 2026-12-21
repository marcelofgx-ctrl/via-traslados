import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import path from 'node:path';
const host=process.argv[2],browser=await chromium.launch();
// Cloudflare normalizes static HTML routes; local HTTP serves the explicit filenames.
const isHomePath=path=>['/','/index','/index.html'].includes(path);
const isMinePath=path=>['/mis-reservas','/mis-reservas.html','/mis-reservas/'].includes(path);
const homeURL=url=>url.origin===new URL(host).origin&&isHomePath(url.pathname);
const mineURL=url=>url.origin===new URL(host).origin&&isMinePath(url.pathname);
const profile={name:'Test',email:'demo@example.invalid',phone:'099000000'};
const rows=['2028-01-02','2028-01-02','2028-01-03','2028-02-03','2028-02-07','2028-02-15','2027-12-31','2028-01-04'].map((date,i)=>({id:'VIA-SYN-'+i,status:i===6?'cancelled':i===7?'completed':'confirmed',date,time:'12:00',origin:'Cerca de una avenida principal, Shangrilá, Canelones',destination:'Aeropuerto Internacional de Carrasco, Ciudad de la Costa, Canelones',...(i===0?{}:{passengers:2,bags:1,price:850,route:{distanceKm:7,durationMinutes:15}})}));
try{
for(const width of [360,390,412]){
 const p=await browser.newPage({viewport:{width,height:850},isMobile:true,hasTouch:true,serviceWorkers:'block',locale:'es-UY'});
 const errors=[];p.on('pageerror',e=>errors.push(e.message));p.setDefaultTimeout(15000);
 await p.route('**/*',route=>{
 const req=route.request(),u=new URL(req.url());
 if(u.pathname.startsWith('/api/'))return route.fulfill({headers:{'Access-Control-Allow-Origin':host,'Access-Control-Allow-Headers':'Authorization,Content-Type,Accept-Language','Access-Control-Allow-Methods':'GET,POST,OPTIONS'},status:u.pathname==='/api/customer/me'&&!req.headers().authorization?401:200,json:u.pathname==='/api/customer/me'?{profile}:u.pathname==='/api/customer/bookings'?rows:{}});
 if(u.origin!==host||req.method()!=='GET')return route.abort();
 return route.continue();
 });
 await p.addInitScript(profile=>{if(sessionStorage.getItem('__mine125Seeded')!=='1'){localStorage.setItem('via-customer-session-v1',JSON.stringify({sessionToken:'a'.repeat(64),expiresAt:Math.floor(Date.now()/1000)+3600,profile}));sessionStorage.setItem('__mine125Seeded','1')}window.__mine125PageShows=JSON.parse(sessionStorage.getItem('__mine125PageShows')||'[]');addEventListener('pageshow',event=>{window.__mine125PageShows.push({persisted:event.persisted,url:location.pathname});sessionStorage.setItem('__mine125PageShows',JSON.stringify(window.__mine125PageShows))})},profile);
 await p.goto(host+'/mis-reservas.html',{waitUntil:'domcontentloaded'});
 const q=s=>p.locator(s),count=async n=>assert.equal(await q('.trip:visible').count(),n);
 await q('.trip').first().waitFor();await count(6);
 const dimensions=await p.evaluate(()=>{
  const rect=s=>document.querySelector(s).getBoundingClientRect();
  const px=s=>parseFloat(getComputedStyle(document.querySelector(s)).fontSize);
  const first=rect('.trip'),bottom=rect('.reference-tabs').top;
  return {intro:rect('.vt-mine-intro').height,header:rect('.vt-mine-header').height,
  welcome:rect('#mine-welcome').height,routeA:px('.journey p'),routeB:px('.journey p+p'),
  weightA:getComputedStyle(document.querySelector('.journey p')).fontWeight,
  weightB:getComputedStyle(document.querySelector('.journey p+p')).fontWeight,
  artWidth:rect('.journey .airport').width,journeyWidth:rect('.journey').width,
  factsGap:parseFloat(getComputedStyle(document.querySelector('.facts')).gap),
  factIcon:getComputedStyle(document.querySelector('.facts svg')).display,
  footerIcon:getComputedStyle(document.querySelector('.trip footer svg')).display,
  width:innerWidth,scrollWidth:document.documentElement.scrollWidth,firstTop:first.top,firstBottom:first.bottom,
  card:first.height,bottom};
 });
 console.log('MINE128_GEOMETRY',JSON.stringify(dimensions));
 assert(dimensions.intro<=68&&dimensions.header<=76&&dimensions.welcome<=64);
 assert(dimensions.routeA===11&&dimensions.routeB===11&&dimensions.weightA===dimensions.weightB&&Number(dimensions.weightA)>=650);
 assert(dimensions.artWidth<=dimensions.journeyWidth*.26&&dimensions.factsGap>=5&&dimensions.factIcon!=='none'&&dimensions.footerIcon!=='none');
 assert(dimensions.scrollWidth<=dimensions.width+1&&dimensions.firstBottom<dimensions.bottom+1,'First trip should fit above navigation on 850px viewport');
 if(process.env.VIA_VISUAL_DIR){
  await q('#mine-tab-history').click();await q('[data-mode=week]').click();await count(2);
  await p.evaluate(()=>scrollTo(0,0));
  await p.screenshot({path:path.join(process.env.VIA_VISUAL_DIR,process.env.VIA_VISUAL_TAG+'-'+process.env.VIA_BROWSER_ENGINE+'-'+width+'.png')});
  await q('#mine-tab-active').click();await q('[data-mode=month]').click();await count(6);
 }
 assert.equal(await q('.period').count(),2);
 assert.equal(await q('.trip-link').first().getAttribute('href'),'./reserva.html?id=VIA-SYN-0');
 assert.equal(await q('.trip').first().innerText().then(x=>x.includes('850')),false);
 await q('.trip [data-action=summary]').first().click();await q('dialog[open] button').click();
 for(const m of ['month','week','day']){
 await q('[data-mode='+m+']').click();
 await q('[data-all=close]').click();await count(0);await q('[data-all=open]').click();await count(6);
 await q('.period').first().click();await count(m==='month'?3:4);await q('.period').first().click();await count(6);
 assert(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
 }
 await q('[data-mode=flat]').click();await count(5);await q('#mine-more').click();await count(6);
 await q('#mine-tab-history').click();await q('[data-mode=month]').click();await count(2);
 assert.equal(await q('.trip-link').first().getAttribute('href'),'./reserva.html?id=VIA-SYN-7');
 for(const [lang,name] of [['English','Day'],['Português do Brasil','Dia'],['Español','Día']]){
 await p.getByRole('button',{name:lang,exact:true}).click();await p.getByRole('button',{name,exact:true}).waitFor();await count(2);
 }
 const homeNav=async()=>{
  await q('.reference-tabs').waitFor();
  await p.waitForFunction(()=>{const links=[...document.querySelectorAll('.reference-tabs a')];return links.length===4&&links.every(a=>{const r=a.getBoundingClientRect(),s=getComputedStyle(a);return r.width>0&&r.height>0&&r.top>=0&&r.bottom<=innerHeight+1&&s.display!=='none'&&s.visibility!=='hidden'&&a.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2))})});
  assert.equal(await p.evaluate(()=>scrollY),0);
  await p.waitForFunction(()=>{const shows=JSON.parse(sessionStorage.getItem('__mine125PageShows')||'[]');return shows.at(-1)?.url===location.pathname});
  assert(isHomePath(new URL(p.url()).pathname),'Expected canonical home path: '+p.url());
 };
 await q('.premium-brand').click();await p.waitForURL(homeURL);await homeNav();
 await q('.reference-tabs a[href*="mis-reservas"]').first().click();await p.waitForURL(mineURL);
 await q('#mine-tab-history').waitFor();await q('#mine-tab-history').click();
 await p.setViewportSize({width,height:600});await p.goBack();await p.waitForURL(homeURL);await homeNav();
 await q('.reference-tabs a[href*="mis-reservas"]').first().click();await p.waitForURL(mineURL);
 await q('#mine-tab-history').waitFor();await q('#mine-tab-history').click();
 await q('.reference-tabs a[href="./index.html"]').click();await p.waitForURL(homeURL);await homeNav();
 await p.evaluate(()=>localStorage.removeItem('via-customer-session-v1'));
 await q('.reference-tabs a[href*="mis-reservas"]').first().click();await p.waitForURL(mineURL);
 assert.equal(await p.evaluate(()=>localStorage.getItem('via-customer-session-v1')),null);
 await p.goBack();await p.waitForURL(homeURL);await homeNav();
 assert.deepEqual(errors,[]);console.log('MINE125 PASS',width);await p.close();
}
}finally{await browser.close()}
