import {recordTraffic} from './traffic-capture.js';
const pages=new Set(['/','/index.html','/mis-reservas','/mis-reservas.html','/reserva','/reserva.html']);
export function preservePublicPages(base){
 return {...base,async fetch(req,env,ctx){
  const path=new URL(req.url).pathname;
  if((req.method==='GET'||req.method==='HEAD')&&pages.has(path)){
   const res=await env.ASSETS.fetch(req);
   if(env.VIA_TRAFFIC_CAPTURE==='true'&&ctx?.waitUntil)ctx.waitUntil(recordTraffic(req,res,env,'web'));
   return res;
  }
  return base.fetch(req,env,ctx);
 }};
}
