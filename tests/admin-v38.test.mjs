import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {staffRoutes} from '../backend/staff.js';
import {versionRoutes,releaseCandidates,validRelease} from '../backend/admin-v38.js';
const admin='11111111-1111-4111-8111-111111111111',driver='22222222-2222-4222-8222-222222222222',other='33333333-3333-4333-8333-333333333333';
const adminToken='a'.repeat(64),driverToken='b'.repeat(64),otherToken='c'.repeat(64);
const hash=t=>createHash('sha256').update(t).digest('hex');
const send=(p,status=200)=>new Response(JSON.stringify(p),{status}),err=(m,status=400)=>send({error:m},status);
function setup(){
 const db=new DatabaseSync(':memory:');db.exec('PRAGMA foreign_keys=ON;');db.exec(readFileSync(new URL('../backend/schema.sql',import.meta.url),'utf8'));
 db.exec(readFileSync(new URL('../backend/migrations/010_operational_gate.sql',import.meta.url),'utf8'));
 db.exec('ALTER TABLE booking_quotes ADD COLUMN expected_schedule_revision INTEGER NOT NULL DEFAULT 0');
 db.exec(readFileSync(new URL('../backend/migrations/014_booking_schedule_changes.sql',import.meta.url),'utf8'));
 const insert=db.prepare("INSERT INTO staff_users(id,email,display_name,password_salt,password_hash,iterations,role,status) VALUES(?,?,?,'s','h',100000,?,'approved')");
 for(const [id,email,name,role,token,phone] of [[admin,'founder@example.test','Fundador','admin',adminToken,'099123456'],[driver,'driver@example.test','Conductor','driver',driverToken,'099123457'],[other,'other@example.test','Delegado','admin',otherToken,'099123458']]){
  insert.run(id,email,name,role);db.prepare('INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES(?,?,unixepoch())').run(id,'+598'+phone.slice(1));db.prepare('INSERT INTO staff_sessions(token_hash,staff_id,expires_at) VALUES(?,?,unixepoch()+3600)').run(hash(token),id);
 }
 const DB={prepare(sql){let args=[];const st={bind(...a){args=a;return st},async first(){return db.prepare(sql).get(...args)||null},async all(){return {results:db.prepare(sql).all(...args)}},async run(){if(/^\s*SELECT\b/i.test(sql))return {results:db.prepare(sql).all(...args),meta:{changes:0}};return {meta:{changes:Number(db.prepare(sql).run(...args).changes)}}}};return st},async batch(stmts){db.exec('BEGIN');try{const out=[];for(const st of stmts)out.push(await st.run());db.exec('COMMIT');return out}catch(e){db.exec('ROLLBACK');throw e}}};
 return {db,env:{DB,VIA_FOUNDER_PHONE:'099123456',VIA_FOUNDER_EMAIL:'founder@example.test'}};
}
function request(path,method='GET',p=null,token=adminToken){return new Request('https://qa.invalid'+path,{method,headers:token?{'Authorization':'Bearer '+token,'Content-Type':'application/json'}:{},...(p?{body:JSON.stringify(p)}:{})})}
async function handle(env,path,method,p,token){const req=request(path,method,p,token);return staffRoutes(req,env,new URL(req.url).pathname,send,err)}
const lifecycle='/api/admin/drivers/'+driver+'/lifecycle';
const remove={action:'delete',confirmation:'ELIMINAR',note:'Prueba aislada'};
const revoke={action:'revoke',confirmation:'REVOCAR',note:'Prueba aislada'};
function booking(db,state){db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash,status) VALUES('QA-BOOK','QA','1','x','a','b','2030-01-01','12:00',1,0,'x',?)").run(state);db.prepare("INSERT INTO driver_assignments(booking_id,driver_id,assigned_by) VALUES('QA-BOOK',?,?)").run(driver,admin)}
test('founder only; typed confirmation required; no active assignment deletion',async()=>{
 const {db,env}=setup();assert.equal((await handle(env,lifecycle,'PATCH',remove,driverToken)).status,403);assert.equal((await handle(env,lifecycle,'PATCH',remove,otherToken)).status,403);
 assert.equal((await handle(env,lifecycle,'PATCH',{...remove,confirmation:'NO'})).status,400);
 booking(db,'confirmed');assert.equal((await handle(env,lifecycle,'PATCH',remove)).status,409);
 assert.equal(db.prepare('SELECT status FROM staff_users WHERE id=?').get(driver).status,'approved');
});
test('deletion anonymizes account, removes contacts, sessions and photos, retains completed booking FK',async()=>{
 const {db,env}=setup();booking(db,'completed');
 db.prepare("INSERT INTO driver_identity_profiles(staff_id,revision,review_state,plate,make,model,color,driver_jpeg,front_jpeg,rear_jpeg,recognition_json,consent_at) VALUES(?,?,'approved','ABC1234','QA','QA','QA','AAAA','BBBB','CCCC','{}',unixepoch())").run(driver,crypto.randomUUID());
 assert.equal((await handle(env,lifecycle,'PATCH',remove)).status,200);
 const u=db.prepare('SELECT * FROM staff_users WHERE id=?').get(driver);assert.equal(u.status,'blocked');assert.equal(u.email,driver+'@deleted.invalid');assert.equal(u.display_name,'Conductor eliminado');
 for(const t of ['staff_sessions','staff_contacts','driver_identity_profiles'])assert.equal(db.prepare('SELECT COUNT(*) AS n FROM '+t+' WHERE staff_id=?').get(driver).n,0);
 assert.equal(db.prepare('SELECT driver_id FROM driver_assignments').get().driver_id,driver);
 assert.equal((await handle(env,'/api/admin/drivers/'+driver,'PATCH',{status:'approved'})).status,404);
 const list=await (await handle(env,'/api/admin/drivers')).json();assert.ok(!list.drivers.some(x=>x.id===driver));
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action='driver-delete'").get().n,1);
});
test('revocation disables account and operational override, keeps identity and historical profile',async()=>{
 const {db,env}=setup();db.prepare('INSERT INTO driver_operational_overrides(staff_id,enabled,note,actor_id) VALUES(?,1,?,?)').run(driver,'QA',admin);
 assert.equal((await handle(env,lifecycle,'PATCH',revoke)).status,200);
 assert.equal(db.prepare('SELECT status FROM staff_users WHERE id=?').get(driver).status,'blocked');
 assert.equal(db.prepare('SELECT COUNT(*) AS n FROM driver_operational_overrides WHERE staff_id=?').get(driver).n,0);
 assert.ok(db.prepare('SELECT revoked_at FROM staff_sessions WHERE staff_id=?').get(driver).revoked_at);
 const list=await (await handle(env,'/api/admin/drivers')).json();assert.equal(list.drivers.find(x=>x.id===driver).lifecycle,'revoked');
});
const release={code:3882,version:'0.38.8.1',url:'https://github.com/marcelofgx-ctrl/via-traslados/releases/download/via-v3881-validation/via-traslados-conductor-v3881.apk',sha256:'d'.repeat(64),notes:'QA'};
const manifest=[{tag_name:'via-v3881-validation',draft:false,body:'VIA_UPDATE_MANIFEST:'+JSON.stringify([release]),assets:[{state:'uploaded',browser_download_url:release.url,digest:'sha256:'+release.sha256,size:12345}]}];
test('release catalog requires exact repository, asset digest and manifest',()=>{
 assert.equal(validRelease(release),true);assert.equal(validRelease({...release,url:'https://evil.invalid/app.apk'}),false);assert.equal(releaseCandidates(manifest).length,1);
 assert.equal(releaseCandidates([{...manifest[0],assets:[{...manifest[0].assets[0],digest:'sha256:'+'e'.repeat(64)}]}]).length,0);
});
test('register is not publish; founder explicitly activates, driver reports and suspend disables notices',async()=>{
 const {env,db}=setup(),original=globalThis.fetch;globalThis.fetch=async()=>{throw Error('GitHub unavailable')};
 db.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES(?,?,unixepoch(),?)").run('driver_app_candidate:3882',JSON.stringify(release),'system');
 try{
  const adminPath='/api/admin/app-versions',appPath='/api/app/version';
  const catalog=await (await handle(env,adminPath)).json();assert.equal(catalog.catalogAvailable,true);assert.equal(catalog.candidates[0].code,3882);assert.equal(catalog.active,null);
  assert.equal((await handle(env,adminPath,'PATCH',{action:'register',code:3882},otherToken)).status,403);
  assert.equal((await handle(env,adminPath,'PATCH',{action:'register',code:3882})).status,200);
  assert.equal((await (await handle(env,appPath,'GET',null,null)).json()).release,null);
  assert.equal((await handle(env,adminPath,'PATCH',{action:'activate',code:3882,mode:'recommended'})).status,200);
  assert.equal((await (await handle(env,appPath,'GET',null,null)).json()).release.code,3882);
  assert.equal((await handle(env,'/api/app/version/report','POST',{code:3882,version:'0.38.8.1'},driverToken)).status,200);
  const data=await (await handle(env,adminPath)).json();assert.equal(data.devices.find(x=>x.id===driver).code,3882);
  assert.equal((await handle(env,adminPath,'PATCH',{action:'suspend'})).status,200);
  assert.equal((await (await handle(env,appPath,'GET',null,null)).json()).release,null);
 }finally{globalThis.fetch=original}
});

