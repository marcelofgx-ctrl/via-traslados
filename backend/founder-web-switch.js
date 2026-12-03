import {identity} from './staff.js';
import {normalizeStaffPhone} from './staff-phone.js';
import {normalizeEmail} from './auth.js';

export async function founderMaySwitchWeb(req,env){
 try{
  const actor=await identity(req,env);
  if(!actor||actor.master||actor.role!=='admin'||actor.status!=='approved'||!actor.id||!env.VIA_FOUNDER_PHONE||!env.VIA_FOUNDER_EMAIL)return false;
  const contact=await env.DB.prepare('SELECT phone,email_verified_at FROM staff_contacts WHERE staff_id=?').bind(actor.id).first();
  return !!contact?.email_verified_at&&contact.phone===normalizeStaffPhone(env.VIA_FOUNDER_PHONE)&&actor.email===normalizeEmail(env.VIA_FOUNDER_EMAIL);
 }catch{return false}
}
export async function protectWebSwitch(req,env,next){
 if(req.method==='PATCH'&&new URL(req.url).pathname==='/api/admin/settings'&&!await founderMaySwitchWeb(req,env))
  return new Response(JSON.stringify({error:'Solo el administrador fundador puede cambiar el estado del servicio web'}),{status:403,headers:{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store'}});
 return next();
}
