// V38.2 OAuth diagnostics: additive commercial endpoints only; never alter the existing worker dispatch.
import {staffRoutes as v383draftStaffRoutes} from './backend/staff.js';
import {gmailCallback as v383draftGmailCallback} from './backend/commercial-gmail.js';
import {allowedOriginsFor as v383draftOrigins} from './backend/origins.js';
export default {...__viaV383DraftBase,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(path==='/oauth/gmail/callback')return v383draftGmailCallback(req,env);
 if(!path.startsWith('/api/admin/commercial-mail/'))return __viaV383DraftBase.fetch.call(__viaV383DraftBase,req,env,ctx);
 const origin=req.headers.get('Origin'),allowed=v383draftOrigins(env,path);
 const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization','Vary':'Origin'};
 const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
 if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
 if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
 try {
   const handled=await v383draftStaffRoutes(req,env,path,send,(error,status=400)=>send({error},status));
   return handled||send({error:'Ruta no disponible'},404);
 }catch(e){console.error('via-v383draft-commercial',e?.name||'error');return send({error:'No se pudo completar la operación'},500);}
}};