test('delegated admins only see driver reports; drivers cannot see administration; build date and direct URL validated',async()=>{
 const {env,db}=setup();const path='/api/admin/app-versions';
 const p={...release,code:3910,version:'0.39.1',builtAt:Math.floor(Date.now()/1000),url:'https://via-traslados-apk-v391.marcelof-gx.workers.dev/via-traslados-conductor-v391.apk'};
 assert.equal(validRelease(p),true);assert.equal(validRelease({...p,url:p.url.replace('marcelof-gx','other')}),false);
 assert.equal(validRelease({...p,builtAt:Date.now()}),false);
 db.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES(?,?,unixepoch(),?)").run('driver_app_candidate:3910',JSON.stringify(p),'system');
 const founder=await (await handle(env,path)).json();assert.equal(founder.canDistribute,true);assert.equal(founder.candidates[0].builtAt,p.builtAt);
 const delegated=await (await handle(env,path,'GET',null,otherToken)).json();assert.equal(delegated.canDistribute,false);assert.equal(delegated.devices.length,1);assert.equal(delegated.devices[0].name,'Conductor');assert.equal(delegated.releases,undefined);assert.equal(delegated.candidates,undefined);
 assert.equal((await handle(env,path,'GET',null,driverToken)).status,403);
 for(const action of ['register','activate','suspend'])assert.equal((await handle(env,path,'PATCH',{action,code:3910},otherToken)).status,403);
});


