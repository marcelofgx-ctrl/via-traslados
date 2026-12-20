(()=>{'use strict';if(document.body.dataset.page!=='mine')return;
const list=document.getElementById('mine-list'),menu=document.getElementById('header-menu'),toggle=document.getElementById('menu-toggle');
if(toggle&&menu){toggle.addEventListener('click',()=>{const open=menu.classList.toggle('hidden')===false;toggle.setAttribute('aria-expanded',String(open))});document.addEventListener('keydown',e=>{if(e.key==='Escape'){menu.classList.add('hidden');toggle.setAttribute('aria-expanded','false')}})}
if(!list)return;
const labelMap={'cotización enviada':'Cotización recibida','presupuesto enviado':'Cotización recibida','oferta enviada':'Cotización recibida'};
function decorate(){
 for(const a of list.querySelectorAll('a.via-booking-card')){
  if(a.dataset.premiumMine==='1')continue;
  const chip=a.querySelector('.via-status-chip'),route=a.querySelector('.via-booking-card__route'),loc=route?.querySelectorAll('.via-booking-card__location');
  if(!chip||!route||loc?.length!==2)continue;
  a.dataset.premiumMine='1';
  const original=ViaLanguage.source(chip).trim(),label=labelMap[original.toLowerCase()];
  if(label){chip.textContent=label;const aria=a.getAttribute('aria-label');if(aria)a.setAttribute('aria-label',aria.replace(original,label))}
  const state=ViaLanguage.source(chip).trim().toLowerCase();
  const tone=/cancel/.test(state)?'cancelled':/finaliz|complet/.test(state)?'completed':/en curso/.test(state)?'in_progress':/lleg|recogida/.test(state)&&!/camino/.test(state)?'arrived':/camino|recoger|recogiendo/.test(state)?'en_route':/confirm|acept/.test(state)?'confirmed':/cotiz|presupuest|oferta/.test(state)?'quoted':'requested';
  a.dataset.mineState=tone;
  for(const [i,place] of [...loc].entries()){const row=document.createElement('div');row.className='vt-mine-place';const marker=document.createElement('span');marker.className='vt-mine-pin';marker.setAttribute('aria-hidden','true');const caption=document.createElement('small');caption.textContent=i?'Destino':'Origen';const copy=document.createElement('div');copy.className='vt-mine-place-copy';place.replaceWith(row);copy.append(caption,place);row.append(marker,copy)}
  const action=document.createElement('span');action.className='vt-mine-action';action.textContent=tone==='quoted'?'Ver cotización':['en_route','arrived','in_progress','confirmed'].includes(tone)?'Ver mi traslado':'Ver detalle';a.append(action);
 }
}
new MutationObserver(decorate).observe(list,{childList:true,subtree:true});decorate();
})();