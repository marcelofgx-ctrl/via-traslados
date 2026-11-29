/* Vía premium hour picker: keeps original time inputs as the source of truth. */
(()=>{'use strict';
 const ids=['home-time','time'];let active=null,previousFocus=null;
 const pad=n=>String(n).padStart(2,'0');
 const dialog=document.createElement('dialog');dialog.className='via-hour-dialog';dialog.setAttribute('aria-labelledby','via-hour-title');
 dialog.innerHTML='<div class="via-hour-head"><div><h2 id="via-hour-title">Hora de recogida</h2><p>Seleccioná la hora de tu traslado</p></div><button type="button" data-action="cancel" aria-label="Cerrar">×</button></div><div class="via-hour-grid"></div><p class="via-hour-error" role="alert" hidden></p><div class="via-hour-actions"><button type="button" data-action="cancel">Cancelar</button><button type="button" data-action="confirm">Confirmar</button></div>';
 document.body.append(dialog);const grid=dialog.querySelector('.via-hour-grid');
 for(const [label,max,key] of [['Horas',24,'h'],['Minutos',60,'m']]){
  const col=document.createElement('div');col.className='via-hour-column';col.textContent=label;
  const wheel=document.createElement('div');wheel.className='via-hour-wheel';wheel.dataset.part=key;wheel.setAttribute('role','spinbutton');wheel.setAttribute('aria-label',label);wheel.setAttribute('aria-valuemin','0');wheel.setAttribute('aria-valuemax',String(max-1));wheel.tabIndex=0;
  const prev=document.createElement('button'),value=document.createElement('output'),next=document.createElement('button');prev.type=next.type='button';prev.textContent='⌃';next.textContent='⌄';prev.setAttribute('aria-label','Anterior '+label);next.setAttribute('aria-label','Siguiente '+label);
  let n=0;Object.defineProperty(wheel,'value',{get:()=>pad(n),set:v=>{n=((Number(v)||0)%max+max)%max;value.textContent=pad(n);wheel.setAttribute('aria-valuenow',String(n));}});wheel.value=0;prev.onclick=e=>{e.preventDefault();e.stopPropagation();wheel.value=n-1;};next.onclick=e=>{e.preventDefault();e.stopPropagation();wheel.value=n+1;};
  wheel.addEventListener('keydown',e=>{if(e.key==='ArrowUp'||e.key==='ArrowDown'){e.preventDefault();wheel.value=n+(e.key==='ArrowUp'?-1:1);}});let y=null;wheel.addEventListener('touchstart',e=>{y=e.changedTouches[0].clientY},{passive:true});wheel.addEventListener('touchend',e=>{if(y!==null){const delta=y-e.changedTouches[0].clientY;if(Math.abs(delta)>24)wheel.value=n+Math.sign(delta)*Math.max(1,Math.round(Math.abs(delta)/35));}y=null;},{passive:true});
  wheel.append(prev,value,next);col.append(wheel);grid.append(col);
 }
 const h=grid.querySelector('[data-part=h]'),m=grid.querySelector('[data-part=m]');
 function open(input){if(dialog.open||input.disabled||input.readOnly)return;active=input;previousFocus=input;const match=/^(\d{2}):(\d{2})/.exec(input.value);const now=new Date();h.value=match?match[1]:pad(now.getHours());m.value=match?match[2]:pad(now.getMinutes());dialog.querySelector('.via-hour-error').hidden=true;dialog.showModal();h.focus();}
 function close(){const focus=previousFocus;active=null;previousFocus=null;dialog.close();focus?.focus({preventScroll:true});}
 dialog.addEventListener('click',e=>{const action=e.target.closest('[data-action]')?.dataset.action;if(!action)return;e.preventDefault();e.stopPropagation();if(action==='cancel')close();if(action==='confirm'&&active){const v=h.value+':'+m.value;const old=active.value;active.value=v;if(!active.validity.valid){const error=dialog.querySelector('.via-hour-error');error.textContent=active.validationMessage||'Revisá la hora seleccionada.';error.hidden=false;active.value=old;return;}active.dispatchEvent(new Event('input',{bubbles:true}));active.dispatchEvent(new Event('change',{bubbles:true}));close();}});
 dialog.addEventListener('cancel',e=>{e.preventDefault();close();});
 // The native close event is queued. Never clear a newly opened dialog's state.
 dialog.addEventListener('close',()=>{if(dialog.open||!active)return;const focus=previousFocus;active=null;previousFocus=null;focus?.focus({preventScroll:true});});
 for(const id of ids){const input=document.getElementById(id);if(!input||input.type!=='time')continue;input.setAttribute('aria-haspopup','dialog');input.addEventListener('pointerdown',e=>{e.preventDefault();open(input);});input.addEventListener('click',e=>{e.preventDefault();open(input);});input.addEventListener('keydown',e=>{if(['Enter',' ','ArrowDown'].includes(e.key)){e.preventDefault();open(input);}});}
})();