test('read-only admin directory is identical, masked, and never grants privilege',async()=>{
 const {env}=setup(),path='/api/admin/team-directory';
 const a=await handle(env,path,'GET',null,adminToken),b=await handle(env,path,'GET',null,otherToken);
 assert.equal(a.status,200);assert.equal(b.status,200);
 const data=await a.json();assert.deepEqual(data,await b.json());assert.equal(data.admins.length,2);
 for(const entry of data.admins){assert.deepEqual(Object.keys(entry).sort(),['name','phone','role']);assert.equal(entry.role,'admin');assert.match(entry.phone,/\*{4}$/);}
 assert.equal((await handle(env,path,'GET',null,driverToken)).status,403);
 assert.equal((await handle(env,path,'GET',null,'invalid')).status,403);
 assert.equal((await handle(env,'/api/admin/team','GET',null,otherToken)).status,403);
 assert.equal((await handle(env,'/api/admin/team/'+admin+'/role','PATCH',{role:'driver'},otherToken)).status,403);
 assert.equal((await handle(env,'/api/admin/team/'+admin+'/role','PATCH',{role:'driver'},adminToken)).status,409);
});

test('update telemetry is scoped to active release and actor, preserves milestones, and accepts legacy reports',async()=>{
 const {db,env}=setup(), app='/api/app/version/report', center='/api/admin/app-versions';
 const target={...release,code:4128,version:'0.1.2.0',url:'https://via-traslados-apk-v120.marcelof-gx.workers.dev/via-traslados-conductor-v120.apk'};
 db.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES(?,?,unixepoch(),?)").run('driver_app_candidate:4128',JSON.stringify(target),'system');
 assert.equal((await handle(env,center,'PATCH',{action:'register',code:4128})).status,200);
 const base={code:4126,version:'0.1.1.9',target:4128,stage:'detected',detail:''};
 assert.equal((await handle(env,app,'POST',base,driverToken)).status,409);
 assert.equal((await handle(env,center,'PATCH',{action:'activate',code:4128,mode:'recommended'})).status,200);
 assert.equal((await handle(env,app,'POST',{...base,target:9999},driverToken)).status,409);
 assert.equal((await handle(env,app,'POST',{...base,stage:'arbitrary'},driverToken)).status,400);
 assert.equal((await handle(env,app,'POST',{...base,detail:'secret'},driverToken)).status,400);
 assert.equal((await handle(env,app,'POST',{...base,actor:other,stage:'download_verified'},driverToken)).status,200);
 assert.equal((await handle(env,app,'POST',base,driverToken)).status,200);
 assert.equal((await handle(env,app,'POST',{code:4126,version:'0.1.1.9'},driverToken)).status,200);
 let data=await (await handle(env,center)).json(), device=data.devices.find(x=>x.id===driver);
 assert.equal(device.update.stage,'detected');assert.ok(device.update.hits.download_verified);
 assert.equal(device.update.confirmed,false);assert.equal(device.offered.code,4128);
 assert.equal(data.devices.find(x=>x.id===other).update,undefined);
 const delegated=await (await handle(env,center,'GET',null,otherToken)).json();
 assert.equal(delegated.devices[0].update,undefined);
 assert.equal((await handle(env,app,'POST',{code:4128,version:'0.1.2.0'},driverToken)).status,200);
 data=await (await handle(env,center)).json();assert.equal(data.devices.find(x=>x.id===driver).update.confirmed,true);
 assert.equal((await handle(env,center,'PATCH',{action:'suspend'})).status,200);
 assert.equal((await handle(env,app,'POST',base,driverToken)).status,409);
 assert.equal((await handle(env,app,'POST',{code:4128,version:'0.1.2.0'},driverToken)).status,200);
});

