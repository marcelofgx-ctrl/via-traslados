// Founder-only geo policy, with dedicated Cloudflare WAF rule references.
// Never replace the zone ruleset or skip unrelated security controls.
const host='(http.host in {"viatraslados.com" "www.viatraslados.com"})';
const iso=new Set(('AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW').split(' '));
const valid=c=>iso.has(c);
const specs=[{ref:'via_geo_block_v1',action:'block'},{ref:'via_geo_challenge_v1',action:'managed_challenge'}];
export function geoExpression(countries){return host+' and ip.src.country in {'+(countries.length?[...countries].sort().map(c=>'"'+c+'"').join(' '):'"XX"')+'}';}
function parseRule(rule,spec){
 if(!rule||rule.ref!==spec.ref||rule.action!==spec.action||typeof rule.enabled!=='boolean'||!/^[a-f0-9]{32}$/i.test(rule.id||''))throw Error('rule_contract');
 const prefix=host+' and ip.src.country in {';
 if(!rule.expression.startsWith(prefix)||!rule.expression.endsWith('}'))throw Error('rule_contract');
 const raw=rule.expression.slice(prefix.length,-1),codes=raw.split(' ').map(x=>x.slice(1,-1));
 if(raw!==codes.map(c=>'"'+c+'"').join(' ')||codes.some(c=>!valid(c)&&c!=='XX')||new Set(codes).size!==codes.length||codes.includes('UY')||codes.includes('XX')&&(codes.length!==1||rule.enabled)||!rule.enabled&&raw!=='"XX"')throw Error('rule_contract');
 return {...rule,countries:rule.enabled?codes:[]};
}
function configured(env){return /^[a-f0-9]{32}$/i.test(env.VIA_GEO_ZONE_ID||'')&&!!env.VIA_GEO_WAF_TOKEN;}
async function cf(env,fetcher,path='',method='GET',body){
 const res=await fetcher('https://api.cloudflare.com/client/v4/zones/'+env.VIA_GEO_ZONE_ID+'/rulesets'+path,{method,headers:{Authorization:'Bearer '+env.VIA_GEO_WAF_TOKEN,'Content-Type':'application/json'},...(body?{body:JSON.stringify(body)}:{}),signal:AbortSignal.timeout(10000)});
 if(!res.ok)throw Error('waf_unavailable');const j=await res.json();if(!j.success)throw Error('waf_unavailable');return j.result;
}
async function read(env,fetcher){
 const set=await cf(env,fetcher,'/phases/http_request_firewall_custom/entrypoint');
 if(!/^[a-f0-9]{32}$/i.test(set?.id||'')||!Array.isArray(set.rules))throw Error('rule_contract');
 const rules=specs.map(s=>{const matches=set.rules.filter(r=>r.ref===s.ref);if(matches.length!==1)throw Error('rule_contract');return parseRule(matches[0],s);});
 if(rules[0].countries.some(c=>rules[1].countries.includes(c)))throw Error('overlapping_policy');
 return {id:set.id,version:String(set.version||''),rules};
}
function policy(state,cc){return state.rules[0].countries.includes(cc)?'block':state.rules[1].countries.includes(cc)?'challenge':'allow';}
const statePayload=s=>({state:'available',revision:s.version,blocked:s.rules[0].countries,challenged:s.rules[1].countries,scope:'public_web_only'});
export async function geoRoutes(req,env,path,range,send,err,actor,fetcher=fetch){
 if(!actor?.id)return err('No disponible',403);
 if(path==='/api/admin/traffic/geo'&&req.method==='GET'){
  let items=null,coverage=null;
  try{if(env.TRAFFIC_DB&&env.VIA_TRAFFIC_CAPTURE==='true'){
   const meta=await env.TRAFFIC_DB.prepare("SELECT value FROM traffic_meta WHERE key='capture_since'").first();
   if(meta?.value){const to=Math.floor(Date.parse(range.to)/1000),from=Math.max(Math.floor(Date.parse(range.from)/1000),to-7*86400,Number(meta.value));
    const q=await env.TRAFFIC_DB.prepare("SELECT country,COUNT(*) requests,COUNT(DISTINCT ip_key) uniqueIps,MAX(ts) lastSeen,SUM(status=404) errors404,SUM(status=429) errors429 FROM traffic_events WHERE source='web' AND ts BETWEEN ? AND ? GROUP BY country ORDER BY requests DESC,country").bind(from,to).all();
    items=q.results||[];coverage={from,to,partial:from>Math.floor(Date.parse(range.from)/1000),scope:'selected_web_requests'};
   }
  }}catch{}
  let controls={state:'not_configured'};if(configured(env))try{controls=statePayload(await read(env,fetcher));}catch{controls={state:'unavailable'};}
  return send({items,coverage,controls});
 }
 if(path!=='/api/admin/traffic/geo'||req.method!=='PATCH')return err('No disponible',405);
 if(!configured(env)||!env.DB)return err('Control WAF no configurado',503);
 let p;try{const raw=await req.text();if(raw.length>1000)throw Error();p=JSON.parse(raw);}catch{return err('Datos inválidos',400);}
 if(!valid(p?.country)||p.country==='UY'||!['allow','challenge','block'].includes(p.action)||typeof p.revision!=='string'||p.revision.length>80||p.confirm!==true)return err('Política inválida o país protegido',400);
 // Serialize app writes with a short database lease. Do not edit rules modified externally.
 const key='geo_waf_write_lock_v1',owner=crypto.randomUUID();
 const lease=await env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES(?,?,unixepoch(),?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by WHERE service_settings.updated_at<unixepoch()-120").bind(key,owner,actor.id).run();
 if(lease.meta.changes!==1)return err('Hay otro cambio en curso',409);
 try{
  const before=await read(env,fetcher);if(before.version!==p.revision)return err('La política cambió; actualizá',409);
  const old=policy(before,p.country);if(old===p.action)return send({ok:true,controls:statePayload(before)});
  // Two-rule transition: set new restriction first, then remove old policy; avoid a permissive gap. If a write fails,
  // the UI must reload actual WAF state; never present an unverified action as applied.
  const updates=before.rules.map((rule,i)=>({rule,countries:[...rule.countries.filter(c=>c!==p.country),...(p.action===(i===0?'block':'challenge')?[p.country]:[])]})).filter(x=>geoExpression(x.countries)!==x.rule.expression);
  updates.sort((a,b)=>Number(b.countries.includes(p.country))-Number(a.countries.includes(p.country)));
  for(const x of updates){
   await cf(env,fetcher,'/'+before.id+'/rules/'+x.rule.id,'PATCH',{expression:geoExpression(x.countries),action:x.rule.action,ref:x.rule.ref,description:x.rule.description||x.rule.ref,enabled:x.countries.length>0});
  }
  const after=await read(env,fetcher);
  if(policy(after,p.country)!==p.action||after.rules.some((r,i)=>r.countries.some(c=>c!==p.country&&!before.rules[i].countries.includes(c))||before.rules[i].countries.some(c=>c!==p.country&&!r.countries.includes(c))))throw Error('verification_failed');
  await env.DB.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES(?,'geo-policy',?,?)").bind(actor.id,p.country,JSON.stringify({from:old,to:p.action,revision:after.version})).run();
  return send({ok:true,controls:statePayload(after)});
 }catch{return err('Resultado no confirmado; consultá nuevamente Cloudflare',503);}
 finally{await env.DB.prepare("UPDATE service_settings SET updated_at=0 WHERE setting_key=? AND setting_value=?").bind(key,owner).run().catch(()=>{});}
}
