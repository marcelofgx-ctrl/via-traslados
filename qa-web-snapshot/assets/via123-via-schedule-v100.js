(()=>{'use strict';
if(document.body.dataset.page!=='booking')return;
const S=window.ViaStore,container=document.getElementById('status-container'),id=new URLSearchParams(location.search).get('id');
if(!S||!container||!id||S.isDemo()||typeof S.reschedule!=='function')return;
const get=S.get.bind(S);let current=null,dialog=null,saving=false,opening=false;
function make(tag,cls,txt){const e=document.createElement(tag);if(cls)e.className=cls;if(txt)e.textContent=txt;return e}
function eligible(b){return b?.id===id&&b.status==='requested'&&b.canReschedule===true&&Number.isSafeInteger(b.scheduleRevision)}
function today(){const p=new Intl.DateTimeFormat('en-CA',{timeZone:'America/Montevideo',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());const v=Object.fromEntries(p.map(x=>[x.type,x.value]));return v.year+'-'+v.month+'-'+v.day}

const pad=n=>String(n).padStart(2,'0');
function dayLabel(v){const [y,m,d]=v.split('-');return d+'/'+m+'/'+y}
function field(kind,value){
 const wrap=make('div','via-editor-field'),label=make('span','via-editor-label',kind==='date'?'Nueva fecha':'Nueva hora'),input=make('input','');input.type='hidden';input.value=value;
 const trigger=make('button','via-editor-trigger',kind==='date'?dayLabel(value):value+' h');trigger.type='button';trigger.setAttribute('aria-label',label.textContent);trigger.setAttribute('aria-haspopup','dialog');
 wrap.append(label,trigger,input);
 trigger.onclick=()=>pick(kind,input.value,v=>{input.value=v;trigger.textContent=kind==='date'?dayLabel(v):v+' h'});
 return {wrap,input,trigger};
}
function pick(kind,value,commit){
 const d=make('dialog','via-editor-picker');d.setAttribute('aria-label',kind==='date'?'Seleccionar fecha':'Seleccionar hora');const title=make('h3','',kind==='date'?'Seleccioná la fecha':'Seleccioná la hora');
 const content=make('div','via-editor-content'),actions=make('div','via-schedule-actions'),cancel=make('button','via-schedule-cancel','Cancelar'),ok=make('button','via-schedule-save','Aceptar');cancel.type=ok.type='button';actions.append(cancel,ok);d.append(title,content,actions);document.body.append(d);
 let selected=value;const min=today(),max=new Date(Date.parse(min+'T12:00:00Z')+366*86400000).toISOString().slice(0,10);
 if(kind==='date'){
  let [y,m]=value.split('-').map(Number);m--;
  const dateKey=(y,m,n)=>y+'-'+pad(m+1)+'-'+pad(n);
  function render(){
   content.replaceChildren();const nav=make('div','via-editor-month'),prev=make('button','','‹'),next=make('button','','›'),heading=make('strong','',new Intl.DateTimeFormat(ViaLanguage.locale,{month:'long',year:'numeric',timeZone:'UTC'}).format(new Date(Date.UTC(y,m,1))));
   prev.type=next.type='button';prev.setAttribute('aria-label','Mes anterior');next.setAttribute('aria-label','Mes siguiente');prev.disabled=dateKey(y,m,1).slice(0,7)<=min.slice(0,7);next.disabled=dateKey(y,m,1).slice(0,7)>=max.slice(0,7);
   function move(delta){const a=new Date(Date.UTC(y,m+delta,1));y=a.getUTCFullYear();m=a.getUTCMonth();render()}
   prev.onclick=()=>move(-1);next.onclick=()=>move(1);nav.append(prev,heading,next);content.append(nav);
   const grid=make('div','via-editor-calendar');for(const w of ['Lu','Ma','Mi','Ju','Vi','Sá','Do'])grid.append(make('span','',w));
   const offset=(new Date(Date.UTC(y,m,1)).getUTCDay()+6)%7,last=new Date(Date.UTC(y,m+1,0)).getUTCDate();for(let i=0;i<offset;i++)grid.append(make('span',''));
   for(let n=1;n<=last;n++){const v=dateKey(y,m,n),b=make('button','',String(n));b.type='button';b.dataset.date=v;b.disabled=v<min||v>max;b.setAttribute('aria-pressed',String(selected===v));b.onclick=()=>{selected=v;render()};grid.append(b)}content.append(grid);ok.disabled=selected<min||selected>max;
  }render();
 }else{
  let [h,m]=value.split(':').map(Number),part='h';
  function render(){
   content.replaceChildren();const parts=make('div','via-editor-clock-parts'),hours=make('button','',pad(h)),minutes=make('button','',pad(m));hours.type=minutes.type='button';hours.setAttribute('aria-pressed',String(part==='h'));minutes.setAttribute('aria-pressed',String(part==='m'));hours.setAttribute('aria-label','Horas');minutes.setAttribute('aria-label','Minutos');hours.onclick=()=>{part='h';render()};minutes.onclick=()=>{part='m';render()};parts.append(hours,make('span','',':'),minutes);content.append(parts);
   const face=make('div','via-editor-face');face.setAttribute('aria-label',part==='h'?'Horas de 00 a 23':'Minutos');
   for(let i=0;i<(part==='h'?24:12);i++){
    const n=part==='h'?i:i*5,angle=(i%12)*Math.PI/6,rad=part==='h'&&(i===0||i>12)?26:41,button=make('button','',pad(n));button.type='button';button.style.left=(50+rad*Math.sin(angle))+'%';button.style.top=(50-rad*Math.cos(angle))+'%';button.setAttribute('aria-pressed',String(n===(part==='h'?h:m)));button.dataset.value=String(n);button.onclick=()=>{if(part==='h'){h=n;part='m'}else m=n;selected=pad(h)+':'+pad(m);render()};face.append(button);
   }content.append(face);
   const fine=make('label','via-editor-fine','Minutos exactos'),num=make('input','');num.type='number';num.inputMode='numeric';num.min='0';num.max='59';num.step='1';num.value=String(m);num.setAttribute('aria-label','Minutos exactos');num.oninput=()=>{const n=Number(num.value);ok.disabled=num.value===''||!Number.isInteger(n)||n<0||n>59;if(!ok.disabled){m=n;selected=pad(h)+':'+pad(m);minutes.textContent=pad(m);for(const b of face.querySelectorAll('button'))if(part==='m')b.setAttribute('aria-pressed',String(Number(b.dataset.value)===m))}};fine.append(num);content.append(fine);ok.disabled=false;
  }render();
 }
 cancel.onclick=()=>d.close();ok.onclick=()=>{commit(selected);d.close()};d.addEventListener('close',()=>d.remove(),{once:true});d.showModal();
}
const historyKey='via-schedule-change:'+id;
function history(b){let x=b.scheduleChange;try{if(!x)x=JSON.parse(sessionStorage.getItem(historyKey)||'null')}catch{}return x&&x.newDate===b.date&&x.newTime===b.time&&(x.oldDate!==x.newDate||x.oldTime!==x.newTime)?x:null}
function showHistory(box,b){const x=history(b),old=box.querySelector('.via-editor-history');box.classList.toggle('via-editor-changed',!!x);if(!x){old?.remove();return}const text=(x.oldDate===x.newDate?x.oldTime:dayLabel(x.oldDate)+' '+x.oldTime)+' → '+(x.oldDate===x.newDate?x.newTime:dayLabel(x.newDate)+' '+x.newTime);if(old?.dataset.change===text)return;old?.remove();const tag=make('div','via-editor-history');tag.dataset.change=text;tag.append(make('span','via-editor-history-label','Horario modificado'),make('span','via-editor-history-values',text));tag.setAttribute('aria-label','Horario modificado: '+text);box.append(tag)}

function refresh(){document.getElementById('refresh-status')?.click();window.dispatchEvent(new Event('via-updated'))}
function decorate(){
 const box=container.querySelector('.via-trip-facts>div:first-child'),label=box?.querySelector('small');
 if(!box||!label||!/^FECHA Y HORA$/i.test(ViaLanguage.source(label).trim()))return;
 showHistory(box,current||{});let button=box.querySelector('.via-schedule-edit');
 if(!eligible(current)||container.querySelector('[data-booking-status]')?.dataset.bookingStatus!=='requested'){button?.remove();box.classList.remove('via-schedule-editable');return}
 if(button)return;
 button=make('button','via-schedule-edit');button.type='button';button.setAttribute('aria-label','Modificar fecha y hora');button.title='Modificar fecha y hora';
 button.innerHTML='<svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M8 2v4M16 2v4M3 10h18M11 22H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v5"/><circle cx="17" cy="17" r="5"/><path d="M17 14v3l2 1"/></svg>';
 button.append(make('span','via-editor-edit-label','Modificar'));button.addEventListener('click',open);label.insertAdjacentElement('afterend',button);box.classList.add('via-schedule-editable');
}
S.get=async function(bookingId){const b=await get(bookingId);if(bookingId===id){current=b;queueMicrotask(decorate)}return b};
new MutationObserver(decorate).observe(container,{childList:true,subtree:true});
async function open(){
 if(dialog||opening)return;opening=true;
 try{current=await get(id);if(!eligible(current)){refresh();return}show(current)}
 catch(e){window.alert(ViaLanguage.translate(e.message||'No se pudo consultar la reserva.'))}
 finally{opening=false}
}
function show(b){
 dialog=make('dialog','via-schedule-dialog');dialog.setAttribute('aria-labelledby','via-schedule-title');
 const title=make('h2','', 'Modificar fecha y hora');title.id='via-schedule-title';
 const intro=make('p','via-schedule-note','Podés cambiar el horario mientras la solicitud no haya sido cotizada.');
 const form=make('form','via-schedule-form'),df=field('date',b.date),tf=field('time',b.time),date=df.input,time=tf.input;const dateLabel=df.wrap,timeLabel=tf.wrap;
 const feedback=make('p','via-schedule-feedback');feedback.setAttribute('role','status');feedback.setAttribute('aria-live','polite');
 const actions=make('div','via-schedule-actions'),cancel=make('button','via-schedule-cancel','Cancelar'),save=make('button','via-schedule-save','Guardar cambios');
 cancel.type='button';save.type='submit';actions.append(cancel,save);form.append(dateLabel,timeLabel,feedback,actions);dialog.append(title,intro,form);document.body.append(dialog);
 const d=dialog;d.addEventListener('close',()=>{d.remove();if(dialog===d)dialog=null;saving=false});
 d.addEventListener('cancel',e=>{if(saving)e.preventDefault()});
 cancel.addEventListener('click',()=>{if(!saving)d.close()});
 form.addEventListener('submit',async e=>{
  e.preventDefault();if(saving)return;
  if(!date.value||!time.value||Date.parse(date.value+'T'+time.value+':00-03:00')<=Date.now()){feedback.textContent='Elegí una fecha y hora futura.';return}
  saving=true;save.disabled=cancel.disabled=true;df.trigger.disabled=tf.trigger.disabled=true;feedback.textContent='Guardando horario…';
  try{await S.reschedule(id,{date:date.value,time:time.value,scheduleRevision:b.scheduleRevision});try{if(b.date!==date.value||b.time!==time.value)sessionStorage.setItem(historyKey,JSON.stringify({oldDate:b.date,oldTime:b.time,newDate:date.value,newTime:time.value}))}catch{}feedback.textContent='Horario actualizado.';refresh();save.textContent='Guardado';setTimeout(()=>{if(d.open)d.close()},650)}
  catch(err){feedback.textContent=err.message||'No se pudo guardar.';if(err.status===409){refresh();save.disabled=true;cancel.disabled=false;cancel.textContent='Cerrar';saving=false;return}save.disabled=cancel.disabled=df.trigger.disabled=tf.trigger.disabled=false;saving=false}
 });
 d.showModal();
}
decorate();
})();
