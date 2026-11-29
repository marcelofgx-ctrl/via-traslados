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
