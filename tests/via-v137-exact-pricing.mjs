import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {pathToFileURL} from 'node:url';
const mod=await import(pathToFileURL(process.argv[2]+'/pricing-under-test.mjs'));
const load=mod.pricingSettings222222222222222222,save=mod.savePricingSettings222222222222222222;
const db=new DatabaseSync(':memory:');
db.exec(`CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_by TEXT,updated_at INT);
CREATE TABLE bookings(id TEXT PRIMARY KEY,status TEXT,price_uyu INT,email TEXT,trip_date TEXT,trip_time TEXT);
CREATE TABLE booking_routes(booking_id TEXT,distance_m INT,duration_s INT);
CREATE TABLE booking_locations(booking_id TEXT PRIMARY KEY,origin_lat REAL,origin_lng REAL,destination_lat REAL,destination_lng REAL);
CREATE TABLE driver_assignments(booking_id TEXT,driver_id TEXT);
CREATE TABLE booking_dispatch_releases(booking_id TEXT PRIMARY KEY,released_by TEXT);
CREATE TABLE staff_users(id TEXT,role TEXT,status TEXT);
CREATE TABLE driver_commercial_profiles(staff_id TEXT,mode TEXT,commission_bps INT);
CREATE TABLE booking_quotes(booking_id TEXT PRIMARY KEY,driver_id TEXT,price_uyu INT,commission_bps INT,expected_schedule_revision INTEGER NOT NULL DEFAULT 0);
CREATE TABLE booking_schedule_changes(id INTEGER PRIMARY KEY,booking_id TEXT);
CREATE TRIGGER qa_quote_revision BEFORE INSERT ON booking_quotes WHEN NEW.expected_schedule_revision<>COALESCE((SELECT MAX(id) FROM booking_schedule_changes WHERE booking_id=NEW.booking_id),0) BEGIN SELECT RAISE(ABORT,'VIA_QUOTE_SCHEDULE_CHANGED'); END;
CREATE TRIGGER qa_quote_commit AFTER INSERT ON booking_quotes BEGIN
 INSERT INTO driver_assignments VALUES(NEW.booking_id,NEW.driver_id);
 UPDATE bookings SET status='quoted',price_uyu=NEW.price_uyu WHERE id=NEW.booking_id;
END;
INSERT INTO bookings(id,status,price_uyu) VALUES('QA-OPEN','requested',NULL),('QA-HIDDEN','cancelled',NULL),('QA-CLOSED','completed',1000);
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
const guardedSql=[];
const captureDB={prepare(sql){return {bind(...args){guardedSql.push({sql,args});return {run(){return {success:true}}};}}}};
const wrapped=mod.guardQuoteDB(captureDB,37);
const originalInsert="INSERT INTO booking_quotes(booking_id,driver_id,price_uyu,commission_bps) SELECT ?,u.id,?,CASE WHEN u.role='admin' THEN 0 ELSE 2500 END FROM staff_users u WHERE u.id=? AND u.status='approved'";
wrapped.prepare(originalInsert).bind('QA-REV',850,'qa').run();
wrapped.prepare(originalInsert+" AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)").bind('QA-REV',850,'qa','reservation_soft_delete:QA-REV').run();
assert(guardedSql.every(x=>x.sql.includes("commission_bps,expected_schedule_revision")&&x.sql.includes("END,? FROM staff_users u")));
assert.deepEqual(guardedSql[0].args,['QA-REV',850,37,'qa']);
assert.deepEqual(guardedSql[1].args,['QA-REV',850,37,'qa','reservation_soft_delete:QA-REV']);
assert.throws(()=>wrapped.prepare(originalInsert).bind('QA-REV',850),/VIA_QUOTE_BIND_CONTRACT/);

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
db.exec("INSERT INTO bookings(id,status,price_uyu) VALUES('QA-STALE','requested',NULL); INSERT INTO booking_routes VALUES('QA-STALE',2900,780);");
assert.equal((await mod.guideForBooking(env,actor,'QA-STALE')).canQuote,true);
db.prepare('INSERT INTO service_settings VALUES(?,?,?,?)').run('reservation_soft_delete:QA-STALE','1','qa',0);
assert.equal((await mod.guideForBooking(env,actor,'QA-STALE')).status,404);
assert.equal((await mod.quoteBooking(env,actor,'QA-STALE',850)).status,403);
assert.equal(db.prepare("SELECT status FROM bookings WHERE id='QA-STALE'").get().status,'requested');
// Simulate a marker committed after visibility check but before the actual SQL insert.
db.exec("INSERT INTO bookings(id,status,price_uyu) VALUES('QA-RACE','requested',NULL); INSERT INTO booking_routes VALUES('QA-RACE',2900,780);");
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
db.exec("INSERT INTO bookings(id,status,price_uyu) VALUES('QA-EXTRAS','requested',NULL),('QA-ROLLBACK','requested',NULL),('QA-RELEASE','requested',NULL)");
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
const syntheticRule={id:'QA-AIRPORT',label:'Aeropuerto sintético',enabled:true,bidirectional:false,origin:{lat:-34.5,lon:-55.5,radiusM:100},destination:{lat:-34.6,lon:-55.6,radiusM:100},fareUyu:800,kind:'airport'};
assert.deepEqual(await mod.viaLoadRouteRules(env),{rules:[],revision:''});
assert.equal((await mod.viaSaveRouteRules(env,{revision:'wrong',rules:[syntheticRule]},actor)).status,409);
assert.equal((await mod.viaSaveRouteRules(env,{revision:'',rules:[{...syntheticRule,fareUyu:-1}]},actor)).status,400);
const ruleSaved=await mod.viaSaveRouteRules(env,{revision:'',rules:[syntheticRule]},actor);
assert.equal(ruleSaved.status,200);
assert.equal((await mod.viaSaveRouteRules(env,{revision:'',rules:[]},actor)).status,409);
assert.equal((await mod.guideForBooking(env,actor,'QA-OPEN')).guide.suggested,6650);
db.exec("INSERT INTO booking_locations VALUES('QA-OPEN',-34.5,-55.5,-34.6,-55.6)");
const specialGuide=(await mod.guideForBooking(env,actor,'QA-OPEN')).guide;
assert.equal(specialGuide.suggested,800);assert.equal(specialGuide.minimum,650);assert.equal(specialGuide.specialRule.kind,'airport');
assert.equal(mod.viaMatchRouteRule([syntheticRule],{origin_lat:null,origin_lng:null,destination_lat:-34.6,destination_lng:-55.6}),null);
assert.equal(mod.viaMatchRouteRule([syntheticRule],{origin_lat:-34.6,origin_lng:-55.6,destination_lat:-34.5,destination_lng:-55.5}),null);
const ambiguous=await mod.viaSaveRouteRules(env,{revision:ruleSaved.revision,rules:[syntheticRule,{...syntheticRule,id:'QA-AMBIGUOUS'}]},actor);
assert.equal(ambiguous.status,200);
assert.equal((await mod.guideForBooking(env,actor,'QA-OPEN')).guide.suggested,6650);
assert.equal((await mod.viaSaveRouteRules(env,{revision:ambiguous.revision,rules:[]},actor)).status,200);
// Exercise the production proxy with the real quote function and SQL revision trigger.
db.exec("INSERT INTO bookings(id,status,price_uyu) VALUES('QA-PROXY','requested',NULL); INSERT INTO booking_schedule_changes VALUES(37,'QA-PROXY')");
const guardedEnv={DB:mod.guardQuoteDB(env.DB,37)};
assert.equal((await mod.quoteBooking(guardedEnv,actor,'QA-PROXY',1300,extras)).status,200);
assert.equal(db.prepare("SELECT expected_schedule_revision FROM booking_quotes WHERE booking_id='QA-PROXY'").get().expected_schedule_revision,37);
assert(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='booking_quote_breakdown:QA-PROXY'").get());
db.exec("INSERT INTO bookings(id,status,price_uyu) VALUES('QA-PROXY-STALE','requested',NULL); INSERT INTO booking_schedule_changes VALUES(38,'QA-PROXY-STALE')");
await assert.rejects(mod.quoteBooking(guardedEnv,actor,'QA-PROXY-STALE',1300,extras),/VIA_QUOTE_SCHEDULE_CHANGED/);
assert.equal(db.prepare("SELECT COUNT(*) AS n FROM booking_quotes WHERE booking_id='QA-PROXY-STALE'").get().n,0);
assert.equal(db.prepare("SELECT COUNT(*) AS n FROM service_settings WHERE setting_key='booking_quote_breakdown:QA-PROXY-STALE'").get().n,0);
// The return is an actual independently requested reverse trip. Never create a synthetic passenger booking.
db.exec("INSERT INTO bookings VALUES('QA-OUT','confirmed',1300,'synthetic@example.invalid','2026-12-20','10:00'),('QA-BACK','requested',NULL,'synthetic@example.invalid','2026-12-20','14:00'),('QA-BACK-2','requested',NULL,'synthetic@example.invalid','2026-12-21','14:00'),('QA-EARLY','requested',NULL,'synthetic@example.invalid','2026-12-20','10:30'),('QA-OTHER','requested',NULL,'other@example.invalid','2026-12-20','14:00')");
db.exec("INSERT INTO booking_quotes(booking_id,driver_id,price_uyu,commission_bps) VALUES('QA-OUT','qa',1300,0); UPDATE bookings SET status='confirmed' WHERE id='QA-OUT'");
db.exec("INSERT INTO booking_routes VALUES('QA-OUT',16000,1800),('QA-BACK',16000,1800),('QA-BACK-2',16000,1800),('QA-EARLY',16000,1800),('QA-OTHER',16000,1800)");
db.exec("INSERT INTO booking_locations VALUES('QA-OUT',-34.5,-55.5,-34.6,-55.6),('QA-BACK',-34.6,-55.6,-34.5,-55.5),('QA-BACK-2',-34.6,-55.6,-34.5,-55.5),('QA-EARLY',-34.6,-55.6,-34.5,-55.5),('QA-OTHER',-34.6,-55.6,-34.5,-55.5)");
db.prepare("INSERT INTO service_settings VALUES(?,?,?,?)").run('booking_quote_breakdown:QA-OUT',JSON.stringify({outboundUyu:1000,totalUyu:1300}),'qa',0);
const backGuide=await mod.guideForBooking(env,actor,'QA-BACK');
assert.equal(backGuide.returnLinkVersion,1);
assert.equal(backGuide.returnCandidate.fareUyu,500);
assert.equal(backGuide.returnCandidate.outboundTotalUyu,1300);
assert.equal(await mod.viaReturnCandidate(env,actor,'QA-EARLY',proposal),null);
assert.equal(await mod.viaReturnCandidate(env,actor,'QA-OTHER',proposal),null);
assert.equal(await mod.viaReturnCandidate(env,{id:'another',role:'driver'},'QA-BACK',proposal),null);
const noExtras={tollCount:0,parking:false,waitMinutes:0,tollUyu:0,parkingUyu:0,waitUyu:0};
const link={outboundId:'QA-OUT',outboundRevision:0};
assert.equal((await mod.quoteBooking(env,actor,'QA-BACK',501,noExtras,link)).status,409);
assert.equal((await mod.quoteBooking(env,actor,'QA-BACK',500,noExtras,{...link,outboundRevision:7})).status,409);
const returnEnv={DB:mod.guardQuoteDB(env.DB,0)};
assert.equal((await mod.quoteBooking(returnEnv,actor,'QA-BACK',500,noExtras,link)).status,200);
assert.equal(db.prepare("SELECT status FROM bookings WHERE id='QA-BACK'").get().status,'quoted');
assert.equal(db.prepare("SELECT status FROM bookings WHERE id='QA-OUT'").get().status,'confirmed');
assert.equal(JSON.parse(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='booking_quote_breakdown:QA-BACK'").get().setting_value).returnLink.outboundId,'QA-OUT');
assert.equal(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='booking_return_used:QA-OUT'").get().setting_value,'QA-BACK');
assert.equal((await mod.quoteBooking(env,actor,'QA-BACK-2',500,noExtras,link)).status,409);
assert.equal(db.prepare("SELECT COUNT(*) AS n FROM booking_quotes WHERE booking_id='QA-BACK-2'").get().n,0);
// Another request commits the same-price ordinary quote before the linked batch starts.
// The losing request must not attach commercial metadata to the already committed quote.
db.exec("INSERT INTO bookings VALUES('QA-OUT-RACE','requested',NULL,'race@example.invalid','2026-12-22','10:00'),('QA-BACK-RACE','requested',NULL,'race@example.invalid','2026-12-22','14:00')");
db.exec("INSERT INTO booking_quotes(booking_id,driver_id,price_uyu,commission_bps) VALUES('QA-OUT-RACE','qa',1000,0); UPDATE bookings SET status='accepted' WHERE id='QA-OUT-RACE'");
db.exec("INSERT INTO booking_routes VALUES('QA-OUT-RACE',16000,1800),('QA-BACK-RACE',16000,1800)");
db.exec("INSERT INTO booking_locations VALUES('QA-OUT-RACE',-34.5,-55.5,-34.6,-55.6),('QA-BACK-RACE',-34.6,-55.6,-34.5,-55.5)");
const raceEnv={DB:{...env.DB,batch:async ss=>{
 db.exec("INSERT INTO booking_quotes(booking_id,driver_id,price_uyu,commission_bps) VALUES('QA-BACK-RACE','qa',500,0)");
 return env.DB.batch(ss);
}}};
assert.equal((await mod.quoteBooking(raceEnv,actor,'QA-BACK-RACE',500,noExtras,{outboundId:'QA-OUT-RACE',outboundRevision:0})).status,409);
assert.equal(db.prepare("SELECT COUNT(*) AS n FROM service_settings WHERE setting_key IN ('booking_quote_breakdown:QA-BACK-RACE','booking_return_used:QA-OUT-RACE','booking_return_leg:QA-BACK-RACE')").get().n,0);
assert.equal(db.prepare("SELECT price_uyu FROM booking_quotes WHERE booking_id='QA-BACK-RACE'").get().price_uyu,500);
// Referral is traced only for an actual other staff release and explicit acknowledgement.
// It is separate from the passenger fare and the existing Via commission.
db.exec("INSERT INTO bookings(id,status,price_uyu) VALUES('QA-REF','requested',NULL),('QA-NO-REF','requested',NULL)");
db.exec("INSERT INTO booking_dispatch_releases VALUES('QA-REF','qa-referrer')");
assert.equal((await mod.guideForBooking(env,actor,'QA-REF')).referralCandidate,500);
assert.equal((await mod.quoteBooking(env,actor,'QA-NO-REF',850,noExtras,null,true)).status,409);
assert.equal((await mod.quoteBooking(env,actor,'QA-REF',850,noExtras,null,true)).status,200);
const refData=(await mod.viaCommercialDetail(env,actor,'QA-REF')).breakdown;
assert.equal(refData.totalUyu,850);assert.equal(refData.referral.amountUyu,500);assert.equal(refData.referral.status,'informative_unsettled');
assert.equal((await mod.viaCommercialDetail(env,{id:'stranger',role:'driver'},'QA-REF')).status,404);
const outDetail=await mod.viaCommercialDetail(env,actor,'QA-OUT');
assert.equal(outDetail.returnTrip.id,'QA-BACK');assert.equal(outDetail.returnTrip.kind,'return');
assert.equal((await mod.viaCommercialDetail(env,actor,'QA-BACK')).returnTrip.kind,'outbound');
db.exec("UPDATE bookings SET status='cancelled' WHERE id='QA-BACK'");
assert.equal((await mod.viaCommercialDetail(env,actor,'QA-OUT')).returnTrip.status,'cancelled');
db.prepare("INSERT INTO service_settings VALUES(?,?,?,?)").run('reservation_soft_delete:QA-BACK','1','qa',0);
assert.equal((await mod.viaCommercialDetail(env,actor,'QA-OUT')).returnTrip,null);
assert.equal((await mod.viaCommercialDetail(env,actor,'QA-BACK')).status,404);
// A corrupt value must not silently turn into a default or be overwritten by an old client.
db.prepare("UPDATE service_settings SET setting_value='invalid' WHERE setting_key='via_pricing_km'").run();
await assert.rejects(load(env),/INVALID_STORED_PRICING/);
await assert.rejects(save(env,oldClient,actor),/INVALID_STORED_PRICING/);
assert.equal(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='via_pricing_km'").get().setting_value,'invalid');
console.log('EXACT_PRICING_QA_OK legacy defaults, old clients, zero extras, atomic extras audit and rollback, hidden quote and release races');
