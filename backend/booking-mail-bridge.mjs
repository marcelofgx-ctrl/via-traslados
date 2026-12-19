import {preferred} from './passenger-language.mjs';
import {receipt,contactLanguage} from './passenger-notification.mjs';
import {buildCommercialMime,sendCommercialViaGmail,CommercialAuthorizationRequired} from './commercial-transport.js';
import {unseal} from './commercial-gmail.js';
export {commercialRoutes} from './commercial-gmail.js';

const passengerEvents=['requested','quoted','accepted','confirmed'];
const creating=new WeakMap();
export function wrap(base){
 return {...base,async fetch(req,env,ctx){
  const path=new URL(req.url).pathname;
  if(req.method==='POST'&&path==='/api/requests'){
   // Hold this request's background delivery until the preferred locale has been stored.
   const scoped={...env};
   let finish;
   creating.set(scoped,new Promise(resolve=>{finish=resolve;}));
   try{return await base.fetch(req,scoped,ctx);}
   finally{finish();creating.delete(scoped);}
  }
  const res=await base.fetch(req,env,ctx);
  if(req.method==='GET'&&path==='/api/operator/requests'&&res.status===200)return contactLanguage(req,res,env);
  return res;
 }};
}

// Keep the existing trigger queue, operator destinations and application switch.
// No old failures or ambiguous submissions are requeued.
export async function drain(env,driverMessage){
 const wait=creating.get(env);
 if(wait)await wait;
 const db=env.DB;
 const flag=await db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='trip_status_gmail'").first();
 if(flag?.setting_value!=='1')return;
 await db.prepare("UPDATE trip_status_mail SET state='uncertain' WHERE state='sending' AND claimed_at<unixepoch()-600").run();
 for(let i=0;i<6;i++){
  const event=await db.prepare(`UPDATE trip_status_mail SET state='sending',attempts=attempts+1,claimed_at=unixepoch() WHERE id=(
   SELECT m.id FROM trip_status_mail m WHERE m.state='pending' AND m.due_at<=unixepoch()
   AND NOT EXISTS(SELECT 1 FROM trip_status_mail prev WHERE prev.booking_id=m.booking_id AND prev.audience=m.audience AND prev.id<m.id AND prev.state IN ('pending','sending'))
   ORDER BY m.id LIMIT 1) AND state='pending' RETURNING *`).first();
  if(!event)break;
  let state='pending',provider=null,submitted=false,denied=false;
  try{
   const passenger=event.audience==='passenger';
   const row=await db.prepare(`SELECT b.id,b.status,b.customer_name,b.trip_date,b.trip_time,b.origin,b.destination,
    CASE WHEN ?='passenger' THEN b.email WHEN a.driver_id=? AND u.status='approved' AND c.email_verified_at IS NOT NULL THEN u.email END AS email
    FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id LEFT JOIN staff_contacts c ON c.staff_id=u.id WHERE b.id=?
    AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key='reservation_soft_delete:'||b.id)`).bind(event.audience,event.driver_id,event.booking_id).first();
   if(!row?.email||(passenger&&!passengerEvents.includes(event.kind))||
      (passenger&&event.attempts>1&&row.status!==event.kind)||
      (passenger&&row.status==='cancelled')){state='skipped';}
   else{
    let raw;
    if(passenger){
     const msg=receipt({...row,price_uyu:event.price_uyu},event.kind,await preferred(env,event.booking_id));
     raw=buildCommercialMime({email:msg.to[0],subject:msg.subject+' · '+row.id,text:msg.text,html:msg.html});
    }else raw=driverMessage({...row,...event});
    const token=await db.prepare('SELECT sender,encrypted_refresh FROM commercial_gmail_token WHERE id=1').first();
    if(!token||token.sender!==env.GMAIL_SENDER_EMAIL)throw Error('Awaiting Gmail connection');
    const refresh=await unseal(env,token.encrypted_refresh);
    const delivery=await sendCommercialViaGmail(env,refresh,raw,async(url,init)=>{
     const isSend=url==='https://gmail.googleapis.com/gmail/v1/users/me/messages/send';
     if(isSend)submitted=true;
     const res=await fetch(url,init);
     if(isSend&&[401,403,429].includes(res.status))submitted=false;
     return res;
    });
    provider=delivery.id;state='accepted';
   }
  }catch(e){
   denied=e instanceof CommercialAuthorizationRequired;
   state=submitted?'uncertain':event.attempts<10?'pending':'failed';
  }
  await db.prepare("UPDATE trip_status_mail SET state=?,provider_id=?,due_at=unixepoch()+? WHERE id=? AND state='sending' AND attempts=?")
   .bind(state,provider,Math.min(3600,30*2**event.attempts),event.id,event.attempts).run();
  if(denied){console.warn('VIA_GMAIL_RECONNECT_REQUIRED');break;}
 }
}
