/* Vía premium hour picker: keeps original time inputs as the source of truth. */
(()=>{'use strict';
 const ids=['home-time','time'];let active=null,previousFocus=null;
 const pad=n=>String(n).padStart(2,'0');
 const dialog=document.createElement('dialog');dialog.className='via-hour-dialog';dialog.setAttribute('aria-labelledby','via-hour-title');
 dialog.innerHTML='<div class="via-hour-head"><div><h2 id="via-hour-title">Hora de recogida</h2><p>Seleccioná la hora de tu traslado</p></div><button type="button" data-action="cancel" aria-label="Cerrar">×</button></div><div class="via-hour-grid"></div><p class="via-hour-error" role="alert" hidden></p><div class="via-hour-actions"><button type="button" data-action="cancel">Cancelar</button><button type="button" data-action="confirm">Confirmar</button></div>';
 document.body.append(dialog);const grid=dialog.querySelector('.via-hour-grid');
 let part='h';const padValue={h:0,m:0};
 grid.classList.add('via-clock-grid');
 grid.innerHTML='<div class="via-clock-tabs"><button type="button" data-part="h" aria-label="Elegir hora"></button><span>:</span><button type="button" data-part="m" aria-label="Elegir minutos"></button></div><p class="via-clock-caption"></p><div class="via-clock-face" role="group" aria-label="Reloj circular"><i class="via-clock-hand"></i><i class="via-clock-center"></i></div><div class="via-clock-fine"><button type="button" data-adjust="-1" aria-label="Disminuir">−</button><span>Ajuste preciso</span><button type="button" data-adjust="1" aria-label="Aumentar">+</button></div>';
 const face=grid.querySelector('.via-clock-face'),hand=grid.querySelector('.via-clock-hand');
 const h=grid.querySelector('[data-part=h]'),m=grid.querySelector('[data-part=m]');
 for(const [key,el,max] of [['h',h,24],['m',m,60]])Object.defineProperty(el,'value',{get:()=>pad(padValue[key]),set:v=>{padValue[key]=(Number(v)+max)%max;draw();}});
 function draw(){
  for(const [key,el] of [['h',h],['m',m]]){el.textContent=pad(padValue[key]);el.setAttribute('aria-pressed',String(key===part));}
  grid.querySelector('.via-clock-caption').textContent=part==='h'?'Elegí la hora · 24 h':'Elegí los minutos';
  face.querySelectorAll('button').forEach(e=>e.remove());
  const chosen=padValue[part],inner=part==='h'&&(chosen===0||chosen>12);
  hand.style.height=inner?'25%':'40%';hand.style.transform='rotate('+(chosen*(part==='h'?30:6))+'deg)';
  for(const v of (part==='h'?Array.from({length:24},(_,i)=>i):Array.from({length:12},(_,i)=>i*5))){
   const rad=part==='h'&&(v===0||v>12)?25:40,angle=v*(part==='h'?30:6)*Math.PI/180;
   const button=document.createElement('button');button.type='button';button.className='via-clock-number'+(rad===25?' inner':'');button.dataset.value=String(v);button.textContent=pad(v);button.style.left=(50+rad*Math.sin(angle))+'%';button.style.top=(50-rad*Math.cos(angle))+'%';button.setAttribute('aria-label',pad(v)+(part==='h'?' horas':' minutos'));button.setAttribute('aria-pressed',String(v===chosen));face.append(button);
  }
 }
 grid.addEventListener('click',e=>{const button=e.target.closest('button');if(button){e.preventDefault();e.stopPropagation();if(button.dataset.part){part=button.dataset.part;draw();}else if(button.dataset.value!==undefined){padValue[part]=Number(button.dataset.value);if(part==='h')part='m';draw();}else if(button.dataset.adjust){const max=part==='h'?24:60;padValue[part]=(padValue[part]+Number(button.dataset.adjust)+max)%max;draw();}return;}
 if(part==='m'&&face.contains(e.target)){const r=face.getBoundingClientRect(),x=e.clientX-r.left-r.width/2,y=e.clientY-r.top-r.height/2;if(Math.hypot(x,y)>r.width*.14){padValue.m=(Math.round(Math.atan2(x,-y)*30/Math.PI)+60)%60;draw();}}
 });
 function open(input){if(dialog.open||input.disabled||input.readOnly)return;active=input;previousFocus=input;part='h';const match=/^(\d{2}):(\d{2})/.exec(input.value);const now=new Date();h.value=match?match[1]:pad(now.getHours());m.value=match?match[2]:pad(now.getMinutes());dialog.querySelector('.via-hour-error').hidden=true;dialog.showModal();h.focus({preventScroll:true});}
 function close(){const focus=previousFocus;active=null;previousFocus=null;dialog.close();focus?.focus({preventScroll:true});}
 dialog.addEventListener('click',e=>{const action=e.target.closest('[data-action]')?.dataset.action;if(!action)return;e.preventDefault();e.stopPropagation();if(action==='cancel')close();if(action==='confirm'&&active){const v=h.value+':'+m.value;const old=active.value;active.value=v;if(!active.validity.valid){const error=dialog.querySelector('.via-hour-error');error.textContent=active.validationMessage||'Revisá la hora seleccionada.';error.hidden=false;active.value=old;return;}active.dispatchEvent(new Event('input',{bubbles:true}));active.dispatchEvent(new Event('change',{bubbles:true}));close();}});
 dialog.addEventListener('cancel',e=>{e.preventDefault();close();});
 // The native close event is queued. Never clear a newly opened dialog's state.
 dialog.addEventListener('close',()=>{if(dialog.open||!active)return;const focus=previousFocus;active=null;previousFocus=null;focus?.focus({preventScroll:true});});
 for(const id of ids){const input=document.getElementById(id);if(!input||input.type!=='time')continue;input.setAttribute('aria-haspopup','dialog');input.classList.add('via-circular-time');
 const wrap=document.createElement('span');wrap.className='via-clock-input-wrap';input.before(wrap);wrap.append(input);
 const trigger=document.createElement('button');trigger.type='button';trigger.className='via-clock-trigger';trigger.dataset.timeFor=id;trigger.setAttribute('aria-label','Elegir hora');trigger.setAttribute('aria-haspopup','dialog');trigger.innerHTML='<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>';wrap.append(trigger);
 trigger.addEventListener('click',e=>{e.preventDefault();e.stopPropagation();open(input);previousFocus=trigger;});input.addEventListener('pointerdown',e=>{e.preventDefault();open(input);});input.addEventListener('click',e=>{e.preventDefault();open(input);});input.addEventListener('keydown',e=>{if(['Enter',' ','ArrowDown'].includes(e.key)){e.preventDefault();open(input);}});
 const label=wrap.closest('label');if(label&&label.querySelectorAll('input').length===1)label.addEventListener('click',e=>{if(e.target.closest('a,button')||e.target===input)return;e.preventDefault();open(input);});
 }
})();

