// Transactional notices only. No Gmail commercial transport or OTP mutations.
import { normalizeEmail } from './auth.js';
const ENABLE="via_trip_notices_enabled";
const safe=s=>String(s??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const content={
 en_route:["Tu conductor está en camino","Tu conductor inició la recogida y se dirige al punto acordado. Tené tu celular a mano."],
 arrived:["Tu conductor llegó","Tu conductor indicó que ya está en el punto de recogida. Podés acercarte al lugar acordado."],
 reminder:["Recordatorio de traslado confirmado","Tenés un traslado confirmado próximo a comenzar. Revisá los datos y prepará la recogida."]
};
export function tripNoticeMessage(kind,row){
 const copy=content[kind];if(!copy)throw Error('Unknown notice');
 const name=kind==='reminder'?row.driver_name:row.customer_name, email=normalizeEmail(kind==='reminder'?row.driver_email:row.email);
 const fields=[["Reserva",row.booking_id],["Fecha y hora",row.trip_date+" · "+row.trip_time+" (Uruguay)"],["Origen",row.origin],["Destino",row.destination]];
 const text="Hola, "+name+".\n\n"+copy[1]+"\n\n"+fields.map(([k,v])=>k+": "+v).join("\n")+"\n\nVía Traslados · Tu destino. Nuestro compromiso.";
 const html='<div style="background:#edf5f0;padding:24px 12px;font-family:Arial,sans-serif;color:#18352e"><table role="presentation" width="100%" cellspacing="0" style="max-width:560px;margin:auto;background:#fff;border-radius:16px;overflow:hidden;border:1px solid #d5e7de"><tr><td style="background:#005b49;padding:22px 24px;color:#fff"><strong style="font-size:22px">Vía Traslados</strong><br><span style="font-size:12px;color:#cceee2">INFORMACIÓN DE TU TRASLADO</span></td></tr><tr><td style="padding:24px"><h1 style="font-size:22px;color:#005b49;margin:0 0 16px">'+safe(copy[0])+'</h1><p>Hola, '+safe(name)+'.</p><p style="line-height:1.6">'+safe(copy[1])+'</p><table role="presentation" width="100%" cellspacing="0" style="background:#f2f8f5;border-radius:12px">'+fields.map(([k,v])=>'<tr><td style="padding:10px 14px;color:#547268;font-size:12px">'+safe(k)+'</td><td style="padding:10px 14px;font-size:14px;font-weight:bold">'+safe(v)+'</td></tr>').join('')+'</table><p style="font-size:12px;color:#547268;margin-top:22px">Vía Traslados · Tu destino. Nuestro compromiso.</p></td></tr></table></div>';
 return {to:[email],subject:"Vía Traslados · "+copy[0],text,html};
}
export async function sendTripNotice(env,row,fetcher=fetch){
 const msg=tripNoticeMessage(row.kind,row);
 const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(row.id));
 const key=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
 const result=await fetcher('https://api.resend.com/emails',{method:'POST',redirect:'manual',headers:{Authorization:'Bearer '+env.RESEND_API_KEY,'Content-Type':'application/json','Idempotency-Key':'via-trip-'+key},body:JSON.stringify({from:env.RESEND_FROM,...msg})});
 if(!result.ok)return {state:result.status>=500?'uncertain':'failed',code:'HTTP_'+result.status};
 const body=await result.json();return typeof body.id==='string'&&body.id?{state:'accepted',id:body.id}:{state:'uncertain',code:'NO_ID'};
}
export async function processTripNotices(env,{reminders=false,bookingId=null,fetcher=fetch}={}){
 if(!env.DB||!env.RESEND_API_KEY||!env.RESEND_FROM)return;
 const enabled=await env.DB.prepare("SELECT setting_value FROM service_settings WHERE setting_key=?").bind(ENABLE).first();if(enabled?.setting_value!=='1')return;
 const db=env.DB;
 if(reminders)await db.prepare(`INSERT OR IGNORE INTO via_trip_notice_outbox(id,booking_id,kind,driver_id,due_at,expires_at)
 SELECT b.id||':reminder:'||a.driver_id||':'||b.trip_date||':'||b.trip_time,b.id,'reminder',a.driver_id,unixepoch(b.trip_date||'T'||b.trip_time||':00-03:00')-7200,unixepoch(b.trip_date||'T'||b.trip_time||':00-03:00')
 FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id JOIN staff_users u ON u.id=a.driver_id JOIN staff_contacts c ON c.staff_id=u.id
 WHERE b.status='confirmed' AND u.status='approved' AND c.email_verified_at IS NOT NULL AND unixepoch(b.trip_date||'T'||b.trip_time||':00-03:00')>unixepoch()
 AND unixepoch(b.trip_date||'T'||b.trip_time||':00-03:00')<=unixepoch()+7200`).run();
 await db.prepare("UPDATE via_trip_notice_outbox SET state='skipped',error_code='EXPIRED' WHERE state='pending' AND expires_at<=unixepoch()").run();
 await db.prepare("UPDATE via_trip_notice_outbox SET state='uncertain',error_code='INTERRUPTED' WHERE state='sending' AND claimed_at<unixepoch()-600").run();
 for(let i=0;i<5;i++){
  const claim=await db.prepare(`UPDATE via_trip_notice_outbox SET state='sending',claimed_at=unixepoch() WHERE id=(SELECT id FROM via_trip_notice_outbox WHERE state='pending' AND due_at<=unixepoch() AND expires_at>unixepoch() AND (? IS NULL OR booking_id=?) ORDER BY CASE kind WHEN 'reminder' THEN 1 ELSE 0 END,due_at,id LIMIT 1)
  AND state='pending' AND (SELECT count(*) FROM via_trip_notice_outbox WHERE claimed_at>unixepoch()-86400)<20 RETURNING id,booking_id,kind,driver_id,expires_at`).bind(bookingId,bookingId).first();if(!claim)break;
  let outcome={state:'skipped',code:'STALE'};
  try{
   const row=await db.prepare(`SELECT b.id AS booking_id,b.customer_name,b.email,b.origin,b.destination,b.trip_date,b.trip_time,b.status,a.driver_id AS assigned_driver,u.display_name AS driver_name,u.email AS driver_email,u.status AS driver_status,c.email_verified_at
    FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id LEFT JOIN staff_contacts c ON c.staff_id=u.id WHERE b.id=?`).bind(claim.booking_id).first();
   const valid=row&&(claim.kind==='reminder'?row.status==='confirmed'&&row.assigned_driver===claim.driver_id&&row.driver_status==='approved'&&row.email_verified_at&&Math.floor(Date.parse(row.trip_date+'T'+row.trip_time+':00-03:00')/1000)===claim.expires_at:row.status===claim.kind);
   if(valid)outcome=await sendTripNotice(env,{...row,...claim},fetcher);
  }catch{outcome={state:'uncertain',code:'REQUEST_UNCONFIRMED'};}
  await db.prepare("UPDATE via_trip_notice_outbox SET state=?,provider_id=?,error_code=? WHERE id=? AND state='sending'").bind(outcome.state,outcome.id||null,outcome.code||null,claim.id).run();
 }
}
