// Selected requests only. No credentials, query strings, bodies, raw user agents or passenger identifiers.
const enc=new TextEncoder(), dec=new TextDecoder();
const b64=b=>btoa(String.fromCharCode(...new Uint8Array(b)));
const bytes=s=>Uint8Array.from(atob(s),c=>c.charCodeAt(0));
const hex=b=>Array.from(new Uint8Array(b),x=>x.toString(16).padStart(2,'0')).join('');
const day=86400, retention=7*day;
export function classifyTraffic(req,res,source){
 const u=new URL(req.url),p=u.pathname,method=req.method,status=res.status;
 if(source!=='web'&&source!=='api')return null;
 if(source==='web'&&u.hostname!=='viatraslados.com'&&u.hostname!=='www.viatraslados.com')return null;
 if(source==='api'&&u.hostname!=='via-traslados-api.marcelof-gx.workers.dev')return null;
 if(!['GET','POST','PATCH','HEAD','OPTIONS','PUT','DELETE'].includes(method)||method==='OPTIONS'||method==='HEAD')return null;
 if(/^\/(api\/admin(?:\/|$)|api\/operator(?:\/|$)|api\/staff(?:\/|$)|api\/app(?:\/|$)|oauth(?:\/|$)|cdn-cgi(?:\/|$))/.test(p))return null;
 if(/\.(?:js|css|png|jpe?g|webp|svg|ico|woff2?|map|avif|gif|json|webmanifest)$/i.test(p))return null;
 const signal=source==='web'&&method==='POST'&&p==='/api/via-traffic-view'&&status===204&&['inicio','mis_reservas','reserva'].includes(req.headers.get('X-Via-Page'));
 const page=signal||source==='web'&&method==='GET'&&['/','/index.html','/mis-reservas','/mis-reservas.html','/reserva','/reserva.html'].includes(p)&&status>=200&&status<300;
 const error=[401,403,404,429].includes(status)||status>=500;
 if(!page&&!error)return null;
 // Only categorical route names: no user supplied paths or identifiers.
 const route=signal?req.headers.get('X-Via-Page'):page?(p==='/'||p==='/index.html'?'inicio':(p==='/mis-reservas.html'||p==='/mis-reservas')?'mis_reservas':'reserva'):p.startsWith('/api/auth/')?'autenticacion':p.startsWith('/api/')?'api_otra':'ruta_otra';
 const ip=req.headers.get('CF-Connecting-IP')||'';
 if(!/^(?:[0-9]{1,3}\.){3}[0-9]{1,3}$|^[0-9a-f:]{2,45}$/i.test(ip))return null;
 const country=/^[A-Z]{2}$/.test(req.cf?.country||'')?req.cf.country:'XX';
 return {ip:ip.toLowerCase(),country,route,method,status,kind:page?'page':'error',source};
}
async function keys(env){
 const h=bytes(env.VIA_TRAFFIC_HMAC_KEY||''),a=bytes(env.VIA_TRAFFIC_AES_KEY||'');
 if(h.length!==32||a.length!==32)throw Error('key configuration');
 return {h:await crypto.subtle.importKey('raw',h,{name:'HMAC',hash:'SHA-256'},false,['sign']),a:await crypto.subtle.importKey('raw',a,{name:'AES-GCM'},false,['encrypt','decrypt'])};
}
export async function protectIp(ip,env){
 const k=await keys(env),id=hex(await crypto.subtle.sign('HMAC',k.h,enc.encode(ip))),iv=crypto.getRandomValues(new Uint8Array(12));
 const cipher=await crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:enc.encode(id)},k.a,enc.encode(ip));
 return {id,cipher:b64(iv)+'.'+b64(cipher)};
}
async function reveal(row,env){
 const k=await keys(env),[iv,cipher]=row.ip_cipher.split('.');
 return dec.decode(await crypto.subtle.decrypt({name:'AES-GCM',iv:bytes(iv),additionalData:enc.encode(row.ip_key)},k.a,bytes(cipher)));
}
export async function recordTraffic(req,res,env,source,now=Math.floor(Date.now()/1000)){
 if(env.VIA_TRAFFIC_CAPTURE!=='true'||!env.TRAFFIC_DB||!env.TRAFFIC_BUDGET||!env.VIA_TRAFFIC_HMAC_KEY||!env.VIA_TRAFFIC_AES_KEY)return;
 try{
 const e=classifyTraffic(req,res,source);if(!e)return;
 // Local approximate prefilter + atomic global accepted-event cap in dedicated schema.
 // Rejected attempts still consume reads/invocations; never treat this as a full account quota guarantee.
 const budget=await env.TRAFFIC_BUDGET.limit({key:'via-telemetry'});if(!budget.success)return;
 const p=await protectIp(e.ip,env);
 await env.TRAFFIC_DB.prepare('INSERT INTO traffic_events(ts,ip_key,ip_cipher,country,route,method,status,kind,source) VALUES(?,?,?,?,?,?,?,?,?)').bind(now,p.id,p.cipher,e.country,e.route,e.method,e.status,e.kind,e.source).run();
 }catch{/* Telemetry must never affect the response. */}
}
export function withTraffic(base,source){
 return {...base,async fetch(req,env,ctx){const res=await base.fetch(req,env,ctx);if(env.VIA_TRAFFIC_CAPTURE==='true'&&ctx?.waitUntil)ctx.waitUntil(recordTraffic(req,res,env,source));return res;}};
}
export async function purgeTraffic(env,now=Math.floor(Date.now()/1000)){
 if(!env.TRAFFIC_DB)return;
 // Bounded cleanup; schedule separately with no public endpoint.
 await env.TRAFFIC_DB.prepare('DELETE FROM traffic_daily_budget WHERE day<?').bind(Math.floor(now/day)-31).run();
 for(const table of ['traffic_events','traffic_reviews','traffic_access_log']){
 const cutoff=now-(table==='traffic_access_log'?90*day:retention);
 await env.TRAFFIC_DB.prepare('DELETE FROM '+table+' WHERE rowid IN (SELECT rowid FROM '+table+' WHERE ts<? LIMIT 500)').bind(cutoff).run();
 }
}
const validKey=s=>/^[a-f0-9]{64}$/.test(s||'');
const allowedStatus=new Set(['reviewed','watch','dismissed']);
const resultRows=async(db,sql,args)=>{const r=await db.prepare(sql).bind(...args).all();return r.results||[];};
export async function technicalTraffic(req,env,path,range,actor,now=Math.floor(Date.now()/1000)){
 const db=env.TRAFFIC_DB;if(!db||env.VIA_TRAFFIC_CAPTURE!=='true')return {state:'not_collected'};
 const from=Math.max(Math.floor(Date.parse(range.from)/1000),now-retention),to=Math.floor(Date.parse(range.to)/1000);
 const meta=await db.prepare("SELECT value FROM traffic_meta WHERE key='capture_since'").first();
 if(!meta?.value)return {state:'not_collected'};
 const start=Math.max(from,Number(meta.value)),coverage={from:new Date(start*1000).toISOString(),partial:start>Math.floor(Date.parse(range.from)/1000),scope:'selected_requests_budget_limited'};
 const url=new URL(req.url);
 if(path.endsWith('/summary')&&req.method==='GET'){
 const total=await db.prepare("SELECT COUNT(*) requests,COUNT(DISTINCT ip_key) uniqueIps,COALESCE(SUM(kind='page'),0) observedPages,MAX(ts) lastSeen FROM traffic_events WHERE ts BETWEEN ? AND ?").bind(start,to).first();
 const recurrent=await db.prepare('SELECT COUNT(*) n FROM (SELECT ip_key FROM traffic_events WHERE ts BETWEEN ? AND ? GROUP BY ip_key HAVING COUNT(*)>1)').bind(start,to).first();
 const cap=await db.prepare('SELECT COUNT(*) n FROM traffic_daily_budget WHERE day BETWEEN ? AND ? AND accepted>=1500').bind(Math.floor(start/day),Math.floor(to/day)).first();
 return {state:'available',coverage,unique:total?.uniqueIps??0,requests:total?.requests??0,observedPages:total?.observedPages??0,recurrentIps:recurrent?.n??0,lastSeen:total?.lastSeen??null,budgetReached:(cap?.n??0)>0};
 }
 if(path.endsWith('/activity')&&req.method==='GET'){
 const page=Number(url.searchParams.get('page')||'0');if(!Number.isInteger(page)||page<0||page>20)throw Error('invalid_filter');
 const rows=await resultRows(db,'SELECT id,ts,ip_key,country,route,method,status,kind,source FROM traffic_events WHERE ts BETWEEN ? AND ? ORDER BY ts DESC,id DESC LIMIT 26 OFFSET ?',[start,to,page*25]);
 return {state:'available',coverage,items:rows.slice(0,25).map(x=>({...x,ipLabel:'IP · '+x.ip_key.slice(0,8)})),hasMore:rows.length>25};
 }
 if(path.endsWith('/ip-detail')&&req.method==='POST'){
 const p=await req.json();if(!validKey(p.ipKey))throw Error('invalid_filter');
 const rows=await resultRows(db,'SELECT MIN(ts) firstSeen,MAX(ts) lastSeen,COUNT(*) requests,SUM(kind=\'page\') pages,SUM(status=403) errors403,SUM(status=404) errors404,SUM(status=429) errors429 FROM traffic_events WHERE ip_key=? AND ts BETWEEN ? AND ?',[p.ipKey,start,to]);
 const detail=rows[0]||{};if(!detail.requests)return {state:'empty',coverage};
 const recent=await resultRows(db,'SELECT ts,country,route,method,status FROM traffic_events WHERE ip_key=? AND ts BETWEEN ? AND ? ORDER BY ts DESC LIMIT 25',[p.ipKey,start,to]);
 let ip=null;
 if(p.reveal===true){if(p.reason!=='security_review'||!actor?.id)throw Error('invalid_filter');
 const row=await db.prepare('SELECT ip_key,ip_cipher FROM traffic_events WHERE ip_key=? AND ts BETWEEN ? AND ? ORDER BY ts DESC LIMIT 1').bind(p.ipKey,start,to).first();
 if(!row)return {state:'empty',coverage};
 await db.prepare('INSERT INTO traffic_access_log(ts,actor,ip_key,reason) VALUES(?,?,?,?)').bind(now,actor.id,p.ipKey,'security_review').run();
 ip=await reveal(row,env);}
 return {state:'available',coverage,detail,recent,ip};
 }
 if(path.endsWith('/security')&&req.method==='GET'){
 const rows=await resultRows(db,"SELECT ip_key,CAST(ts/300 AS INTEGER) bucket,COUNT(*) requests,SUM(status=404) errors404,SUM(status IN (401,403)) authErrors,SUM(status=429) errors429 FROM traffic_events WHERE ts BETWEEN ? AND ? AND kind='error' AND status<500 GROUP BY ip_key,bucket HAVING errors404>=15 OR authErrors>=10 OR errors429>=10 ORDER BY bucket DESC LIMIT 50",[start,to]);
 const items=[];for(const row of rows.slice(0,20)){const eventKey=row.ip_key+':'+row.bucket;items.push({...row,eventKey,level:'attention',reason:row.errors404>=15?'404_repeated':row.authErrors>=10?'auth_responses':'rate_responses',review:'pending'});}
 if(items.length){const reviews=await resultRows(db,'SELECT event_key,status FROM traffic_reviews WHERE event_key IN ('+items.map(()=>'?').join(',')+')',items.map(x=>x.eventKey));const states=new Map(reviews.map(x=>[x.event_key,x.status]));for(const x of items)x.review=states.get(x.eventKey)||'pending';}
 return {state:'available',coverage,items,limited:rows.length>20};
 }
 if(path.endsWith('/security')&&req.method==='PATCH'){
 const p=await req.json();if(!/^[a-f0-9]{64}:\d{1,12}$/.test(p.eventKey||'')||!allowedStatus.has(p.status)||!actor?.id)throw Error('invalid_filter');
 const [id,bucket]=p.eventKey.split(':');const b=Number(bucket)*300;if(b<start-300||b>to)throw Error('invalid_filter');
 const proof=await db.prepare("SELECT COUNT(*) n,SUM(status=404) e404,SUM(status IN (401,403)) ea,SUM(status=429) e429 FROM traffic_events WHERE ip_key=? AND ts>=? AND ts<? AND kind='error'").bind(id,b,b+300).first();
 if(!proof||!(proof.e404>=15||proof.ea>=10||proof.e429>=10))throw Error('invalid_filter');
 await db.prepare('INSERT INTO traffic_reviews(event_key,status,actor,ts) VALUES(?,?,?,?) ON CONFLICT(event_key) DO UPDATE SET status=excluded.status,actor=excluded.actor,ts=excluded.ts').bind(p.eventKey,p.status,actor.id,now).run();
 return {state:'available',ok:true};
 }
 return {state:'not_available'};
}