test('global preparation: authenticated reads, founder writes, revision CAS, validation and one audit',async()=>{
 const {db,env}=setup(),path='/api/staff/trip-preparation';
 const base={first:120,second:60,travel:15,margin:15,revision:0};
 assert.equal((await handle(env,path,'GET',null,null)).status,401);
 for(const token of [driverToken,otherToken,adminToken])assert.deepEqual((await (await handle(env,path,'GET',null,token)).json()).config,base);
 for(const token of [driverToken,otherToken])assert.equal((await handle(env,path,'PATCH',{...base,travel:30},token)).status,403);
 assert.equal((await handle(env,path,'PATCH',{...base,first:20})).status,400);
 assert.equal((await handle(env,path,'PATCH',{...base,revision:1})).status,409);
 const saved=await handle(env,path,'PATCH',{...base,travel:30});assert.equal(saved.status,200);
 const conf=(await saved.json()).config;assert.equal(conf.revision,1);assert.equal(conf.travel,30);
 assert.equal((await handle(env,path,'PATCH',{...base,travel:60})).status,409);
 const read=(await (await handle(env,path,'GET',null,driverToken)).json()).config;assert.equal(read.travel,30);
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action='trip-preparation-update'").get().n,1);
});
test('reservation center includes all nine states, restricted access, search and bounded paging, no secrets',async()=>{
 const {db,env}=setup(),path='/api/admin/reservation-center';
 for(const token of [driverToken,otherToken,null])assert.equal((await handle(env,path,'GET',null,token)).status,403);
 const insert=db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash,status) VALUES(?,?,'1','x','Origen QA','Destino QA','2030-01-01','12:00',1,0,'never-return',?)");
 const states=['requested','quoted','accepted','confirmed','en_route','arrived','in_progress','completed','cancelled'];for(const state of states)insert.run('QA-'+state,'Pasajero '+state,state);
 for(let i=0;i<42;i++)insert.run('QA-extra-'+i,'Extra '+i,'completed');
 const response=await handle(env,path);assert.equal(response.status,200);const j=await response.json();assert.deepEqual(j.counts,{current:4,running:3,history:43,cancelled:1,review:0});assert.equal(j.rows.length,40);assert.equal(j.hasMore,true);assert.ok(j.rows.every(x=>!Object.hasOwn(x,'access_token_hash')&&!Object.hasOwn(x,'phone')&&!Object.hasOwn(x,'email')));
 const next=(await (await handle(env,path+'?page=1')).json());assert.equal(next.rows.length,11);assert.equal(next.hasMore,false);
 const running=(await (await handle(env,path+'?group=running')).json());assert.equal(running.rows.length,3);
 const found=(await (await handle(env,path+'?q=Pasajero%20quoted')).json());assert.equal(found.rows.length,1);assert.equal(found.rows[0].status,'quoted');
 assert.equal((await (await handle(env,path+'?q=%25')).json()).rows.length,0);
 assert.equal((await handle(env,path+'?group=invalid')).status,400);
 assert.equal((await handle(env,path,'PATCH',{status:'cancelled'})).status,405);
});

