// V38.2 OAuth diagnostics: additive commercial endpoints only; never alter the existing worker dispatch.
import {staffRoutes as v382draftStaffRoutes} from './backend/staff.js';
import {gmailCallback as v382draftGmailCallback} from './backend/commercial-gmail.js';
import {allowedOriginsFor as v382draftOrigins} from './backend/origins.js';
export default {...__viaV382DraftBase,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(path==='/oauth/gmail/callback')return v382draftGmailCallback(req,env);
 if(!path.startsWith('/api/admin/commercial-mail/'))return __viaV382DraftBase.fetch.call(__viaV382DraftBase,req,env,ctx);
 const origin=req.headers.get('Origin'),allowed=v382draftOrigins(env,path);
 const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization','Vary':'Origin'};
 const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
 if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
 try {
   const handled=await v382draftStaffRoutes(req,env,path,send,(error,status=400)=>send({error},status));
   return handled||send({error:'Ruta no disponible'},404);
 }catch(e){console.error('via-v382draft-commercial',e?.name||'error');return send({error:'No se pudo completar la operación'},500);}
}};
