import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {receipt} from '../backend/passenger-notification.mjs';
import {wrap as withReceipts,drain} from '../backend/booking-mail-bridge.mjs';
import {seal} from '../backend/commercial-gmail.js';
import {buildCommercialMime} from '../backend/commercial-transport.js';
const id='VIA-TEST-001';
const kinds=['requested','quoted','accepted','confirmed'];
const row={id,email:'client@example.invalid',customer_name:'<User>',origin:'Café A&B',destination:'Destino',trip_date:'2027-03-21',trip_time:'18:00',price_uyu:1240};
const file=p=>readFileSync(new URL('../backend/'+p,import.meta.url),'utf8');
function fixture(email=row.email){
 const db=new DatabaseSync(':memory:');
 db.exec(file('schema.sql'));db.exec(file('migrations/012_commercial_gmail.sql'));db.exec(file('migrations/013_trip_notices.sql'));
 db.exec(readFileSync(new URL('fixtures/mail-triggers.sql',import.meta.url),'utf8'));
 db.exec("INSERT INTO service_settings(setting_key,setting_value) VALUES('trip_status_gmail','1')");
 db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash) VALUES(?,?,'000',?,?,?,?,?,1,0,'test')").run(id,row.customer_name,email,row.origin,row.destination,row.trip_date,row.trip_time);
 const env={GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_TOKEN_KEY:'b'.repeat(64),DB:{prepare(sql){return{bind(...args){this.args=args;return this},async first(){return db.prepare(sql).get(...(this.args||[]))},async run(){return db.prepare(sql).run(...(this.args||[]))}}}}};
 return {env,db};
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
test('WhatsApp lookup preserves access restrictions and does not unmask a passenger',async()=>{
 const {env,db}=fixture();
 const call=(list,status=200)=>withReceipts({fetch:async()=>Response.json(list,{status})}).fetch(new Request('https://example.invalid/api/operator/requests?noticeFor='+id),env,{});
 assert.equal((await call({},403)).status,403);
 for(const phone of [null,'','hidden'])assert.deepEqual(await (await call([{id,phone}])).json(),[{id,phone}]);
 assert.deepEqual(await (await call([{id,phone:'000'}])).json(),[{id,phone:'000',guest:false,language:'es'}]);
 db.close();
});
for(const mode of ['race','denied','uncertain','guest','hidden','disabled','later-state'])test('original Gmail queue '+mode,async t=>{
 const {env,db}=fixture(mode==='guest'?'':row.email);
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 if(mode==='hidden')db.prepare("INSERT INTO service_settings(setting_key,setting_value) VALUES(?,'1')").run('reservation_soft_delete:'+id);
 if(mode==='disabled')db.exec("UPDATE service_settings SET setting_value='0' WHERE setting_key='trip_status_gmail'");
 if(mode==='later-state')db.exec("UPDATE trip_status_mail SET kind='arrived'");
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return mode==='denied'?Response.json({error:'invalid_grant'},{status:400}):Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  submissions++;
  if(mode==='uncertain')throw Error('lost response');
  return Response.json({id:'mock'});
 });
 await Promise.all([drain(env),drain(env)]);
 await drain(env);
 const r=db.prepare('SELECT state,attempts FROM trip_status_mail').get();
 assert.equal(r.state,({race:'accepted',denied:'pending',uncertain:'uncertain',disabled:'pending'})[mode]||'skipped');
 assert.equal(r.attempts,mode==='disabled'?0:1);
 assert.equal(submissions,['race','uncertain'].includes(mode)?1:0);
 db.close();
});

for(const status of [401,403,429,500,503])test('Gmail submit response '+status+' has a safe queue state',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  submissions++;
  return Response.json({error:'mock'},{status});
 });
 await drain(env);
 const event=db.prepare('SELECT state,attempts,provider_id FROM trip_status_mail').get();
 assert.equal(event.state,status>=500?'uncertain':'pending');
 assert.equal(event.attempts,1);assert.equal(event.provider_id,null);
 if(status>=500)db.exec('UPDATE trip_status_mail SET due_at=0');
 await drain(env);assert.equal(submissions,1);
 db.close();
});