test('reservation administration requires founder, fresh revision, reason, atomic status and safe deletion',async()=>{
 const {db,env}=setup(),base='/api/admin/reservation-center/',id='QA-DELETE',path=base+id;
 db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash,status) VALUES(?, 'QA','1','x','a','b','2030-01-01','12:00',1,0,'x','requested')").run(id);
 for(const token of [driverToken,otherToken,null])assert.equal((await handle(env,path,'GET',null,token)).status,403);
 const read=async p=>(await (await handle(env,p)).json());
 const payload=(r,action,extra={})=>({action,reason:'Prueba aislada',expectedStatus:r.status,updatedAt:r.updatedAt,eventRevision:r.eventRevision,auditRevision:r.auditRevision,...extra});
 let data=await read(path);assert.deepEqual(data.allowed.statuses,['cancelled']);assert.equal(data.allowed.delete,false);
 const p=payload(data.reservation,'status',{status:'cancelled'});
 assert.equal((await handle(env,path,'PATCH',{...p,status:'completed'})).status,409);
 assert.equal((await handle(env,path,'PATCH',{...p,reason:'no'})).status,400);
 assert.equal((await handle(env,path,'PATCH',p,otherToken)).status,403);
 assert.equal((await handle(env,path,'PATCH',p)).status,200);
 assert.equal((await handle(env,path,'PATCH',p)).status,409);
 data=await read(path);assert.equal(data.events[0].newStatus,'cancelled');assert.equal(data.audit[0].action,'reservation-status');assert.equal(data.allowed.delete,true);
 assert.equal((await handle(env,path,'PATCH',payload(data.reservation,'archive'))).status,200);
 data=await read(path);assert.equal(data.reservation.archived,1);
 assert.equal((await read('/api/admin/reservation-center')).rows.length,0);
 assert.equal((await read('/api/admin/reservation-center?group=archived')).rows.length,1);
 assert.equal((await handle(env,path,'PATCH',payload(data.reservation,'restore'))).status,200);
 data=await read(path);assert.equal((await handle(env,path,'PATCH',payload(data.reservation,'delete',{confirmation:'ELIMINAR',confirmationId:'wrong'}))).status,400);
 assert.equal((await handle(env,path,'PATCH',payload(data.reservation,'delete',{confirmation:'ELIMINAR',confirmationId:id}))).status,200);
 assert.equal((await handle(env,path)).status,404);
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE target=? AND action='reservation-delete'").get(id).n,1);
});
test('reservation deletion and invalid state corrections preserve assigned and financial records',async()=>{
 const {db,env}=setup();booking(db,'confirmed');const path='/api/admin/reservation-center/QA-BOOK';
 db.prepare("UPDATE bookings SET price_uyu=1000 WHERE id='QA-BOOK'").run();
 const read=async()=>(await (await handle(env,path)).json());
 const update=(r,action,extra={})=>handle(env,path,'PATCH',{action,reason:'Prueba de integridad',expectedStatus:r.status,updatedAt:r.updatedAt,eventRevision:r.eventRevision,auditRevision:r.auditRevision,...extra});
 let j=await read();assert.equal(j.allowed.delete,false);assert.ok(j.allowed.statuses.includes('en_route'));
 assert.equal((await update(j.reservation,'status',{status:'completed'})).status,409);
 for(const state of ['en_route','arrived','in_progress','completed']){
  j=await read();assert.equal((await update(j.reservation,'status',{status:state})).status,200);
 }
 j=await read();assert.equal(j.reservation.financial,1);assert.deepEqual(j.allowed.statuses,[]);assert.equal(j.allowed.delete,false);
 assert.equal((await update(j.reservation,'delete',{confirmation:'ELIMINAR',confirmationId:'QA-BOOK'})).status,409);
 assert.equal((await update(j.reservation,'status',{status:'cancelled'})).status,409);
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM booking_commission_ledger WHERE booking_id='QA-BOOK'").get().n,1);
 assert.equal((await update(j.reservation,'archive')).status,200);
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM booking_commission_ledger WHERE booking_id='QA-BOOK'").get().n,1);
});

