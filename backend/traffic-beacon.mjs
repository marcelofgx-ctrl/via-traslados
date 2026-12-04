import {recordTraffic} from './traffic-capture.js';
const allowed=new Set(['inicio','mis_reservas','reserva']);
export function wrapTrafficBeacon(base){
 return {...base,async fetch(req,env,ctx){
  const u=new URL(req.url);
  if(u.pathname!=='/api/via-traffic-view')return base.fetch(req,env,ctx);
  const h={'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'};
  if(req.method!=='POST'||req.headers.get('Origin')!==u.origin||req.headers.get('Sec-Fetch-Site')!=='same-origin'||!allowed.has(req.headers.get('X-Via-Page')))return new Response(null,{status:403,headers:h});
  const res=new Response(null,{status:204,headers:h});
  if(env.VIA_TRAFFIC_CAPTURE==='true'&&ctx?.waitUntil)ctx.waitUntil(recordTraffic(req,res,env,'web'));
  return res;
 }};
}
