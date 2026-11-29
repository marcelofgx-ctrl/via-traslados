/* Vía premium hour picker: keeps original time inputs as the source of truth. */
(()=>{'use strict';
 const ids=['home-time','time'];let active=null,previousFocus=null;
 const pad=n=>String(n).padStart(2,'0');
 const dialog=document.createElement('dialog');dialog.className='via-hour-dialog';dialog.setAttribute('aria-labelledby','via-hour-title');
 dialog.innerHTML='<div class="via-hour-head"><div><h2 id="via-hour-title">Hora de recogida</h2><p>Seleccioná la hora de tu traslado</p></div><button type="button" data-action="cancel" aria-label="Cerrar">×</button></div><div class="via-hour-grid"></div><div class="via-hour-actions"><button type="button" data-action="cancel">Cancelar</button><button type="button" data-action="confirm">Confirmar</button></div>';
 document.body.append(dialog);const grid=dialog.querySelector('.via-hour-grid');
 for(const [label,max,key] of [['Horas',24,'h'],['Minutos',60,'m']]){
  const col=document.createElement('label');col.className='via-hour-column';col.textContent=label;
  const select=document.createElement('select');select.dataset.part=key;select.setAttribute('aria-label',label);
  for(let n=0;n<max;n++){const o=document.createElement('option');o.value=pad(n);o.textContent=pad(n);select.append(o);}
  col.append(select);grid.append(col);
 }
 const h=grid.querySelector('[data-part=h]'),m=grid.querySelector('[data-part=m]');
 function open(input){if(dialog.open||input.disabled||input.readOnly)return;active=input;previousFocus=input;const match=/^(\d{2}):(\d{2})/.exec(input.value);const now=new Date();h.value=match?match[1]:pad(now.getHours());m.value=match?match[2]:pad(now.getMinutes());dialog.showModal();h.focus();}
 function close(){dialog.close();}
 dialog.addEventListener('click',e=>{const action=e.target.closest('[data-action]')?.dataset.action;if(action==='cancel')close();if(action==='confirm'&&active){const v=h.value+':'+m.value;const old=active.value;active.value=v;if(!active.validity.valid){active.value=old;return;}active.dispatchEvent(new Event('input',{bubbles:true}));active.dispatchEvent(new Event('change',{bubbles:true}));close();}});
 dialog.addEventListener('close',()=>{active=null;previousFocus?.focus({preventScroll:true});previousFocus=null;});
 for(const id of ids){const input=document.getElementById(id);if(!input||input.type!=='time')continue;input.setAttribute('aria-haspopup','dialog');input.addEventListener('click',e=>{e.preventDefault();open(input);});input.addEventListener('keydown',e=>{if(['Enter',' ','ArrowDown'].includes(e.key)){e.preventDefault();open(input);}});}
})();
