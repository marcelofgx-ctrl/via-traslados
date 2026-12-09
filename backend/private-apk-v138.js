// Private APK tickets, with no raw token persisted and no new signing secret.
// The caller MUST authenticate the live staff session on every request.
const activeKey='driver_app_active', ticketPrefix='driver_app_download_ticket:';
const origin='https://via-traslados-apk-v129.marcelof-gx.workers.dev';
const downloadPath='/api/app/version/download';
const idRE=/^[a-f0-9-]{36}$/i, tokenRE=/^[a-f0-9]{64}$/;
const shaRE=/^[a-f0-9]{64}$/i;
const enc=new TextEncoder();
const hex=bytes=>Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,'0')).join('');
async function digest(s){return hex(await crypto.subtle.digest('SHA-256',enc.encode(s)));}
function equal(a,b){if(typeof a!=='string'||typeof b!=='string'||a.length!==b.length)return false;let d=0;for(let i=0;i<a.length;i++)d|=a.charCodeAt(i)^b.charCodeAt(i);return d===0;}
function json(body,status=200){return new Response(JSON.stringify(body),{status,headers:{'Content-Type':'application/json; charset=utf-8','Cache-Control':'private, no-store','X-Content-Type-Options':'nosniff'}});}
function denied(status=403){return json({error:'Descarga no autorizada o vencida'},status);}
function session(req){const m=/^Bearer ([^\s]{16,2048})$/i.exec(req.headers.get('Authorization')||'');return m?.[1]||null;}
function permitted(actor){return actor&&!actor.master&&idRE.test(actor.id)&&actor.status==='approved'&&['admin','driver'].includes(actor.role);}
async function rawSetting(env,key){return await env.DB.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').bind(key).first();}
function parseSetting(row){try{return JSON.parse(row?.setting_value||'null')}catch{return null}}
async function read(env,key){return parseSetting(await rawSetting(env,key));}
export async function authenticateDownloadStaff(req,env){
 const bearer=session(req);
 if(!bearer||req.headers.has('X-Operator-Key')||!env.DB)return null;
 const row=await env.DB.prepare("SELECT u.id,u.role,u.status FROM staff_sessions s JOIN staff_users u ON u.id=s.staff_id WHERE s.token_hash=? AND s.revoked_at IS NULL AND s.expires_at>unixepoch() AND u.status='approved'").bind(await digest(bearer)).first();
 return permitted(row)?row:null;
}
export function privateRelease(r){
 if(!r||!Number.isSafeInteger(r.code)||r.code<4166||typeof r.url!=='string'||!shaRE.test(r.sha256)||typeof r.version!=='string')return false;
 const m=/^https:\/\/via-traslados-apk-v129\.marcelof-gx\.workers\.dev\/(via-traslados-conductor-v(\d+)(?:-rollback|-recovery\d+)?\.apk)$/.exec(r.url);
 return !!m&&Number(m[2])>=139;
}
export function offerMetadata(r){return privateRelease(r)?{...r,privateDownload:true}:r;}
export async function privateDownloadRoutes(req,env,path,actor,now=Math.floor(Date.now()/1000)){
 if(path!=='/api/app/version/download-token'&&path!==downloadPath)return null;
 if(!permitted(actor)||!session(req))return denied(401);
 if(!env.VIA_PRIVATE_APKS||typeof env.VIA_PRIVATE_APKS.fetch!=='function')return json({error:'Canal privado no disponible'},503);
 const activeRow=await rawSetting(env,activeKey),release=parseSetting(activeRow);
 if(!privateRelease(release))return denied(409);
 const key=ticketPrefix+actor.id, sessionHash=await digest(session(req));
 if(path.endsWith('/download-token')){
  if(req.method!=='POST')return denied(405);
  let p;try{const raw=await req.text();if(raw.length>1024)return denied(400);p=JSON.parse(raw);}catch{return denied(400);}
  if(p?.code!==release.code||!equal(String(p.sha256).toLowerCase(),release.sha256.toLowerCase()))return denied(409);
  const token=hex(crypto.getRandomValues(new Uint8Array(32))),expiresAt=now+900;
  const ticket={code:release.code,sha256:release.sha256.toLowerCase(),sessionHash,tokenHash:await digest(token),expiresAt};
  const q=await env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) SELECT ?,?,unixepoch(),? WHERE EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by").bind(key,JSON.stringify(ticket),actor.id,activeKey,activeRow.setting_value).run();
  if(q.meta.changes!==1)return denied(409);
  return json({code:release.code,sha256:release.sha256,token,expiresAt,downloadPath});
 }
 if(!['GET','HEAD'].includes(req.method))return denied(405);
 const url=new URL(req.url);
 if(url.searchParams.size!==0)return denied(400); // no tokens in URLs/logs
 const token=req.headers.get('X-Via-Download-Token')||'';
 if(!tokenRE.test(token))return denied();
 const ticket=await read(env,key);
 if(!ticket||ticket.expiresAt<=now||ticket.code!==release.code||!equal(ticket.sha256,release.sha256.toLowerCase())||!equal(ticket.sessionHash,sessionHash)||!equal(ticket.tokenHash,await digest(token)))return denied();
 const headers=new Headers({'Accept-Encoding':'identity'});
 for(const h of ['Range','If-Range'])if(req.headers.has(h))headers.set(h,req.headers.get(h));
 const upstream=await env.VIA_PRIVATE_APKS.fetch(new Request(release.url,{method:req.method,headers}));
 if(![200,206,416].includes(upstream.status))return json({error:'Archivo no disponible'},503);
 if(upstream.status!==416&&!equal((upstream.headers.get('X-APK-SHA256')||'').toLowerCase(),release.sha256.toLowerCase())){await upstream.body?.cancel();return json({error:'Integridad del origen incorrecta'},502);}
 const out=new Headers();
 for(const h of ['Content-Type','Content-Disposition','Content-Length','Content-Range','Accept-Ranges','ETag','X-APK-SHA256'])if(upstream.headers.has(h))out.set(h,upstream.headers.get(h));
 out.set('Cache-Control','private, no-store');out.set('X-Content-Type-Options','nosniff');
 return new Response(upstream.body,{status:upstream.status,headers:out});
}

export function withPrivateApk(base){
 return {...base,async fetch(req,env,ctx){
  const path=new URL(req.url).pathname;
  if(path===downloadPath||path===downloadPath+'-token'){
   // Native-only protocol, no cross-origin browser access.
   if(req.headers.has('Origin'))return denied();
   try{return await privateDownloadRoutes(req,env,path,await authenticateDownloadStaff(req,env));}
   catch{return json({error:'Canal privado no disponible'},503);}
  }
  const response=await base.fetch.call(base,req,env,ctx);
  if(path!=='/api/app/version'||req.method!=='GET'||response.status!==200)return response;
  try{
   const body=await response.clone().json(),r=body?.release;
   if(!r||!Number.isSafeInteger(r.code)||r.code<4166)return response;
   if(!privateRelease(r)||!env.VIA_PRIVATE_APKS)return json({release:null},503);
   if(req.headers.has('Origin')||!await authenticateDownloadStaff(req,env))return denied(401);
   return json({...body,release:offerMetadata(r)});
  }catch{return json({release:null},503);}
 }};
}
