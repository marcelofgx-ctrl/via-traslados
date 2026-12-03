import {identity} from './staff.js';
import {normalizeEmail} from './auth.js';
import {normalizeStaffPhone} from './staff-phone.js';
const prefix='new_request_alerts:';
const idRE=/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i;
const key=id=>prefix+id;
function parsed(row){try{const p=JSON.parse(row?.setting_value||'null');return {enabled:p?.enabled!==false,resumeAt:Number.isFinite(p?.resumeAt)?p.resumeAt:0}}catch{return {enabled:true,resumeAt:0}}}
export function requestAlertAllowed(policy,created){
 if(!policy.enabled)return false;
 if(!policy.resumeAt)return true;
 let stamp=typeof created==='number'?created:typeof created==='string'&&/^\d+$/.test(created)?Number(created):Date.parse(String(created||'').replace(' ','T')+(/(?:Z|[+-]\d\d:\d\d)$/.test(String(created||''))?'':'Z'))/1000;
 if(stamp>1e12)stamp/=1000;
 return Number.isFinite(stamp)&&stamp>policy.resumeAt;
}
async function founder(env,actor){
 if(!actor||actor.master||actor.role!=='admin'||actor.status!=='approved'||!env.VIA_FOUNDER_PHONE||!env.VIA_FOUNDER_EMAIL)return false;
 try{const contact=await env.DB.prepare('SELECT phone,email_verified_at FROM staff_contacts WHERE staff_id=?').bind(actor.id).first();return !!contact?.email_verified_at&&contact.phone===normalizeStaffPhone(env.VIA_FOUNDER_PHONE)&&actor.email===normalizeEmail(env.VIA_FOUNDER_EMAIL)}catch{return false}
}
const json=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export async function alertAdmin(req,env,path){
 if(req.headers.has('Origin'))return json({error:'Operación disponible desde la APK'},403);
 const actor=await identity(req,env);
 if(!await founder(env,actor))return json({error:'Solo el administrador fundador puede gestionar alertas'},403);
 if(path==='/api/admin/new-request-alerts'&&req.method==='GET'){
  const r=await env.DB.prepare("SELECT u.id,u.display_name AS name,u.role,s.setting_value FROM staff_users u LEFT JOIN service_settings s ON s.setting_key='new_request_alerts:'||u.id WHERE u.status='approved' AND u.role IN ('admin','driver') AND u.email NOT LIKE '%@deleted.invalid' ORDER BY u.display_name COLLATE NOCASE LIMIT 500").all();
  return json({users:r.results.map(x=>({id:x.id,name:x.name,role:x.role,enabled:parsed(x).enabled}))});
 }
 const id=path.slice('/api/admin/new-request-alerts/'.length);
 if(req.method!=='PATCH'||!idRE.test(id))return json({error:'Ruta inválida'},404);
 let p;try{const raw=await req.text();if(raw.length>500)throw Error();p=JSON.parse(raw);if(typeof p.enabled!=='boolean')throw Error()}catch{return json({error:'Valor inválido'},400)}
 const row=await env.DB.prepare("SELECT u.id,s.setting_value FROM staff_users u LEFT JOIN service_settings s ON s.setting_key='new_request_alerts:'||u.id WHERE u.id=? AND u.status='approved' AND u.role IN ('admin','driver') AND u.email NOT LIKE '%@deleted.invalid'").bind(id).first();
 if(!row)return json({error:'Usuario no encontrado'},404);
 const before=parsed(row);if(before.enabled===p.enabled)return json({id,enabled:p.enabled});
 const next={enabled:p.enabled,resumeAt:p.enabled?Math.floor(Date.now()/1000):before.resumeAt};
 await env.DB.batch([env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES (?,?,unixepoch(),?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by").bind(key(id),JSON.stringify(next),actor.id),env.DB.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES (?,?,?,?)").bind(actor.id,'new-request-alert-policy',id,p.enabled?'enabled':'muted')]);
 return json({id,enabled:p.enabled});
}
export async function annotateRequestAlerts(req,env,response){
 if(response.status!==200)return response;
 const actor=await identity(req,env);if(!actor||actor.master)return response;
 const row=await env.DB.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').bind(key(actor.id)).first();
 const policy=parsed(row);if(policy.enabled&&!policy.resumeAt)return response;
 const data=await response.clone().json();if(!Array.isArray(data))return response;
 for(const r of data)if(r&&typeof r==='object')r.newRequestAlertAllowed=requestAlertAllowed(policy,r.created_at??r.createdAt);
 const headers=new Headers(response.headers);headers.delete('content-length');headers.delete('content-encoding');headers.set('Cache-Control','no-store');
 return new Response(JSON.stringify(data),{status:response.status,headers});
}
