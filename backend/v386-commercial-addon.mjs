import {staffRoutes as v386CommercialStaffRoutes} from './backend/staff.js';
import {gmailCallback as v386CommercialGmailCallback} from './backend/commercial-gmail.js';
import {allowedOriginsFor as v386CommercialOrigins} from './backend/origins.js';
export default {...__viaV386CommercialBase,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(path==='/oauth/gmail/callback')return v386CommercialGmailCallback(req,env);
 if(path.startsWith('/api/admin/commercial-mail/')){
  const origin=req.headers.get('Origin'),allowed=v386CommercialOrigins(env,path);
  const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization','Vary':'Origin'};
  const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
  if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
  if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
  try{return await v386CommercialStaffRoutes(req,env,path,send,(error,status=400)=>send({error},status))||send({error:'Ruta no disponible'},404);}catch{return send({error:'No se pudo completar la operación'},500);}
 }
 return __viaV386CommercialBase.fetch.call(__viaV386CommercialBase,req,env,ctx);
}};
