/* V31.4.14 premium calendar, native input retains authoritative date. */
(()=>{
'use strict';
const pad=n=>String(n).padStart(2,'0'),iso=d=>d.getFullYear()+'-'+pad(d.getMonth()+1)+'-'+pad(d.getDate());
const parse=s=>{if(!/^\d{4}-\d{2}-\d{2}$/.test(s||''))return null;const [y,m,d]=s.split('-').map(Number);const a=new Date(y,m-1,d,12);return iso(a)===s?a:null};
const fmt=(d,options)=>d.toLocaleDateString('es-UY',options);
let input=null,selected='',month=null,focus=null;
const dialog=document.createElement('dialog');dialog.className='via-hour-dialog via-date-dialog';dialog.setAttribute('aria-labelledby','via-date-title');
dialog.innerHTML='<div class="via-hour-head"><div><h2 id="via-date-title">Fecha de recogida</h2><p>Seleccioná el día de tu traslado</p></div><button type="button" data-date-action="cancel" aria-label="Cerrar">×</button></div><div class="via-date-selection" aria-live="polite"></div><div class="via-date-nav"><button type="button" data-date-action="prev" aria-label="Mes anterior">‹</button><strong aria-live="polite"></strong><button type="button" data-date-action="next" aria-label="Mes siguiente">›</button></div><div class="via-date-week" aria-hidden="true"></div><div class="via-date-grid" role="group" aria-label="Días del mes"></div><p class="via-date-error" role="alert" hidden></p><div class="via-hour-actions"><button type="button" data-date-action="cancel">Cancelar</button><button type="button" data-date-action="confirm">Confirmar</button></div>';
document.body.append(dialog);
const get=s=>dialog.querySelector(s),grid=get('.via-date-grid'),preview=get('.via-date-selection'),caption=get('.via-date-nav strong'),error=get('.via-date-error');
for(const day of ['L','M','M','J','V','S','D']){const e=document.createElement('span');e.textContent=day;get('.via-date-week').append(e)}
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
