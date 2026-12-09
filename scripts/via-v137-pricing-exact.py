"""Apply only audited active pricing changes; no deployment."""
import sys,pathlib,hashlib,re,json
src=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2])
s=src.read_text()
assert hashlib.sha256(s.encode()).hexdigest()=='7f81794998bbf4814627238b5091c4f6def2b66bb63feb0022496dbd82466b7a'
# Preserve the production outer schedule-revision guard. It originally accepts
# exactly three quote bindings; the hidden-marker guard adds a fourth.
old_guard='''        if (args.length !== 3) throw Error("VIA_QUOTE_BIND_CONTRACT");
        return target.prepare(patched).bind(args[0], args[1], revision, args[2]);'''
new_guard='''        if (args.length !== 3 && args.length !== 4 && !(args.length === 6 && sql.includes("/* via_quote_trace_v137 */"))) throw Error("VIA_QUOTE_BIND_CONTRACT");
        return target.prepare(patched).bind(args[0], args[1], revision, ...args.slice(2));'''
assert s.count(old_guard)==1
s=s.replace(old_guard,new_guard)
# Protect the schedule wrapper's independent reads and write.
def patch_line(n,old,new):
 global s
 src_lines=s.splitlines(keepends=True)
 assert src_lines[n-1].count(old)==1,(n,old)
 src_lines[n-1]=src_lines[n-1].replace(old,new)
 s=''.join(src_lines)
patch_line(697,'WHERE id=? AND " + auth.sql','WHERE id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key=\'reservation_soft_delete:\'||bookings.id) AND " + auth.sql')
patch_line(701,'WHERE id=? AND " + auth.sql','WHERE id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key=\'reservation_soft_delete:\'||bookings.id) AND " + auth.sql')
patch_line(732,'WHERE id=? AND " + auth.sql','WHERE id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key=\'reservation_soft_delete:\'||bookings.id) AND " + auth.sql')
# Prevent pending mail and trip notices from claiming or reading a hidden trip.
patch_line(1381,"  await db.prepare(","  await db.prepare(\"UPDATE trip_status_mail SET state='skipped' WHERE state='pending' AND EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||trip_status_mail.booking_id)\").run(); await db.prepare(")
patch_line(1410,"} catch {","} catch (error) {")
patch_line(1411,"state = submitted ?","state = error?.message === \"VIA_HIDDEN_MAIL\" ? \"skipped\" : submitted ?")
patch_line(18778,"  await db.prepare(","  await db.prepare(\"UPDATE via_trip_notice_outbox SET state='skipped',error_code='HIDDEN' WHERE state='pending' AND EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||via_trip_notice_outbox.booking_id)\").run(); await db.prepare(")
patch_line(1384,"m.due_at<=unixepoch()","m.due_at<=unixepoch() AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||m.booking_id)")
patch_line(1392,"WHERE b.id=?","WHERE b.id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||b.id)")
patch_line(1402,"if (isSend) submitted = true;","if (isSend) { const hidden=await db.prepare(\"SELECT 1 AS hidden FROM service_settings WHERE setting_key=?\").bind(\"reservation_soft_delete:\"+event.booking_id).first(); if(hidden)throw Error(\"VIA_HIDDEN_MAIL\"); submitted = true; }")
patch_line(18776,"WHERE b.status='confirmed'","WHERE b.status='confirmed' AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||b.id)")
patch_line(18781,"AND (? IS NULL OR booking_id=?)","AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||via_trip_notice_outbox.booking_id) AND (? IS NULL OR booking_id=?)")
patch_line(18787,"WHERE b.id=?","WHERE b.id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||b.id)")
patch_line(18789,"if (valid2) outcome","if (valid2 && !await db.prepare(\"SELECT 1 AS hidden FROM service_settings WHERE setting_key=?\").bind(\"reservation_soft_delete:\"+claim.booking_id).first()) outcome")

lines=s.splitlines(keepends=True)
prefix=''.join(lines[:121000]);tail=''.join(lines[121000:]);counts={}
def replace(label,old,new):
 global tail
 assert tail.count(old)==1,(label,tail.count(old))
 tail=tail.replace(old,new);counts[label]=1
replace('defaults','  highFactorBps: 15500\n});','  highFactorBps: 15500,\n  returnFactorBps: 5000, tollUyu: 0, parkingUyu: 0, waitPerMinuteUyu: 0, referralUyu: 0\n});')
replace('keys','  highFactorBps: "via_pricing_high_bps"\n};','  highFactorBps: "via_pricing_high_bps",\n  returnFactorBps: "via_pricing_return_bps", tollUyu: "via_pricing_toll", parkingUyu: "via_pricing_parking", waitPerMinuteUyu: "via_pricing_wait_min", referralUyu: "via_pricing_referral"\n};')
replace('bounds','''    perKmUyu: [1, 500],
    perMinuteUyu: [0, 100],
    minTargetUyu: [100, 15e3],
    minFloorUyu: [100, 15e3],
    lowFactorBps: [5e3, 1e4],
    highFactorBps: [1e4, 3e4]''','''    perKmUyu: [0, 500],
    perMinuteUyu: [0, 100],
    minTargetUyu: [0, 15e3],
    minFloorUyu: [0, 15e3],
    lowFactorBps: [5e3, 1e4],
    highFactorBps: [1e4, 3e4],
    returnFactorBps: [0, 1e4], tollUyu: [0, 1e4], parkingUyu: [0, 1e4], waitPerMinuteUyu: [0, 100], referralUyu: [0, 15e3]''')