for(const body of ['{"id":"   "}','{}','{"id":42}','invalid json'])test('ambiguous booking submission is never retried: '+body,async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  submissions++;return new Response(body);
 });
 await drain(env);
 assert.equal(db.prepare('SELECT state FROM trip_status_mail').get().state,'uncertain');
 db.exec('UPDATE trip_status_mail SET due_at=0');
 await drain(env);assert.equal(submissions,1);db.close();
});

for(const mode of ['wrong-identity','wrong-scope','wrong-key'])test('Gmail '+mode+' cannot submit a queued message',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 if(mode==='wrong-key')env.GMAIL_TOKEN_KEY='c'.repeat(64);
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock',scope:mode==='wrong-scope'?'openid email':'https://www.googleapis.com/auth/gmail.send'});
  if(url.includes('openidconnect'))return Response.json({email:mode==='wrong-identity'?'other@example.invalid':env.GMAIL_SENDER_EMAIL,email_verified:true});
  submissions++;throw Error('Unexpected submission');
 });
 await drain(env);assert.equal(submissions,0);
 const event=db.prepare('SELECT state,attempts FROM trip_status_mail').get();
 assert.equal(event.state,'pending');assert.equal(event.attempts,1);
 db.close();
});

test('invalid_grant stops after ten attempts without exposing provider details',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 let requests=0;const warnings=[];
 t.mock.method(console,'warn',message=>warnings.push(message));
 t.mock.method(globalThis,'fetch',async url=>{
  assert.equal(url,'https://oauth2.googleapis.com/token');requests++;
  return Response.json({error:'invalid_grant',error_description:'synthetic-private-detail'},{status:400});
 });
 for(let i=0;i<10;i++){
  db.exec('UPDATE trip_status_mail SET due_at=0');
  await drain(env);
 }
 await drain(env);
 const event=db.prepare('SELECT state,attempts FROM trip_status_mail').get();
 assert.equal(event.state,'failed');assert.equal(event.attempts,10);assert.equal(requests,10);
 assert.deepEqual(warnings,Array(10).fill('VIA_GMAIL_RECONNECT_REQUIRED'));
 db.close();
});

test('a retried obsolete passenger event is skipped while a new event is delivered',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 db.exec("UPDATE trip_status_mail SET attempts=1,due_at=0; UPDATE bookings SET status='quoted',price_uyu=1240 WHERE id='VIA-TEST-001'");
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  submissions++;return Response.json({id:'mock'});
 });
 await drain(env);
 const events=db.prepare("SELECT kind,state,attempts FROM trip_status_mail WHERE audience='passenger' ORDER BY id").all();
 assert.deepEqual(events.map(e=>[e.kind,e.state,e.attempts]),[['requested','skipped',2],['quoted','accepted',1]]);
 assert.equal(submissions,1);db.close();
});

test('never-attempted events remain deliverable after rapid state changes',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 db.exec("UPDATE bookings SET status='quoted',price_uyu=1240; UPDATE bookings SET status='accepted'; UPDATE bookings SET status='confirmed'");
 const messages=[];
 t.mock.method(globalThis,'fetch',async (url,options)=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  messages.push(Buffer.from(JSON.parse(options.body).raw,'base64url').toString());
  return Response.json({id:'mock-'+messages.length});
 });
 await drain(env);
 const events=db.prepare("SELECT kind,state,attempts FROM trip_status_mail WHERE audience='passenger' ORDER BY id").all();
 assert.deepEqual(events.map(e=>[e.kind,e.state,e.attempts]),kinds.map(kind=>[kind,'accepted',1]));
 assert.equal(messages.length,4);
 for(const message of messages){
  assert.match(message,/To: client@example\.invalid\r\n/);
  assert.match(message,/Content-Type: text\/plain; charset=UTF-8/);
  assert.match(message,/Content-Type: text\/html; charset=UTF-8/);
 }
 db.close();
});

