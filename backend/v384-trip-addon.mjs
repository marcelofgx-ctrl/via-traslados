// Additive wrapper. Preserve all V38.3 functions and any existing cron handler.
import {processTripNotices as v384TripNotices} from './backend/trip-notices.js';
import {staffRoutes as v384TripStaffRoutes} from './backend/staff.js';
import {gmailCallback as v384TripGmailCallback} from './backend/commercial-gmail.js';
import {allowedOriginsFor as v384TripOrigins} from './backend/origins.js';
export default {...__viaV384TripBase,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(path==='/oauth/gmail/callback')return v384TripGmailCallback(req,env);
 if(path.startsWith('/api/admin/commercial-mail/')){
  const origin=req.headers.get('Origin'),allowed=v384TripOrigins(env,path);
  const headers={'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Access-Control-Allow-Origin':origin&&allowed.includes(origin)?origin:'null','Access-Control-Allow-Methods':'GET,POST,OPTIONS','Access-Control-Allow-Headers':'Content-Type,Authorization','Vary':'Origin'};
  const send=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
  if(origin&&!allowed.includes(origin))return send({error:'Origen no autorizado'},403);
  if(req.method==='OPTIONS')return new Response(null,{status:204,headers});
  try{return await v384TripStaffRoutes(req,env,path,send,(error,status=400)=>send({error},status))||send({error:'Ruta no disponible'},404);}catch{return send({error:'No se pudo completar la operación'},500);}
 }
 const response=await __viaV384TripBase.fetch.call(__viaV384TripBase,req,env,ctx);
 const match=new URL(req.url).pathname.match(/^\/api\/operator\/requests\/([A-Z0-9-]+)$/);
 if(req.method==='PATCH'&&match&&response.ok&&ctx?.waitUntil)ctx.waitUntil(v384TripNotices(env,{bookingId:match[1]}).catch(()=>{}));
 return response;
},async scheduled(event,env,ctx){
 if(typeof __viaV384TripBase.scheduled==='function')await __viaV384TripBase.scheduled.call(__viaV384TripBase,event,env,ctx);
 if(event.cron==='*/5 * * * *')ctx.waitUntil(v384TripNotices(env,{reminders:true}).catch(()=>{}));
}};
