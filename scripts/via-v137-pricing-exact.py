"""Apply only audited active pricing changes; no deployment."""
import sys,pathlib,hashlib,re,json
src=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2])
s=src.read_text()
assert hashlib.sha256(s.encode()).hexdigest()=='7f81794998bbf4814627238b5091c4f6def2b66bb63feb0022496dbd82466b7a'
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
assert tail.count('reservation_soft_delete:')==''.join(lines[121000:]).count('reservation_soft_delete:')+5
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
names=['validRateSettings22222222222222222','pricingSettings222222222222222222','savePricingSettings222222222222222222','priceGuide2','quoteBreakdown2','visibilityFor','validatedQuoteExtras','quoteBooking','releaseBooking','guideForBooking']
module='const round10=v=>Math.round(v/10)*10;\n'+var('DEFAULT_GUIDE2222222222222222222222')+'\n'+var('RATE_KEYS22222222222222222')+'\n'+'\n'.join(fn(n) for n in names)
module+='\nasync function driverPolicy(env,actor){return {canQuoteAll:true,canRelease:true,commissionBps:actor.role==="admin"?0:2500};}\n'
module+='\nfunction mayRelease2(actor,policy){return actor?.role===\"admin\"||policy.can_release===1;}\n'
module+='\nexport {'+','.join(names)+'};\n'
(out.parent/'pricing-under-test.mjs').write_text(module)
print('EXACT_PRICING_PATCH',json.dumps(counts,sort_keys=True),hashlib.sha256(out.read_bytes()).hexdigest())