replace('invalid_saved_rates','''  return validRateSettings22222222222222222(config) ? config : { ...DEFAULT_GUIDE2222222222222222222222 };''','''  if(!validRateSettings22222222222222222(config))throw Error("INVALID_STORED_PRICING");
  return config;''')
replace('save_compat','async function savePricingSettings222222222222222222(env, config, actor) {\n','''async function savePricingSettings222222222222222222(env, config, actor) {
  const previous = await pricingSettings222222222222222222(env);
  const required = ["baseUyu","perKmUyu","perMinuteUyu","minTargetUyu","minFloorUyu","lowFactorBps","highFactorBps"];
  if (!config || typeof config !== "object" || Array.isArray(config) || !required.every(k=>Object.hasOwn(config,k)) || Object.keys(config).some(k=>!Object.hasOwn(RATE_KEYS22222222222222222,k))) return {status:400,error:"Parámetros de tarifa inválidos"};
  config = {...previous,...config};
''')
replace('guide_math','''  const suggested = round10(Math.max(
    config.minTargetUyu,
    config.baseUyu + distanceKm * config.perKmUyu + minutes * config.perMinuteUyu
  ));''','''  const base=config.baseUyu,distance=distanceKm*config.perKmUyu,time=minutes*config.perMinuteUyu;
  const raw=base+distance+time;
  const suggested=round10(Math.max(config.minTargetUyu,raw));''')
replace('guide_fields','''    basis: "orientative",
    minimum:''','''    basis: "orientative",
    base,distance,time,raw,minimumApplied:raw<config.minTargetUyu,
    minimum:''')
replace('route_rule_functions','''async function guideForBooking(env, actor, id) {''','''function viaValidRouteRules(rules) {
  if(!Array.isArray(rules)||rules.length>20)return false;
  const ids=new Set();
  const region=r=>r&&typeof r==="object"&&Object.keys(r).length===3&&Number.isFinite(r.lat)&&r.lat>=-36&&r.lat<=-30&&Number.isFinite(r.lon)&&r.lon>=-59&&r.lon<=-52&&Number.isSafeInteger(r.radiusM)&&r.radiusM>=25&&r.radiusM<=50000;
  for(const r of rules){
    if(!r||Object.keys(r).length!==8||typeof r.id!=="string"||!/^[-a-zA-Z0-9_]{1,40}$/.test(r.id)||ids.has(r.id)||typeof r.label!=="string"||r.label.trim().length<1||r.label.length>80||/[\\r\\n]/.test(r.label)||typeof r.enabled!=="boolean"||typeof r.bidirectional!=="boolean"||!region(r.origin)||!region(r.destination)||!Number.isSafeInteger(r.fareUyu)||r.fareUyu<1||r.fareUyu>10000000||!["airport","interdepartmental","other"].includes(r.kind))return false;
    ids.add(r.id);
  }
  return true;
}
function viaMatchRouteRule(rules,loc) {
  if(!loc||!viaValidRouteRules(rules))return null;
  const origin={lat:loc.origin_lat,lon:loc.origin_lng},destination={lat:loc.destination_lat,lon:loc.destination_lng};
  const valid=p=>Number.isFinite(p.lat)&&p.lat>=-36&&p.lat<=-30&&Number.isFinite(p.lon)&&p.lon>=-59&&p.lon<=-52;
  if(!valid(origin)||!valid(destination))return null;
  const inside=(p,r)=>{const rad=Math.PI/180,dlat=(r.lat-p.lat)*rad,dlon=(r.lon-p.lon)*rad;const h=Math.sin(dlat/2)**2+Math.cos(p.lat*rad)*Math.cos(r.lat*rad)*Math.sin(dlon/2)**2;return 12742000*Math.asin(Math.sqrt(Math.min(1,h)))<=r.radiusM;};
  const matches=rules.filter(r=>r.enabled&&((inside(origin,r.origin)&&inside(destination,r.destination))||(r.bidirectional&&inside(origin,r.destination)&&inside(destination,r.origin))));
  return matches.length===1?matches[0]:null;
}
async function viaLoadRouteRules(env) {
  const row=await env.DB.prepare("SELECT setting_value FROM service_settings WHERE setting_key=?").bind("via_pricing_route_rules_v137").first();
  if(!row)return {rules:[],revision:""};
  const record=JSON.parse(row.setting_value);
  if(!record||typeof record.revision!=="string"||!viaValidRouteRules(record.rules))throw Error("INVALID_ROUTE_RULES");
  return record;
}
async function viaSaveRouteRules(env,p,actor) {
  if(!p||Object.keys(p).length!==2||typeof p.revision!=="string"||p.revision.length>80||!viaValidRouteRules(p.rules))return {status:400,error:"Reglas geográficas inválidas"};
  const previous=await viaLoadRouteRules(env);
  if(previous.revision!==p.revision)return {status:409,error:"Las reglas cambiaron. Volvé a cargarlas."};
  const record={rules:p.rules,revision:crypto.randomUUID()};
  const key="via_pricing_route_rules_v137";
  const row=previous.revision===""?await env.DB.prepare("INSERT OR IGNORE INTO service_settings(setting_key,setting_value,updated_by,updated_at) VALUES(?,?,?,unixepoch())").bind(key,JSON.stringify(record),actor.id).run():await env.DB.prepare("UPDATE service_settings SET setting_value=?,updated_by=?,updated_at=unixepoch() WHERE setting_key=? AND json_extract(setting_value,'$.revision')=?").bind(JSON.stringify(record),actor.id,key,previous.revision).run();
  if(!row.success||row.meta?.changes!==1)return {status:409,error:"Las reglas cambiaron. Volvé a cargarlas."};
  return {status:200,...record};
}
async function guideForBooking(env, actor, id) {''')
replace('admin_route_rule_capability','''return send({ currency: "UYU", config: await pricingSettings222222222222222222(env), advisory: true });''','''return send({ currency: "UYU", config: await pricingSettings222222222222222222(env), advisory: true, routeRulesVersion:1 });''')
replace('special_rule_guide','''  const guide = priceGuide2(Number(route.distance_m) / 1e3, Number(route.duration_s) / 60, params);''','''  let guide = priceGuide2(Number(route.distance_m) / 1e3, Number(route.duration_s) / 60, params);
  let special=null;
  const rules=await viaLoadRouteRules(env);
  if(guide&&rules.rules.length){
    const loc=await env.DB.prepare("SELECT origin_lat,origin_lng,destination_lat,destination_lng FROM booking_locations WHERE booking_id=?").bind(id).first();
    special=viaMatchRouteRule(rules.rules,loc);
    if(special){
      const suggested=special.fareUyu;
      guide={...guide,raw:suggested,suggested,minimum:Math.min(suggested,round10(Math.max(params.minFloorUyu,suggested*params.lowFactorBps/1e4))),maximum:Math.max(suggested,round10(suggested*params.highFactorBps/1e4)),minimumApplied:false,specialRule:{id:special.id,label:special.label,kind:special.kind}};
    }
  }''')
