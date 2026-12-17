import {chromium} from 'playwright';
import fs from 'node:fs';
const site='https://viatraslados.com',api='https://via-traslados-api.marcelof-gx.workers.dev';
fs.mkdirSync('live-web-evidence',{recursive:true});
for(const base of [site,api])for(const route of ['/api/health','/api/public/status','/api/public/passenger-access']){
 for(const origin of [false,true]){
  try{const r=await fetch(base+route,{headers:{'Cache-Control':'no-cache',...(origin?{Origin:site}:{})},signal:AbortSignal.timeout(12000)});
  const body=await r.text();let info;try{const j=JSON.parse(body);info=Object.fromEntries(Object.entries(j).filter(([k])=>['ok','enabled','guestAllowed','error'].includes(k)))}catch{info={nonJSON:true}};
  console.log('HTTP',base,route,origin,r.status,JSON.stringify(info),'cors',r.headers.get('access-control-allow-origin'));
  }catch(e){console.log('HTTP_FAILURE',base,route,String(e))}
 }
}
const browser=await chromium.launch({headless:true});
for(const device of ['mobile','desktop']){
 const context=await browser.newContext({viewport:device==='mobile'?{width:384,height:823}:{width:1440,height:900},isMobile:device==='mobile',hasTouch:device==='mobile',locale:'es-UY',timezoneId:'America/Montevideo',serviceWorkers:'block'});
 const page=await context.newPage(),errors=[],bad=[],requests=[];
 page.on('pageerror',e=>{errors.push(String(e));console.log('PAGE_ERROR',device,String(e))});
 page.on('console',m=>{if(m.type()==='error')console.log('CONSOLE_ERROR',device,m.text().slice(0,300))});
 page.on('response',r=>{const u=new URL(r.url());if(r.status()>=400&&[site,api].includes(u.origin)){bad.push([u.pathname,r.status()]);console.log('BAD_HTTP',device,u.pathname,r.status())}if(u.pathname.startsWith('/api/'))requests.push([u.origin,u.pathname,r.status()])});
 page.on('requestfailed',r=>{const u=new URL(r.url());if([site,api].includes(u.origin))console.log('FAILED_REQUEST',device,u.pathname,r.failure()?.errorText)});
 await page.route('**/*',async route=>{const r=route.request();if(!['GET','HEAD','OPTIONS'].includes(r.method()))return route.abort();return route.continue()});
 try{
 const response=await page.goto(site+'/',{waitUntil:'domcontentloaded',timeout:35000});console.log('HOME',device,response?.status(),await page.title());await page.waitForTimeout(1200);
 console.log('HOME_STATE',device,JSON.stringify(await page.evaluate(()=>({title:document.title,body:document.body.innerText.slice(0,1600),store:!!window.ViaStore,start:!!document.querySelector('#start-booking'),scripts:[...document.scripts].map(x=>x.src).filter(Boolean),scrollWidth:document.documentElement.scrollWidth,viewport:innerWidth}))));
 await page.screenshot({path:'live-web-evidence/'+device+'-home.png',fullPage:true});
 await page.locator('#start-booking').click({timeout:6000});
 await page.locator('#origin').fill('Montevideo Shopping');await page.locator('#destination').fill('Aeropuerto Internacional de Carrasco');
 const tomorrow=new Date(Date.now()+3*86400000).toISOString().slice(0,10);
 await page.locator('#date').evaluate((e,v)=>{e.value=v;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));},tomorrow);
 await page.locator('#time').evaluate(e=>{e.value='14:30';e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));});
 await page.screenshot({path:'live-web-evidence/'+device+'-trip.png',fullPage:true});
 await page.locator('#to-contact').click({timeout:8000});await page.waitForTimeout(3500);
 console.log('WIZARD_STATE',device,JSON.stringify(await page.evaluate(()=>({step:document.querySelector('#wizard-progress-label')?.textContent,heading:document.querySelector('#identity-heading')?.textContent,guest:!!document.querySelector('#via-guest-panel'),body:document.body.innerText.slice(-1600)}))));
 await page.screenshot({path:'live-web-evidence/'+device+'-contact.png',fullPage:true});
 }catch(e){console.log('FLOW_ERROR',device,String(e));await page.screenshot({path:'live-web-evidence/'+device+'-failure.png',fullPage:true}).catch(()=>{})}
 console.log('RESULT',device,JSON.stringify({errors,bad,requests}));await context.close();
}
await browser.close();
