// VIA V31.2: accessible, local in-page notice; no new API or data collection.
(()=>{function init(){
 const host=document.getElementById('status-container');if(!host||host.dataset.viaArrivalWatcher)return;
 host.dataset.viaArrivalWatcher='1';const id=new URLSearchParams(location.search).get('id');if(!id||!/^[A-Za-z0-9_-]{5,100}$/.test(id))return;
 let current='',seen=new Set();const copies={en_route:['Tu conductor está en camino','Se dirige al punto de recogida acordado.'],arrived:['¡Tu conductor llegó!','Ya está en el punto de recogida. Podés acercarte al lugar acordado.']};
 const key=s=>'via-trip-status:'+id+':'+s;
 const acknowledged=s=>{try{return sessionStorage.getItem(key(s))==='1'||seen.has(s)}catch{return seen.has(s)}};
 const remove=()=>document.getElementById('via-pickup-notice')?.remove();
 function update(){
  const status=host.querySelector('[data-booking-status]')?.getAttribute('data-booking-status')||'';
  if(status===current)return;current=status;remove();if(!copies[status]||acknowledged(status))return;
  const panel=document.createElement('aside');panel.id='via-pickup-notice';panel.className='via-pickup-notice';panel.setAttribute('role','alert');
  const icon=document.createElement('span');icon.className='via-pickup-notice-icon';icon.setAttribute('aria-hidden','true');icon.textContent=status==='arrived'?'✓':'→';
  const body=document.createElement('div');const title=document.createElement('strong');title.textContent=copies[status][0];const detail=document.createElement('p');detail.textContent=copies[status][1];body.append(title,detail);
  const close=document.createElement('button');close.type='button';close.textContent='Entendido';close.addEventListener('click',()=>{seen.add(status);try{sessionStorage.setItem(key(status),'1')}catch{}remove();});
  panel.append(icon,body,close);document.body.append(panel);
 }
 new MutationObserver(update).observe(host,{childList:true,subtree:true,attributes:true,attributeFilter:['data-booking-status']});update();
}if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();})();