replace('admin_route_rules','''  if (path === "/api/admin/pricing" && req.method === "GET") {''','''  if(path==="/api/admin/pricing/route-rules"&&(req.method==="GET"||req.method==="PATCH")){
    if(!await founderAuthorized())return err2("Solo el administrador fundador puede editar las reglas",403);
    if(req.method==="GET")return send(await viaLoadRouteRules(env));
    let p;
    try{p=await bodyLimit22222222222222222(req);}catch{return err2("Datos incorrectos",400);}
    const result=await viaSaveRouteRules(env,p,actor);
    if(result.error)return err2(result.error,result.status);
    await audit32222222222222222(env,actor,"pricing-route-rules","via-pricing","Reglas geográficas actualizadas");
    return send(result);
  }
  if (path === "/api/admin/pricing" && req.method === "GET") {''')
replace('guide_payload','''    guide,
    canQuote: visibility.mayQuote,
    canRelease: visibility.mayRelease,
    exampleAtSuggested: guide ? quoteBreakdown2(guide.suggested, policy.commissionBps) : null''','''    guide,
    pricingVersion:137, pricing:params, commissionBps:policy.commissionBps,
    canQuote: visibility.mayQuote && route.status==="requested",
    canRelease: visibility.mayRelease && route.status==="requested",
    exampleAtSuggested: guide && guide.suggested>0 ? quoteBreakdown2(guide.suggested, policy.commissionBps) : null''')
replace('hidden_admin','''async function visibilityFor(env, actor, bookingId, policy) {
  if (actor?.role === "admin")''','''async function visibilityFor(env, actor, bookingId, policy) {
  const hidden=await env.DB.prepare("SELECT 1 AS hidden FROM service_settings WHERE setting_key=?").bind("reservation_soft_delete:"+bookingId).first();
  if(hidden)return {visible:false,mayQuote:false,mayRelease:false};
  if (actor?.role === "admin")''')
replace('atomic_quote','''WHERE u.id=? AND u.status='approved'"
    ).bind(bookingId, amount, actor.id).run();''','''WHERE u.id=? AND u.status='approved' AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)"
    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId).run();''')
