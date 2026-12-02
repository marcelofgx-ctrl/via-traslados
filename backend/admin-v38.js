// V38: founder-controlled lifecycle and release distribution; existing D1 settings table.
const prefix='driver_app_release:';
const active='driver_app_active';
const versionRE=/^0\.\d+\.\d+(?:\.\d+)?(?:-rollback)?$/;
const shaRE=/^[a-f0-9]{64}$/i;
const safeId=/^[a-f0-9-]{36}$/i;
const select=(env,k)=>env.DB.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').bind(k).first();
const setting=(env,k,v,a)=>env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES (?,?,unixepoch(),?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by").bind(k,JSON.stringify(v),a);
const audit=(env,a,action,target,detail)=>env.DB.prepare('INSERT INTO admin_audit(actor_id,action,target,detail) VALUES (?,?,?,?)').bind(a,action,target,detail);
function parsed(row){try{return row?JSON.parse(row.setting_value):null}catch{return null}}
export function validRelease(p){
 if(!p||!Number.isSafeInteger(p.code)||p.code<3800||!versionRE.test(p.version)||!shaRE.test(p.sha256)||typeof p.url!=='string')return false;
 const match=p.url.match(/^https:\/\/github\.com\/marcelofgx-ctrl\/via-traslados\/releases\/download\/([a-zA-Z0-9._-]+)\/(via-traslados-conductor-v[0-9]+(?:-rollback|-recovery\d+)?\.apk)$/);
 const direct=/^https:\/\/via-traslados-apk-v\d+\.marcelof-gx\.workers\.dev\/via-traslados-conductor-v\d+(?:-rollback|-recovery\d+)?\.apk$/.test(p.url);
 return (!!match||direct)&&(!Object.hasOwn(p,'builtAt')||(Number.isSafeInteger(p.builtAt)&&p.builtAt>0&&p.builtAt<=Math.floor(Date.now()/1000)+300))&&p.url.length<350&&typeof p.notes==='string'&&p.notes.length<=800;
}
export function releaseCandidates(rows){
 const candidates=[];
 for(const release of rows){
  if(release.draft||!/^via-v[0-9]+-validation(?:-candidate)?$/.test(release.tag_name||''))continue;
  const line=String(release.body||'').split('\n').find(x=>x.startsWith('VIA_UPDATE_MANIFEST:'));
  if(!line)continue;
  let manifest;try{manifest=JSON.parse(line.slice('VIA_UPDATE_MANIFEST:'.length))}catch{continue}
  if(!Array.isArray(manifest))continue;
  for(const p of manifest){
   if(!validRelease(p))continue;
   const asset=(release.assets||[]).find(a=>a.state==='uploaded'&&a.browser_download_url===p.url&&a.digest==='sha256:'+p.sha256.toLowerCase()&&a.size>0&&a.size<300000000);
   if(!asset||!p.url.includes('/download/'+release.tag_name+'/'))continue;
   candidates.push({code:p.code,version:p.version,url:p.url,sha256:p.sha256.toLowerCase(),notes:p.notes});
  }
 }
 return candidates.sort((a,b)=>b.code-a.code);
}
// The trusted build pipeline stores candidates only after signature, digest and
// Android upgrade validation. No live GitHub API call or rate-limit dependency.
const candidatePrefix='driver_app_candidate:';
const migrationFloor=3882;
async function verifiedCandidates(env){
 const rows=await env.DB.prepare("SELECT setting_key,setting_value FROM service_settings WHERE setting_key LIKE 'driver_app_candidate:%' ORDER BY updated_at DESC LIMIT 100").all();
 return rows.results.map(r=>({key:r.setting_key,value:parsed(r)}))
  .filter(r=>validRelease(r.value)&&r.value.code>=migrationFloor&&r.key===candidatePrefix+r.value.code)
  .map(r=>r.value).sort((a,b)=>b.code-a.code);
}
async function readBody(req){const raw=await req.text();if(raw.length>5000)throw Error('Datos demasiado extensos');return JSON.parse(raw)}
export async function versionRoutes(req,env,path,send,err,actor=null,founder=false){
 if(path==='/api/app/version'&&req.method==='GET'){
   const v=parsed(await select(env,active));return send({release:v&&validRelease(v)?v:null});
 }
 if(path==='/api/app/version/report'&&req.method==='POST'){
   if(!actor||actor.master||!safeId.test(actor.id))return err('No autorizado',401);
   let p;try{p=await readBody(req)}catch{return err('Datos inválidos',400)}
   if(!Number.isSafeInteger(p.code)||p.code<1||!versionRE.test(p.version))return err('Versión inválida',400);
   await setting(env,'driver_app_seen:'+actor.id,{code:p.code,version:p.version,at:Math.floor(Date.now()/1000)},actor.id).run();
   return send({ok:true});
 }
 if(path!=='/api/admin/app-versions')return null;
 if(!actor||actor.master||actor.role!=='admin'||actor.status!=='approved')return err('Solo administración autorizada',403);
 if(req.method!=='GET'&&!founder)return err('Solo el administrador fundador puede distribuir versiones',403);
 if(req.method==='GET'){
   const rows=await env.DB.prepare("SELECT setting_key,setting_value FROM service_settings WHERE setting_key LIKE 'driver_app_release:%' OR setting_key LIKE 'driver_app_seen:%' ORDER BY updated_at DESC LIMIT 500").all();
   const releases=[],devices=[];
   for(const row of rows.results){const v=parsed(row);if(!v)continue;if(row.setting_key.startsWith(prefix)&&validRelease(v))releases.push(v);else if(row.setting_key.startsWith('driver_app_seen:'))devices.push({id:row.setting_key.slice(16),...v});}
   const team=await env.DB.prepare("SELECT id,display_name AS name,role FROM staff_users WHERE status='approved' AND email NOT LIKE '%@deleted.invalid' ORDER BY display_name LIMIT 500").all();
   const reported=team.results.map(u=>{const seen=devices.find(d=>d.id===u.id);return {id:u.id,name:u.name,role:u.role,...(seen?{code:seen.code,version:seen.version,at:seen.at}:{})}});
   if(!founder)return send({canDistribute:false,devices:reported.filter(u=>u.role==='driver')});
   let candidates=[],catalogAvailable=true;
   try{candidates=(await verifiedCandidates(env)).filter(v=>!releases.some(r=>r.code===v.code));}catch{catalogAvailable=false;}
   return send({active:parsed(await select(env,active)),releases,devices:reported,candidates,catalogAvailable,canDistribute:true});
 }
 if(req.method!=='PATCH')return err('Método inválido',405);
 let p;try{p=await readBody(req)}catch{return err('Datos inválidos',400)}
 if(p.action==='register'){
   let value;
   try{value=(await verifiedCandidates(env)).find(r=>r.code===p.code);}catch{return err('No se pudo consultar el catálogo verificado',503)}
   if(!value)return err('No se encontró una compilación firmada con manifiesto y digest verificados',404);
   const key=prefix+p.code;
   const result=await env.DB.prepare("INSERT OR IGNORE INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES (?,?,unixepoch(),?)").bind(key,JSON.stringify(value),actor.id).run();
   if(result.meta.changes!==1)return err('Ese VersionCode ya está registrado; no se puede sustituir su binario',409);
   await audit(env,actor.id,'app-release-register',String(p.code),'Candidata sin distribuir').run();return send({release:value});
 }
 if(p.action==='activate'){
   if(!Number.isSafeInteger(p.code))return err('Versión inválida',400);
   const v=parsed(await select(env,prefix+p.code));if(!validRelease(v))return err('Versión no registrada',404);
   if(v.code<migrationFloor)return err('Esta compilación usa la firma retirada y no puede distribuirse',409);
   const current=parsed(await select(env,active));
   if(current&&v.code<current.code)return err('Para recuperar una versión, usá un rollback con código superior',409);
   const release={...v,mode:p.mode==='recommended'?'recommended':'optional'};
   // Compare inside SQL too; concurrent administrators cannot lower the active code.
   const q=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES (?,?,unixepoch(),?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by WHERE COALESCE(json_extract(service_settings.setting_value,'$.code'),0)<=?").bind(active,JSON.stringify(release),actor.id,v.code);
   const result=await q.run();if(result.meta.changes!==1)return err('La versión activa cambió',409);
   await audit(env,actor.id,'app-release-activate',String(v.code),release.mode).run();return send({active:release});
 }
 if(p.action==='suspend'){await env.DB.batch([setting(env,active,null,actor.id),audit(env,actor.id,'app-release-suspend',active,'Distribución suspendida')]);return send({active:null})}
 return err('Acción inválida',400);
}
export async function driverLifecycle(req,env,id,actor,send,err){
 if(!safeId.test(id)||id===actor.id)return err('Conductor inválido',400);
 let p;try{p=await readBody(req)}catch{return err('Datos inválidos',400)}
 if(!['revoke','delete'].includes(p.action)||p.confirmation!==(p.action==='delete'?'ELIMINAR':'REVOCAR'))return err('Confirmación inválida',400);
 const note=String(p.note||'').trim().slice(0,350);if(!note)return err('Indicá el motivo',400);
 const row=await env.DB.prepare("SELECT id,status,email FROM staff_users WHERE id=? AND role='driver' AND email NOT LIKE '%@deleted.invalid'").bind(id).first();if(!row)return err('Conductor no encontrado',404);
 const guard=" NOT EXISTS(SELECT 1 FROM driver_assignments a JOIN bookings b ON b.id=a.booking_id WHERE a.driver_id=staff_users.id AND b.status NOT IN ('completed','cancelled')) AND NOT EXISTS(SELECT 1 FROM booking_quotes q JOIN bookings b ON b.id=q.booking_id WHERE q.driver_id=staff_users.id AND b.status NOT IN ('completed','cancelled'))";
 const marker='driver_lifecycle:'+id;
 const archived=id+'@deleted.invalid';
 const actionId=crypto.randomUUID();
 // The guarded update and dependent operations commit atomically. A unique action marker makes all dependent statements conditional.
 const condition="EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?)";
 const value=JSON.stringify({state:p.action==='delete'?'deleted':'revoked',actionId});
 const keyInsert=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) SELECT ?,?,unixepoch(),? FROM staff_users WHERE id=? AND role='driver' AND email NOT LIKE '%@deleted.invalid' AND "+guard+(p.action==='delete'?" AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger l WHERE l.driver_id=staff_users.id AND l.payment_status='pending')":"")+" ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by").bind(marker,value,actor.id,id);
 const qs=[keyInsert];
 const add=(sql,...args)=>qs.push(env.DB.prepare(sql+' AND '+condition).bind(...args,marker,value));
 add("UPDATE staff_users SET status='blocked',approved_at=NULL,updated_at=unixepoch() WHERE id=?",id);
 add("UPDATE staff_sessions SET revoked_at=unixepoch() WHERE staff_id=?",id);
 add("UPDATE staff_refresh_tokens SET revoked_at=unixepoch() WHERE staff_id=?",id);
 add("DELETE FROM driver_operational_overrides WHERE staff_id=?",id);
 add("UPDATE driver_identity_profiles SET review_state='rejected',reviewed_by=?,reviewed_at=unixepoch(),review_note=?,review_action=? WHERE staff_id=?",actor.id,note,'revoked:'+actionId,id);
 if(p.action==='delete'){
   // Keep the non-authenticating tombstone for foreign-key/accounting history.
   for(const table of ['staff_contacts','staff_email_codes','staff_password_resets','staff_sessions','staff_refresh_tokens','driver_identity_profiles','driver_vehicle_profiles','driver_vehicle_prefill','driver_commercial_profiles'])add('DELETE FROM '+table+' WHERE staff_id=?',id);
   add("DELETE FROM service_settings WHERE setting_key=?", 'driver_app_seen:'+id);
   add("UPDATE staff_users SET email=?,display_name='Conductor eliminado',password_salt=?,password_hash=?,updated_at=unixepoch() WHERE id=?",archived,crypto.randomUUID().replaceAll('-',''),crypto.randomUUID().replaceAll('-','')+crypto.randomUUID().replaceAll('-',''),id);
 }
 qs.push(env.DB.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) SELECT ?,?,?,? WHERE "+condition).bind(actor.id,'driver-'+p.action,id,note,marker,value));
 const result=await env.DB.batch(qs);
 if(result[0].meta.changes!==1)return err('Hay traslados, cotizaciones activas o liquidaciones pendientes. Resolvelos primero.',409);
 return send({id,state:p.action==='delete'?'deleted':'revoked'});
}
