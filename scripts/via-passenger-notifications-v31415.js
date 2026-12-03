(()=>{'use strict';
const S=window.ViaStore, page=document.body.dataset.page;
if(!S||typeof S.mine!=='function'||!['passenger','mine','booking'].includes(page))return;
const states={
 quoted:['Tenés una nueva propuesta','Revisá el presupuesto de tu traslado.','Ver propuesta','positive','▤'],
 accepted:['Propuesta aceptada','Registramos tu aceptación.','Ver reserva','positive','✓'],
 confirmed:['Reserva confirmada','Tu traslado está confirmado.','Ver reserva','positive','✓'],
 en_route:['Tu conductor está en camino','Se dirige al punto de recogida.','Ver traslado','moving','↗'],
 arrived:['Tu conductor llegó','Ya está en el punto de recogida.','Ver traslado','positive','◎'],
 in_progress:['Traslado en curso','Tu viaje ya comenzó.','Ver traslado','moving','↗'],
 completed:['Traslado finalizado','Gracias por viajar con nosotros.','Ver traslado','positive','✓'],
 cancelled:['Reserva cancelada','Consultá los detalles de tu reserva.','Ver reserva','warning','!']};
const active=s=>!['completed','cancelled'].includes(s);
const prefix='via-passenger-notices-v1:', $=(s,r=document)=>r.querySelector(s);
const el=(t,c,txt)=>{const n=document.createElement(t);if(c)n.className=c;if(txt!=null)n.textContent=txt;return n};
const bell=$('.alert-link'), nav=[...document.querySelectorAll('.reference-tabs a')].find(a=>a.textContent.trim()==='Reservas');
const currentId=page==='booking'?new URLSearchParams(location.search).get('id'):null;
let key=null,model={snap:{},events:[]},timer=0,toastTimer=0,busy=false,again=false,epoch=0,context=null,activeCount=0,opened=false;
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
function unread(){return model.events.filter(e=>!e.read)}
function badge(a,n){if(!a)return;let b=$('.via-pn-badge',a);if(!b){b=el('span','via-pn-badge');b.setAttribute('aria-hidden','true');a.append(b)}b.hidden=!n;b.textContent=n>99?'99+':String(n);a.classList.toggle('via-pn-unread',!!n);if(a===bell)a.setAttribute('aria-label',n?'Notificaciones: '+n+' novedades':'Notificaciones');else a.setAttribute('aria-label',n?'Reservas: '+n+' novedades':'Reservas')}
function hideToast(){clearTimeout(toastTimer);toast.hidden=true;toast.replaceChildren()}
function mark(id,signature){if(!key)return;model=read(key);for(const e of model.events)if(e.id===id&&(!signature||e.signature===signature))e.read=true;save();render();if(!unread().length)hideToast()}
function visit(e){mark(e.id);location.href='./reserva.html?id='+encodeURIComponent(e.id)}
function card(e,compact){const d=states[e.status];if(!d)return el('div');const wrap=el('div','via-pn-item via-pn-'+d[3]+(e.read?' via-pn-read':''));const row=el('div','via-pn-row'),symbol=el('span','via-pn-symbol',d[4]),body=el('div','via-pn-copy');symbol.setAttribute('aria-hidden','true');body.append(el('strong','',d[0]),el('span','',d[1]));row.append(symbol,body);wrap.append(row);if(!compact){const time=new Date(e.at);wrap.append(el('small','',time.toLocaleString('es-UY',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})))}const button=el('button','via-pn-action',d[2]+' →');button.type='button';button.addEventListener('click',()=>visit(e));wrap.append(button);return wrap}
function drawPanel(){panel.replaceChildren();const head=el('div','via-pn-head'),title=el('h2','','Notificaciones'),close=el('button','via-pn-close','×');close.type='button';close.setAttribute('aria-label','Cerrar notificaciones');close.onclick=()=>panel.close();head.append(title,close);panel.append(head);if(!model.events.length)panel.append(el('p','via-pn-empty','Estás al día. Las novedades de tus traslados aparecerán aquí.'));else for(const e of model.events)panel.append(card(e,false));if(unread().length){const all=el('button','via-pn-all','Marcar todas como leídas');all.type='button';all.onclick=()=>{model=read(key);model.events.forEach(e=>e.read=true);save();hideToast();render()};panel.append(all)}}
function render(){const n=unread().length;badge(bell,n);badge(nav,n);if(opened)drawPanel()}
if(bell)bell.addEventListener('click',e=>{if(!key)return;e.preventDefault();opened=true;drawPanel();panel.showModal();hideToast()});
function unlock(){try{const A=window.AudioContext||window.webkitAudioContext;if(A){context??=new A();if(context.state==='suspended')context.resume().catch(()=>{})}}catch{}}
document.addEventListener('pointerdown',unlock,{passive:true});document.addEventListener('keydown',unlock);
function signal(){try{navigator.vibrate?.([150,100,150])}catch{}try{if(context?.state!=='running')return;[660,880].forEach((f,i)=>{const t=context.currentTime+i*.18,o=context.createOscillator(),g=context.createGain();o.type='sine';o.frequency.value=f;g.gain.setValueAtTime(.001,t);g.gain.exponentialRampToValueAtTime(.065,t+.035);g.gain.exponentialRampToValueAtTime(.001,t+.16);o.connect(g);g.connect(context.destination);o.start(t);o.stop(t+.17)})}catch{}}
function notify(e){if(document.hidden)return;live.textContent=states[e.status][0];signal();for(const a of [nav,bell])if(a){a.classList.remove('via-pn-pulse');void a.offsetWidth;a.classList.add('via-pn-pulse')}if(opened||page!=='passenger'||!nav||$('#inicio')?.classList.contains('hidden'))return;toast.replaceChildren(card(e,true));const close=el('button','via-pn-toast-close','×');close.type='button';close.setAttribute('aria-label','Ocultar aviso');close.onclick=hideToast;toast.append(close);toast.hidden=false;position();clearTimeout(toastTimer);toastTimer=setTimeout(hideToast,8000)}
function position(){if(toast.hidden||!nav)return;const r=nav.getBoundingClientRect();toast.style.bottom=Math.max(12,innerHeight-r.top+10)+'px';toast.style.setProperty('--via-pn-arrow',Math.max(22,Math.min(innerWidth-34,r.left+r.width/2))+'px')}
addEventListener('resize',position);
function reset(){key=null;model={snap:{},events:[]};activeCount=0;hideToast();if(panel.open)panel.close();render()}
function signature(b){return JSON.stringify([b.status,b.status==='quoted'?String(b.price??''):''])}
function process(rows,k){if(key!==k)return;model=read(k);const added=[],seen=new Set();activeCount=0;const now=Date.now(),snap=model.snap;
for(const b of rows){if(!b||typeof b.id!=='string'||!/^VIA-[A-Z0-9-]+$/i.test(b.id)||typeof b.status!=='string')continue;seen.add(b.id);if(active(b.status))activeCount++;const sig=signature(b),prev=snap[b.id];const changed=prev&&prev.signature!==sig;const firstAction=!prev&&b.status==='quoted';const viewed=currentId===b.id&&$('.status-card')?.getAttribute('data-current-status')===b.status;
if(states[b.status]&&(changed||firstAction)){const e={id:b.id,status:b.status,signature:sig,at:now,read:!!viewed};model.events.unshift(e);if(!viewed)added.push(e)}
if(viewed||!states[b.status])for(const e of model.events)if(e.id===b.id)e.read=true;
snap[b.id]={signature:sig,at:now}}
for(const e of model.events)if(!seen.has(e.id))e.read=true;
model.events=model.events.filter(e=>states[e.status]&&now-e.at<90*86400000).slice(0,80);
for(const [id,s] of Object.entries(snap))if(now-s.at>90*86400000)delete snap[id];
save();render();if(added.length)notify(added[0])}
async function poll(){clearTimeout(timer);if(busy){again=true;return}if(document.hidden)return;busy=true;const generation=epoch;
try{const id=idOf();if(!id){reset();return}const k=await accountKey(id);if(!k||generation!==epoch||id!==idOf())return;if(k!==key){reset();key=k;model=read(k);hideToast()}const rows=await S.mine();if(generation!==epoch||id!==idOf()||key!==k||document.hidden||!Array.isArray(rows))return;
const work=()=>{if(generation===epoch&&id===idOf()&&!document.hidden)process(rows,k)};if(navigator.locks?.request)await navigator.locks.request(k,work);else work()
}catch{}finally{busy=false;const delay=again?0:activeCount?5000:20000;again=false;if(!document.hidden)timer=setTimeout(poll,delay)}}
function session(){epoch++;reset();poll()}
window.addEventListener('via-customer-session',session);window.addEventListener('pageshow',poll);document.addEventListener('visibilitychange',()=>{if(document.hidden){clearTimeout(timer);epoch++}else poll()});
window.addEventListener('storage',e=>{if(e.key===key&&key){model=read(key);render();if(!unread().length)hideToast()}else if(e.key&&!e.key.startsWith(prefix)){if(!idOf()){epoch++;reset()}poll()}});
poll();
})();