replace('atomic_release','''AND NOT EXISTS (SELECT 1 FROM driver_assignments a WHERE a.booking_id=?)"
  ).bind(bookingId, actor.id, bookingId, bookingId).run();
  return { status: 200, released: true, unchanged: insert.meta?.changes === 0 };''','''AND NOT EXISTS (SELECT 1 FROM driver_assignments a WHERE a.booking_id=?) AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)"
  ).bind(bookingId, actor.id, bookingId, bookingId, "reservation_soft_delete:"+bookingId).run();
  const stillVisible=await env.DB.prepare("SELECT 1 AS visible FROM bookings b WHERE b.id=? AND b.status='requested' AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?) AND NOT EXISTS(SELECT 1 FROM driver_assignments WHERE booking_id=b.id)").bind(bookingId,"reservation_soft_delete:"+bookingId).first();
  if(!stillVisible)return {status:409,error:"La solicitud ya no está disponible"};
  return { status: 200, released: true, unchanged: insert.meta?.changes === 0 };''')
replace('quote_extras_validator','''async function quoteBooking(env, actor, bookingId, amount) {''','''function validatedQuoteExtras(config,amount,input) {
  if(!input||typeof input!=="object"||Array.isArray(input))return null;
  const keys=["tollCount","parking","waitMinutes","tollUyu","parkingUyu","waitUyu"];
  if(Object.keys(input).length!==keys.length||!keys.every(k=>Object.hasOwn(input,k)))return null;
  const {tollCount,parking,waitMinutes}=input;
  if(!Number.isSafeInteger(tollCount)||tollCount<0||tollCount>50||typeof parking!=="boolean"||!Number.isSafeInteger(waitMinutes)||waitMinutes<0||waitMinutes>1440)return null;
  if((tollCount>0&&config.tollUyu<=0)||(parking&&config.parkingUyu<=0)||(waitMinutes>0&&config.waitPerMinuteUyu<=0))return null;
  const tollUyu=tollCount*config.tollUyu,parkingUyu=parking?config.parkingUyu:0,waitUyu=waitMinutes*config.waitPerMinuteUyu;
  if(input.tollUyu!==tollUyu||input.parkingUyu!==parkingUyu||input.waitUyu!==waitUyu)return null;
  const extraTotalUyu=tollUyu+parkingUyu+waitUyu,outboundUyu=amount-extraTotalUyu;
  if(!Number.isSafeInteger(outboundUyu)||outboundUyu<1)return null;
  return {version:1,tollCount,parking,waitMinutes,tollUyu,parkingUyu,waitUyu,extraTotalUyu,outboundUyu,totalUyu:amount};
}
async function quoteBooking(env, actor, bookingId, amount, extras=null) {''')
replace('quote_extras_validate','''  try {
    const insert = await env.DB.prepare(
      "INSERT INTO booking_quotes''','''  let breakdown=null;
  if(extras!==null){
    const config=await pricingSettings222222222222222222(env);
    breakdown=validatedQuoteExtras(config,amount,extras);
    if(!breakdown)return {status:409,error:"Los extras o las tarifas cambiaron. Revisá la cotización."};
  }
  try {
    const statement = env.DB.prepare(
      "INSERT INTO booking_quotes''')
replace('quote_extras_atomic','''    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId).run();
    const confirmed = await env.DB.prepare(''','''    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId);
    let insert;
    if(breakdown!==null){
      // Both rows are written in the same D1 batch. An aborted quote never leaves metadata.
      const meta=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_by,updated_at) SELECT ?,?,?,unixepoch() WHERE EXISTS(SELECT 1 FROM booking_quotes q JOIN bookings b ON b.id=q.booking_id JOIN staff_users u ON u.id=q.driver_id WHERE q.booking_id=? AND q.driver_id=? AND q.price_uyu=? AND b.status='quoted' AND u.status='approved') AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)")
        .bind("booking_quote_breakdown:"+bookingId,JSON.stringify(breakdown),actor.id,bookingId,actor.id,amount,"reservation_soft_delete:"+bookingId);
      const results=await env.DB.batch([statement,meta]);
      insert=results[0];
    }else insert=await statement.run();
    const confirmed = await env.DB.prepare(''')
replace('quote_extras_capability','''    pricingVersion:137, pricing:params, commissionBps:policy.commissionBps,''','''    pricingVersion:137, extrasTraceVersion:1, pricing:params, commissionBps:policy.commissionBps,''')
replace('quote_extras_route','''const outcome = await quoteBooking(env, actor, id, amount);''','''const outcome = await quoteBooking(env, actor, id, amount, body22?.quoteExtras===undefined?null:body22.quoteExtras);''')
replace('quote_extras_result','''      quotePriceUyu: amount,
      ...quoteBreakdown2(amount, policy.commissionBps)''','''      quotePriceUyu: amount,
      quoteExtras:breakdown,
      ...quoteBreakdown2(amount, policy.commissionBps)''')
replace('quote_extras_response','''            driverNetUyu: outcome.driverNetUyu
          }''','''            driverNetUyu: outcome.driverNetUyu,
            extras:outcome.quoteExtras
          }''')
