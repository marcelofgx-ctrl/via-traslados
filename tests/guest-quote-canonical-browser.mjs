// Real tracking UI with actual HTTP redirects; every API request stays synthetic.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {chromium} from 'playwright';
const host=new URL(process.argv[2]).origin,id='VIA-QUOTE-QA',token='gq1.1893456000.'+'a'.repeat(64);
const original='b'.repeat(64),store=process.argv[3]?fs.readFileSync(process.argv[3]):null;
const browser=await chromium.launch();
try{
 for(const entry of ['/reserva','/reserva.html']){
 const target=host+entry+'?id='+id+'#gq='+token;
 const context=await browser.newContext({viewport:{width:384,height:823},isMobile:true,hasTouch:true,serviceWorkers:'block',locale:'es-UY'});
 const page=await context.newPage(),errors=[],calls=[];let status='quoted';
 page.on('pageerror',e=>errors.push(String(e)));
 page.on('dialog',d=>d.accept());
 await page.route('**/*',async route=>{
  const req=route.request(),u=new URL(req.url());
  const json=(obj,code=200)=>route.fulfill({status:code,contentType:'application/json',headers:{'access-control-allow-origin':host,'access-control-allow-headers':'Content-Type,X-Booking-Token,Authorization','access-control-allow-methods':'GET,POST,OPTIONS'},body:JSON.stringify(obj)});
  if(req.method()==='OPTIONS')return json({});
  if(u.pathname.startsWith('/api/')){
   if(u.pathname==='/api/public/status')return json({enabled:true});
   if(u.pathname==='/api/health')return json({ok:true});
   if(u.pathname==='/api/requests/'+id||u.pathname==='/api/requests/'+id+'/accept'){
    calls.push({path:u.pathname,token:req.headers()['x-booking-token'],auth:req.headers()['authorization']});
    assert.equal(req.headers()['x-booking-token'],token);assert(!req.headers()['authorization']);
    if(u.pathname.endsWith('/accept')){assert.equal(req.method(),'POST');status='accepted';return json({id,status});}
    return json({id,status,origin:'Shangrilá',destination:'Aeropuerto de Carrasco',date:'2027-01-20',time:'18:00',passengers:1,bags:1,price:850,route:{distanceKm:2.9,durationMinutes:13}});
   }
   return json({error:'Synthetic only'},404);
  }
  if(u.origin!==host||req.method()!=='GET'||!(u.pathname==='/reserva'||/\.(?:js|mjs|css|html|webp|jpg|jpeg|png|svg|ico|woff2?|json|webmanifest)$/i.test(u.pathname)))return route.abort();
  if(store&&u.pathname==='/store.js')return route.fulfill({contentType:'application/javascript',body:store});
  // Let Chromium perform the real Cloudflare 3xx navigation, not a fetch+fulfill approximation.
  return route.continue();
 });
 await page.goto(target,{waitUntil:'domcontentloaded'});
 await page.locator('#accept-btn').waitFor({state:'visible'});
 assert.equal(new URL(page.url()).pathname,'/reserva','expected Cloudflare canonical navigation');
 assert(!page.url().includes(token),'credential must be removed from address bar');
 assert.equal(await page.evaluate(()=>localStorage.getItem('via-traslados-solo-demo-access-v3')),null);
 await page.evaluate(({id,original})=>{localStorage.setItem('via-traslados-solo-demo-access-v3',JSON.stringify({[id]:original}));},{id,original});
 await page.reload({waitUntil:'domcontentloaded'});
 await page.locator('#accept-btn').waitFor({state:'visible'});
 assert.equal(await page.evaluate(id=>JSON.parse(localStorage.getItem('via-traslados-solo-demo-access-v3'))[id],id),original);
 await page.locator('#accept-btn').click();
 await page.waitForFunction(()=>document.body.textContent.includes('Propuesta aceptada'));
 assert(calls.some(x=>x.path.endsWith('/accept')));
 assert.equal(errors.length,0,errors.join('\n'));
 await context.close();
 console.log('GUEST_QUOTE_CANONICAL_BROWSER_OK',entry);
 }
}finally{await browser.close();}
