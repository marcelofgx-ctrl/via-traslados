// Additive read-only team directory for the actual deployed Worker.
// Reuse its authentication, then enforce the current D1 role and status.
const reply=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const denied=()=>reply({error:'Operación no autorizada'},403);
export function wrapTeamDirectory(base){
 return {...base,async fetch(req,env,ctx){
  const url=new URL(req.url);
  if(url.pathname!=='/api/admin/team-directory')return base.fetch.call(base,req,env,ctx);
  if(req.method!=='GET')return reply({error:'Método no permitido'},405);
  const bearer=req.headers.get('Authorization')||'';
  if(!/^Bearer [a-f0-9]{64}$/i.test(bearer))return denied();
  try{
   const auth=await base.fetch.call(base,new Request(url.origin+'/api/staff/me',{headers:{Authorization:bearer,Accept:'application/json'}}),env,ctx);
   if(auth.status!==200)return denied();
   const user=(await auth.json()).user;
   if(!user||typeof user.id!=='string'||user.id==='master'||user.role!=='admin'||user.status!=='approved')return denied();
   const current=await env.DB.prepare("SELECT role,status FROM staff_users WHERE id=?").bind(user.id).first();
   if(current?.role!=='admin'||current?.status!=='approved')return denied();
   const rows=await env.DB.prepare("SELECT u.display_name,c.phone FROM staff_users u LEFT JOIN staff_contacts c ON c.staff_id=u.id WHERE u.role='admin' AND u.status='approved' ORDER BY u.created_at ASC LIMIT 50").all();
   return reply({admins:rows.results.map(u=>({name:u.display_name,phone:u.phone?String(u.phone).slice(0,-4)+'****':null,role:'admin'}))});
  }catch{return reply({error:'Directorio no disponible'},503);}
 }};
}