replace('return_functions','''async function guideForBooking(env, actor, id) {''','''function viaReturnCandidateSQL() {
  return "SELECT a.id,a.trip_date AS date,a.trip_time AS time,a.price_uyu AS price_uyu,CASE WHEN json_valid(m.setting_value) THEN CASE WHEN json_type(m.setting_value,'$.outboundUyu')='integer' AND json_extract(m.setting_value,'$.outboundUyu') BETWEEN 1 AND a.price_uyu THEN json_extract(m.setting_value,'$.outboundUyu') ELSE a.price_uyu END ELSE a.price_uyu END AS base_uyu,COALESCE((SELECT MAX(id) FROM booking_schedule_changes WHERE booking_id=a.id),0) AS outbound_revision,COALESCE((SELECT CAST(setting_value AS INTEGER) FROM service_settings WHERE setting_key='via_pricing_return_bps'),5000) AS return_bps FROM bookings t JOIN bookings a ON a.email=t.email AND a.id<>t.id JOIN driver_assignments da ON da.booking_id=a.id JOIN booking_quotes q ON q.booking_id=a.id AND q.driver_id=da.driver_id AND q.price_uyu=a.price_uyu JOIN booking_locations tl ON tl.booking_id=t.id JOIN booking_locations al ON al.booking_id=a.id JOIN booking_routes ar ON ar.booking_id=a.id LEFT JOIN service_settings m ON m.setting_key='booking_quote_breakdown:'||a.id WHERE t.id=? AND da.driver_id=? AND t.status='requested' AND a.status IN ('accepted','confirmed','en_route','arrived','in_progress','completed') AND a.price_uyu>0 AND ABS(tl.origin_lat-al.destination_lat)<=0.0009 AND ABS(tl.origin_lng-al.destination_lng)<=0.0011 AND ABS(tl.destination_lat-al.origin_lat)<=0.0009 AND ABS(tl.destination_lng-al.origin_lng)<=0.0011 AND CAST(strftime('%s',t.trip_date||' '||t.trip_time) AS INTEGER)>=CAST(strftime('%s',a.trip_date||' '||a.trip_time) AS INTEGER)+MAX(3600,ar.duration_s)+1800 AND CAST(strftime('%s',t.trip_date||' '||t.trip_time) AS INTEGER)<=CAST(strftime('%s',a.trip_date||' '||a.trip_time) AS INTEGER)+2592000 AND NOT EXISTS(SELECT 1 FROM service_settings s WHERE s.setting_key IN ('reservation_soft_delete:'||t.id,'reservation_soft_delete:'||a.id,'booking_return_used:'||a.id,'booking_return_leg:'||a.id))";
}
async function viaReturnCandidate(env,actor,id,config) {
  if(!actor||actor.id==="master"||!Number.isSafeInteger(config.returnFactorBps)||config.returnFactorBps<=0)return null;
  const rows=await env.DB.prepare(viaReturnCandidateSQL()+" ORDER BY a.trip_date DESC,a.trip_time DESC LIMIT 2").bind(id,actor.id).all();
  if((rows.results||[]).length!==1)return null;
  const row=rows.results[0];
  const fareUyu=Math.round(row.base_uyu*config.returnFactorBps/10000);
  if(row.return_bps!==config.returnFactorBps||fareUyu<1||fareUyu>10000000)return null;
  return {outboundId:row.id,date:row.date,time:row.time,outboundTotalUyu:row.price_uyu,outboundBaseUyu:row.base_uyu,outboundRevision:row.outbound_revision,factorBps:config.returnFactorBps,fareUyu};
}
async function guideForBooking(env, actor, id) {''')
replace('return_guide','''    pricingVersion:137, extrasTraceVersion:1, pricing:params, commissionBps:policy.commissionBps,''','''    pricingVersion:137, extrasTraceVersion:1, returnLinkVersion:1, returnCandidate:visibility.mayQuote&&route.status==="requested"?await viaReturnCandidate(env,actor,id,params):null, pricing:params, commissionBps:policy.commissionBps,''')
replace('return_quote_arg','''async function quoteBooking(env, actor, bookingId, amount, extras=null) {''','''async function quoteBooking(env, actor, bookingId, amount, extras=null, returnLink=null) {''')
replace('return_quote_validate','''  try {
    const statement = env.DB.prepare(
      "INSERT INTO booking_quotes''','''  let linked=null;
  if(returnLink!==null){
    if(!breakdown||!returnLink||Object.keys(returnLink).length!==2||typeof returnLink.outboundId!=="string"||!Number.isSafeInteger(returnLink.outboundRevision))return {status:400,error:"Regreso inválido"};
    const config=await pricingSettings222222222222222222(env);
    linked=await viaReturnCandidate(env,actor,bookingId,config);
    if(!linked||linked.outboundId!==returnLink.outboundId||linked.outboundRevision!==returnLink.outboundRevision||breakdown.outboundUyu!==linked.fareUyu)return {status:409,error:"El regreso o su tarifa cambiaron. Actualizá la cotización."};
    breakdown={...breakdown,returnLink:linked};
  }
  try {
    const returnGuard=linked?" /* via_return_v137 */ AND EXISTS(SELECT 1 FROM ("+viaReturnCandidateSQL()+") eligible WHERE eligible.id=? AND eligible.price_uyu=? AND eligible.base_uyu=? AND eligible.outbound_revision=? AND eligible.return_bps=?)":"";
    const returnArgs=linked?[bookingId,actor.id,linked.outboundId,linked.outboundTotalUyu,linked.outboundBaseUyu,linked.outboundRevision,linked.factorBps]:[];
    const statement = env.DB.prepare(
      "INSERT INTO booking_quotes''')
