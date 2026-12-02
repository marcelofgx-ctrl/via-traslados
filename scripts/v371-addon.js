import {identity as v371Identity} from './backend/staff.js';
import {driverIdentityRoutes as v371Profiles} from './backend/driver-identity.js';
async function v371Eligible(env,id){return !!(await env.DB.prepare("SELECT 1 AS ok WHERE EXISTS(SELECT 1 FROM staff_users WHERE id=?1 AND role='admin' AND status='approved') OR EXISTS(SELECT 1 FROM driver_operational_overrides WHERE staff_id=?1 AND enabled=1) OR EXISTS(SELECT 1 FROM driver_identity_profiles p JOIN driver_vehicle_profiles v ON v.staff_id=p.staff_id WHERE p.staff_id=? AND p.review_state='approved' AND REPLACE(REPLACE(UPPER(v.license_plate),' ',''),'-','')=p.plate AND v.make=p.make AND v.model=p.model)").bind(id,id).first())}
export default {...__via371Base,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers:{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
 if(path==='/api/staff/driver-profile'||path==='/api/admin/driver-profiles'||/^\/api\/admin\/driver-profiles\/[a-f0-9-]{36}$/i.test(path)){
 if(req.headers.get('Origin'))return send({error:'Origen no autorizado'},403);
 try{return await v371Profiles(req,{...env,VIA_DRIVER_IDENTITY_ENABLED:'true'},path,send,(error,status=400)=>send({error},status))}catch{return send({error:'No se pudo completar la operación'},500)}
 }
 if(req.method==='PATCH'&&/^\/api\/operator\/requests\/[A-Z0-9-]+$/i.test(path)){
 const actor=await v371Identity(req,env);if(actor&&!actor.master){const p=await req.clone().json().catch(()=>null);if(p?.status==='quoted'&&!await v371Eligible(env,actor.id))return send({error:'Perfil pendiente: solicitá aprobación o habilitación administrativa.'},403);}
 }
 if(req.method==='POST'&&/^\/api\/admin\/requests\/[A-Z0-9-]+\/assign$/i.test(path)){
 const actor=await v371Identity(req,env);if(actor?.role==='admin'){const p=await req.clone().json().catch(()=>null);if(typeof p?.driverId==='string'&&!await v371Eligible(env,p.driverId))return send({error:'Conductor sin habilitación operativa.'},403);}
 }
 const res=await __via371Base.fetch.call(__via371Base,req,env,ctx);
 if(req.method==='GET'&&path==='/api/operator/requests'&&res.ok){const actor=await v371Identity(req,env);if(actor&&!actor.master&&!await v371Eligible(env,actor.id)){const rows=await res.clone().json();if(Array.isArray(rows)){const h=new Headers(res.headers);h.delete('Content-Length');return new Response(JSON.stringify(rows.map(r=>({...r,canQuote:false}))),{status:200,headers:h});}}}
 return res;
}};