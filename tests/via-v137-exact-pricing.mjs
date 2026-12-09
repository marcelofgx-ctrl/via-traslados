import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {pathToFileURL} from 'node:url';
const mod=await import(pathToFileURL(process.argv[2]+'/pricing-under-test.mjs'));
const load=mod.pricingSettings222222222222222222,save=mod.savePricingSettings222222222222222222;
const db=new DatabaseSync(':memory:');
db.exec(`CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_by TEXT,updated_at INT);
CREATE TABLE bookings(id TEXT PRIMARY KEY,status TEXT,price_uyu INT);
CREATE TABLE booking_routes(booking_id TEXT,distance_m INT,duration_s INT);
CREATE TABLE driver_assignments(booking_id TEXT,driver_id TEXT);
CREATE TABLE booking_dispatch_releases(booking_id TEXT PRIMARY KEY,released_by TEXT);
CREATE TABLE staff_users(id TEXT,role TEXT,status TEXT);
CREATE TABLE driver_commercial_profiles(staff_id TEXT,mode TEXT,commission_bps INT);
CREATE TABLE booking_quotes(booking_id TEXT PRIMARY KEY,driver_id TEXT,price_uyu INT,commission_bps INT);
CREATE TRIGGER qa_quote_commit AFTER INSERT ON booking_quotes BEGIN
 INSERT INTO driver_assignments VALUES(NEW.booking_id,NEW.driver_id);
 UPDATE bookings SET status='quoted',price_uyu=NEW.price_uyu WHERE id=NEW.booking_id;
END;
INSERT INTO bookings VALUES('QA-OPEN','requested',NULL),('QA-HIDDEN','cancelled',NULL),('QA-CLOSED','completed',1000);
INSERT INTO booking_routes VALUES('QA-OPEN',133000,7200),('QA-HIDDEN',133000,7200),('QA-CLOSED',133000,7200);
INSERT INTO service_settings VALUES('reservation_soft_delete:QA-HIDDEN','1','qa',0);
INSERT INTO staff_users VALUES('qa','admin','approved');`);
let injectHideBeforeInsert=false, raceInsertAttempted=false, releaseRace=false, releaseAttempted=false;
function statement(sql,args=[]){return {bind:(...a)=>statement(sql,a),first:async()=>db.prepare(sql).get(...args)??null,all:async()=>({results:db.prepare(sql).all(...args)}),run:async()=>{
 if(injectHideBeforeInsert && sql.startsWith('INSERT INTO booking_quotes') && args[0]==='QA-RACE'){
  raceInsertAttempted=true;injectHideBeforeInsert=false;
  db.prepare('INSERT INTO service_settings VALUES(?,?,?,?)').run('reservation_soft_delete:QA-RACE','1','qa',0);
 }
 if(releaseRace && sql.startsWith('INSERT OR IGNORE INTO booking_dispatch_releases') && args[0]==='QA-RELEASE'){
  releaseAttempted=true;releaseRace=false;
  db.prepare('INSERT INTO service_settings VALUES(?,?,?,?)').run('reservation_soft_delete:QA-RELEASE','1','qa',0);
 }
 return {success:true,meta:{changes:db.prepare(sql).run(...args).changes}};
}}}
const env={DB:{prepare:statement,batch:async ss=>{db.exec('BEGIN');try{const results=[];for(const st of ss)results.push(await st.run());db.exec('COMMIT');return results}catch(e){db.exec('ROLLBACK');throw e}}}};
const actor={id:'qa',role:'admin',status:'approved'};
const original=await load(env);assert.equal(original.perKmUyu,25);assert.equal(original.baseUyu,300);
assert.equal(original.tollUyu,0);assert.equal(original.returnFactorBps,5000);
const proposal={...original,baseUyu:0,perKmUyu:50,perMinuteUyu:0,tollUyu:150,parkingUyu:100,waitPerMinuteUyu:5,referralUyu:500};
assert.equal((await save(env,proposal,actor)).status,200);
const saved=await load(env);assert.deepEqual(saved,proposal);
const oldClient={baseUyu:0,perKmUyu:52,perMinuteUyu:0,minTargetUyu:850,minFloorUyu:650,lowFactorBps:7500,highFactorBps:15500};
assert.equal((await save(env,oldClient,actor)).status,200);assert.equal((await load(env)).tollUyu,150);assert.equal((await load(env)).referralUyu,500);
assert.equal((await save(env,{...oldClient,tollUyu:-1},actor)).status,400);
assert.equal((await save(env,{...oldClient,unknown:123},actor)).status,400);
assert.equal((await save(env,proposal,actor)).status,200);
const guide=await mod.guideForBooking(env,actor,'QA-OPEN');
assert.equal(guide.guide.suggested,6650);assert.equal(guide.guide.base,0);assert.equal(guide.guide.distance,6650);assert.equal(guide.guide.time,0);
assert.equal(guide.pricingVersion,137);assert.equal(guide.pricing.tollUyu,150);assert.equal(guide.canQuote,true);
assert.equal((await mod.guideForBooking(env,actor,'QA-HIDDEN')).status,404);
assert.equal((await mod.quoteBooking(env,actor,'QA-HIDDEN',500)).status,403);
assert.equal((await mod.guideForBooking(env,actor,'QA-CLOSED')).canQuote,false);
// A still-requested synthetic reservation must be rejected solely by the hide marker.
db.exec("INSERT INTO bookings VALUES('QA-STALE','requested',NULL); INSERT INTO booking_routes VALUES('QA-STALE',2900,780);");
assert.equal((await mod.guideForBooking(env,actor,'QA-STALE')).canQuote,true);
db.prepare('INSERT INTO service_settings VALUES(?,?,?,?)').run('reservation_soft_delete:QA-STALE','1','qa',0);
assert.equal((await mod.guideForBooking(env,actor,'QA-STALE')).status,404);
assert.equal((await mod.quoteBooking(env,actor,'QA-STALE',850)).status,403);
assert.equal(db.prepare("SELECT status FROM bookings WHERE id='QA-STALE'").get().status,'requested');
// Simulate a marker committed after visibility check but before the actual SQL insert.
db.exec("INSERT INTO bookings VALUES('QA-RACE','requested',NULL); INSERT INTO booking_routes VALUES('QA-RACE',2900,780);");
injectHideBeforeInsert=true;
const race=await mod.quoteBooking(env,actor,'QA-RACE',850);
assert.equal(raceInsertAttempted,true);
assert.equal(race.status,409);
assert.equal(db.prepare("SELECT status FROM bookings WHERE id='QA-RACE'").get().status,'requested');
assert.equal(db.prepare("SELECT COUNT(*) AS n FROM driver_assignments WHERE booking_id='QA-RACE'").get().n,0);
assert.equal(db.prepare('SELECT COUNT(*) AS n FROM booking_quotes').get().n,0);
assert.equal(guide.extrasTraceVersion,1);
const extras={tollCount:2,parking:true,waitMinutes:10,tollUyu:300,parkingUyu:100,waitUyu:50};
assert.equal(mod.validatedQuoteExtras(proposal,1300,extras).outboundUyu,850);
assert.equal(mod.validatedQuoteExtras(proposal,450,extras),null);
assert.equal(mod.validatedQuoteExtras(proposal,1300,{...extras,tollUyu:299}),null);
assert.equal(mod.validatedQuoteExtras({...proposal,tollUyu:0},1300,extras),null);
assert.equal(mod.validatedQuoteExtras(proposal,1300,{...extras,return:true}),null);
db.exec("INSERT INTO bookings VALUES('QA-EXTRAS','requested',NULL),('QA-ROLLBACK','requested',NULL),('QA-RELEASE','requested',NULL)");
assert.equal((await mod.quoteBooking(env,actor,'QA-EXTRAS',1300,{...extras,tollUyu:299})).status,409);
assert.equal((await mod.quoteBooking(env,actor,'QA-EXTRAS',1300,extras)).status,200);
const savedExtras=JSON.parse(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='booking_quote_breakdown:QA-EXTRAS'").get().setting_value);
assert.equal(savedExtras.totalUyu,1300);assert.equal(savedExtras.outboundUyu,850);assert.equal(savedExtras.extraTotalUyu,450);
db.prepare("INSERT INTO service_settings VALUES(?,?,?,?)").run('booking_quote_breakdown:QA-ROLLBACK','{}','qa',0);
assert.notEqual((await mod.quoteBooking(env,actor,'QA-ROLLBACK',1300,extras)).status,200);
assert.equal(db.prepare("SELECT COUNT(*) AS n FROM booking_quotes WHERE booking_id='QA-ROLLBACK'").get().n,0);
assert.equal(db.prepare("SELECT status FROM bookings WHERE id='QA-ROLLBACK'").get().status,'requested');
releaseRace=true;assert.equal((await mod.releaseBooking(env,actor,'QA-RELEASE')).status,409);
assert.equal(releaseAttempted,true);assert.equal(db.prepare("SELECT COUNT(*) AS n FROM booking_dispatch_releases WHERE booking_id='QA-RELEASE'").get().n,0);
// A corrupt value must not silently turn into a default or be overwritten by an old client.
db.prepare("UPDATE service_settings SET setting_value='invalid' WHERE setting_key='via_pricing_km'").run();
await assert.rejects(load(env),/INVALID_STORED_PRICING/);
await assert.rejects(save(env,oldClient,actor),/INVALID_STORED_PRICING/);
assert.equal(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='via_pricing_km'").get().setting_value,'invalid');
console.log('EXACT_PRICING_QA_OK legacy defaults, old clients, zero extras, atomic extras audit and rollback, hidden quote and release races');