replace('return_quote_atomic','''AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)"
    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId);''','''AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)"+returnGuard
    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId,...returnArgs);''')
replace('return_metadata','''      const results=await env.DB.batch([statement,meta]);
      insert=results[0];''','''      const batch=[statement,meta];
      if(linked){
        const sql="INSERT INTO service_settings(setting_key,setting_value,updated_by,updated_at) SELECT ?,?,?,unixepoch() WHERE EXISTS(SELECT 1 FROM booking_quotes q JOIN bookings b ON b.id=q.booking_id WHERE q.booking_id=? AND q.driver_id=? AND q.price_uyu=? AND b.status='quoted')";
        batch.push(env.DB.prepare(sql).bind("booking_return_used:"+linked.outboundId,bookingId,actor.id,bookingId,actor.id,amount));
        batch.push(env.DB.prepare(sql).bind("booking_return_leg:"+bookingId,linked.outboundId,actor.id,bookingId,actor.id,amount));
      }
      const results=await env.DB.batch(batch);
      insert=results[0];''')
replace('return_route_arg','''body22?.quoteExtras===undefined?null:body22.quoteExtras);''','''body22?.quoteExtras===undefined?null:body22.quoteExtras,body22?.returnLink===undefined?null:body22.returnLink);''')
replace('trace_atomic_nonce','''    const statement = env.DB.prepare(
      "INSERT INTO booking_quotes''','''    const traceKey="booking_quote_breakdown:"+bookingId;
    const trace=breakdown===null?null:JSON.stringify({...breakdown,traceId:crypto.randomUUID()});
    const traceGuard=trace===null?"":" /* via_quote_trace_v137 */ AND EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?)";
    const statement = env.DB.prepare(
      "INSERT INTO booking_quotes''')
replace('trace_quote_guard','''"+returnGuard
    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId,...returnArgs);''','''"+traceGuard
    ).bind(bookingId, amount, actor.id, "reservation_soft_delete:"+bookingId,...(trace===null?[]:[traceKey,trace]));''')
replace('trace_first_batch','''      // Both rows are written in the same D1 batch. An aborted quote never leaves metadata.
      const meta=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_by,updated_at) SELECT ?,?,?,unixepoch() WHERE EXISTS(SELECT 1 FROM booking_quotes q JOIN bookings b ON b.id=q.booking_id JOIN staff_users u ON u.id=q.driver_id WHERE q.booking_id=? AND q.driver_id=? AND q.price_uyu=? AND b.status='quoted' AND u.status='approved') AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)")
        .bind("booking_quote_breakdown:"+bookingId,JSON.stringify(breakdown),actor.id,bookingId,actor.id,amount,"reservation_soft_delete:"+bookingId);
      const batch=[statement,meta];''','''      // Reserve the unique trace only for a still-requested eligible booking.
      // In the same D1 transaction the quote must match this exact new trace.
      const meta=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_by,updated_at) SELECT ?,?,?,unixepoch() WHERE EXISTS(SELECT 1 FROM bookings WHERE id=? AND status='requested') AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)"+returnGuard)
        .bind(traceKey,trace,actor.id,bookingId,"reservation_soft_delete:"+bookingId,...returnArgs);
      // If a newly reserved trace has no matching quote, deliberately violate its
      // unique key, rolling back the entire batch rather than leaving metadata.
      const verify=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_by,updated_at) SELECT ?,?,?,unixepoch() WHERE EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?) AND NOT EXISTS(SELECT 1 FROM booking_quotes q JOIN bookings b ON b.id=q.booking_id WHERE q.booking_id=? AND q.driver_id=? AND q.price_uyu=? AND b.status='quoted')")
        .bind(traceKey,"abort",actor.id,traceKey,trace,bookingId,actor.id,amount);
      const batch=[meta,statement,verify];''')
replace('trace_return_links','''AND q.price_uyu=? AND b.status='quoted')";
        batch.push(env.DB.prepare(sql).bind("booking_return_used:"+linked.outboundId,bookingId,actor.id,bookingId,actor.id,amount));
        batch.push(env.DB.prepare(sql).bind("booking_return_leg:"+bookingId,linked.outboundId,actor.id,bookingId,actor.id,amount));''','''AND q.price_uyu=? AND b.status='quoted') AND EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?)";
        batch.push(env.DB.prepare(sql).bind("booking_return_used:"+linked.outboundId,bookingId,actor.id,bookingId,actor.id,amount,traceKey,trace));
        batch.push(env.DB.prepare(sql).bind("booking_return_leg:"+bookingId,linked.outboundId,actor.id,bookingId,actor.id,amount,traceKey,trace));''')
