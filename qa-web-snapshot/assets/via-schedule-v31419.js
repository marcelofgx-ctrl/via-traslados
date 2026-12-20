(()=>{'use strict';
if(document.body.dataset.page!=='booking')return;
const S=window.ViaStore,container=document.getElementById('status-container'),id=new URLSearchParams(location.search).get('id');
if(!S||!container||!id||S.isDemo()||typeof S.reschedule!=='function')return;
const get=S.get.bind(S);let current=null,dialog=null,saving=false,opening=false;
function make(tag,cls,txt){const e=document.createElement(tag);if(cls)e.className=cls;if(txt)e.textContent=txt;return e}
function eligible(b){return b?.id===id&&b.status==='requested'&&b.canReschedule===true&&Number.isSafeInteger(b.scheduleRevision)}
function today(){const p=new Intl.DateTimeFormat('en-CA',{timeZone:'America/Montevideo',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());const v=Object.fromEntries(p.map(x=>[x.type,x.value]));return v.year+'-'+v.month+'-'+v.day}
function refresh(){document.getElementById('refresh-status')?.click();window.dispatchEvent(new Event('via-updated'))}
function decorate(){
 const box=container.querySelector('.via-trip-facts>div:first-child'),label=box?.querySelector('small');
 if(!box||!label||!/^FECHA Y HORA$/i.test(label.textContent.trim()))return;
 let button=box.querySelector('.via-schedule-edit');
 if(!eligible(current)||container.querySelector('[data-booking-status]')?.dataset.bookingStatus!=='requested'){button?.remove();return}
 if(button)return;
 button=make('button','via-schedule-edit');button.type='button';button.setAttribute('aria-label','Modificar fecha y hora');button.title='Modificar fecha y hora';
 button.innerHTML='<svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m15 5 4 4M4 20l4.5-1 12-12a2.8 2.8 0 0 0-4-4l-12 12L4 20Z"/></svg>';
 button.append(make('span','','Modificar'));button.addEventListener('click',open);label.insertAdjacentElement('afterend',button);box.classList.add('via-schedule-editable');
}
S.get=async function(bookingId){const b=await get(bookingId);if(bookingId===id){current=b;queueMicrotask(decorate)}return b};
new MutationObserver(decorate).observe(container,{childList:true,subtree:true});
async function open(){
 if(dialog||opening)return;opening=true;
 try{current=await get(id);if(!eligible(current)){refresh();return}show(current)}
 catch(e){window.alert(e.message||'No se pudo consultar la reserva.')}
 finally{opening=false}
}
function show(b){
 dialog=make('dialog','via-schedule-dialog');dialog.setAttribute('aria-labelledby','via-schedule-title');
 const title=make('h2','', 'Modificar fecha y hora');title.id='via-schedule-title';
 const intro=make('p','via-schedule-note','Podés cambiar el horario mientras la solicitud no haya sido cotizada.');
 const form=make('form','via-schedule-form');const date=make('input','');date.type='date';date.required=true;date.min=today();date.value=b.date;
 const time=make('input','');time.type='time';time.required=true;time.value=b.time;
 const dateLabel=make('label','','Nueva fecha');dateLabel.append(date);
 const timeLabel=make('label','','Nueva hora');timeLabel.append(time);
 const feedback=make('p','via-schedule-feedback');feedback.setAttribute('role','status');feedback.setAttribute('aria-live','polite');
 const actions=make('div','via-schedule-actions'),cancel=make('button','via-schedule-cancel','Cancelar'),save=make('button','via-schedule-save','Guardar cambios');
 cancel.type='button';save.type='submit';actions.append(cancel,save);form.append(dateLabel,timeLabel,feedback,actions);dialog.append(title,intro,form);document.body.append(dialog);
 const d=dialog;d.addEventListener('close',()=>{d.remove();if(dialog===d)dialog=null;saving=false});
 d.addEventListener('cancel',e=>{if(saving)e.preventDefault()});
 cancel.addEventListener('click',()=>{if(!saving)d.close()});
 form.addEventListener('submit',async e=>{
  e.preventDefault();if(saving)return;
  if(!date.value||!time.value||Date.parse(date.value+'T'+time.value+':00-03:00')<=Date.now()){feedback.textContent='Elegí una fecha y hora futura.';return}
  saving=true;save.disabled=cancel.disabled=true;date.disabled=time.disabled=true;feedback.textContent='Guardando horario…';
  try{await S.reschedule(id,{date:date.value,time:time.value,scheduleRevision:b.scheduleRevision});feedback.textContent='Horario actualizado.';refresh();save.textContent='Guardado';setTimeout(()=>{if(d.open)d.close()},650)}
  catch(err){feedback.textContent=err.message||'No se pudo guardar.';if(err.status===409){refresh();save.disabled=true;cancel.disabled=false;cancel.textContent='Cerrar';saving=false;return}save.disabled=cancel.disabled=date.disabled=time.disabled=false;saving=false}
 });
 d.showModal();
}
decorate();
})();