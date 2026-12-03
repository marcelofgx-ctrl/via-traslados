(()=>{'use strict';
const S=window.ViaStore,root=document.getElementById('status-container'),id=new URLSearchParams(location.search).get('id');
if(document.body.dataset.page!=='booking'||!S||!root||!id||S.isDemo()||typeof S.scheduleChange!=='function')return;
const el=(tag,cls,txt)=>{const e=document.createElement(tag);if(cls)e.className=cls;if(txt!=null)e.textContent=txt;return e};
const button=(txt,cls,fn)=>{const e=el('button',cls,txt);e.type='button';e.onclick=fn;return e};
const fmtDate=s=>{const d=new Date(s+'T12:00:00-03:00');return Number.isNaN(d.getTime())?s:d.toLocaleDateString('es-UY',{weekday:'short',day:'numeric',month:'short',timeZone:'America/Montevideo'})};
const fmt=v=>fmtDate(v.date)+' · '+v.time;
const money=n=>'$ '+Number(n).toLocaleString('es-UY')+' UYU';
const eligible=b=>b&&['quoted','accepted','confirmed'].includes(b.status);
const pending=n=>['pending_driver','pending_passenger'].includes(n?.state);
const currentDay=()=>new Intl.DateTimeFormat('en-CA',{timeZone:'America/Montevideo',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());
let latest=null,signature='',dialog=null,busy=false,model=null,querySeq=0;
const get=S.get.bind(S);
S.get=async function(bid){const b=await get(bid);if(bid===id){latest=b;const key=JSON.stringify([b?.status,b?.date,b?.time,b?.price,b?.scheduleNegotiation]);if(key!==signature){signature=key;model=null;const seq=++querySeq;if(eligible(b))S.scheduleChange(id).then(x=>{if(seq===querySeq){model=x;decorate()}}).catch(()=>{});}queueMicrotask(decorate)}return b};
function refresh(){signature='';document.getElementById('refresh-status')?.click();window.dispatchEvent(new Event('via-updated'))}
function compare(from,to,label){
 const row=el('div','via-neg-compare');
 for(const [title,val] of [['Vigente',from],[label,to]]){const item=el('div','via-neg-slot');item.append(el('small','',title),el('span','',fmtDate(val.date)),el('strong','',val.time));row.append(item);if(title==='Vigente')row.append(el('span','via-neg-arrow','→'))}
 return row
}
function decorate(){
 const facts=root.querySelector('.via-trip-facts'),existing=root.querySelector('.via-neg-section');
 if(!facts||!latest){existing?.remove();return}
 const n=model?.negotiation||latest.scheduleNegotiation;
 const key=JSON.stringify([latest.status,model?.canRequest,n?.id,n?.revision,n?.state]);
 if(existing?.dataset.key===key)return;
 existing?.remove();
 if(!n&&!model?.canRequest)return;
 const section=el('section','via-neg-section');section.dataset.key=key;
 if(n){
  const status={pending_driver:'Cambio pendiente del conductor',pending_passenger:'El conductor propone una alternativa',approved:'Modificación confirmada',rejected:'Cambio rechazado',withdrawn:'Solicitud retirada',expired:'Solicitud de cambio vencida'}[n.state];
  if(status){section.append(el('strong','via-neg-heading',status));
  if(n.state==='approved'||pending(n)){
   section.append(compare(n.original,n.alternative||n.requested,n.state==='approved'?'Confirmado':n.alternative?'Alternativa':'Solicitado'));
   if(n.alternative&&n.alternative.price!==n.original.price)section.append(el('p','via-neg-price','Importe: '+money(n.original.price)+' → '+money(n.alternative.price)));
  }
  if(pending(n))section.append(el('p','via-neg-note','La reserva vigente se mantiene hasta confirmar el cambio.'));
  if(n.state==='pending_passenger'&&eligible(latest)){
   const actions=el('div','via-neg-actions');actions.append(button('Rechazar','via-neg-danger',()=>confirmAction(n,'reject')),button('Aceptar alternativa','via-neg-primary',()=>confirmAction(n,'accept')));section.append(actions);
  }
  if(n.state==='pending_driver'&&eligible(latest))section.append(button('Retirar solicitud','via-neg-secondary',()=>confirmAction(n,'withdraw')));
  }
 }
 if(model?.canRequest&&eligible(latest)&&!pending(n))section.append(button('✎  Solicitar cambio de fecha u hora','via-neg-secondary',openRequest));
 if(section.childElementCount)facts.insertAdjacentElement('afterend',section)
}
new MutationObserver(decorate).observe(root,{childList:true,subtree:true});
function makeDialog(title,subtitle){
 if(dialog)return null;const d=el('dialog','via-neg-dialog');dialog=d;d.setAttribute('aria-label',title);
 d.append(el('h2','',title),el('p','via-neg-note',subtitle));d.addEventListener('close',()=>{d.remove();if(dialog===d)dialog=null;busy=false});d.addEventListener('cancel',e=>{if(busy)e.preventDefault()});document.body.append(d);return d
}
function actions(d,confirm,fn){const msg=el('p','via-neg-note');msg.setAttribute('role','status');const bar=el('div','via-neg-actions'),back=button('Volver','via-neg-secondary',()=>{if(!busy)d.close()}),go=button(confirm,'via-neg-primary',async()=>{if(busy)return;try{const payload=fn();if(!payload)return;busy=true;back.disabled=go.disabled=true;msg.textContent='Procesando…';await S.scheduleChange(id,payload);d.close();refresh()}catch(e){msg.textContent=e.message||'No se pudo completar la operación.';busy=false;back.disabled=go.disabled=false}});bar.append(back,go);d.append(msg,bar)}
function confirmAction(n,action){const d=makeDialog(action==='accept'?'Confirmar alternativa':action==='reject'?'Rechazar alternativa':'Retirar solicitud',action==='accept'?'Al confirmar se actualizarán la fecha, hora y condiciones indicadas.':'Se mantendrá la reserva original.');if(!d)return;if(action==='accept'){d.append(compare(n.original,n.alternative,'Nuevo horario'),el('p','via-neg-price',money(n.alternative.price)))}actions(d,action==='accept'?'Confirmar cambio':action==='reject'?'Rechazar':'Retirar',()=>({action,id:n.id,revision:n.revision}));d.showModal()}
function openRequest(){
 const d=makeDialog('Solicitar modificación','La fecha original se mantiene hasta que el conductor apruebe el cambio.');if(!d)return;
 d.append(el('div','via-neg-original','Reserva vigente · '+fmt(latest)));
 const fields=el('div','via-neg-fields');
 const date=el('input');date.type='date';date.value=latest.date;date.min=currentDay();date.required=true;
 const time=el('input');time.type='time';time.value=latest.time;time.required=true;
 for(const [label,input] of [['Nueva fecha',date],['Nueva hora',time]]){const field=el('label','via-neg-field',label);field.append(input);fields.append(field)}
 const note=el('textarea','via-neg-note-input');note.placeholder='Comentario opcional';note.maxLength=400;note.rows=2;
 const summary=el('div','via-neg-original');function update(){summary.textContent='Tu propuesta · '+fmt({date:date.value,time:time.value})}date.oninput=time.oninput=update;update();d.append(fields,summary,note);
 actions(d,'Enviar solicitud',()=>{if(!date.validity.valid||!time.validity.valid||Date.parse(date.value+'T'+time.value+':00-03:00')<=Date.now()||date.value===latest.date&&time.value===latest.time){date.reportValidity();throw Error('Elegí una fecha u hora futura diferente.')}return {action:'request',date:date.value,time:time.value,note:note.value.trim()}});d.showModal()
}
})();