/* V31.4.13: readable home date/time values, original inputs remain authoritative. */
(()=>{
 'use strict';
 const controls=[];
 function setup(id){
  const input=document.getElementById(id);if(!input)return;
  const card=input.closest('.reference-option');if(!card)return;
  let wrap=input.parentElement;
  if(!wrap.classList.contains('via-clock-input-wrap')){
   wrap=document.createElement('span');input.before(wrap);wrap.append(input);
  }
  card.classList.add('via-home-value-card',id==='home-time'?'via-home-time-card':'via-home-date-card');
  wrap.classList.add('via-home-value-wrap');
  const output=document.createElement('span');output.className='via-home-value-readout';output.setAttribute('aria-hidden','true');wrap.append(output);
  const update=()=>{
   const value=input.value;
   const label=id==='home-date'&&/^\d{4}-\d{2}-\d{2}$/.test(value)?value.split('-').reverse().join('/'):id==='home-time'&&/^\d{2}:\d{2}/.test(value)?value.slice(0,5):'—';
   if(output.textContent!==label)output.textContent=label;
  };
  controls.push(update);input.addEventListener('input',update);input.addEventListener('change',update);update();
 }
 function refresh(){controls.forEach(update=>update())}
 function start(){
  setup('home-date');setup('home-time');refresh();
  // Also cover programmatic draft restoration/defaults without modifying native input setters.
  let timer=0;
  const resume=()=>{clearInterval(timer);refresh();if(!document.hidden)timer=setInterval(refresh,250)};
  document.addEventListener('visibilitychange',resume);window.addEventListener('pageshow',resume);
  window.addEventListener('pagehide',()=>clearInterval(timer));resume();
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',start,{once:true});else start();
})();

/* V31.4.14 premium calendar, native input retains authoritative date. */
(()=>{
'use strict';
const pad=n=>String(n).padStart(2,'0'),iso=d=>d.getFullYear()+'-'+pad(d.getMonth()+1)+'-'+pad(d.getDate());
const parse=s=>{if(!/^\d{4}-\d{2}-\d{2}$/.test(s||''))return null;const [y,m,d]=s.split('-').map(Number);const a=new Date(y,m-1,d,12);return iso(a)===s?a:null};
const fmt=(d,options)=>d.toLocaleDateString(ViaLanguage.locale,options);
let input=null,selected='',month=null,focus=null;
const dialog=document.createElement('dialog');dialog.className='via-hour-dialog via-date-dialog';dialog.setAttribute('aria-labelledby','via-date-title');
dialog.innerHTML='<div class="via-hour-head"><div><h2 id="via-date-title">Fecha de recogida</h2><p>Seleccioná el día de tu traslado</p></div><button type="button" data-date-action="cancel" aria-label="Cerrar">×</button></div><div class="via-date-selection" aria-live="polite"></div><div class="via-date-nav"><button type="button" data-date-action="prev" aria-label="Mes anterior">‹</button><strong aria-live="polite"></strong><button type="button" data-date-action="next" aria-label="Mes siguiente">›</button></div><div class="via-date-week" aria-hidden="true"></div><div class="via-date-grid" role="group" aria-label="Días del mes"></div><p class="via-date-error" role="alert" hidden></p><div class="via-hour-actions"><button type="button" data-date-action="cancel">Cancelar</button><button type="button" data-date-action="confirm">Confirmar</button></div>';
document.body.append(dialog);
const get=s=>dialog.querySelector(s),grid=get('.via-date-grid'),preview=get('.via-date-selection'),caption=get('.via-date-nav strong'),error=get('.via-date-error');
for(const day of ({es:'LMMJVSD',en:'MTWTFSS',pt:'STQQSSD'})[ViaLanguage.code]){const e=document.createElement('span');e.textContent=day;get('.via-date-week').append(e)}
function valid(v){if(!input||!parse(v))return false;const copy=input.cloneNode();copy.value=v;return copy.validity.valid}
function first(d){return new Date(d.getFullYear(),d.getMonth(),1,12)}
function render(){
 const y=month.getFullYear(),m=month.getMonth(),now=iso(new Date()),date=parse(selected);
 preview.textContent=date?fmt(date,{weekday:'long',day:'numeric',month:'long',year:'numeric'}):'Elegí una fecha';
 caption.textContent=fmt(month,{month:'long',year:'numeric'});
 grid.replaceChildren();
 const offset=(month.getDay()+6)%7,count=new Date(y,m+1,0).getDate();
 for(let i=0;i<42;i++){const e=document.createElement(i>=offset&&i<offset+count?'button':'span');if(e.tagName==='BUTTON'){const d=new Date(y,m,i-offset+1,12),v=iso(d);e.type='button';e.textContent=String(d.getDate());e.dataset.date=v;e.disabled=!valid(v);e.setAttribute('aria-label',fmt(d,{dateStyle:'full'}));e.setAttribute('aria-pressed',String(v===selected));if(v===now)e.classList.add('via-date-today')}else{e.setAttribute('aria-hidden','true')}grid.append(e)}
 const min=parse(input.min),max=parse(input.max);
 get('[data-date-action=prev]').disabled=!!min&&month<=first(min);
 get('[data-date-action=next]').disabled=!!max&&month>=first(max);
 get('[data-date-action=confirm]').disabled=!valid(selected);
}
function open(el){if(dialog.open||el.disabled||el.readOnly)return;input=el;focus=el;selected=el.value;month=first(parse(selected)||parse(el.min)||new Date());error.hidden=true;render();dialog.showModal();(grid.querySelector('[aria-pressed=true]:not(:disabled)')||grid.querySelector('button:not(:disabled)')||get('[data-date-action=next]')).focus({preventScroll:true})}
function close(){const f=focus;input=null;focus=null;dialog.close();f?.focus({preventScroll:true})}
dialog.addEventListener('cancel',e=>{e.preventDefault();close()});
dialog.addEventListener('click',e=>{const b=e.target.closest('button');if(!b||b.disabled)return;e.preventDefault();const a=b.dataset.dateAction;if(b.dataset.date){selected=b.dataset.date;error.hidden=true;render();grid.querySelector('[aria-pressed=true]')?.focus({preventScroll:true});return}if(a==='cancel')return close();if(a==='prev'||a==='next'){month=new Date(month.getFullYear(),month.getMonth()+(a==='next'?1:-1),1,12);render();return}if(a==='confirm'&&input){if(!valid(selected)){error.textContent='Revisá la fecha seleccionada.';error.hidden=false;return}input.value=selected;input.dispatchEvent(new Event('input',{bubbles:true}));input.dispatchEvent(new Event('change',{bubbles:true}));close()}});
function init(){for(const id of ['home-date','date']){const el=document.getElementById(id);if(!el||el.type!=='date')continue;el.setAttribute('aria-haspopup','dialog');el.classList.add('via-premium-date');for(const type of ['pointerdown','click'])el.addEventListener(type,e=>{e.preventDefault();open(el)});el.addEventListener('keydown',e=>{if(['Enter',' ','ArrowDown'].includes(e.key)){e.preventDefault();open(el)}});el.closest('label')?.addEventListener('click',e=>{if(e.target===el||e.target.closest('button,a'))return;e.preventDefault();open(el)})}
const home=document.getElementById('home-passengers');if(home){const card=home.closest('.reference-option');card?.classList.add('via-home-value-card','via-home-passenger-card');}}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();
})();
