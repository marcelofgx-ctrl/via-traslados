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
assert tail.count('reservation_soft_delete:')==''.join(lines[121000:]).count('reservation_soft_delete:')+2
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
names=['validRateSettings22222222222222222','pricingSettings222222222222222222','savePricingSettings222222222222222222','priceGuide2','quoteBreakdown2','visibilityFor','quoteBooking','guideForBooking']
module='const round10=v=>Math.round(v/10)*10;\n'+var('DEFAULT_GUIDE2222222222222222222222')+'\n'+var('RATE_KEYS22222222222222222')+'\n'+'\n'.join(fn(n) for n in names)
module+='\nasync function driverPolicy(env,actor){return {canQuoteAll:true,canRelease:true,commissionBps:actor.role==="admin"?0:2500};}\n'
module+='\nexport {'+','.join(names)+'};\n'
(out.parent/'pricing-under-test.mjs').write_text(module)
print('EXACT_PRICING_PATCH',json.dumps(counts,sort_keys=True),hashlib.sha256(out.read_bytes()).hexdigest())