test('founder rescheduling preserves schedule history, rejects stale and assigned changes',async()=>{
 const {db,env}=setup(),path='/api/admin/reservation-center/QA-SCHEDULE';
 const date=new Date(Date.now()+86400000*3).toISOString().slice(0,10),next=new Date(Date.now()+86400000*4).toISOString().slice(0,10);
 db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash,status) VALUES('QA-SCHEDULE','QA','1','x','a','b',?,'12:00',1,0,'x','requested')").run(date);
 const read=async()=>(await (await handle(env,path)).json());
 const data=await read(),r=data.reservation;
 const p={action:'reschedule',reason:'Solicitud del pasajero',date:next,time:'14:30',expectedStatus:r.status,updatedAt:r.updatedAt,eventRevision:r.eventRevision,auditRevision:r.auditRevision};
 assert.equal(data.allowed.reschedule,true);
 assert.equal((await handle(env,path,'PATCH',p,otherToken)).status,403);
 assert.equal((await handle(env,path,'PATCH',{...p,time:'25:00'})).status,400);
 assert.equal((await handle(env,path,'PATCH',p)).status,200);
 assert.equal((await handle(env,path,'PATCH',p)).status,409);
 const change=db.prepare("SELECT old_date,old_time,new_date,new_time FROM booking_schedule_changes WHERE booking_id='QA-SCHEDULE'").get();
 assert.equal(change.old_date,date);assert.equal(change.new_date,next);assert.equal(change.new_time,'14:30');
 db.prepare("INSERT INTO driver_assignments(booking_id,driver_id,assigned_by) VALUES('QA-SCHEDULE',?,?)").run(driver,admin);
 const after=await read();assert.equal(after.allowed.reschedule,false);
 assert.equal((await handle(env,path,'PATCH',{...p,date,time:'15:00',updatedAt:after.reservation.updatedAt,auditRevision:after.reservation.auditRevision})).status,409);
});
test('confirmed fare correction requires recorded consent, updates quote atomically and preserves settlement',async()=>{
 const {db,env}=setup(),path='/api/admin/reservation-center/QA-PRICE';
 db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash,status) VALUES('QA-PRICE','QA','1','x','a','b','2030-01-01','12:00',1,0,'x','requested')").run();
 db.prepare("INSERT INTO booking_dispatch_releases(booking_id,released_by) VALUES('QA-PRICE',?)").run(admin);
 db.prepare("INSERT INTO booking_quotes(booking_id,driver_id,price_uyu,commission_bps) VALUES('QA-PRICE',?,1000,2500)").run(driver);
 db.prepare("UPDATE bookings SET status='confirmed' WHERE id='QA-PRICE'").run();
 const data=await (await handle(env,path)).json(),r=data.reservation;
 assert.equal(data.allowed.rectifyPrice,true);
 const p={action:'rectify-price',reason:'Importe acordado con pasajero',priceUyu:1200,passengerConsent:true,expectedStatus:r.status,updatedAt:r.updatedAt,eventRevision:r.eventRevision,auditRevision:r.auditRevision};
 assert.equal((await handle(env,path,'PATCH',{...p,passengerConsent:false})).status,400);
 assert.equal((await handle(env,path,'PATCH',p)).status,200);
 assert.equal((await handle(env,path,'PATCH',p)).status,409);
 assert.equal(db.prepare("SELECT price_uyu FROM bookings WHERE id='QA-PRICE'").get().price_uyu,1200);
 assert.equal(db.prepare("SELECT price_uyu FROM booking_quotes WHERE booking_id='QA-PRICE'").get().price_uyu,1200);
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE target='QA-PRICE' AND action='reservation-price-correction'").get().n,1);
 db.prepare("UPDATE bookings SET status='completed' WHERE id='QA-PRICE'").run();
 const ledger=db.prepare("SELECT fare_uyu,commission_cents FROM booking_commission_ledger WHERE booking_id='QA-PRICE'").get();
 assert.equal(ledger.fare_uyu,1200);assert.equal(ledger.commission_cents,30000);
 assert.equal((await (await handle(env,path)).json()).allowed.rectifyPrice,false);
});

