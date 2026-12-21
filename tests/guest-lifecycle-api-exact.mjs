// Exact Worker QA: SQLite fixture only, synthetic identities, no real API/booking
// requests. The only permitted external fetch is replaced with synthetic Turnstile.
// Private review: block network at the OS level, then run:
// env -i HOME=/tmp PATH="$PATH" strace -f -qq -e trace=socket -e inject=socket:error=EACCES node tests/guest-lifecycle-api-exact.mjs /absolute/worker.mjs /absolute/worker.mjs /absolute/booking-locations.json gmail --driver-confirmation
// The JSON file must contain {"name":"booking_locations","sql":"CREATE TABLE ..."}.
// Both inputs are read only. The optional driver cases run after the founder regression.
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {createHash} from 'node:crypto';
const [source,candidate,locationDDL,mode,extra]=process.argv.slice(2);
assert(source&&candidate);
assert(!extra||(mode==='gmail'&&extra==='--driver-confirmation'),'Unknown exact-worker test option');
globalThis.fetch=async()=>{throw Error('External fetch blocked before synthetic providers are installed')};
const baseline=(await import(pathToFileURL(source))).default,worker=(await import(pathToFileURL(candidate))).default;
const db=new DatabaseSync(':memory:');db.exec(readFileSync(new URL('../backend/schema.sql',import.meta.url),'utf8'));
// Apply the existing production migrations to the disposable fixture only.
// The active schedule guard expects this column; the repository base schema predates it.
if(!db.prepare('PRAGMA table_info(booking_quotes)').all().some(c=>c.name==='expected_schedule_revision'))db.exec('ALTER TABLE booking_quotes ADD COLUMN expected_schedule_revision INTEGER NOT NULL DEFAULT 0');
for(const migration of ['010_operational_gate.sql','011_operational_enforcement.sql','014_booking_schedule_changes.sql'])db.exec(readFileSync(new URL('../backend/migrations/'+migration,import.meta.url),'utf8'));
const ddl=JSON.parse(readFileSync(locationDDL,'utf8'));assert.equal(ddl.name,'booking_locations');assert(/^CREATE TABLE/i.test(ddl.sql));db.exec(ddl.sql);

const hash=s=>createHash('sha256').update(s).digest('hex');
function prepare(sql,args=[]){
 return {bind(...a){return prepare(sql,a);},async first(col){try{const r=db.prepare(sql).get(...args);return col?r?.[col]:r??null;}catch(e){console.error('SYNTHETIC_SQL_ERROR',String(e.message));throw e;}},async all(){try{return{results:db.prepare(sql).all(...args)};}catch(e){console.error('SYNTHETIC_SQL_ALL_ERROR',e.message);throw e;}},async run(){try{return{success:true,meta:{changes:Number(db.prepare(sql).run(...args).changes)}};}catch(e){console.error('SYNTHETIC_SQL_RUN_ERROR',e.message);throw e;}}};
}
const env={DB:{prepare,async batch(qs){db.exec('BEGIN');try{const out=[];for(const q of qs)out.push(await q.run());db.exec('COMMIT');return out;}catch(e){db.exec('ROLLBACK');throw e;}}},
 PUBLIC_ORIGIN:'https://viatraslados.com',OPERATOR_ORIGIN:'https://viatraslados.com',VIA_GUEST_INTAKE_READY:'1',
 OTP_PEPPER:'synthetic-only-no-production-key-123456789',TURNSTILE_SECRET_KEY:'synthetic-key',
 VIA_FOUNDER_PHONE:'+59899123456',VIA_FOUNDER_EMAIL:'founder@example.invalid',OPERATOR_KEY_HASH:hash('synthetic-master-operator-key')};
