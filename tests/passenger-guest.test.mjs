import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {guestIntakeReady,guestRequest,normalizeGuestPhone} from '../backend/passenger-guest.js';
import {validateTrip} from '../backend/worker.js';
const schema=readFileSync(new URL('../backend/schema.sql',import.meta.url),'utf8');
const send=(data,status=200)=>({data,status}),err=(error,status)=>({error,status});
const origin='https://viatraslados.com';
function fixture(mode='guest_uy'){
 const sql=new DatabaseSync(':memory:');sql.exec(schema);
 if(mode!==null)sql.prepare('INSERT INTO service_settings(setting_key,setting_value) VALUES (?,?)').run('passenger_access_policy',JSON.stringify(mode));
 const DB={prepare(text){return {bind(...args){const stmt=sql.prepare(text);return {async first(){return stmt.get(...args)??null;},run(){return {meta:{changes:Number(stmt.run(...args).changes)}};}};}}},async batch(stmts){sql.exec('BEGIN');try{const result=stmts.map(q=>q.run());sql.exec('COMMIT');return result;}catch(e){sql.exec('ROLLBACK');throw e;}}};
 return {sql,env:{DB,PUBLIC_ORIGIN:origin,VIA_GUEST_INTAKE_READY:'1',OTP_PEPPER:'synthetic-secret-never-used-in-production-123',TURNSTILE_SECRET_KEY:'fake-test-turnstile'}};
}
const trip={name:'Invitado de prueba',phone:'+54 9 11 1234 5678',origin:'Montevideo Shopping',destination:'Aeropuerto Internacional de Carrasco',date:new Date(Date.now()+7*864e5).toISOString().slice(0,10),time:'14:30',passengers:1,bags:0,consent:true,turnstileToken:'test-token'};
function req(p=trip,country='UY',headers={}){
 const r=new Request('https://api.test/api/requests/guest',{method:'POST',headers:{Origin:origin,'CF-Connecting-IP':'192.0.2.1',...headers},body:JSON.stringify(p)});
 Object.defineProperty(r,'cf',{value:country?{country}:undefined});return r;
}
const run=(req,env)=>guestRequest(req,env,send,err,validateTrip,null,null);
const count=(sql,table)=>Number(sql.prepare('SELECT count(*) AS n FROM '+table).get().n);
function captcha(action='guest_request',hostname='viatraslados.com',before=()=>{}){
 const original=globalThis.fetch;globalThis.fetch=async(url,options)=>{
  assert.equal(String(url),'https://challenges.cloudflare.com/turnstile/v0/siteverify');assert.equal(options.body.get('remoteip'),'192.0.2.1');before();
  return new Response(JSON.stringify({success:true,action,hostname}),{status:200});
 };return ()=>{globalThis.fetch=original;};
}
test('international phone normalization, no domestic or malformed number',()=>{
 assert.equal(normalizeGuestPhone('+54 9 11 1234 5678'),'+5491112345678');
 assert.equal(normalizeGuestPhone('+598 99 123 456'),'+59899123456');
 for(const p of ['099123456','+598099123456','+0000000000','+123','+1234567890123456','+1abc55555555'])assert.throws(()=>normalizeGuestPhone(p));
});
test('secure default, geographic restriction and forged headers block admission',async()=>{
 for(const mode of [null,'registered']){const f=fixture(mode);assert.equal((await run(req(),f.env)).status,403);assert.equal(count(f.sql,'bookings'),0);f.sql.close();}
 const f=fixture();assert.equal((await run(req(trip,'AR',{'CF-IPCountry':'UY'}),f.env)).status,403);
 assert.equal((await run(req(trip,null,{'CF-IPCountry':'UY'}),f.env)).status,403);
 delete f.env.VIA_GUEST_INTAKE_READY;assert.equal(guestIntakeReady(f.env),false);assert.equal((await run(req(),f.env)).status,403);
 f.sql.close();
});
test('guest has no account, token is hashed, duplicate blocked atomically, audit event exists',async()=>{
 const f=fixture(),restore=captcha();
 try{
  const result=await run(req(),f.env);assert.equal(result.status,201);assert.equal(result.data.guest,true);assert.equal(result.data.phoneVerified,false);
  const row=f.sql.prepare('SELECT * FROM bookings').get();assert.equal(row.email,'');assert.equal(row.phone,'+5491112345678');assert.equal(row.status,'requested');
  assert.notEqual(row.access_token_hash,result.data.access_token);assert.match(row.access_token_hash,/^[a-f0-9]{64}$/);
  assert.equal(count(f.sql,'customers'),0);assert.equal(count(f.sql,'booking_events'),1);
  assert.equal((await run(req(),f.env)).status,409);assert.equal(count(f.sql,'bookings'),1);assert.equal(count(f.sql,'booking_events'),1);
 }finally{restore();f.sql.close();}
});
test('policy switch while CAPTCHA is in progress prevents creation; public closure also blocks',async()=>{
 const f=fixture(),restore=captcha('guest_request','viatraslados.com',()=>{f.sql.prepare('UPDATE service_settings SET setting_value=? WHERE setting_key=?').run('"registered"','passenger_access_policy');});
 try{assert.equal((await run(req(),f.env)).status,403);assert.equal(count(f.sql,'bookings'),0);assert.equal(count(f.sql,'booking_events'),0);}finally{restore();}
 f.sql.prepare('UPDATE service_settings SET setting_value=? WHERE setting_key=?').run('"guest_uy"','passenger_access_policy');
 f.sql.prepare('UPDATE service_settings SET setting_value=? WHERE setting_key=?').run('0','public_web_enabled');
 const r2=captcha();try{assert.equal((await run(req(),f.env)).status,503);assert.equal(count(f.sql,'bookings'),0);}finally{r2();f.sql.close();}
});
test('wrong Turnstile action or host, missing consent and injected email are refused',async()=>{
 const f=fixture();
 try{
  for(const [action,host] of [['otp','viatraslados.com'],['guest_request','other.example']]){const restore=captcha(action,host);try{assert.equal((await run(req(),f.env)).status,403);}finally{restore();}}
  assert.equal((await run(req({...trip,consent:false}),f.env)).status,400);
  assert.equal((await run(req({...trip,email:'other@example.com'}),f.env)).status,400);
  assert.equal(count(f.sql,'bookings'),0);
 }finally{f.sql.close();}
});
test('phone and IP limits prevent excessive requests without storing raw identifiers in rate table',async()=>{
 const f=fixture(),restore=captcha();
 try{
  for(let i=0;i<4;i++)assert.equal((await run(req({...trip,time:'14:3'+i}),f.env)).status,201);
  assert.equal((await run(req({...trip,time:'15:00'}),f.env)).status,429);
  for(let i=0;i<3;i++)await run(req({...trip,time:'16:0'+i,phone:'+549111234560'+i}),f.env);
  assert.equal((await run(req({...trip,time:'17:00',phone:'+5491112345699'}),f.env)).status,429);
  for(const row of f.sql.prepare('SELECT rate_key FROM otp_rate_limits').all())assert.match(row.rate_key,/^[a-f0-9]{64}$/);
 }finally{restore();f.sql.close();}
});

test('ambiguous write metadata confirms only exact committed booking; schedule failure does not hide it',async()=>{
 const f=fixture(),restore=captcha(),original=f.env.DB.batch;
 f.env.DB.batch=async statements=>{const result=await original.call(f.env.DB,statements);result[0].meta.changes=0;return result;};
 try{
  const result=await guestRequest(req(),f.env,send,err,validateTrip,null,()=>{throw Error('route enrichment');});
  assert.equal(result.status,201);assert.equal(count(f.sql,'bookings'),1);assert.equal(count(f.sql,'booking_events'),1);
  const duplicate=await run(req(),f.env);assert.equal(duplicate.status,409);assert.match(duplicate.error,/no la repitas/i);assert.equal(count(f.sql,'bookings'),1);
 }finally{restore();f.sql.close();}
});
