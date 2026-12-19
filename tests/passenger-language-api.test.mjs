import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {language,withLanguage,preferred,otpCopy,tripCopy} from '../backend/passenger-language.mjs';
import {tripNoticeMessage} from '../backend/trip-notices.js';
import build from '../scripts/via-language-api-build.cjs';
import esbuild from 'esbuild';
const req=(path,lang,method='POST')=>new Request('https://example.invalid/api/'+path,{method,headers:{'Accept-Language':lang}});
test('Only explicit passenger languages and an immutable OTP recipient and code',()=>{
 for(const lang of ['es-UY','pt-PT','en-US,en;q=0.9','en-GB,es','fr','xx'])assert.equal(language(req('auth/start',lang)),'es');
 const original={subject:'Original',to:['example@example.invalid'],text:'Mensaje',from:'Sender'};
 for(const [lang,word] of [['pt-BR','código'],['en-GB','verification']]){
   const value=otpCopy(req('auth/start',lang),original,'123456');
   assert(value.text.includes(word)&&value.text.includes('123456')&&value.text.includes('10'));
   assert.equal(value.from,original.from);assert.equal(value.to,original.to);
 }
 assert.equal(otpCopy(req('auth/start','es-UY'),original,'123456'),original);
});
test('Parallel guest and account bookings, no writes for rejected requests; secure link is unchanged',async()=>{
 const db=new DatabaseSync(':memory:');
 db.exec("CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT); CREATE TABLE bookings(id TEXT PRIMARY KEY);INSERT INTO bookings VALUES('VIA-001'),('VIA-002')");
 const env={DB:{prepare:sql=>({bind:(...args)=>({run:()=>db.prepare(sql).run(...args),first:()=>db.prepare(sql).get(...args)})})}};
 const link='https://example.invalid/reserva.html?id=VIA-001#gq=synthetic';
 const base={scheduled(){},fetch:async r=>{
   if(r.headers.get('Accept-Language')==='denied')return Response.json({error:'denied'},{status:403});
   if(r.method==='GET')return Response.json({booking:{id:'VIA-001',guest:true},link});
   return Response.json({id:r.url.endsWith('guest')?'VIA-001':'VIA-002',access_token:'synthetic',status:'requested'},{status:201});
 }};
 const w=withLanguage(base);assert.equal(w.scheduled,base.scheduled);
 const results=await Promise.all([w.fetch(req('requests/guest','pt-BR'),env),w.fetch(req('requests','en-GB'),env),w.fetch(req('requests','denied'),env)]);
 assert.deepEqual(results.map(r=>r.status),[201,201,403]);
 assert.equal(await preferred(env,'VIA-001'),'pt');assert.equal(await preferred(env,'VIA-002'),'en');
 assert.equal(await preferred(env,'VIA-003'),'es');
 const share='operator/requests/VIA-001/guest-quote-link';
 const resp=await w.fetch(req(share,'es-UY','GET'),env);
 assert.deepEqual(await resp.json(),{booking:{id:'VIA-001',guest:true,language:'pt'},link});
 assert.equal((await w.fetch(req(share,'denied','GET'),env)).status,403);
 assert.equal(db.prepare('SELECT count(*) n FROM service_settings').get().n,2);
 assert.equal((await w.fetch(req('requests/guest','pt-BR'),{})).status,201);
 db.close();
});
test('Passenger notices retain addresses and recipient, HTML escapes passenger input, internal reminders untouched',async()=>{
 const row={customer_name:'<Guest>',booking_id:'VIA-001',origin:'A&B',destination:'Puerto de Montevideo',trip_date:'2027-01-21',trip_time:'09:45',email:'test@example.invalid'};
 for(const lang of ['en','pt','es'])for(const kind of ['en_route','arrived']){
  const env={DB:{prepare:()=>({bind:()=>({first:()=>({setting_value:lang})})})}};
  const original=tripNoticeMessage(kind,row);
  const msg=await tripCopy(env,{...row,kind},original);
  assert.equal(msg.to,original.to);assert(msg.html.includes('&lt;Guest&gt;'));assert(msg.html.includes('A&amp;B'));
  assert(msg.text.includes('Puerto de Montevideo')&&msg.text.includes('09:45'));
  if(lang==='es')assert.equal(msg,original);
  else assert(msg.subject.includes(lang==='pt'?'Seu motorista':'Your driver'));
  assert.equal(await tripCopy(env,{...row,kind:'reminder'},original),original);
 }
});
test('Exact payload patch on a bundled fixture and fail closed on incompatible changes',async()=>{
 const fixture=esbuild.buildSync({stdin:{contents:"export {beginOtp,checkOtp} from './backend/auth.js';export {sendTripNotice} from './backend/trip-notices.js'",resolveDir:process.cwd()},bundle:true,format:'esm',write:false,target:'es2022'}).outputFiles[0].text+
 '\nconst __viaGuestAddonV1427={withGuestAccess:x=>x},__viaGuestBaseV1427={fetch:()=>null},scheduleMissingRoutes=null;export default __viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes);';
 const patched=build(fixture);
 assert.throws(()=>build(patched));assert.throws(()=>build(fixture.replaceAll('beginOtp','unrecognized')));
 const module=await import('data:text/javascript;base64,'+Buffer.from(patched).toString('base64'));
 const db=new DatabaseSync(':memory:');
 db.exec(readFileSync(new URL('../backend/schema.sql',import.meta.url),'utf8'));
 const otpEnv={PUBLIC_ORIGIN:'https://example.invalid',TURNSTILE_SECRET_KEY:'synthetic',OTP_PEPPER:'x'.repeat(40),RESEND_FROM:'sender@example.invalid',RESEND_API_KEY:'synthetic',
  DB:{prepare:sql=>({bind:(...args)=>({run:()=>db.prepare(sql).run(...args),first:()=>db.prepare(sql).get(...args)})})}};
 const saved=globalThis.fetch;
 try{
  for(const [locale,word] of [['pt-BR','verificação'],['en-GB','verification'],['es-UY','verificación']]){
   const email=locale.toLowerCase()+'@example.invalid';
   let msg;
   globalThis.fetch=async(url,options)=>{
    if(url==='https://challenges.cloudflare.com/turnstile/v0/siteverify')return Response.json({success:true,action:'otp',hostname:'example.invalid'});
    assert.equal(url,'https://api.resend.com/emails');msg=JSON.parse(options.body);return Response.json({id:'synthetic'});
   };
   const post=(path,data)=>new Request('https://example.invalid/api/auth/'+path,{method:'POST',headers:{'Accept-Language':locale,Origin:otpEnv.PUBLIC_ORIGIN},body:JSON.stringify(data)});
   const start=await module.beginOtp(post('start',{email,turnstileToken:'synthetic'}),otpEnv);
   assert.equal(start.status,200);assert(msg.text.includes(word));assert.deepEqual(msg.to,[email]);
   const code=msg.text.match(/\b\d{6}\b/)[0];
   assert.equal((await module.checkOtp(post('verify',{email,code}),otpEnv)).data.verified,true);
  }
 }finally{globalThis.fetch=saved;db.close()}
 let payload;
 const env={DB:{prepare:()=>({bind:()=>({first:()=>({setting_value:'pt'})})})}};
 const result=await module.sendTripNotice(env,{id:'test',kind:'arrived',customer_name:'Guest',booking_id:'VIA-001',email:'test@example.invalid'},async(url,o)=>{payload=JSON.parse(o.body);return Response.json({id:'synthetic'})});
 assert.equal(result.state,'accepted');assert(payload.subject.includes('Seu motorista chegou'));
});