const founder={id:crypto.randomUUID(),token:hash('founder-token'),email:env.VIA_FOUNDER_EMAIL,phone:env.VIA_FOUNDER_PHONE};
const admin={id:crypto.randomUUID(),token:hash('admin-token'),email:'admin@example.invalid',phone:'+59899222222'};
const driver={id:crypto.randomUUID(),token:hash('driver-token'),email:'driver@example.invalid',phone:'+59899333333'};
for(const p of [founder,admin,driver]){
 db.prepare("INSERT INTO staff_users(id,email,display_name,password_salt,password_hash,iterations,role,status) VALUES (?,?,?,?,?,?,?,?)").run(p.id,p.email,'QA Synthetic','fake-salt','fake-hash',100000,p===driver?'driver':'admin','approved');
 db.prepare('INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES (?,?,unixepoch())').run(p.id,p.phone);
 db.prepare('INSERT INTO staff_sessions(token_hash,staff_id,expires_at) VALUES (?,?,unixepoch()+3600)').run(hash(p.token),p.id);
}
db.prepare('INSERT INTO driver_operational_overrides(staff_id,enabled,note,actor_id) VALUES (?,?,?,?)').run(founder.id,1,'Isolated QA only',founder.id);
const customer={email:'passenger@example.invalid',token:hash('passenger-token')};
db.prepare('INSERT INTO customers(email,name,phone) VALUES (?,?,?)').run(customer.email,'QA Passenger','+59899444444');
db.prepare('INSERT INTO customer_sessions(token_hash,email,expires_at,created_at) VALUES (?,?,unixepoch()+3600,unixepoch())').run(hash(customer.token),customer.email);
let captchaCalls=0;
globalThis.fetch=async (url,opts)=>{
 if(String(url)!=='https://challenges.cloudflare.com/turnstile/v0/siteverify'){const u=new URL(typeof url==='string'?url:url.url||url.href);console.error('BLOCKED_SYNTHETIC_EXTERNAL',u.hostname,u.pathname);throw Error('unexpected external request');}
 captchaCalls++;assert.equal(opts.body.get('remoteip'),'192.0.2.55');
 return new Response(JSON.stringify({success:true,action:'guest_request',hostname:'viatraslados.com'}),{status:200});
};
function request(path,{actor=null,method='GET',body,origin=true,country='UY',headers={}}={}){
 const hdr={'Content-Type':'application/json','User-Agent':'Via-QA-Synthetic','CF-Connecting-IP':'192.0.2.55',...(origin?{Origin:env.PUBLIC_ORIGIN}:{}),...(actor?{Authorization:'Bearer '+actor.token}:{}),...headers};
 const req=new Request('https://via-traslados-api.marcelof-gx.workers.dev'+path,{method,headers:hdr,...(body!==undefined?{body:JSON.stringify(body)}:{})});
 if(country)Object.defineProperty(req,'cf',{value:{country,colo:'MVD'}});
 return req;
}
const call=async(path,options,which=worker)=>{const pending=[];const ctx={waitUntil(p){pending.push(Promise.resolve(p));},passThroughOnException(){}};const result=await which.fetch(request(path,options),env,ctx);await Promise.all(pending);return result;};
const data=async(path,options)=>{const r=await call(path,options);return{status:r.status,json:await r.json()}};
const config='/api/admin/passenger-access',policy='/api/public/passenger-access',guest='/api/requests/guest';
const set=(actor,mode)=>data(config,{actor,method:'PATCH',body:{mode},origin:false});
const count=(table)=>Number(db.prepare('SELECT count(*) AS n FROM '+table).get().n);
try{
 const baseStatus=await call('/api/public/status',{},baseline),newStatus=await call('/api/public/status',{});
 assert.equal(newStatus.status,baseStatus.status);assert.deepEqual(await newStatus.json(),await baseStatus.json());
 const baseHealth=await call('/api/health',{},baseline),newHealth=await call('/api/health',{});
 assert.equal(newHealth.status,baseHealth.status);assert.deepEqual(await newHealth.json(),await baseHealth.json());
 const proof=await data('/api/admin/team',{actor:founder,origin:false});assert.equal(proof.status,200,JSON.stringify(proof.json));assert.equal(proof.json.canManageRoles,true);
 assert.equal((await data(config,{actor:founder,origin:false})).json.mode,'registered');
 assert.deepEqual((await data(policy,{})).json,{guestAllowed:false});
 const trip={name:'Invitado QA',phone:'+5491112345678',origin:'Montevideo Shopping',destination:'Aeropuerto Internacional de Carrasco',date:new Date(Date.now()+7*864e5).toISOString().slice(0,10),time:'14:30',passengers:1,bags:0,consent:true,turnstileToken:'synthetic-token',originLocation:{lat:-34.90,lng:-56.15,source:'pin',postalStatus:'unknown'},destinationLocation:{lat:-34.83,lon:-56.03,source:'pin',numberIsApproximate:true}};
 assert.equal((await data(guest,{method:'POST',body:trip})).status,403);
 for(const actor of [null,admin,driver])assert.equal((await set(actor,'guest_uy')).status,403);
 assert.equal((await data(config,{method:'PATCH',origin:false,headers:{'X-Operator-Key':'synthetic-master-operator-key'},body:{mode:'guest_uy'}})).status,403);
 delete env.VIA_GUEST_INTAKE_READY;
 assert.equal((await set(founder,'guest_uy')).status,409);
 env.VIA_GUEST_INTAKE_READY='1';
 const enabled=await set(founder,'guest_uy');assert.equal(enabled.status,200,JSON.stringify(enabled.json));assert.equal(enabled.json.mode,'guest_uy');
 assert.equal((await data(policy,{})).json.guestAllowed,true);
 assert.equal((await data(policy,{country:'AR',headers:{'CF-IPCountry':'UY'}})).json.guestAllowed,false);
 assert.equal((await data(guest,{method:'POST',body:trip,country:'AR',headers:{'CF-IPCountry':'UY'}})).status,403);
 const made=await data(guest,{method:'POST',body:trip,headers:{'Accept-Language':'pt-BR'}});assert.equal(made.status,201,JSON.stringify(made.json));assert.equal(made.json.guest,true);assert.equal(made.json.phoneVerified,false);
 const id=made.json.id,token=made.json.access_token;
 assert.equal(count('bookings'),1);assert.equal(count('customers'),1);assert.equal(db.prepare('SELECT email FROM bookings WHERE id=?').get(id).email,'');
 const sharePath='/api/operator/requests/'+id+'/guest-quote-link';
 const received=await data(sharePath,{actor:founder,origin:false});assert.equal(received.status,200,JSON.stringify(received.json));assert.equal(received.json.booking.status,'requested');assert.equal(received.json.booking.price,null);assert.equal(received.json.link,null);
 assert.equal((await data(sharePath,{actor:driver,origin:false})).status,404);
 const points=db.prepare('SELECT * FROM booking_locations WHERE booking_id=?').get(id);assert.equal(points.origin_lat,-34.90);assert.equal(points.origin_lng,-56.15);assert.equal(points.destination_lat,-34.83);assert.equal(points.destination_lng,-56.03);assert.equal(points.destination_number_approximate,1);
 assert.equal((await data(guest,{method:'POST',body:trip})).status,409);
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':token}})).status,200);
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':'b'.repeat(64)}})).status,404);
 assert.equal((await data('/api/requests/'+id,{actor:customer,headers:{'X-Booking-Token':token}})).status,404);
 const list=await data('/api/operator/requests',{actor:founder,origin:false});assert.equal(list.status,200,JSON.stringify(list.json));
 const item=list.json.find(x=>x.id===id);assert(item);assert.equal(item.guest,true);assert.equal(item.phoneVerified,false);assert.equal(item.phone,trip.phone);assert.equal(item.email,null);
 assert.equal((await set(founder,'registered')).json.mode,'registered');
 assert.equal((await data(guest,{method:'POST',body:{...trip,time:'15:30'}})).status,403);
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':token}})).status,200);
 // A guest must retain the normal booking lifecycle even after new intake is disabled.
 const quote=await data('/api/operator/requests/'+id,{actor:founder,method:'PATCH',origin:false,body:{status:'quoted',price:1200,scheduleRevision:0}});
 console.log('GUEST_QUOTE_STATUS',quote.status);
 assert.equal(quote.status,200,JSON.stringify(quote.json));assert.equal(quote.json.status,'quoted');
 assert.equal((await data(sharePath,{origin:false})).status,401);
 assert.equal((await data(sharePath,{actor:driver,origin:false})).status,404);
 const share=await data(sharePath,{actor:founder,origin:false});
 assert.equal(share.status,200,JSON.stringify(share.json));assert.equal(share.json.booking.price,1200);assert.equal(share.json.booking.name,trip.name);assert.equal(share.json.booking.phone,trip.phone);
 if(mode==='language'||mode==='gmail'){
  assert.equal(received.json.booking.language,'pt');
  assert.equal(share.json.booking.language,'pt');
  assert.equal(new URL(share.json.link).search,'?id='+id);
 }
 const shareToken=new URLSearchParams(new URL(share.json.link).hash.slice(1)).get('gq');
 assert.match(shareToken,/^gq1\.\d{10}\.[a-f0-9]{64}$/);
 assert.equal(db.prepare('SELECT access_token_hash FROM bookings WHERE id=?').get(id).access_token_hash,hash(token));
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':shareToken}})).status,200);
 const bad=shareToken.slice(0,-1)+(shareToken.endsWith('a')?'b':'a');
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':bad}})).status,404);
 assert.equal((await data('/api/requests/'+id,{actor:customer,headers:{'X-Booking-Token':shareToken}})).status,404);
 assert.equal((await data('/api/requests/VIA-DOES-NOT-EXIST',{headers:{'X-Booking-Token':shareToken}})).status,404);
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':shareToken.replace(/gq1\.\d{10}/,'gq1.1000000000')}})).status,404);
 const schedule=await data('/api/requests/'+id+'/schedule',{method:'PATCH',headers:{'X-Booking-Token':shareToken},body:{date:trip.date,time:'19:00',scheduleRevision:0}});
 assert(schedule.status>=400,'share link cannot edit schedule');
 const accept=await data('/api/requests/'+id+'/accept',{method:'POST',headers:{'X-Booking-Token':shareToken},body:{}});
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':token}})).status,200,'original booking credential remains valid');
 assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':shareToken}})).status,200,'share link remains available for tracking');
 console.log('GUEST_QUOTE_SECURE_LINK_OK');
 console.log('GUEST_ACCEPT_STATUS',accept.status);
 assert.equal(accept.status,200,JSON.stringify(accept.json));assert.equal(accept.json.status,'accepted');
 assert.equal(db.prepare('SELECT status FROM bookings WHERE id=?').get(id).status,'accepted');
 // Project each persisted status from synthetic SQLite without bypassing live transition guards.
 for(const state of ['accepted','confirmed','en_route','arrived','in_progress','completed','cancelled']){
  db.prepare('UPDATE bookings SET status=? WHERE id=?').run(state,id);
  const current=await data(sharePath,{actor:founder,origin:false});
  assert.equal(current.status,200,state+': '+JSON.stringify(current.json));assert.equal(current.json.booking.status,state);
  assert.equal(current.json.link,share.json.link,'Existing secure quote capability survives valid status changes');
  assert.equal((await data('/api/requests/'+id,{headers:{'X-Booking-Token':shareToken}})).status,200);
  assert.equal((await data(sharePath,{actor:driver,origin:false})).status,404);
 }
 db.prepare("UPDATE bookings SET status='accepted' WHERE id=?").run(id);
 console.log('GUEST_ALL_STATES_REAL_SQL_AND_TOKEN_OK');
 const registeredOptions={method:'POST',actor:customer,body:{name:'QA Passenger',phone:'+59899444444',email:customer.email,origin:trip.origin,destination:trip.destination,date:mode==='gmail'?new Date(Date.now()+10*864e5).toISOString().slice(0,10):trip.date,time:'16:00',passengers:1,bags:0}};
 const receipts=[],driverReceipts=[],submitted=[];
 const oldRegistered=await call('/api/requests',{...registeredOptions,body:{...registeredOptions.body,time:'16:30'}},baseline);
 console.log('BASELINE_REGISTERED_STATUS',oldRegistered.status);
 assert.equal(receipts.length,0,'existing receipt sender detected');
 if(mode==='gmail'){
  for(const path of ['../backend/migrations/012_commercial_gmail.sql','../backend/migrations/013_trip_notices.sql','fixtures/mail-triggers.sql'])db.exec(readFileSync(new URL(path,import.meta.url),'utf8'));
  const {seal}=await import('../backend/commercial-gmail.js');
  Object.assign(env,{GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'fake.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'x'.repeat(24),GMAIL_TOKEN_KEY:'b'.repeat(64)});
  db.prepare("INSERT INTO commercial_gmail_token VALUES(1,?,?,?,unixepoch())").run(env.GMAIL_SENDER_EMAIL,'qa',await seal(env,'fake'));
  db.prepare("INSERT OR REPLACE INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES('trip_status_gmail','1',unixepoch(),'test')").run();
  let expired=true, hotelSends=0;
  globalThis.fetch=async(url,opts)=>{
   if(url==='https://oauth2.googleapis.com/token')return expired?Response.json({error:'invalid_grant'},{status:400}):Response.json({access_token:'mock',scope:'https://www.googleapis.com/auth/gmail.send'});
   if(url==='https://openidconnect.googleapis.com/v1/userinfo')return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
   assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');
   const mime=Buffer.from(JSON.parse(opts.body).raw,'base64url').toString();
   submitted.push(mime);
   if(mime.includes('To: hotel@example.invalid\r\n'))hotelSends++;
   else if(mime.includes('To: '+customer.email+'\r\n'))receipts.push(mime);
   else if(extra==='--driver-confirmation'&&mime.includes('To: '+driver.email+'\r\n'))driverReceipts.push(mime);
   else assert(mime.includes('To: '+founder.email+'\r\n'));
   return Response.json({id:'mock'});
  };
  const check=()=>data('/api/admin/commercial-mail/status?verify=1',{actor:founder,origin:false});
  const denied=await check();
  assert.equal(denied.status,200);assert.equal(denied.json.permission,'reconnect');
  const {withCardDB}=await import('./commercial-card-fixture.mjs');
  withCardDB(env);
  const hotelDraft={hotel:'Hotel Demo',email:'hotel@example.invalid'};
  const postHotel=(action,body)=>data('/api/admin/commercial-mail/'+action,{actor:founder,origin:false,method:'POST',body});
  const preview=async()=>{
   const r=await postHotel('preview',hotelDraft);assert.equal(r.status,200);assert(r.json.previewId);
   return {...hotelDraft,previewId:r.json.previewId,confirmation:'ENVIAR',consent:true};
  };
  const first=await preview();
  const blocked=await postHotel('send',first);
  assert.equal(blocked.status,409);assert.match(blocked.json.error,/Gmail requiere autorización/);
  assert.equal(hotelSends,0);
  expired=false;
  assert.equal((await postHotel('send',first)).status,409);assert.equal(hotelSends,0);
  const renewed=await preview();
  assert.equal((await postHotel('send',renewed)).json.sent,true);
  assert.equal((await postHotel('send',renewed)).json.alreadySent,true);
  assert.equal(hotelSends,1);
  console.log('HOTEL_SIMULATED_DENIAL_RECONNECT_AND_SINGLE_SUBMISSION_OK');
  assert.equal((await check()).json.permission,'verified');assert.equal(receipts.length,0);
 }
 const registered=await data('/api/requests',{...registeredOptions,headers:{'Accept-Language':'en-GB'}});
 console.log('CANDIDATE_REGISTERED_STATUS',registered.status);
 assert.equal(oldRegistered.status,201,'Original production Worker must also pass the synthetic registered workflow');
 assert.equal(registered.status,201,JSON.stringify(registered.json));
 assert.equal((await data('/api/operator/requests/'+registered.json.id+'/guest-quote-link',{actor:founder,origin:false})).status,404);
 const mine=await data('/api/customer/bookings',{actor:customer});assert.equal(mine.status,200);assert(!mine.json.some(x=>x.id===id));assert(mine.json.some(x=>x.id===registered.json.id));
 if(mode==='gmail'){
  assert.equal(receipts.length,1,'one receipt for a new registered request');
  const rid=registered.json.id,op='/api/operator/requests/'+rid;
  const patch=body=>data(op,{actor:founder,origin:false,method:'PATCH',body});
  const q=await patch({status:'quoted',price:1400,scheduleRevision:0});
  assert.equal(q.status,200,'registered quote');assert.equal(receipts.length,2);
  const contacts=await data('/api/operator/requests?noticeFor='+rid,{actor:founder,origin:false});
  const contact=contacts.json.find(r=>r.id===rid);
  assert.equal(contact.language,'en');assert.equal(contact.guest,false);
  const ok=await data('/api/requests/'+rid+'/accept',{method:'POST',actor:customer,body:{}});
  assert.equal(ok.status,200,'registered acceptance');assert.equal(receipts.length,3);
  const final=await patch({status:'confirmed'});
  assert.equal(final.status,200,'driver confirmation');assert.equal(receipts.length,4);
  const subjects=receipts.map(mime=>[...mime.split('Subject: ')[1].split(/\r\n(?! )/)[0].matchAll(/=\?UTF-8\?B\?([^?]+)\?=/gi)].map(m=>Buffer.from(m[1],'base64').toString()).join(''));
  for(const [i,title] of ['We received your request','Your quote is ready','You accepted the quote','Your ride is confirmed'].entries())assert(subjects[i].includes(title));
  assert.deepEqual(db.prepare("SELECT kind FROM trip_status_mail WHERE audience='passenger' AND state='accepted' ORDER BY id").all().map(r=>r.kind),['requested','quoted','accepted','confirmed']);
  assert.equal(contact.email,customer.email);
  if(extra==='--driver-confirmation'){
   const other={id:crypto.randomUUID(),token:hash('other-driver-token'),email:'other-driver@example.invalid',phone:'+59899555555'};
   db.prepare("INSERT INTO staff_users(id,email,display_name,password_salt,password_hash,iterations,role,status) VALUES (?,?,?,?,?,?,?,?)").run(other.id,other.email,'QA Other Driver','fake-salt','fake-hash',100000,'driver','approved');
   db.prepare('INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES (?,?,unixepoch())').run(other.id,other.phone);
   db.prepare('INSERT INTO staff_sessions(token_hash,staff_id,expires_at) VALUES (?,?,unixepoch()+3600)').run(hash(other.token),other.id);
   db.prepare('INSERT INTO driver_operational_overrides(staff_id,enabled,note,actor_id) VALUES (?,?,?,?)').run(driver.id,1,'Isolated QA only',founder.id);
   db.prepare('INSERT INTO driver_commercial_profiles(staff_id,can_quote_all) VALUES (?,1)').run(driver.id);
   const expired={...driver,token:hash('expired-driver-session')},revoked={...driver,token:hash('revoked-driver-session')};
   db.prepare('INSERT INTO staff_sessions(token_hash,staff_id,expires_at) VALUES (?,?,unixepoch()-1)').run(hash(expired.token),driver.id);
   db.prepare('INSERT INTO staff_sessions(token_hash,staff_id,expires_at,revoked_at) VALUES (?,?,unixepoch()+3600,unixepoch())').run(hash(revoked.token),driver.id);
   const fresh=await data('/api/requests',{...registeredOptions,body:{...registeredOptions.body,time:'20:00'},headers:{'Accept-Language':'en-GB'}});
   assert.equal(fresh.status,201,JSON.stringify(fresh.json));
   const bid=fresh.json.id,path='/api/operator/requests/'+bid;
   const driverPatch=(actor,body)=>data(path,{actor,origin:false,method:'PATCH',body});
   const quoted=await driverPatch(driver,{status:'quoted',price:1400,scheduleRevision:0});
   assert.equal(quoted.status,200,JSON.stringify(quoted.json));
   assert.equal(db.prepare('SELECT driver_id FROM driver_assignments WHERE booking_id=?').get(bid)?.driver_id,driver.id);
   const snapshot=()=>({
    status:db.prepare('SELECT status FROM bookings WHERE id=?').get(bid)?.status,
    events:db.prepare("SELECT count(*) n FROM booking_events WHERE booking_id=? AND new_status='confirmed'").get(bid).n,
    mail:db.prepare("SELECT count(*) n FROM trip_status_mail WHERE booking_id=? AND kind='confirmed'").get(bid).n,
    passengerReceipts:receipts.length,driverReceipts:driverReceipts.length,submissions:submitted.length
   });
   let before=snapshot();
   assert.equal(before.status,'quoted');assert.equal(before.events,0);assert.equal(before.mail,0);
   assert.equal((await driverPatch(driver,{status:'confirmed'})).status,409);
   assert.deepEqual(snapshot(),before);
   assert.equal((await data('/api/requests/'+bid+'/accept',{method:'POST',actor:customer,body:{}})).status,200);
   before=snapshot();assert.equal(before.status,'accepted');
   for(const [actor,status] of [[other,403],[expired,401],[revoked,401],[{...driver,token:hash('invalid-driver-session')},401]]){
    assert.equal((await driverPatch(actor,{status:'confirmed'})).status,status);
    assert.deepEqual(snapshot(),before);
   }
   db.exec("CREATE TEMP TRIGGER qa_reject_confirmation BEFORE UPDATE OF status ON bookings WHEN NEW.status='confirmed' BEGIN SELECT RAISE(ABORT,'QA_CONFIRMATION_FAILURE'); END");
   try{
    const failed=await driverPatch(driver,{status:'confirmed'});
    assert(failed.status>=400,'failed write must not report confirmation');
    assert.deepEqual(snapshot(),before);
   }finally{db.exec('DROP TRIGGER qa_reject_confirmation')}
   const confirmed=await driverPatch(driver,{status:'confirmed'});
   assert.equal(confirmed.status,200,JSON.stringify(confirmed.json));
   const after=snapshot();
   assert.equal(after.status,'confirmed');assert.equal(after.events,1);
   const event=db.prepare("SELECT old_status,new_status,actor FROM booking_events WHERE booking_id=? AND new_status='confirmed'").get(bid);
   assert.equal(event.old_status,'accepted');assert.equal(event.actor,'operator');
   assert.equal(db.prepare("SELECT count(*) n FROM trip_status_mail WHERE booking_id=? AND kind='confirmed' AND audience='passenger'").get(bid).n,1);
   assert.equal(db.prepare("SELECT count(*) n FROM trip_status_mail WHERE booking_id=? AND kind='confirmed' AND audience='passenger' AND state='accepted'").get(bid).n,1);
   assert.equal(after.passengerReceipts,before.passengerReceipts+1);
   assert.match(receipts.at(-1),new RegExp('To: '+customer.email.replaceAll('.','\\.')+'\\r\\n'));
   const confirmationSubject=[...receipts.at(-1).split('Subject: ')[1].split(/\r\n(?! )/)[0].matchAll(/=\?UTF-8\?B\?([^?]+)\?=/gi)].map(m=>Buffer.from(m[1],'base64').toString()).join('');
   assert(confirmationSubject.includes('Your ride is confirmed'));
   assert.equal((await driverPatch(driver,{status:'confirmed'})).status,409);
   assert.deepEqual(snapshot(),after);
   console.log('ASSIGNED_DRIVER_CONFIRMATION_EXACT_WORKER_SIMULATED_OK');
  }
  db.prepare("UPDATE service_settings SET setting_value='0' WHERE setting_key='trip_status_gmail'").run();
  console.log('FOUR_PASSENGER_RECEIPTS_EXACT_WORKER_SIMULATED_OK');
 }
 db.prepare('UPDATE staff_contacts SET email_verified_at=NULL WHERE staff_id=?').run(founder.id);
 assert.equal((await set(founder,'guest_uy')).status,403);
 assert.equal(captchaCalls,2);
 assert.equal(db.prepare("SELECT count(*) AS n FROM admin_audit WHERE action='passenger-access'").get().n,2);
 if(mode==='language'||mode==='gmail'){
  const pref=key=>db.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').get('passenger_language:'+key)?.setting_value;
  assert.equal(pref(id),'pt');assert.equal(pref(registered.json.id),'en');
  assert.equal(db.prepare("SELECT count(*) n FROM service_settings WHERE setting_key GLOB 'passenger_language:*'").get().n,extra==='--driver-confirmation'?3:2);
  env.RESEND_API_KEY='synthetic';env.RESEND_FROM='sender@example.invalid';
  const sent=[];
  globalThis.fetch=async(url,opts)=>{
   if(String(url)==='https://challenges.cloudflare.com/turnstile/v0/siteverify')return Response.json({success:true,action:'otp',hostname:'viatraslados.com'});
   assert.equal(String(url),'https://api.resend.com/emails');sent.push(JSON.parse(opts.body));
   return Response.json({id:'synthetic'});
  };
  for(const [locale,word] of [['en-GB','verification'],['pt-BR','verificação'],['es-UY','verificación']]){
   const email='test-'+locale.toLowerCase()+'@example.invalid';
   const start=await data('/api/auth/start',{method:'POST',headers:{'Accept-Language':locale},body:{email,turnstileToken:'synthetic-value'}});
   assert.equal(start.status,200);
   const msg=sent.at(-1);assert.deepEqual(msg.to,[email]);assert(msg.text.includes(word));
   const code=msg.text.match(/\b\d{6}\b/)[0];
   const verify=await data('/api/auth/verify',{method:'POST',body:{email,code}});
   assert.equal(verify.status,200);assert(verify.json.verificationToken);
  }
  assert.equal(sent.length,3);
  console.log('EXACT_WORKER_LANGUAGE_GUEST_REGISTERED_AND_OTP_OK');
 }
 console.log('EXACT_WORKER_GUEST_AND_REGISTERED_ISOLATION_OK');
}finally{db.close();}