test('driver timeline is assignment scoped, includes recorded schedule history, excludes private notes',async()=>{
 const {db,env}=setup();booking(db,'confirmed');const path='/api/staff/reservation-timeline/QA-BOOK';
 db.prepare("INSERT INTO booking_events(booking_id,old_status,new_status,actor) VALUES('QA-BOOK','accepted','confirmed','operator')").run();
 db.prepare("UPDATE bookings SET trip_time='13:15' WHERE id='QA-BOOK'").run();
 db.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES(?,'reservation-status','QA-BOOK','Private test note')").run(admin);
 assert.equal((await handle(env,path,'GET',null,null)).status,401);
 for(const token of [adminToken,otherToken])assert.equal((await handle(env,path,'GET',null,token)).status,404);
 const response=await handle(env,path,'GET',null,driverToken);assert.equal(response.status,200);
 const data=await response.json();assert.equal(data.events[0].status,'confirmed');assert.equal(data.changes[0].newTime,'13:15');
 assert.equal(Object.hasOwn(data.events[0],'actor'),false);assert.equal(JSON.stringify(data).includes('Private test note'),false);
 assert.equal((await handle(env,path,'PATCH',{},driverToken)).status,405);
 db.prepare("DELETE FROM driver_assignments WHERE booking_id='QA-BOOK'").run();
 assert.equal((await handle(env,path,'GET',null,driverToken)).status,404);
});