test('a burst is drained in batches without duplicate submissions',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 for(let i=0;i<6;i++)db.prepare("INSERT INTO trip_status_mail(booking_id,kind,audience) VALUES(?,'requested','passenger')").run(id);
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  submissions++;return Response.json({id:'mock-'+submissions});
 });
 await drain(env);assert.equal(submissions,6);
 assert.equal(db.prepare("SELECT count(*) n FROM trip_status_mail WHERE state='pending'").get().n,1);
 await drain(env);await drain(env);assert.equal(submissions,7);
 assert.equal(db.prepare("SELECT count(*) n FROM trip_status_mail WHERE state='accepted'").get().n,7);
 db.close();
});

test('fixture confirmation trigger persists once and rolled-back updates enqueue nothing',async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 db.exec("UPDATE bookings SET status='quoted',price_uyu=1240; UPDATE bookings SET status='accepted'");
 let submissions=0;
 t.mock.method(globalThis,'fetch',async url=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  submissions++;return Response.json({id:'mock-'+submissions});
 });
 await drain(env);assert.equal(submissions,3);
 db.exec("BEGIN; UPDATE bookings SET status='confirmed'; ROLLBACK");
 assert.equal(db.prepare('SELECT status FROM bookings WHERE id=?').get(id).status,'accepted');
 assert.equal(db.prepare("SELECT count(*) n FROM trip_status_mail WHERE kind='confirmed'").get().n,0);
 await drain(env);assert.equal(submissions,3);
 db.exec("UPDATE bookings SET status='confirmed'; UPDATE bookings SET status='confirmed'");
 assert.equal(db.prepare('SELECT status FROM bookings WHERE id=?').get(id).status,'confirmed');
 assert.equal(db.prepare("SELECT count(*) n FROM trip_status_mail WHERE kind='confirmed' AND audience='passenger'").get().n,1);
 await drain(env);await drain(env);assert.equal(submissions,4);
 assert.equal(db.prepare("SELECT state FROM trip_status_mail WHERE kind='confirmed' AND audience='passenger'").get().state,'accepted');
 db.close();
});

for(const mode of ['assigned','reassigned','blocked','unverified'])test('driver mail recipient is checked at delivery: '+mode,async t=>{
 const {env,db}=fixture();
 db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
 const insert=db.prepare("INSERT INTO staff_users(id,email,display_name,password_salt,password_hash,iterations,role,status) VALUES(?,?,?,'s','h',1,'driver',?)");
 insert.run('driver-a','driver-a@example.invalid','Driver A',mode==='blocked'?'blocked':'approved');
 insert.run('driver-b','driver-b@example.invalid','Driver B','approved');
 db.prepare('INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES(?,?,?)').run('driver-a','000',mode==='unverified'?null:1);
 db.prepare('INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES(?,?,1)').run('driver-b','001');
 db.prepare("INSERT INTO driver_assignments(booking_id,driver_id,assigned_by) VALUES(?,'driver-a','qa')").run(id);
 db.exec("DELETE FROM trip_status_mail; INSERT INTO trip_status_mail(booking_id,kind,audience,driver_id) VALUES('VIA-TEST-001','confirmed','driver','driver-a')");
 if(mode==='reassigned'){
  db.prepare("UPDATE driver_assignments SET driver_id='driver-b' WHERE booking_id=?").run(id);
  db.prepare("DELETE FROM trip_status_mail WHERE driver_id='driver-b'").run();
 }
 let submissions=0;
 const recipients=[];
 t.mock.method(globalThis,'fetch',async (url,options)=>{
  if(url.includes('oauth2.'))return Response.json({access_token:'mock'});
  if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
  assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
  recipients.push(Buffer.from(JSON.parse(options.body).raw,'base64url').toString().match(/^To: (.+)\r$/m)?.[1]);
  submissions++;return Response.json({id:'mock'});
 });
 await drain(env,row=>buildCommercialMime({email:row.email,subject:'Synthetic',text:'Synthetic',html:'<p>Synthetic</p>'}));
 const event=db.prepare("SELECT state FROM trip_status_mail WHERE audience='driver' AND driver_id='driver-a'").get();
 assert.equal(event.state,mode==='assigned'?'accepted':'skipped');
 assert.equal(submissions,mode==='assigned'?1:0);
 assert.deepEqual(recipients,mode==='assigned'?['driver-a@example.invalid']:[]);
 db.close();
});
