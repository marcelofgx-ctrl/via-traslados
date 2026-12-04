import {chromium} from 'playwright';import assert from 'node:assert/strict';
const b=await chromium.launch({headless:true});try{
 const page=await b.newPage({serviceWorkers:'block'});
 const host='https://viatraslados.com';
 const signal=page.waitForResponse(r=>r.url()===host+'/api/via-traffic-view'&&r.request().method()==='POST',{timeout:25000});
 await page.goto(host+'/?v=110', {waitUntil:'load',timeout:25000});
 assert.match(await page.content(),/Privacidad y seguridad/);
 const res=await signal;console.log('BROWSER_BEACON',res.status(),'MITIGATED',res.headers()['cf-mitigated']||'none');
 assert.equal(res.status(),204);
 for(const path of ['/mis-reservas','/reserva','/privacidad-seguridad.html']){
  const r=await page.goto(host+path,{waitUntil:'domcontentloaded',timeout:15000});assert.equal(r.status(),200,path);
  assert.match(await page.content(),path.includes('privacidad')?/Información técnica prevista/:/Privacidad y seguridad/);
 }
 console.log('REAL_BROWSER_PRODUCTION_CHECK_OK');
}finally{await b.close()}
