// Version compatibility layer. Only the already-public, immutable bridge can
// be offered to an authenticated approved staff account reporting a legacy APK.
// No global release changes, no new public private packages, no new secrets.
const ACTIVE='driver_app_active', SEEN='driver_app_seen:', EVENT='driver_app_bridge_update:';
const BRIDGE=4164, BRIDGE_URL='https://via-traslados-apk-v129.marcelof-gx.workers.dev/via-traslados-conductor-v138.apk',
 BRIDGE_SHA='927d77e44ef28b6bd550e5316371072006f6c63bd2498dc94fc20b25ab98ca04';
const stages=new Map([['detected',['']],['notice_posted',['']],['screen_presented',['']],['download_started',['']],['download_verified',['']],['installer_opened',['']],['permission_blocked',['notifications','installation']],['download_error',['']],['verification_error',['']]]);
const sha=async s=>Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(s))),x=>x.toString(16).padStart(2,'0')).join('');
function json(p,status=200,headers){const h=new Headers(headers||{});h.set('Content-Type','application/json; charset=utf-8');h.set('Cache-Control','private, no-store');h.set('X-Content-Type-Options','nosniff');h.delete('Content-Length');h.delete('Content-Encoding');h.delete('ETag');return new Response(JSON.stringify(p),{status,headers:h});}
async function actor(req,env){
 if(req.headers.has('Origin')||req.headers.has('X-Operator-Key'))return null;
 const m=/^Bearer ([^\s]{16,2048})$/i.exec(req.headers.get('Authorization')||'');if(!m)return null;
 const u=await env.DB.prepare("SELECT u.id,u.role,u.status FROM staff_sessions s JOIN staff_users u ON u.id=s.staff_id WHERE s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at>unixepoch() AND u.status='approved'").bind(await sha(m[1])).first();
 return u&&/^[a-f0-9-]{36}$/i.test(u.id)&&u.status==='approved'&&['admin','driver'].includes(u.role)?u:null;
}
function parse(row){try{return JSON.parse(row?.setting_value||'null');}catch{return null;}}
async function raw(env,k){return env.DB.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').bind(k).first();}
function privateActive(v){return v&&Number.isSafeInteger(v.code)&&v.code>=4166&&typeof v.version==='string'&&/^[a-f0-9]{64}$/i.test(v.sha256||'')&&/^https:\/\/via-traslados-apk-v129\.marcelof-gx\.workers\.dev\/via-traslados-conductor-v\d+(?:-rollback|-recovery\d+)?\.apk$/.test(v.url||'');}
function legacy(v){return v&&Number.isSafeInteger(v.code)&&v.code>0&&v.code<BRIDGE;}
async function bridge(env,active){
 if(!privateActive(active))return null;
 const b=parse(await raw(env,'driver_app_candidate:4164'))||parse(await raw(env,'driver_app_release:4164'));
 if(!b||b.code!==BRIDGE||b.version!=='0.1.3.8'||b.url!==BRIDGE_URL||b.sha256!==BRIDGE_SHA)return null;
 return {...b,mode:active.mode==='recommended'?'recommended':'optional',notes:'Actualización de compatibilidad. Instalá esta versión para acceder a las siguientes actualizaciones privadas.',privateDownload:false};
}
export function withUpdateBridge(base){
 return {...base,async fetch(req,env,ctx){
  const path=new URL(req.url).pathname;
  if(path==='/api/app/version'&&req.method==='GET'){
   const res=await base.fetch.call(base,req,env,ctx);if(res.status!==200)return res;
   try{
    const data=await res.clone().json();if(!privateActive(data.release))return res;
    const u=await actor(req,env);if(!u)return res;
    const seen=parse(await raw(env,SEEN+u.id));if(!legacy(seen))return res;
    const b=await bridge(env,data.release);if(!b)return json({release:null},503,res.headers);
    return json({...data,release:b},200,res.headers);
   }catch{return json({release:null},503);}
  }
  if(path==='/api/app/version/report'&&req.method==='POST'){
   let p;try{const body=await req.clone().text();if(body.length>5000)return base.fetch.call(base,req,env,ctx);p=JSON.parse(body);}catch{return base.fetch.call(base,req,env,ctx);}
   if(p?.target!==BRIDGE)return base.fetch.call(base,req,env,ctx);
   // Preserve ordinary distribution when the founder explicitly distributes 1.3.8.
   try{
    const activeRow=await raw(env,ACTIVE),active=parse(activeRow);
    if(!privateActive(active))return base.fetch.call(base,req,env,ctx);
    const u=await actor(req,env);if(!u)return json({error:'No autorizado'},401);
    if(!legacy(p)||typeof p.version!=='string'||!/^0\.\d+\.\d+(?:\.\d+)?(?:-rollback)?$/.test(p.version)||!(stages.get(p.stage)||[]).includes(p.detail))return json({error:'Evento de actualización inválido'},400);
    const b=await bridge(env,active);if(!b)return json({error:'Puente no disponible'},409);
    const at=Math.floor(Date.now()/1000),seen=SEEN+u.id,event=EVENT+u.id;
    const condition="EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?) AND EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND CAST(json_extract(setting_value,'$.code') AS INTEGER) BETWEEN 1 AND 4163)";
    const write=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) SELECT ?,?,unixepoch(),? WHERE "+condition+" ON CONFLICT(setting_key) DO UPDATE SET setting_value=json_patch(service_settings.setting_value,excluded.setting_value),updated_at=unixepoch(),updated_by=excluded.updated_by").bind(event,JSON.stringify({target:BRIDGE,stage:p.stage,detail:p.detail,at,hits:{[p.stage]:at}}),u.id,ACTIVE,activeRow.setting_value,seen);
    const update=env.DB.prepare("UPDATE service_settings SET setting_value=?,updated_at=unixepoch(),updated_by=? WHERE setting_key=? AND "+condition).bind(JSON.stringify({code:p.code,version:p.version,at}),u.id,seen,ACTIVE,activeRow.setting_value,seen);
    const results=await env.DB.batch([write,update]);if(results[0].meta.changes!==1||results[1].meta.changes!==1)return json({error:'Distribución o instalación cambió'},409);
    return json({ok:true});
   }catch{return json({error:'No se pudo registrar el aviso'},503);}
  }
  const res=await base.fetch.call(base,req,env,ctx);
  if(path!=='/api/admin/app-versions'||req.method!=='GET'||res.status!==200)return res;
  try{
   const data=await res.clone().json();if(data.canDistribute!==true||!Array.isArray(data.devices)||!privateActive(data.active))return res;
   const u=await actor(req,env);if(!u||u.role!=='admin')return res;
   const b=await bridge(env,data.active);if(!b)return res;
   const rows=await env.DB.prepare("SELECT setting_key,setting_value FROM service_settings WHERE setting_key LIKE 'driver_app_bridge_update:%'").all();
   const map=new Map(rows.results.map(r=>[r.setting_key.slice(EVENT.length),parse(r)]));
   data.devices=data.devices.map(d=>{
    const ev=map.get(d.id);if(!legacy(d))return ev?{...d,bridgeUpdate:{...ev,confirmed:d.code>=BRIDGE}}:d;
    return {...d,offered:{code:b.code,version:b.version},finalTarget:{code:data.active.code,version:data.active.version},update:ev?{...ev,confirmed:false}:null,bridgeRequired:true};
   });
   return json(data,200,res.headers);
  }catch{return res;}
 }};
}
