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
 if(req.method!=='GET')return err('Cambios geográficos aún no habilitados',503);
 const data=await geoInventory(env,range,now);let rules=null,policyState='unavailable';
 try{rules=await readRules(env,fetcher);policyState='verified';}catch{}
 const observed=new Map(data.items.map(r=>[r.country,r]));
 const codes=new Set([...observed.keys(),...(rules?.block||[]),...(rules?.review||[])]);
 const items=[...codes].map(country=>({...observed.get(country),country,accesses:observed.get(country)?.accesses??0,observed:observed.has(country),policy:state(rules,country)}));
 return send({...data,items,policyState,writeEnabled:false,range,updatedAt:new Date(now).toISOString()});
}
