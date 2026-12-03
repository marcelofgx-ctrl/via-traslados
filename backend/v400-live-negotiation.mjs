import {negotiationRoute,annotateNegotiations} from './backend/schedule-negotiation.js';
export default {...__viaV400Base,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname,m=path.match(/^\/api\/(operator\/)?requests\/([A-Z0-9-]+)\/schedule-change$/);
 if(m){try{return await negotiationRoute(req,env,path,m[2],!!m[1])}catch{return new Response(JSON.stringify({error:'No fue posible consultar la modificación.'}),{status:503,headers:{'Content-Type':'application/json','Cache-Control':'no-store'}})}}
 const res=await __viaV400Base.fetch.call(__viaV400Base,req,env,ctx);
 if(req.method==='GET'){
  try{
   if(path==='/api/operator/requests')return await annotateNegotiations(req,env,res,'driver');
   if(path==='/api/customer/bookings'||/^\/api\/requests\/[A-Z0-9-]+$/.test(path))return await annotateNegotiations(req,env,res,'passenger');
  }catch{}
 }
 return res;
}};