test('operational roster includes administrators independently from driver lifecycle and excludes unauthorized access',async()=>{
 const {db,env}=setup();const path='/api/admin/operational-roster';
 assert.equal((await handle(env,path,'GET',null,driverToken)).status,403);
 assert.equal((await handle(env,path,'GET',null,otherToken)).status,403);
 const res=await handle(env,path);assert.equal(res.status,200);
 const rows=(await res.json()).drivers;assert.equal(rows.length,3);
 const a=rows.find(x=>x.id===admin);assert.equal(a.eligible,true);assert.equal(a.role,'admin');assert.equal(a.commissionBps,0);assert.equal(a.commercialEditable,false);
 const d=rows.find(x=>x.id===driver);assert.equal(d.commercialEditable,true);
 db.prepare("UPDATE staff_users SET status='blocked' WHERE id=?").run(other);
 const next=(await (await handle(env,path)).json()).drivers;assert.equal(next.find(x=>x.id===other).eligible,false);
 assert.equal(db.prepare("SELECT role FROM staff_users WHERE id=?").get(admin).role,'admin');
});
test('approved verified administrators are assignable without removing management rights',async()=>{
 const {db,env}=setup();booking(db,'confirmed');
 const path='/api/admin/requests/QA-BOOK';
 const options=await handle(env,path+'/assignment-options');assert.equal(options.status,200);
 assert.ok((await options.json()).drivers.some(x=>x.id===admin));
 const assign=await handle(env,path+'/assign','POST',{driverId:admin,expectedDriverId:driver});
 assert.equal(assign.status,200);
 assert.equal(db.prepare("SELECT driver_id FROM driver_assignments WHERE booking_id='QA-BOOK'").get().driver_id,admin);
 assert.equal(db.prepare("SELECT role FROM staff_users WHERE id=?").get(admin).role,'admin');
 db.prepare("UPDATE staff_contacts SET email_verified_at=NULL WHERE staff_id=?").run(other);
 assert.equal((await handle(env,path+'/assign','POST',{driverId:other,expectedDriverId:admin})).status,409);
});

test('bulk deletion keeps original eligibility, founder authorization and all-or-nothing revision guard',async()=>{
 const {db,env}=setup(),path='/api/admin/reservation-center/bulk-delete';
 const insert=db.prepare("INSERT INTO bookings(id,customer_name,phone,email,origin,destination,trip_date,trip_time,passengers,bags,access_token_hash,status) VALUES(?,'QA','1','x','a','b','2030-01-01','12:00',1,0,'x',?)");
 insert.run('QA-BULK-1','cancelled');insert.run('QA-BULK-2','cancelled');insert.run('QA-BULK-PROTECTED','confirmed');
 const get=async id=>(await (await handle(env,'/api/admin/reservation-center/'+id)).json()).reservation;
 const row=r=>({id:r.id,expectedStatus:r.status,updatedAt:r.updatedAt,eventRevision:r.eventRevision,auditRevision:r.auditRevision});
 const one=row(await get('QA-BULK-1')),two=row(await get('QA-BULK-2')),protectedRow=row(await get('QA-BULK-PROTECTED'));
 const post=(rows,token,extra={})=>handle(env,path,'POST',{confirmation:'ELIMINAR',confirmedCount:rows.length,rows,...extra},token);
 const count=()=>db.prepare("SELECT COUNT(*) AS n FROM bookings WHERE id LIKE 'QA-BULK-%'").get().n;
 for(const token of [driverToken,otherToken,null])assert.equal((await post([one,two],token)).status,403);
 assert.equal((await post([one,two],undefined,{confirmedCount:1})).status,400);
 assert.equal((await post([one,one],undefined)).status,400);
 assert.equal((await post([one,{...protectedRow,expectedStatus:'cancelled'}],undefined)).status,409);
 assert.equal((await post([one,{...two,auditRevision:999}],undefined)).status,409);assert.equal(count(),3);
 assert.equal((await post([one,two],undefined)).status,200);assert.equal(count(),1);
 assert.equal(db.prepare("SELECT COUNT(*) AS n FROM admin_audit WHERE action='reservation-delete' AND target LIKE 'QA-BULK-%'").get().n,2);
 assert.equal((await post([one,two],undefined)).status,409);assert.equal(count(),1);
});
