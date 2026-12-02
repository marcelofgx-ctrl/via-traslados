import { unseal } from './commercial-gmail.js';
import { buildCommercialMime, sendCommercialViaGmail } from './commercial-transport.js';

const notices = {
 requested: ['Solicitud recibida','Recibimos tu solicitud de traslado. Te avisaremos cuando haya una propuesta.','Se registró la solicitud de traslado.'],
 assigned: ['Traslado asignado','','Tenés un traslado asignado. Revisá los detalles en la app.'],
 quoted: ['Propuesta disponible','Ya podés revisar la tarifa y responder a la propuesta en tu reserva.','Se registró tu propuesta. Falta la aceptación del pasajero.'],
 accepted: ['Propuesta aceptada','Tu aceptación quedó registrada. Te avisaremos cuando se confirme el traslado.','El pasajero aceptó la propuesta. Revisá la reserva en la app.'],
 confirmed: ['Reserva confirmada','Tu traslado quedó confirmado.','El traslado que tenés asignado quedó confirmado.'],
 en_route: ['Conductor en camino','Tu conductor está en camino al punto de recogida.','Registramos que estás en camino al punto de recogida.'],
 arrived: ['Llegada al punto de recogida','Tu conductor ya está en el punto de recogida.','Registramos tu llegada al punto de recogida.'],
 in_progress: ['Viaje iniciado','Tu viaje comenzó.','Registramos el inicio del viaje.'],
 completed: ['Viaje finalizado','Tu viaje finalizó. Gracias por viajar con Vía Traslados.','Registramos la finalización del viaje.'],
 cancelled: ['Reserva cancelada','Tu reserva fue cancelada.','La reserva de este traslado fue cancelada.']
};
const escape = value => String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
export function bookingMail(row){
 const [title,passenger,driver]=notices[row.kind];
 const message=row.audience==='driver'?driver:passenger;
 const fields=[['Reserva',row.booking_id],['Fecha y hora',row.trip_date+' · '+row.trip_time+' (Uruguay)'],['Origen',row.origin],['Destino',row.destination]];
 if(row.price_uyu)fields.push(['Importe',new Intl.NumberFormat('es-UY').format(row.price_uyu)+' UYU']);
 const text=[title,message,...fields.map(([k,v])=>k+': '+v),'Equipo Vía Traslados'].join('\n\n');
 const html='<div style="max-width:520px;margin:auto;font:16px Arial,sans-serif;color:#18352e"><div style="background:#005b49;color:white;padding:20px"><b>Vía Traslados</b></div><h2>'+escape(title)+'</h2><p>'+escape(message)+'</p><table cellpadding="7">'+fields.map(([k,v])=>'<tr><td>'+escape(k)+'</td><td><b>'+escape(v)+'</b></td></tr>').join('')+'</table><p>Equipo Vía Traslados</p></div>';
 return buildCommercialMime({email:row.email,subject:title+' · '+row.booking_id,text,html});
}
export async function drainBookingMail(env){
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
  let state='pending',provider=null,submitted=false;
  try{
   const row=await db.prepare(`SELECT b.trip_date,b.trip_time,b.origin,b.destination,
    CASE WHEN ?='passenger' THEN b.email WHEN a.driver_id=? AND u.status='approved' AND c.email_verified_at IS NOT NULL THEN u.email END AS email
    FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id LEFT JOIN staff_contacts c ON c.staff_id=u.id WHERE b.id=?`).bind(event.audience,event.driver_id,event.booking_id).first();
   if(!row?.email){state='skipped';}
   else{
    const raw=bookingMail({...row,...event});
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
  }catch{state=submitted?'uncertain':event.attempts<10?'pending':'failed';}
  await db.prepare("UPDATE trip_status_mail SET state=?,provider_id=?,due_at=unixepoch()+? WHERE id=? AND state='sending'").bind(state,provider,Math.min(3600,30*2**event.attempts),event.id).run();
 }
}
