(()=>{'use strict';
const S=window.ViaStore, page=document.body.dataset.page;
if(!S||typeof S.mine!=='function'||!['passenger','mine','booking'].includes(page))return;
const states={
 quoted:['Tenés una nueva propuesta','Revisá el presupuesto de tu traslado.','Ver propuesta','positive','▤'],
 accepted:['Propuesta aceptada','Registramos tu aceptación.','Ver mi reserva','positive','✓'],
 confirmed:['Reserva confirmada','Tu traslado está confirmado.','Ver mi reserva','positive','✓'],
 en_route:['Tu conductor está en camino','Se dirige al punto de recogida.','Ver mi traslado','moving','↗'],
 arrived:['Tu conductor llegó','Ya está en el punto de recogida.','Ver mi traslado','positive','◎'],
 in_progress:['Traslado en curso','Tu viaje ya comenzó.','Ver mi traslado','moving','↗'],
 completed:['Traslado finalizado','Gracias por viajar con nosotros.','Ver mi traslado','positive','✓'],
 cancelled:['Reserva cancelada','Consultá los detalles de tu reserva.','Ver mi reserva','warning','!']};
const iconPaths={quoted:'M6 3h9l3 3v15H6z M14 3v5h4 M9 12h6 M9 16h6',accepted:'M20 6 9 17l-5-5',confirmed:'M12 2 21 6v6c0 5-5 8-9 10-4-2-9-5-9-10V6z M8 12l3 3 5-6',en_route:'M3 12l18-9-9 18-2-7z',arrived:'M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0z M12 7a3 3 0 1 0 0 6 3 3 0 0 0 0-6',in_progress:'M4 17h16v-5l-2-5H6l-2 5z M4 12h16 M6 17v3 M18 17v3 M7 15h1 M16 15h1',completed:'M22 11a10 10 0 1 1-5-8 M8 11l4 4 9-9',cancelled:'M12 3 2 21h20z M12 9v5 M12 17h.01',bell:'M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9 M10 21h4',close:'M6 6l12 12 M18 6 6 18',arrow:'M5 12h14 M13 6l6 6-6 6'};
function glyph(name){const ns='http://www.w3.org/2000/svg',svg=document.createElementNS(ns,'svg'),p=document.createElementNS(ns,'path');for(const [k,v] of Object.entries({viewBox:'0 0 24 24',fill:'none',stroke:'currentColor','stroke-width':'1.8','stroke-linecap':'round','stroke-linejoin':'round','aria-hidden':'true'}))svg.setAttribute(k,v);p.setAttribute('d',iconPaths[name]||iconPaths.bell);svg.append(p);return svg}
// Reminders are per account, per event, bounded, and never create extra unread items.
const reminderRules={quoted:[5000,4],accepted:[120000,4],confirmed:[120000,4],en_route:[60000,4],arrived:[30000,5],in_progress:[120000,4],completed:[120000,0],cancelled:[60000,4]};
const reminderMaxAge=24*60*60*1000;
const active=s=>!['completed','cancelled'].includes(s);
const prefix='via-passenger-notices-v1:', $=(s,r=document)=>r.querySelector(s);
const el=(t,c,txt)=>{const n=document.createElement(t);if(c)n.className=c;if(txt!=null)n.textContent=txt;return n};
const bell=$('.alert-link'), nav=[...document.querySelectorAll('.reference-tabs a')].find(a=>a.textContent.trim()==='Reservas');
const currentId=page==='booking'?new URLSearchParams(location.search).get('id'):null;
let lastActivity=Date.now();for(const type of ['pointerdown','keydown','touchstart','wheel','input'])document.addEventListener(type,()=>{lastActivity=Date.now()},{passive:true,capture:true});let key=null,model={snap:{},events:[]},timer=0,toastTimer=0,busy=false,again=false,epoch=0,context=null,activeCount=0,opened=false;
const layer=el('div','via-pn-layer');layer.id='via-passenger-notifications';document.body.append(layer);
const live=el('div','via-pn-sr');live.setAttribute('role','status');live.setAttribute('aria-live','polite');layer.append(live);
const toast=el('div','via-pn-toast');toast.hidden=true;layer.append(toast);
const panel=el('dialog','via-pn-panel');panel.setAttribute('aria-label','Notificaciones');layer.append(panel);
panel.addEventListener('close',()=>{opened=false;bell?.focus()});
panel.addEventListener('click',e=>{if(e.target===panel)panel.close()});
const idOf=()=>{const p=S.customer()?.profile;if(!p||S.isDemo?.())return null;return String(p.id||p.customerId||p.email||p.phone||'').trim().toLowerCase()||null};
async function accountKey(id){if(!id||!crypto.subtle)return null;const b=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(id));return prefix+Array.from(new Uint8Array(b),x=>x.toString(16).padStart(2,'0')).join('')}
function read(k){try{const x=JSON.parse(localStorage.getItem(k)||'null');if(x&&x.snap&&Array.isArray(x.events))return x}catch{}return {snap:{},events:[]}}
function save(){if(!key)return;try{localStorage.setItem(key,JSON.stringify(model))}catch{}}
function reconcile(now){const seen=new Set();for(const e of model.events){const current=model.snap[e.id]?.signature;if(seen.has(e.id)||current!==e.signature||e.ackAt||(!active(e.status)&&now-e.at>reminderMaxAge))e.read=true;seen.add(e.id)}}
function unread(){reconcile(Date.now());return model.events.filter(e=>!e.read)}
function badge(a,n,status){if(!a)return;let b=$('.via-pn-badge',a);if(!b){b=el('span','via-pn-badge');b.setAttribute('aria-hidden','true');a.append(b)}b.hidden=!n;b.textContent=n>99?'99+':String(n);a.classList.toggle('via-pn-unread',!!n);if(n&&states[status])a.dataset.pnState=status;else delete a.dataset.pnState;if(a===bell)a.setAttribute('aria-label',n?'Notificaciones: '+n+' novedades':'Notificaciones');else a.setAttribute('aria-label',n?'Reservas: '+n+' novedades':'Reservas')}
function acknowledge(e){if(!key)return;model=read(key);const match=model.events.find(x=>x.id===e.id&&x.signature===e.signature&&x.at===e.at);if(match){match.ackAt=Date.now();match.read=true;reconcile(Date.now());save();render()}}
function hideToast(animate=false){clearTimeout(toastTimer);if(animate&&!toast.hidden&&!matchMedia('(prefers-reduced-motion: reduce)').matches){toast.classList.remove('via-pn-enter');toast.classList.add('via-pn-exit');toastTimer=setTimeout(()=>hideToast(),230);return}toast.hidden=true;toast.classList.remove('via-pn-enter','via-pn-exit');toast.replaceChildren()}
function mark(id,signature){if(!key)return;model=read(key);for(const e of model.events)if(e.id===id&&(!signature||e.signature===signature))e.read=true;save();render();if(!unread().length)hideToast()}
function visit(e){mark(e.id);location.href='./reserva.html?id='+encodeURIComponent(e.id)}
function card(e,compact){const d=states[e.status];if(!d)return el('div');const wrap=el('div','via-pn-item via-pn-'+d[3]+(e.read?' via-pn-read':''));wrap.dataset.pnState=e.status;const row=el('div','via-pn-row'),symbol=el('span','via-pn-symbol'),body=el('div','via-pn-copy');symbol.setAttribute('aria-hidden','true');symbol.append(glyph(e.status));if(compact){const head=el('div','via-pn-kicker');head.append(glyph('bell'),el('span','',e.reminders?'Vía Traslados · Recordatorio':'Vía Traslados · Nueva actualización'));wrap.append(head)}body.append(el('strong','',d[0]),el('span','',d[1]));row.append(symbol,body);wrap.append(row);if(!compact){const time=new Date(e.at);wrap.append(el('small','',time.toLocaleString(ViaLanguage.locale,{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})+' · '+e.id))}const button=el('button','via-pn-action',d[2]);button.type='button';button.addEventListener('click',()=>visit(e));if(compact){const foot=el('div','via-pn-foot');foot.append(button);wrap.append(foot)}else wrap.append(button);return wrap}
function drawPanel(){panel.replaceChildren();const head=el('div','via-pn-head'),title=el('h2','','Notificaciones'),close=el('button','via-pn-close','×');close.type='button';close.setAttribute('aria-label','Cerrar notificaciones');close.onclick=()=>panel.close();head.append(title,close);panel.append(head);const pending=unread(),history=model.events.filter(e=>e.read);if(pending.length){const all=el('button','via-pn-all','Marcar todas como leídas');all.type='button';all.onclick=()=>{model=read(key);model.events.forEach(e=>e.read=true);save();hideToast();render()};panel.append(all);for(const e of pending)panel.append(card(e,false))}else panel.append(el('p','via-pn-empty','Estás al día. No tenés notificaciones pendientes.'));if(history.length){const details=el('details','via-pn-history');details.append(el('summary','','Historial de avisos ('+history.length+')'));for(const e of history)details.append(card(e,false));panel.append(details)}}
function render(){const pending=unread(),n=pending.length,status=pending[0]?.status;badge(bell,n,status);const relevant=pending.find(e=>active(e.status));badge(nav,activeCount,relevant?.status);if(nav){nav.classList.toggle('via-pn-unread',!!relevant);nav.setAttribute('aria-label',activeCount?'Reservas: '+activeCount+' activas':'Reservas')}if(opened)drawPanel()}
if(bell)bell.addEventListener('click',e=>{if(!key)return;e.preventDefault();opened=true;drawPanel();panel.showModal();hideToast()});
function unlock(){try{const A=window.AudioContext||window.webkitAudioContext;if(A){context??=new A();if(context.state==='suspended')context.resume().catch(()=>{})}}catch{}}
document.addEventListener('pointerdown',unlock,{passive:true});document.addEventListener('keydown',unlock);
function signal(){try{navigator.vibrate?.([150,100,150])}catch{}try{if(context?.state!=='running')return;[660,880].forEach((f,i)=>{const t=context.currentTime+i*.18,o=context.createOscillator(),g=context.createGain();o.type='sine';o.frequency.value=f;g.gain.setValueAtTime(.001,t);g.gain.exponentialRampToValueAtTime(.065,t+.035);g.gain.exponentialRampToValueAtTime(.001,t+.16);o.connect(g);g.connect(context.destination);o.start(t);o.stop(t+.17)})}catch{}}
function notify(e,repeat=false){if(document.hidden)return;live.textContent=states[e.status][0];if(!repeat||e.status!=='quoted')signal();for(const a of [active(e.status)?nav:null,bell])if(a){a.classList.remove('via-pn-pulse');void a.offsetWidth;a.classList.add('via-pn-pulse')}if(opened||page!=='passenger'||!nav||$('#inicio')?.classList.contains('hidden'))return;hideToast();toast.dataset.tone=states[e.status][3];toast.dataset.pnState=e.status;toast.replaceChildren(card(e,true));const close=el('button','via-pn-toast-close');close.append(glyph('close'));close.type='button';close.setAttribute('aria-label','Entendido, cerrar aviso');close.onclick=()=>{acknowledge(e);hideToast(true)};const progress=el('div','via-pn-progress');progress.setAttribute('aria-hidden','true');toast.append(close,progress);toast.hidden=false;position();void toast.offsetWidth;toast.classList.add('via-pn-enter');toastTimer=setTimeout(()=>hideToast(true),8000)}
function position(){if(toast.hidden||!nav)return;const r=nav.getBoundingClientRect();toast.style.bottom=Math.max(12,innerHeight-r.top+10)+'px';toast.style.setProperty('--via-pn-arrow',Math.max(22,Math.min(innerWidth-34,r.left+r.width/2))+'px')}
addEventListener('resize',position);
function reset(){key=null;model={snap:{},events:[]};activeCount=0;hideToast();if(panel.open)panel.close();render()}
function signature(b){return JSON.stringify([b.status,b.status==='quoted'?String(b.price??''):''])}
function eligibleReminders(now){
 const latest=new Set(),result=[];
 for(const e of model.events){
  if(latest.has(e.id))continue;latest.add(e.id);
  const rule=reminderRules[e.status];
  if(!rule||e.read||e.ackAt||now-e.at>reminderMaxAge||model.snap[e.id]?.signature!==e.signature||(e.reminders||0)>=rule[1])continue;
  if(!Number.isFinite(e.nextReminderAt))e.nextReminderAt=now+30000;
  result.push(e);
 }
 return result;
}
function repeatDue(now){
 if(document.hidden||opened||!toast.hidden||page!=='passenger'||!nav||$('#inicio')?.classList.contains('hidden'))return null;
 const due=eligibleReminders(now).filter(e=>e.nextReminderAt<=now&&(e.status!=='quoted'||now-lastActivity>=5000)).sort((a,b)=>a.nextReminderAt-b.nextReminderAt)[0];
 if(!due)return null;
 due.reminders=(due.reminders||0)+1;
 due.nextReminderAt=now+(due.status==='quoted'?5000:due.reminders===1?30000:reminderRules[due.status][0]);
 return due;
}
function process(rows,k){if(key!==k)return;model=read(k);const added=[],seen=new Set();activeCount=0;const now=Date.now(),snap=model.snap;
for(const b of rows){if(!b||typeof b.id!=='string'||!/^VIA-[A-Z0-9-]+$/i.test(b.id)||typeof b.status!=='string')continue;seen.add(b.id);if(active(b.status))activeCount++;const sig=signature(b),prev=snap[b.id];const changed=prev&&prev.signature!==sig;const firstAction=!prev&&b.status==='quoted';const viewed=currentId===b.id&&$('.status-card')?.getAttribute('data-current-status')===b.status;
if(states[b.status]&&(changed||firstAction)){const e={id:b.id,status:b.status,signature:sig,at:now,read:!!viewed,reminders:0,nextReminderAt:now+(b.status==='quoted'?5000:30000)};model.events.unshift(e);if(!viewed)added.push(e)}
if(viewed||!states[b.status])for(const e of model.events)if(e.id===b.id)e.read=true;
snap[b.id]={signature:sig,at:now}}
for(const e of model.events)if(!seen.has(e.id))e.read=true;
model.events=model.events.filter(e=>states[e.status]&&now-e.at<90*86400000).slice(0,80);
for(const [id,s] of Object.entries(snap))if(now-s.at>90*86400000)delete snap[id];
reconcile(now);eligibleReminders(now);const repeat=added.length?null:repeatDue(now);save();render();if(added.length)notify(added[added.length-1]);else if(repeat)notify(repeat,true)}
async function poll(){clearTimeout(timer);if(busy){again=true;return}if(document.hidden)return;busy=true;const generation=epoch;
try{const id=idOf();if(!id){reset();return}const k=await accountKey(id);if(!k||generation!==epoch||id!==idOf())return;if(k!==key){reset();key=k;model=read(k);hideToast()}const rows=await S.mine();if(generation!==epoch||id!==idOf()||key!==k||document.hidden||!Array.isArray(rows))return;
const work=()=>{if(generation===epoch&&id===idOf()&&!document.hidden)process(rows,k)};if(navigator.locks?.request)await navigator.locks.request(k,work);else work()
}catch{}finally{busy=false;const delay=again?0:(activeCount||eligibleReminders(Date.now()).length)?5000:20000;again=false;if(!document.hidden)timer=setTimeout(poll,delay)}}
function session(){epoch++;reset();poll()}
window.addEventListener('via-customer-session',session);window.addEventListener('pageshow',poll);document.addEventListener('visibilitychange',()=>{if(document.hidden){clearTimeout(timer);epoch++}else poll()});
window.addEventListener('storage',e=>{if(e.key===key&&key){model=read(key);render();if(!unread().length)hideToast()}else if(e.key&&!e.key.startsWith(prefix)){if(!idOf()){epoch++;reset()}poll()}});
poll();
})();
