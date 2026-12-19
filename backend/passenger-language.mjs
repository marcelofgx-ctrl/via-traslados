// Only a successfully created reservation can set its preferred language.
// Never use the locale to select a recipient or authorize a request.
const bookingId = /^VIA-[A-Z0-9-]{3,80}$/;
const key = id => 'passenger_language:' + id;
export function language(req) {
  const locale = req.headers.get('Accept-Language')?.toLowerCase();
  return locale === 'pt-br' ? 'pt' : locale === 'en-gb' ? 'en' : 'es';
}
export async function preferred(env,id) {
  if (!bookingId.test(id)) return 'es';
  try {
    const row=await env.DB.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').bind(key(id)).first();
    return ['pt','en'].includes(row?.setting_value) ? row.setting_value : 'es';
  } catch { return 'es'; }
}

export function withLanguage(base) {
  return {...base, async fetch(req,env,ctx) {
    const path=new URL(req.url).pathname;
    const res=await base.fetch(req,env,ctx);
    if(req.method!=='POST'&&req.method!=='GET')return res;
    if(req.method==='POST'&&res.status===201 && (path==='/api/requests'||path==='/api/requests/guest')) {
      const lang=language(req);
      if(lang==='es')return res;
      try{
        const data=await res.clone().json();
        if(data.status==='requested' && bookingId.test(data.id) && data.access_token){
          await env.DB.prepare('INSERT OR IGNORE INTO service_settings(setting_key,setting_value) SELECT ?,? WHERE EXISTS(SELECT 1 FROM bookings WHERE id=?)')
            .bind(key(data.id),lang,data.id).run();
        }
      }catch{console.warn('PASSENGER_LANGUAGE_STORAGE_UNAVAILABLE')}
      // Never fail or repeat a successful booking if optional metadata is unavailable.
      return res;
    }
    const share=/^\/api\/operator\/requests\/(VIA-[A-Z0-9-]{3,80})\/guest-quote-link$/.exec(path);
    if(req.method!=='GET'||!share||res.status!==200)return res;
    try{
      const data=await res.clone().json();
      if(data.booking?.guest!==true||data.booking.id!==share[1])return res;
      data.booking.language=await preferred(env,share[1]);
      const headers=new Headers(res.headers);
      for(const h of ['Content-Length','ETag','Content-Encoding'])headers.delete(h);
      headers.set('Cache-Control','no-store');
      return new Response(JSON.stringify(data),{headers,status:200});
    }catch{return res}
  }};
}

export function otpCopy(req,original,code) {
  const lang=language(req);
  if(lang==='es'||!/^\d{6}$/.test(code))return original;
  const [subject,text]=lang==='pt'
    ? ['Seu código da Vía Traslados','Seu código de verificação é '+code+'.\n\nEle expira em 10 minutos. Não compartilhe este código.']
    : ['Your Vía Traslados code','Your verification code is '+code+'.\n\nIt expires in 10 minutes. Do not share this code.'];
  return {...original,subject,text};
}

const messages={
  en:{
    en_route:['Your driver is on the way','Your driver is heading to the agreed pickup point. Please keep your phone handy.'],
    arrived:['Your driver has arrived','Your driver is at the pickup point. Please go to the meeting place shown in your booking.'],
    hello:'Hello',heading:'YOUR RIDE',fields:['Booking','Date and time','Pickup','Destination'],footer:'Your destination. Our commitment.'
  },
  pt:{
    en_route:['Seu motorista está a caminho','Seu motorista está indo para o local de embarque combinado. Mantenha o celular por perto.'],
    arrived:['Seu motorista chegou','Seu motorista está no local de embarque. Vá ao ponto de encontro indicado na sua reserva.'],
    hello:'Olá',heading:'SEU TRASLADO',fields:['Reserva','Data e hora','Origem','Destino'],footer:'Seu destino. Nosso compromisso.'
  }
};
const escapeHTML=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
export async function tripCopy(env,row,original) {
  if(!['en_route','arrived'].includes(row.kind))return original;
  const lang=await preferred(env,row.booking_id);
  if(lang==='es')return original;
  const t=messages[lang], [title,description]=t[row.kind];
  const date=String(row.trip_date).replace(/^(\d{4})-(\d{2})-(\d{2})$/,'$3/$2/$1');
  const values=[row.booking_id,date+' · '+row.trip_time+' (Uruguay)',row.origin,row.destination];
  const greeting=t.hello+', '+row.customer_name+'.';
  const footer='Vía Traslados · '+t.footer;
  const text=[greeting,description,t.fields.map((label,i)=>label+' · '+values[i]).join('\n'),footer].join('\n\n');
  const html='<div lang="'+lang+'" style="background:#edf5f0;padding:24px 12px;font-family:Arial,sans-serif;color:#18352e">'+
    '<table role="presentation" width="100%" cellspacing="0" style="max-width:560px;margin:auto;background:white;border-radius:16px;overflow:hidden">'+
    '<tr><td style="background:#005b49;padding:22px;color:white"><strong style="font-size:22px">Vía Traslados</strong><br><small>'+t.heading+'</small></td></tr>'+
    '<tr><td style="padding:24px"><h1 style="font-size:22px;color:#005b49">'+title+'</h1><p>'+escapeHTML(greeting)+'</p><p>'+description+'</p>'+
    '<table role="presentation" width="100%" style="background:#f2f8f5;border-radius:12px">'+
    t.fields.map((label,i)=>'<tr><td style="padding:10px;color:#547268">'+label+'</td><td style="padding:10px;font-weight:bold">'+escapeHTML(values[i])+'</td></tr>').join('')+
    '</table><p style="font-size:12px;color:#547268">'+footer+'</p></td></tr></table></div>';
  return {...original,subject:'Vía Traslados · '+title,text,html};
}
