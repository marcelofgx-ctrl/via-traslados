import { preferred } from './passenger-language.mjs';
import { normalizeEmail } from './auth.js';

const copy={
 es:{
  requested:['Recibimos tu solicitud','Vamos a revisar los detalles y te enviaremos la cotización. Tu viaje todavía no está confirmado.'],
  quoted:['Tu cotización está disponible','Revisá el importe en Mis reservas. Si estás de acuerdo, aceptá la propuesta para que el conductor pueda confirmar el viaje.'],
  accepted:['Aceptaste el presupuesto','Registramos tu aceptación del importe. Falta la confirmación del conductor. Te avisaremos por correo.'],
  confirmed:['Tu viaje está confirmado','El conductor confirmó tu traslado para el día y la hora indicados. Gracias por viajar con nosotros.'],
  labels:['Hola','Solicitud','Fecha y hora','Origen','Destino','Importe','Ver mis reservas']
 },
 en:{
  requested:['We received your request','We’ll review your trip details and send you a quote. Your ride is not confirmed yet.'],
  quoted:['Your quote is ready','Review the fare in My bookings. If you agree, accept the quote so the driver can confirm your ride.'],
  accepted:['You accepted the quote','We’ve recorded your acceptance. We’ll email you when the driver confirms your ride.'],
  confirmed:['Your ride is confirmed','Your driver has confirmed your ride for the date and time below. Thank you for choosing us.'],
  labels:['Hello','Request','Date and time','Pickup','Destination','Fare','View my bookings']
 },
 pt:{
  requested:['Recebemos sua solicitação','Vamos conferir os dados e enviar um orçamento. Seu traslado ainda não está confirmado.'],
  quoted:['Seu orçamento está disponível','Confira o valor em Minhas reservas. Se estiver de acordo, aceite a proposta para que o motorista possa confirmar o traslado.'],
  accepted:['Você aceitou o orçamento','Registramos seu aceite. O motorista ainda precisa confirmar o traslado. Avisaremos por e-mail.'],
  confirmed:['Seu traslado está confirmado','O motorista confirmou seu traslado para a data e o horário abaixo. Obrigado por viajar conosco.'],
  labels:['Olá','Solicitação','Data e hora','Origem','Destino','Valor','Ver minhas reservas']
 }
};
const kinds=['requested','quoted','accepted','confirmed'];
const escape=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
export function receipt(row,kind,locale){
 if(!kinds.includes(kind))throw Error('Unsupported event');
 const lang=['pt','en'].includes(locale)?locale:'es', t=copy[lang], labels=t.labels;
 const [subject,body]=t[kind], hello=labels[0]+', '+String(row.customer_name).trim().split(/\s+/)[0]+'.';
 const date=row.trip_date.split('-').reverse().join('/');
 const values=[row.id,date+' · '+row.trip_time+' (Uruguay)',row.origin,row.destination];
 if(kind!=='requested'){
  if(!Number.isSafeInteger(row.price_uyu)||row.price_uyu<1)throw Error('Invalid price');
  values.push('$ '+row.price_uyu.toLocaleString({es:'es-UY',en:'en-GB',pt:'pt-BR'}[lang])+' UYU');
 }
 // Account sign-in is still required. No token, credentials or rider data in the URL.
 const url='https://viatraslados.com/mis-reservas?lang='+lang;
 const text=[hello,body,values.map((v,i)=>labels[i+1]+' · '+v).join('\n'),labels[6]+'\n'+url,'Vía Traslados'].join('\n\n');
 const html='<div lang="'+lang+'" style="padding:18px 8px;background:#edf8f5;font:16px/1.5 Arial,sans-serif;color:#143d36">'+
 '<div style="max-width:560px;margin:auto;background:white;border-radius:20px;overflow:hidden">'+
 '<div style="background:#006657;color:white;padding:20px 24px;font-size:21px"><strong>Vía Traslados</strong></div>'+
 '<div style="padding:22px"><h1 style="font-size:22px;color:#005848;margin-top:0">'+subject+'</h1><p>'+escape(hello)+'</p><p>'+body+'</p>'+
 '<table role="presentation" style="width:100%;background:#f0f9f7;border-radius:14px">'+values.map((v,i)=>'<tr><td style="padding:10px;color:#37685f;font-size:13px">'+labels[i+1]+'</td><td style="padding:10px"><strong>'+escape(v)+'</strong></td></tr>').join('')+
 '</table><a href="'+url+'" style="display:inline-block;margin-top:20px;border-radius:24px;padding:12px 22px;color:#fff;background:#00735e;text-decoration:none">'+labels[6]+'</a></div></div></div>';
 return {to:[normalizeEmail(row.email)],subject:'Vía Traslados · '+subject,text,html};
}

const safeId=/^VIA-[A-Z0-9-]{3,80}$/;
// This is opt-in and only annotates a row whose contact was already disclosed
// by the authenticated operator API. Never expose contact data on masked rows.
export async function contactLanguage(req,res,env){
 const id=new URL(req.url).searchParams.get('noticeFor');
 if(!id||!safeId.test(id))return res;
 try{
  const list=await res.clone().json();
  const row=Array.isArray(list)&&list.find(r=>r.id===id);
  if(!row||typeof row.phone!=='string'||!row.phone.trim())return res;
  const info=await env.DB.prepare("SELECT email='' AS guest FROM bookings WHERE id=? AND phone=? AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key='reservation_soft_delete:'||bookings.id)").bind(id,row.phone).first();
  if(!info)return res;
  row.guest=!!info.guest;
  row.language=await preferred(env,id);
  const headers=new Headers(res.headers);
  for(const h of ['Content-Length','Content-Encoding','ETag'])headers.delete(h);
  headers.set('Cache-Control','no-store');
  return Response.json(list,{headers});
 }catch{return res}
}