replace('trace_result_index','''      insert=results[0];
    }else insert=await statement.run();''','''      insert=results[1];
    }else insert=await statement.run();''')
replace('trace_insert_required','''    if (!insert.success || !confirmed || confirmed.driver_id !== actor.id''','''    if (!insert.success || !(insert.meta?.changes>0) || !confirmed || confirmed.driver_id !== actor.id''')
replace('referral_and_detail_functions','''function viaReturnCandidateSQL() {''','''async function viaReferralCandidate(env,actor,id,config) {
  if(!actor||actor.id==="master"||!Number.isSafeInteger(config.referralUyu)||config.referralUyu<=0)return null;
  const row=await env.DB.prepare("SELECT released_by FROM booking_dispatch_releases WHERE booking_id=? AND released_by<>? AND released_by<>'master'").bind(id,actor.id).first();
  if(!row||!row.released_by)return null;
  return {amountUyu:config.referralUyu,source:"dispatch_release",releasedBy:row.released_by,status:"informative_unsettled"};
}
async function viaCommercialDetail(env,actor,id) {
  const row=await env.DB.prepare("SELECT b.id,b.status,a.driver_id,s.setting_value FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN service_settings s ON s.setting_key='booking_quote_breakdown:'||b.id WHERE b.id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||b.id)").bind(id).first();
  if(!row||(actor.role!=="admin"&&row.driver_id!==actor.id))return {status:404,error:"Traslado no disponible"};
  let breakdown=null;
  if(row.setting_value){
    const raw=JSON.parse(row.setting_value);
    if(raw&&raw.version===1)breakdown={tollCount:raw.tollCount,parking:raw.parking,waitMinutes:raw.waitMinutes,tollUyu:raw.tollUyu,parkingUyu:raw.parkingUyu,waitUyu:raw.waitUyu,extraTotalUyu:raw.extraTotalUyu,outboundUyu:raw.outboundUyu,totalUyu:raw.totalUyu,referral:raw.referral?{amountUyu:raw.referral.amountUyu,status:raw.referral.status}:null};
  }
  const pair=await env.DB.prepare("SELECT setting_key,setting_value FROM service_settings WHERE setting_key IN (?,?)").bind("booking_return_used:"+id,"booking_return_leg:"+id).first();
  let returnTrip=null;
  if(pair?.setting_value){
    const counterpart=await env.DB.prepare("SELECT b.id,b.status,b.trip_date AS date,b.trip_time AS time,b.price_uyu AS price,a.driver_id FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||b.id)").bind(pair.setting_value).first();
    if(counterpart&&(actor.role==="admin"||counterpart.driver_id===actor.id))returnTrip={kind:pair.setting_key.startsWith("booking_return_used:")?"return":"outbound",id:counterpart.id,status:counterpart.status,date:counterpart.date,time:counterpart.time,price:counterpart.price};
  }
  return {status:200,breakdown,returnTrip};
}
function viaReturnCandidateSQL() {''')
replace('referral_quote_arg','''async function quoteBooking(env, actor, bookingId, amount, extras=null, returnLink=null) {''','''async function quoteBooking(env, actor, bookingId, amount, extras=null, returnLink=null, referralAcknowledged=false) {''')
replace('referral_quote_validation','''  let linked=null;
  if(returnLink!==null){''','''  let referral=null;
  if(referralAcknowledged!==false){
    if(referralAcknowledged!==true||!breakdown)return {status:400,error:"Derivación inválida"};
    referral=await viaReferralCandidate(env,actor,bookingId,await pricingSettings222222222222222222(env));
    if(!referral)return {status:409,error:"La derivación no está disponible"};
    breakdown={...breakdown,referral};
  }
  let linked=null;
  if(returnLink!==null){''')
replace('referral_atomic_guard','''    const traceKey="booking_quote_breakdown:"+bookingId;''','''    const referralGuard=referral?" AND EXISTS(SELECT 1 FROM booking_dispatch_releases WHERE booking_id=? AND released_by=?) AND COALESCE((SELECT CAST(setting_value AS INTEGER) FROM service_settings WHERE setting_key='via_pricing_referral'),0)=?":"";
    const referralArgs=referral?[bookingId,referral.releasedBy,referral.amountUyu]:[];
    const traceKey="booking_quote_breakdown:"+bookingId;''')
replace('referral_atomic_trace','''"+returnGuard)
        .bind(traceKey,trace,actor.id,bookingId,"reservation_soft_delete:"+bookingId,...returnArgs);''','''"+returnGuard+referralGuard)
        .bind(traceKey,trace,actor.id,bookingId,"reservation_soft_delete:"+bookingId,...returnArgs,...referralArgs);''')
