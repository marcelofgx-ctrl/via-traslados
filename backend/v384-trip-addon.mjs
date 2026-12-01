// Additive wrapper. Preserve all V38.3 functions and any existing cron handler.
import {processTripNotices as v384TripNotices} from './backend/trip-notices.js';
export default {...__viaV384TripBase,async fetch(req,env,ctx){
 const response=await __viaV384TripBase.fetch.call(__viaV384TripBase,req,env,ctx);
 const match=new URL(req.url).pathname.match(/^\/api\/operator\/requests\/([A-Z0-9-]+)$/);
 if(req.method==='PATCH'&&match&&response.ok&&ctx?.waitUntil)ctx.waitUntil(v384TripNotices(env,{bookingId:match[1]}).catch(()=>{}));
 return response;
},async scheduled(event,env,ctx){
 if(typeof __viaV384TripBase.scheduled==='function')await __viaV384TripBase.scheduled.call(__viaV384TripBase,event,env,ctx);
 if(event.cron==='*/5 * * * *')ctx.waitUntil(v384TripNotices(env,{reminders:true}).catch(()=>{}));
}};
