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
const validRoutes=(method,path)=>{
 if(method==='POST'&&path==='/api/requests')return ['requested'];
 if(method==='POST'&&/^\/api\/requests\/VIA-[A-Z0-9-]+\/accept$/.test(path))return ['accepted'];
 if(method==='PATCH'&&/^\/api\/operator\/requests\/VIA-[A-Z0-9-]+$/.test(path))return ['quoted','confirmed'];
 return [];
};
export async function enqueue(db,id,kind){
 if(!safeId.test(id)||!kinds.includes(kind))return;
 await db.prepare(`INSERT OR IGNORE INTO via_passenger_receipts(booking_id,kind)
 SELECT b.id,? FROM bookings b WHERE b.id=? AND b.email<>'' AND b.status=?
 AND EXISTS(SELECT 1 FROM booking_events WHERE booking_id=b.id AND new_status=?)
 AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key='reservation_soft_delete:'||b.id)`).bind(kind,id,kind,kind).run();
}

export async function deliver(env,id,kind,send=fetch){
 const db=env.DB;
 if(!env.RESEND_API_KEY||!env.RESEND_FROM)return;
 const claim=await db.prepare(`UPDATE via_passenger_receipts SET state='sending',attempts=attempts+1,due_at=unixepoch()+120
 WHERE booking_id=? AND kind=? AND state IN ('pending','sending') AND due_at<=unixepoch()
 RETURNING attempts,created_at`).bind(id,kind).first();
 if(!claim)return;
 let state='failed',reason='NOT_SENT';
 try{
  const row=await db.prepare(`SELECT id,status,customer_name,email,origin,destination,trip_date,trip_time,price_uyu FROM bookings
   WHERE id=? AND status=? AND email<>'' AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key='reservation_soft_delete:'||bookings.id)`).bind(id,kind).first();
  if(!row||claim.attempts>4||Date.now()/1000-claim.created_at>3600){state='skipped';reason='EXPIRED_OR_CHANGED'}
  else{
   const mail=receipt(row,kind,await preferred(env,id));
   const result=await send('https://api.resend.com/emails',{method:'POST',redirect:'manual',signal:AbortSignal.timeout(8000),
    headers:{Authorization:'Bearer '+env.RESEND_API_KEY,'Content-Type':'application/json','Idempotency-Key':'via-receipt-'+id+'-'+kind},
    body:JSON.stringify({from:env.RESEND_FROM,...mail})});
   reason='HTTP_'+result.status;
   if(result.ok&&(await result.json())?.id){state='submitted'}
   else if(result.status===429||result.status>=500){state='pending'}
  }
 }catch{state='pending';reason='TEMPORARY_ERROR'}
 if(state==='pending'&&claim.attempts>=4)state='failed';
 await db.prepare("UPDATE via_passenger_receipts SET state=?,result_code=?,due_at=unixepoch()+300 WHERE booking_id=? AND kind=? AND state='sending' AND attempts=?")
   .bind(state,reason,id,kind,claim.attempts).run();
}
// This is opt-in and only annotates a row whose contact was already disclosed
// by the authenticated operator API. Never expose contact data on masked rows.
async function contactLanguage(req,res,env){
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
async function afterSuccess(data,method,path,env,allowed){
 const {id,status}=await data.json();
 if(!safeId.test(id)||!allowed.includes(status))return;
 if(status!=='requested'&&id!==path.split('/')[method==='PATCH'?4:3])return;
 await enqueue(env.DB,id,status);
 await deliver(env,id,status);
}
async function retryDue(env){
 const due=await env.DB.prepare("SELECT booking_id,kind FROM via_passenger_receipts WHERE state IN ('pending','sending') AND due_at<=unixepoch() ORDER BY due_at LIMIT 3").all();
 await Promise.all((due.results||[]).map(r=>deliver(env,r.booking_id,r.kind)));
}
const note=()=>console.warn('PASSENGER_RECEIPT_BACKGROUND_ERROR');
export function withReceipts(base){
 return {...base,async fetch(req,env,ctx){
  const path=new URL(req.url).pathname,allowed=validRoutes(req.method,path);
  const res=await base.fetch(req,env,ctx);
  if(req.method==='GET'&&path==='/api/operator/requests'&&res.status===200)return contactLanguage(req,res,env);
  if(allowed.length&&res.status===(path==='/api/requests'?201:200)&&ctx?.waitUntil){
   try{ctx.waitUntil(afterSuccess(res.clone(),req.method,path,env,allowed).catch(note))}catch{note()}
  }
  return res;
 },async scheduled(event,env,ctx){
  if(event.cron==='*/5 * * * *')ctx.waitUntil(retryDue(env).catch(note));
  if(base.scheduled)await base.scheduled(event,env,ctx);
 }};
}
