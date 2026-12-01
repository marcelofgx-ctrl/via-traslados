import {staffRoutes as v38StaffRoutes} from './backend/staff.js';
import {gmailCallback as commercialCallback} from './backend/commercial-gmail.js';
import {allowedOriginsFor as v38AllowedOrigins} from './backend/origins.js';
const v38ManagedPath=(path,method)=>
 path.startsWith('/api/admin/commercial-mail/')||path==='/api/app/version'||path==='/api/app/version/report'||path==='/api/admin/app-versions'||
 (method==='PATCH'&&/^\/api\/admin\/drivers\/[a-f0-9-]{36}(?:\/lifecycle|\/vehicle|\/commercial)?$/i.test(path))||
 (method==='GET'&&['/api/admin/drivers','/api/admin/commercial-drivers','/api/admin/settings'].includes(path));
export default {...__viaV38Base,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(path==='/oauth/gmail/callback')return commercialCallback(req,env);
 if(!v38ManagedPath(path,req.method))return __viaV38Base.fetch.call(__viaV38Base,req,env,ctx);
 const origin=req.headers.get('Origin'),allowed=v38AllowedOrigins(env,path);
 const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,PATCH,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization,X-Operator-Key','Vary':'Origin'};
 const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
 if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
 try{
  const handled=await v38StaffRoutes(req,env,path,send,(error,status=400)=>send({error},status));
  return handled||send({error:'Ruta no disponible'},404);
 }catch(e){console.error('via-v38-admin',e?.name||'error');return send({error:'No se pudo completar la operación'},500)}
}};
