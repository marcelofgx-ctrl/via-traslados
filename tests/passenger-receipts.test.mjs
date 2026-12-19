import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {receipt,withReceipts,enqueue,deliver} from '../backend/passenger-receipts.mjs';
const id='VIA-TEST-001';
const kinds=['requested','quoted','accepted','confirmed'];
const row={id,email:'client@example.invalid',customer_name:'<User>',origin:'Café A&B',destination:'Destino',trip_date:'2027-03-21',trip_time:'18:00',price_uyu:1240};
const file=p=>readFileSync(new URL('../backend/'+p,import.meta.url),'utf8');
function fixture(email=row.email){
 const db=new DatabaseSync(':memory:');
 db.exec(file('schema.sql'));db.exec(file('migrations/015_passenger_receipts.sql'));
 db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash) VALUES(?,?,'000',?,?,?,?,?,1,0,'test')").run(id,row.customer_name,email,row.origin,row.destination,row.trip_date,row.trip_time);
 const set=kind=>{
  db.prepare("UPDATE bookings SET status=?,price_uyu=? WHERE id=?").run(kind,kind==='requested'?null:1240,id);
  db.prepare("INSERT INTO booking_events(booking_id,new_status,actor) VALUES(?,?,'passenger')").run(id,kind);
 };
 const env={RESEND_API_KEY:'synthetic',RESEND_FROM:'via@example.invalid',DB:{prepare:sql=>({bind:(...a)=>({first:async()=>db.prepare(sql).get(...a),run:async()=>db.prepare(sql).run(...a)}),all:async()=>({results:db.prepare(sql).all()})})}};
 return {env,db,set};
}
for(const lang of ['es','en','pt'])test('Four different passenger messages in '+lang,()=>{
 const messages=kinds.map(k=>receipt(row,k,lang));
 assert.equal(new Set(messages.map(m=>m.subject)).size,4);
 assert(!messages[0].text.includes('UYU'));assert(messages.slice(1).every(m=>m.text.includes('UYU')));
 for(const mail of messages){
  assert.deepEqual(mail.to,[row.email]);assert(mail.text.includes('18:00 (Uruguay)'));
  assert(mail.html.includes('Café A&amp;B'));assert(!mail.html.includes('<User>'));
  assert(mail.text.includes('/mis-reservas?lang='+lang));assert(!mail.text.includes('access_token'));
 }
 assert(messages[2].text.includes(({es:'Falta la confirmación',en:'when the driver confirms',pt:'ainda precisa confirmar'})[lang]));
});
test('Successful registered events only, immediate application response, no replay',async()=>{
 const {env,db,set}=fixture();
 const saved=globalThis.fetch,posted=[],pending=[];
 try{
  globalThis.fetch=async(url,opts)=>{assert.equal(url,'https://api.resend.com/emails');posted.push(opts.headers['Idempotency-Key']);return Response.json({id:'synthetic'})};
  const run=async(method,path,kind,status)=>{
   const base={fetch:async()=>Response.json({id,status:kind},{status})};
   const res=await withReceipts(base).fetch(new Request('https://example.invalid/api/'+path,{method}),env,{waitUntil:p=>pending.push(p)});
   assert.equal(res.status,status);assert.deepEqual(await res.json(),{id,status:kind});
   await Promise.all(pending);
  };
  set('requested');await run('POST','requests','requested',403);await run('POST','requests/guest','requested',201);assert.equal(posted.length,0);
  await run('POST','requests','requested',201);
  set('quoted');await run('PATCH','operator/requests/'+id,'quoted',200);
  set('accepted');await run('POST','requests/'+id+'/accept','accepted',200);
  set('confirmed');await run('PATCH','operator/requests/'+id,'confirmed',200);
  await run('PATCH','operator/requests/'+id,'confirmed',200);
  assert.equal(posted.length,4);assert.equal(new Set(posted).size,4);
  assert.equal(db.prepare("SELECT count(*) n FROM via_passenger_receipts WHERE state='submitted'").get().n,4);
 }finally{globalThis.fetch=saved;db.close()}
});
test('Two simultaneous calls claim one delivery, temporary failures retry with one idempotency key',async()=>{
 const {env,db,set}=fixture();set('quoted');const keys=[];
 const mock=async(u,o)=>{keys.push(o.headers['Idempotency-Key']);return keys.length===1?new Response('',{status:503}):Response.json({id:'mock'})};
 const run=async()=>{await enqueue(env.DB,id,'quoted');await deliver(env,id,'quoted',mock)};
 await Promise.all([run(),run()]);assert.equal(keys.length,1);
 db.exec("UPDATE via_passenger_receipts SET due_at=0");await Promise.all([run(),run()]);
 assert.equal(keys.length,2);assert.equal(keys[0],keys[1]);
 assert.equal(db.prepare('SELECT state FROM via_passenger_receipts').get().state,'submitted');db.close();
});
test('No mail for missing address, deleted or stale requests, or guest status changes',async()=>{
 for(const email of ['',row.email]){
  const {env,db,set}=fixture(email);
  for(const kind of kinds){
   set(kind);await enqueue(env.DB,id,kind);
   if(!email)assert.equal(db.prepare('SELECT count(*) n FROM via_passenger_receipts').get().n,0);
   set('cancelled');let calls=0;await deliver(env,id,kind,async()=>{calls++});assert.equal(calls,0);
  }
  db.close();
 }
});
test('WhatsApp lookup preserves access restrictions and does not unmask a passenger',async()=>{
 const {env,db}=fixture();
 const call=(list,status=200)=>withReceipts({fetch:async()=>Response.json(list,{status})}).fetch(new Request('https://example.invalid/api/operator/requests?noticeFor='+id),env,{});
 assert.equal((await call({},403)).status,403);
 for(const phone of [null,'','hidden'])assert.deepEqual(await (await call([{id,phone}])).json(),[{id,phone}]);
 assert.deepEqual(await (await call([{id,phone:'000'}])).json(),[{id,phone:'000',guest:false,language:'es'}]);
 db.close();
});
