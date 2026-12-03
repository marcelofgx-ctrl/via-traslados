import {scheduleRoute as v399Schedule,annotatePassenger as v399Passenger,annotateDrivers as v399Drivers,guardQuoteDB as v399QuoteDB} from './backend/schedule-edit.js';
export default {...__viaV399Base,async fetch(req,env,ctx){
 const path=new URL(req.url).pathname;
 const schedule=path.match(/^\/api\/requests\/([A-Z0-9-]+)\/schedule$/);
 if(schedule){try{return await v399Schedule(req,env,path,schedule[1])}catch{return new Response(JSON.stringify({error:'No se pudo guardar el horario'}),{status:503,headers:{'Content-Type':'application/json','Cache-Control':'no-store'}})}}
 if(req.method==='PATCH'&&/^\/api\/operator\/requests\/[A-Z0-9-]+$/.test(path)){
  let body;try{body=await req.clone().json()}catch{}
  if(body?.status==='quoted'){
   const rev=body.scheduleRevision??0;
   if(!Number.isSafeInteger(rev)||rev<0)return new Response(JSON.stringify({error:'Revisión de horario inválida'}),{status:400,headers:{'Content-Type':'application/json'}});
   const r=await __viaV399Base.fetch.call(__viaV399Base,req,{...env,DB:v399QuoteDB(env.DB,rev)},ctx);
   // Existing API may map trigger rejection to a generic conflict. Preserve its response.
   return r;
  }
 }
 const response=await __viaV399Base.fetch.call(__viaV399Base,req,env,ctx);
 const passenger=path.match(/^\/api\/requests\/([A-Z0-9-]+)$/);
 if(req.method==='GET'&&passenger){try{return await v399Passenger(req,env,response,passenger[1])}catch{return response}}
 if(req.method==='GET'&&path==='/api/operator/requests'){try{return await v399Drivers(req,env,response)}catch{return response}}
 return response;
}};
