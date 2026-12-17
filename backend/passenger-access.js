// Passenger access policy. Guest intake stays fail-closed until the actual intake route
// and its production dependencies are integrated. Never trust a country header/body.
export const ACCESS_KEY='passenger_access_policy';
export const REGISTERED='registered';
export const GUEST_UY='guest_uy';
const allowed=new Set([REGISTERED,GUEST_UY]);
export function effectiveMode(stored,ready=false){
 return ready===true&&stored===GUEST_UY?GUEST_UY:REGISTERED;
}
export function guestEligible(req,mode,ready=false){
 return ready===true&&mode===GUEST_UY&&req?.cf?.country==='UY';
}
export async function readAccess(env,ready=false){
 try{
  const row=await env.DB.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').bind(ACCESS_KEY).first();
  const stored=row?JSON.parse(row.setting_value):REGISTERED;
  return {mode:effectiveMode(stored,ready),guestReady:ready===true};
 }catch{return {mode:REGISTERED,guestReady:false};}
}
export async function publicAccess(req,env,send,ready=false){
 const access=await readAccess(env,ready);
 return send({guestAllowed:guestEligible(req,access.mode,access.guestReady)});
}
export async function adminAccess(req,env,send,err,actor,founder,ready=false){
 if(founder!==true||actor?.role!=='admin'||!actor?.id||actor.master)return err('Operación reservada al fundador',403);
 if(req.method==='GET')return send(await readAccess(env,ready));
 if(req.method!=='PATCH')return err('Método no permitido',405);
 let p;
 try{
  if(Number(req.headers.get('Content-Length')||0)>512)return err('Datos demasiado extensos',413);
  const raw=await req.text();if(raw.length>512)return err('Datos demasiado extensos',413);
  p=JSON.parse(raw);
 }catch{return err('Datos inválidos',400);}
 if(!p||typeof p!=='object'||Array.isArray(p)||Object.keys(p).length!==1||!allowed.has(p.mode))return err('Modalidad inválida',400);
 if(p.mode===GUEST_UY&&ready!==true)return err('Las solicitudes de invitados aún no están disponibles',409);
 try{
  const set=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) VALUES (?,?,unixepoch(),?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by").bind(ACCESS_KEY,JSON.stringify(p.mode),actor.id);
  const audit=env.DB.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) VALUES (?,?,?,?)").bind(actor.id,'passenger-access',ACCESS_KEY,p.mode);
  await env.DB.batch([set,audit]);
  return send(await readAccess(env,ready));
 }catch{return err('No se pudo guardar la política de acceso',503);}
}
