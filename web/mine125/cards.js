(() => {
 'use strict';
 const copy = {
  es: {label:'Agrupar reservas', flat:'Lista', week:'Semana', month:'Mes', unknown:'Sin fecha programada', shown:'mostradas'},
  en: {label:'Group bookings', flat:'List', week:'Week', month:'Month', unknown:'No scheduled date', shown:'shown'},
  pt: {label:'Agrupar reservas', flat:'Lista', week:'Semana', month:'Mês', unknown:'Sem data programada', shown:'exibidas'}
 };
 const esc = value => String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const calendar = value => {
  if(typeof value !== 'string') return null;
  const date = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if(date) {
   const d = new Date(Date.UTC(+date[1], +date[2]-1, +date[3]));
   return d.toISOString().slice(0,10) === value ? d : null;
  }
  if(!/^\d{4}-\d{2}-\d{2}T.*(?:Z|[+-]\d{2}:\d{2})$/i.test(value) || !calendar(value.slice(0,10))) return null;
  const instant = new Date(value);
  if(!Number.isFinite(instant.getTime())) return null;
  const parts = new Intl.DateTimeFormat('en-CA', {timeZone:'America/Montevideo', year:'numeric', month:'2-digit', day:'2-digit'}).formatToParts(instant);
  const part = name => parts.find(x => x.type === name).value;
  return calendar(`${part('year')}-${part('month')}-${part('day')}`);
 };
 const keyFor = (row, mode) => {
  const date = calendar(row.date);
  if(!date) return '';
  if(mode === "day") return date.toISOString().slice(0,10);
  if(mode === 'month') return date.toISOString().slice(0,7);
  date.setUTCDate(date.getUTCDate() - (date.getUTCDay()+6)%7);
  return date.toISOString().slice(0,10);
 };
const icons={cal:'M3 5h18v16H3z M3 10h18M7 3v4M17 3v4',down:'M5 9l7 7 7-7',route:'M7 17a3 3 0 1 1-6 0 3 3 0 1 1 6 0M23 6a3 3 0 1 1-6 0 3 3 0 1 1 6 0M7 17h7a3 3 0 0 0 0-6h-4a2.5 2.5 0 0 1 0-5h7',user:'M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21v-3q0-5 8-5t8 5v3z',bag:'M3 8h18v13H3zM9 8V4h6v4',doc:'M5 2h14v20H5zM9 8h6M9 12h6M9 16h3',clock:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M12 6v6l4 2',cash:'M2 5h20v14H2zM2 10h20M6 15h3',check:'M3 13l6 6L21 5',cancel:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M5 5l14 14'};
const icon=k=>'<svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"><path d="'+icons[k]+'"/></svg>';
const tr=(a,b,c)=>({es:a,en:b,pt:c}[ViaLanguage.code]||a);
const fmt=(d,o)=>new Intl.DateTimeFormat(ViaLanguage.locale,{...o,timeZone:'UTC'}).format(d);
const airport='<svg class="airport" viewBox="0 0 100 54" aria-hidden="true"><path fill="#fff" d="M0 15q10-9 18-4q7-8 15 4M63 12q8-9 17 0"/><path fill="#17647c" d="M6 8l5-1 9 6 25-6q8 0 6 4l-16 6-10 10-5 1 6-10-15 1zM1 34Q33 17 70 34zM5 36h60v10H5zM77 24h16v-6H77zM84 11h2v7h-2z"/><path stroke="#bbf1ef" stroke-width="2" d="M10 36v10m6 0V36m6 0v10m6 0V36m6 0v10m6 0V36m6 0v10m6 0V36m6 0v10"/><path fill="#eee5cb" d="M81 24h8l2 22H79zM0 46h100v8H0z"/></svg>';
window.ViaMineGroups=(tabs,container,redraw)=>{
 let mode='month',tab='active',closed=new Set(),current=[];
 const controls=document.createElement('section');controls.className='periods';controls.translate=false;tabs.after(controls);container.translate=false;
 const detail=document.createElement('dialog');detail.className='tripdialog';detail.translate=false;document.body.append(detail);
 const label=()=>copy[ViaLanguage.code]||copy.es;
 const short=d=>fmt(d,{day:'numeric',month:'short'});
 function card(r){
 const cancel=r.status==='cancelled',date=calendar(r.date);
 const state=({confirmed:tr('Confirmada','Confirmed','Confirmada'),completed:tr('Finalizada','Completed','Finalizada'),cancelled:tr('Cancelada','Cancelled','Cancelada'),accepted:tr('Oferta aceptada','Offer accepted','Oferta aceita'),quoted:tr('Cotizada','Quoted','Cotada'),requested:tr('Solicitada','Requested','Solicitada'),en_route:tr('En camino','On the way','A caminho'),arrived:tr('Llegó','Arrived','Chegou'),in_progress:tr('En curso','In progress','Em andamento')})[r.status];
 const valid=n=>n!=null&&n!==''&&Number.isFinite(Number(n))&&Number(n)>=0;
 const money=valid(r.price)?'$ '+Number(r.price).toLocaleString(ViaLanguage.locale):'—',place=esc(r.origin||'—'),dest=esc(r.destination||'—');
 const km=r.route?.distanceKm,minutes=r.route?.durationMinutes;
 const route=[valid(km)&&Number(km)>0?Number(km).toLocaleString(ViaLanguage.locale,{maximumFractionDigits:1})+' km':'',valid(minutes)&&Number(minutes)>0?Math.round(minutes)+' min':''].filter(Boolean).join(' · ');
 const ref=esc(encodeURIComponent(String(r.id||'')));
 const facts=(k,title,value)=>'<div><small>'+icon(k)+title+'</small><b>'+value+'</b></div>';
 return '<article class="trip '+(cancel?'cancel':'')+'"><header>'+icon('cal')+'<div><strong>'+(date?short(date):label().unknown)+' · '+esc(r.time||'—')+'</strong><small>'+esc(r.id||'')+'</small></div><span>'+icon(cancel?'cancel':'check')+esc(typeof state==='string'?state:tr('Solicitud','Request','Solicitação'))+'</span></header><div class="journey"><div><p><i>A</i>'+place+'</p><p><i>B</i>'+dest+'</p></div>'+(/Aeropuerto/.test(place+dest)?airport:'<img alt="" src="rambla-skyline.webp">')+'</div><div class="distance">'+(route?icon('route')+route:'')+'<em></em>'+(valid(r.passengers)?icon('user')+Number(r.passengers)+' pax':'')+(valid(r.bags)?icon('bag')+Number(r.bags):'')+'</div><div class="facts">'+facts('clock',tr('Salida','Pickup','Saída'),esc(r.time||'—'))+facts('cash',tr('Importe','Fare','Valor'),money)+facts('cash',tr('Pago','Payment','Pagamento'),cancel?'—':tr('Presencial','In person','Presencial'))+'</div><footer><a class="trip-link" href="./reserva.html?id='+ref+'">'+icon('doc')+tr('Ver detalle','Details','Detalhes')+'</a><button data-action="summary">'+icon('doc')+tr('Ver resumen','Summary','Resumo')+' →</button></footer></article>';
 }
 function refresh(){
 const t=label();controls.innerHTML='<div>'+['month','week','day','flat'].map(k=>'<button data-mode="'+k+'" aria-pressed="'+(mode===k)+'">'+(k==='day'?tr('Día','Day','Dia'):t[k])+'</button>').join('')+'</div>'+(mode==='flat'||!current.length?'':'<nav><button data-all="open">'+icon('down')+tr('Expandir todo','Expand all','Expandir tudo')+'</button><button data-all="close">'+icon('down')+tr('Contraer todo','Collapse all','Recolher tudo')+'</button></nav>');
 }
 function toggle(b,open){b.setAttribute('aria-expanded',String(open));b.nextElementSibling.hidden=!open;closed[open?'delete':'add'](b.dataset.key)}
 controls.onclick=e=>{const b=e.target.closest('button');if(!b)return;if(b.dataset.mode){mode=b.dataset.mode;redraw()}else container.querySelectorAll('.period').forEach(x=>toggle(x,b.dataset.all==='open'))};
 container.addEventListener('click',e=>{
 const b=e.target.closest('button');if(!b)return;
 if(b.matches('.period'))return toggle(b,b.getAttribute('aria-expanded')!=='true');
 const a=b.closest('.trip');if(!a)return;
 detail.innerHTML='<h3>'+tr('Resumen','Summary','Resumo')+'</h3>'+a.querySelector('header').outerHTML+a.querySelector('.journey').outerHTML+a.querySelector('.distance').outerHTML+a.querySelector('.facts').outerHTML+'<button>'+tr('Cerrar','Close','Fechar')+'</button>';detail.querySelector('button').onclick=()=>detail.close();detail.showModal();
 });
 new MutationObserver(()=>{if(tabs.classList.contains('hidden')){detail.close();detail.replaceChildren();closed.clear();controls.replaceChildren()}}).observe(tabs,{attributes:true,attributeFilter:['class']});
 document.addEventListener('via-language',()=>{detail.close();if(!tabs.classList.contains('hidden'))redraw()});
 return {flat:()=>mode==='flat',order(rows,t){tab=t;current=rows;refresh();if(mode==='flat')return rows;return [...rows].sort((a,b)=>{const x=calendar(a.date),y=calendar(b.date);return !x||!y?x?-1:y?1:0:(x-y||String(a.time||'').localeCompare(String(b.time||'')))*(tab==='history'?-1:1)})},
 render(rows){if(mode==='flat')return rows.map(card).join('');
 let groups=new Map();for(let r of rows){let k=keyFor(r,mode);if(!groups.has(k))groups.set(k,[]);groups.get(k).push(r)}
 return [...groups].map(([k,arr],i)=>{let d=calendar(mode==='month'?k+'-01':k),name=label().unknown;
 if(d){if(mode==='month')name=fmt(d,{month:'long',year:'numeric'});else if(mode==='day')name=fmt(d,{weekday:'short',day:'numeric',month:'short',year:'numeric'});else{let end=new Date(+d+6*86400000);name=short(d)+(d.getUTCFullYear()!==end.getUTCFullYear()?' '+d.getUTCFullYear():'')+' – '+short(end)+' '+end.getUTCFullYear()}}
 const id=tab+mode+k,open=!closed.has(id);
 return '<section class="batch"><button class="period" data-key="'+id+'" aria-expanded="'+open+'" aria-controls="period'+i+'">'+icon('cal')+'<span>'+name+'</span><b>'+arr.length+'</b>'+icon('down')+'</button><div id="period'+i+'" '+(open?'':'hidden')+'>'+arr.map(card).join('')+'</div></section>'}).join('')},listen(){}}
};
})();
