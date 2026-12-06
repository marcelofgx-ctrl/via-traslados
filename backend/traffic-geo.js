// Candidate: founder-only observed web-country inventory. WAF writes require separately
// provisioned scoped credentials and two verified, dedicated rules. No default restrictions.
const prefix='/api/admin/traffic/geo';
const iso=/^[A-Z]{2}$/;
const refBlock='via_geo_block_v1',refChallenge='via_geo_challenge_v1';
const host='http.host in {"viatraslados.com" "www.viatraslados.com"}';
export function expression(countries){
 const codes=[...new Set(countries)].sort();
 if(codes.some(x=>!iso.test(x)||x==='XX'||x==='UY'))throw Error('invalid_country');
 return codes.length?host+' and ip.src.country in {'+codes.map(x=>'"'+x+'"').join(' ')+'}':host+' and false';
}
function parseRule(rule,action){
 if(!rule||rule.action!==action||typeof rule.enabled!=='boolean')throw Error('rule_mismatch');
 if(rule.expression===expression([]))return [];
 const p=host+' and ip.src.country in {';
 if(!rule.expression.startsWith(p)||!rule.expression.endsWith('}'))throw Error('rule_mismatch');
 const codes=rule.expression.slice(p.length,-1).split(' ').map(x=>x.replace(/^"|"$/g,''));
 if(expression(codes)!==rule.expression||!rule.enabled)throw Error('rule_mismatch');
 return codes;
}
async function cloud(env,fetcher,path,opts={}){
 if(!env.VIA_GEO_WAF_TOKEN||!env.VIA_GEO_ZONE_ID)throw Error('not_configured');
 const resp=await fetcher('https://api.cloudflare.com/client/v4/zones/'+encodeURIComponent(env.VIA_GEO_ZONE_ID)+path,{...opts,headers:{Authorization:'Bearer '+env.VIA_GEO_WAF_TOKEN,'Content-Type':'application/json'},signal:AbortSignal.timeout(8000)});
 if(!resp.ok)throw Error('cloudflare_denied');
 const j=await resp.json();if(j.success!==true||!j.result)throw Error('cloudflare_error');return j.result;
}
export async function readRules(env,fetcher){
 const set=await cloud(env,fetcher,'/rulesets/phases/http_request_firewall_custom/entrypoint');
 if(!Array.isArray(set.rules))throw Error('rule_mismatch');
 const blocks=set.rules.filter(r=>r.ref===refBlock),challenges=set.rules.filter(r=>r.ref===refChallenge);
 if(blocks.length!==1||challenges.length!==1)throw Error('rules_not_provisioned');
 const block=parseRule(blocks[0],'block'),review=parseRule(challenges[0],'managed_challenge');
 if(block.some(c=>review.includes(c)))throw Error('rule_overlap');
 return {set,block,review,bRule:blocks[0],cRule:challenges[0]};
}
async function revision(rules){
 const value=JSON.stringify([rules.set.id,rules.set.version??null,rules.bRule.id,rules.bRule.expression,rules.bRule.version??null,rules.cRule.id,rules.cRule.expression,rules.cRule.version??null]);
 const bytes=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(value));return [...new Uint8Array(bytes)].map(x=>x.toString(16).padStart(2,'0')).join('');
}
async function patchRule(env,fetcher,set,rule,codes){
 const body={action:rule.action,expression:expression(codes),enabled:true,ref:rule.ref,description:rule.description||'Via Traslados: política geográfica'};
 await cloud(env,fetcher,'/rulesets/'+encodeURIComponent(set.id)+'/rules/'+encodeURIComponent(rule.id),{method:'PATCH',body:JSON.stringify(body)});
}
const writeAllowed=env=>env.VIA_GEO_WAF_WRITE_ENABLED==='true'&&!!env.DB;
async function applyPolicy(req,env,range,send,err,actor,fetcher,now){
 if(!writeAllowed(env))return err('Cambios WAF no habilitados',503);
 let p;try{const raw=await req.text();if(raw.length>1200)throw Error();p=JSON.parse(raw)}catch{return err('Datos inválidos',400)}
 if(!p||!iso.test(p.country||'')||['UY','XX'].includes(p.country)||!['allow','review','block'].includes(p.policy)||!(/^[a-f0-9]{64}$/.test(p.expectedRevision||''))||p.confirmed!==true)return err('Cambio geográfico inválido',400);
 const db=env.DB,lock='via_geo_waf_lock_v1',op=crypto.randomUUID();
 // Serialize app writes. The lease expires after a crashed request, but not during normal bounded calls.
 const acquired=await db.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES(?,?,unixepoch(),?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by WHERE service_settings.updated_at<unixepoch()-120").bind(lock,op,actor.id).run();
 if(acquired.meta?.changes!==1)return err('Hay otro cambio geográfico en ejecución',409);
 let attempted=false;
 try{
  const rules=await readRules(env,fetcher);
  if(await revision(rules)!==p.expectedRevision)return err('Las reglas cambiaron; actualizá el dashboard',409);
  const inventory=await geoInventory(env,range,now);
  if(!inventory.items.some(x=>x.country===p.country)&&!rules.block.includes(p.country)&&!rules.review.includes(p.country))return err('País no disponible',400);
  const old=state(rules,p.country);
  if(old===p.policy)return send({ok:true,policy:old,revision:await revision(rules)});
  const block=rules.block.filter(x=>x!==p.country),review=rules.review.filter(x=>x!==p.country);
  if(p.policy==='block')block.push(p.country);
  if(p.policy==='review')review.push(p.country);
  await db.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES(?,'geo-policy-attempt',?,?)").bind(actor.id,p.country,JSON.stringify({operation:op,from:old,to:p.policy})).run();
  attempted=true;
  // Add the new restriction before removing the old one; never temporarily allow.
  const changes=[{rule:rules.bRule,codes:block,add:p.policy==='block'},{rule:rules.cRule,codes:review,add:p.policy==='review'}].filter(x=>x.rule.expression!==expression(x.codes)).sort((a,b)=>Number(b.add)-Number(a.add));
  for(const c of changes)await patchRule(env,fetcher,rules.set,c.rule,c.codes);
  const after=await readRules(env,fetcher);
  if(expression(after.block)!==expression(block)||expression(after.review)!==expression(review))throw Error('verify_failed');
  await db.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES(?,'geo-policy-verified',?,?)").bind(actor.id,p.country,JSON.stringify({operation:op,from:old,to:p.policy})).run();
  return send({ok:true,policy:p.policy,revision:await revision(after)});
 }catch{
  if(attempted){try{await db.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES(?,'geo-policy-unverified',?,?)").bind(actor.id,p.country,JSON.stringify({operation:op})).run();}catch{}}
  return err('No se pudo confirmar el estado WAF; actualizá y revisá Cloudflare antes de repetir',503);
 }finally{
  // Release only this request's lease, never another request's lock.
  try{await db.prepare("UPDATE service_settings SET updated_at=0 WHERE setting_key=? AND setting_value=?").bind(lock,op).run();}catch{}
 }
}
const state=(rules,c)=>!rules?'unknown':rules.block.includes(c)?'block':rules.review.includes(c)?'review':'allow';
export async function geoInventory(env,range,now){
 const db=env.TRAFFIC_DB;if(!db||env.VIA_TRAFFIC_CAPTURE!=='true')return {state:'not_collected',items:[]};
 const meta=await db.prepare("SELECT value FROM traffic_meta WHERE key='capture_since'").first();
 if(!meta?.value)return {state:'not_collected',items:[]};
 const start=Math.max(Number(meta.value),Math.floor(Date.parse(range.from)/1000),Math.floor(now/1000)-7*86400),to=Math.floor(Date.parse(range.to)/1000);
 const result=await db.prepare("SELECT country,COUNT(*) accesses,COUNT(DISTINCT ip_key) uniqueIps,MAX(ts) lastSeen,SUM(status=403) errors403,SUM(status=404) errors404,SUM(status=429) errors429 FROM traffic_events WHERE source='web' AND ts BETWEEN ? AND ? GROUP BY country ORDER BY accesses DESC,country").bind(start,to).all();
 return {state:'available',partial:true,source:'observed_web_events',items:(result.results||[]).filter(r=>iso.test(r.country))};
}
export async function geoRoutes(req,env,path,range,send,err,authorized,{actor,fetcher=fetch,now=Date.now()}={}){
 if(path!==prefix)return null;
 if(!authorized||!actor?.id)return err('No disponible',403);
 if(req.method==='PATCH')return applyPolicy(req,env,range,send,err,actor,fetcher,now);
 if(req.method!=='GET')return err('Método inválido',405);
 const data=await geoInventory(env,range,now);let rules=null,policyState='unavailable';
 try{rules=await readRules(env,fetcher);policyState='verified';}catch{}
 const observed=new Map(data.items.map(r=>[r.country,r]));
 const codes=new Set([...observed.keys(),...(rules?.block||[]),...(rules?.review||[])]);
 const items=[...codes].map(country=>({...observed.get(country),country,accesses:observed.get(country)?.accesses??0,observed:observed.has(country),policy:state(rules,country)}));
 return send({...data,items,policyState,writeEnabled:!!rules&&writeAllowed(env),revision:rules?await revision(rules):null,range,updatedAt:new Date(now).toISOString()});
}
