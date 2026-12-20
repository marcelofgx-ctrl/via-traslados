import {chromium} from 'playwright';
import assert from 'node:assert/strict';
const host=process.argv[2],browser=await chromium.launch();
const profile={name:'Test',email:'demo@example.invalid',phone:'099000000'};
const rows=['2028-01-02','2028-01-02','2028-01-03','2028-02-03','2028-02-07','2028-02-15','2027-12-31','2028-01-04'].map((date,i)=>({id:'VIA-SYN-'+i,status:i===6?'cancelled':i===7?'completed':'confirmed',date,time:'12:00',origin:'Aeropuerto de Carrasco',destination:'A & B <sin etiquetas>',...(i===0?{}:{passengers:2,bags:1,price:850,route:{distanceKm:7,durationMinutes:15}})}));
try{
for(const width of [360,412]){
 const p=await browser.newPage({viewport:{width,height:850},isMobile:true,hasTouch:true,serviceWorkers:'block',locale:'es-UY'});
 const errors=[];p.on('pageerror',e=>errors.push(e.message));p.setDefaultTimeout(7000);
 await p.route('**/*',route=>{
 const req=route.request(),u=new URL(req.url());
 if(u.pathname.startsWith('/api/'))return route.fulfill({headers:{'Access-Control-Allow-Origin':host,'Access-Control-Allow-Headers':'Authorization,Content-Type,Accept-Language','Access-Control-Allow-Methods':'GET,POST,OPTIONS'},status:200,json:u.pathname==='/api/customer/me'?{profile}:u.pathname==='/api/customer/bookings'?rows:{}});
 if(u.origin!==host||req.method()!=='GET')return route.abort();
 return route.continue();
 });
 await p.addInitScript(profile=>localStorage.setItem('via-customer-session-v1',JSON.stringify({sessionToken:'a'.repeat(64),expiresAt:Math.floor(Date.now()/1000)+3600,profile})),profile);
 await p.goto(host+'/mis-reservas.html',{waitUntil:'domcontentloaded'});
 const q=s=>p.locator(s),count=async n=>assert.equal(await q('.trip:visible').count(),n);
 await q('.trip').first().waitFor();await count(6);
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
 assert.deepEqual(errors,[]);console.log('MINE125 PASS',width);await p.close();
}
}finally{await browser.close()}