replace('referral_guide','''returnLinkVersion:1, returnCandidate:visibility.mayQuote&&route.status==="requested"?await viaReturnCandidate(env,actor,id,params):null, pricing:params,''','''returnLinkVersion:1, returnCandidate:visibility.mayQuote&&route.status==="requested"?await viaReturnCandidate(env,actor,id,params):null, referralCandidate:visibility.mayQuote&&route.status==="requested"?((await viaReferralCandidate(env,actor,id,params))?.amountUyu??null):null, pricing:params,''')
replace('referral_request','''body22?.returnLink===undefined?null:body22.returnLink);''','''body22?.returnLink===undefined?null:body22.returnLink,body22?.referralAcknowledged===undefined?false:body22.referralAcknowledged);''')
replace('commercial_detail_route',r'''    const guideMatch = path.match(/^\/api\/operator\/requests\/([A-Z0-9-]+)\/price-guide$/);''',r'''    const commercialDetailMatch=path.match(/^\/api\/operator\/requests\/([A-Z0-9-]+)\/quote-breakdown$/);
    if(commercialDetailMatch&&req.method==="GET"){
      const actor=await authorized(req,env);
      if(!actor)return err2("Acceso no autorizado",401);
      const result=await viaCommercialDetail(env,actor,commercialDetailMatch[1]);
      return result.error?err2(result.error,result.status):send(result);
    }
    const guideMatch = path.match(/^\/api\/operator\/requests\/([A-Z0-9-]+)\/price-guide$/);''')
replace('hidden_transition','''WHERE id=? AND status=?${viaOperationalForward(from,to,actor)?' AND ('+viaWindowFor(to)+')':''} RETURNING id,status''','''WHERE id=? AND status=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||bookings.id)${viaOperationalForward(from,to,actor)?' AND ('+viaWindowFor(to)+')':''} RETURNING id,status''')
replace('hidden_admin_atomic','''AND price_uyu IS ? AND trip_date=? AND trip_time=?";''','''AND price_uyu IS ? AND trip_date=? AND trip_time=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||bookings.id)";''')
replace('hidden_assignment_insert','''AND EXISTS(SELECT 1 FROM bookings WHERE id=? AND status IN ('requested','quoted','accepted','confirmed')) AND EXISTS(SELECT 1 FROM staff_users''','''AND EXISTS(SELECT 1 FROM bookings WHERE id=? AND status IN ('requested','quoted','accepted','confirmed') AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||bookings.id)) AND EXISTS(SELECT 1 FROM staff_users''')
replace('hidden_assignment_remove','''DELETE FROM driver_assignments WHERE booking_id=? AND driver_id=?").bind(assign2[1], previous).run();''','''DELETE FROM driver_assignments WHERE booking_id=? AND driver_id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||driver_assignments.booking_id)").bind(assign2[1], previous).run();''')
replace('hidden_route_lookup','''SELECT id,origin,destination FROM bookings WHERE id=?").bind(id).first();''','''SELECT id,origin,destination FROM bookings WHERE id=? AND NOT EXISTS(SELECT 1 FROM service_settings h WHERE h.setting_key='reservation_soft_delete:'||bookings.id)").bind(id).first();''')
assert tail.count('reservation_soft_delete:')==''.join(lines[121000:]).count('reservation_soft_delete:')+14
out.write_text(prefix+tail)
# Extract exact patched functions for isolated SQL tests; exclude bundler metadata.
def fn(name):
 m=re.search(r'^(?:async )?function '+re.escape(name)+r'\([^\n]*\) \{[\s\S]*?^\}',tail,re.M)
 assert m,name
 return m.group()
def var(name):
 m=re.search(r'^var '+re.escape(name)+r' = [\s\S]*?^\}\)?;',tail,re.M)
 assert m,name
 return m.group()
names=['validRateSettings22222222222222222','pricingSettings222222222222222222','savePricingSettings222222222222222222','priceGuide2','quoteBreakdown2','visibilityFor','validatedQuoteExtras','quoteBooking','releaseBooking','viaValidRouteRules','viaMatchRouteRule','viaLoadRouteRules','viaSaveRouteRules','viaReferralCandidate','viaCommercialDetail','viaReturnCandidateSQL','viaReturnCandidate','guideForBooking']
guard=re.search(r'^function guardQuoteDB\([^\n]*\) \{[\s\S]*?^\}',prefix,re.M).group()
module='const round10=v=>Math.round(v/10)*10;\n'+var('DEFAULT_GUIDE2222222222222222222222')+'\n'+var('RATE_KEYS22222222222222222')+'\n'+'\n'.join(fn(n) for n in names)
module+='\nasync function driverPolicy(env,actor){return {canQuoteAll:true,canRelease:true,commissionBps:actor.role==="admin"?0:2500};}\n'
module+='\nfunction mayRelease2(actor,policy){return actor?.role===\"admin\"||policy.can_release===1;}\n'
mail=re.search(r'^async function drainBookingMail\([^\n]*\) \{[\s\S]*?^\}',prefix,re.M).group()
module+='\n'+guard+'\n'+mail+'\nexport {'+','.join(names+['guardQuoteDB','drainBookingMail'])+'};\n'
(out.parent/'pricing-under-test.mjs').write_text(module)
print('EXACT_PRICING_PATCH',json.dumps(counts,sort_keys=True),hashlib.sha256(out.read_bytes()).hexdigest())
