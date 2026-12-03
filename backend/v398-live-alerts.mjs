import {alertAdmin as v398AlertAdmin,annotateRequestAlerts as v398Annotate} from './backend/new-request-alerts.js';
export default {...__viaV398Base,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 if(path==='/api/admin/new-request-alerts'||path.startsWith('/api/admin/new-request-alerts/')){
  try{return await v398AlertAdmin(req,env,path)}catch{return new Response(JSON.stringify({error:'No se pudo gestionar alertas'}),{status:503,headers:{'Content-Type':'application/json','Cache-Control':'no-store'}})}
 }
 const response=await __viaV398Base.fetch.call(__viaV398Base,req,env,ctx);
 if(path==='/api/operator/requests'&&req.method==='GET'){
  try{return await v398Annotate(req,env,response)}catch{return response}
 }
 return response;
}};
