/* Presentation only. The existing GPS handler, permissions and requests are untouched. */
(()=>{'use strict';
 function init(){
  const button=document.getElementById('location-shortcut'),input=document.getElementById('home-origin'),host=button?.closest('.reference-booking');
  if(!button||!input||!host)return;
  button.setAttribute('aria-label','Mi ubicación');button.setAttribute('title','Mi ubicación');
  let success=false,successTimer=null;
  const clearSuccess=()=>{success=false;clearTimeout(successTimer);successTimer=null};
  const permissionTitles=new Set(['Activá tu ubicación']);
  const warningTitles=new Set(['Confirmá el punto','Número por confirmar','Ubicación aproximada','Ubicación demasiado aproximada','Ubicación fuera de zona','La ubicación está bloqueada','No hay señal de ubicación','No logramos obtener tu ubicación','GPS no disponible','Indicá el origen']);
  const copy={
   'Activá tu ubicación':'Localizamos tu punto de recogida. Vos confirmás la dirección.',
   'Confirmá el punto':'Ubicamos el punto GPS. Elegí la entrada en el mapa o escribí tu dirección.',
   'Número por confirmar':'Encontramos una calle cercana. Confirmá el número o ajustá el punto.',
   'Buscando tu ubicación':'Obteniendo una posición precisa.',
   'Identificando dirección':'Buscando una referencia cercana.'
  };
  function sync(){
   const panel=document.getElementById('via-gps-feedback'),visible=panel&&!panel.hidden;
   const title=visible?ViaLanguage.source(panel.querySelector('strong'))?.trim():'';
   const busy=button.getAttribute('aria-busy')==='true'||button.disabled;
   let state='idle';
   if(busy)state=panel?.dataset.viaWait||'gps';
   else if(visible&&permissionTitles.has(title))state='permission';
   else if(visible&&warningTitles.has(title))state='confirm';
   else if(success)state='success';
   button.dataset.viaGpsState=state;
   host.dataset.viaGpsPanel=visible?'open':'closed';
   if(panel){
    panel.dataset.viaGpsPresentation=state;
    if(visible&&copy[title]){
     const p=panel.querySelector('p:not(.via-gps-help)');
     if(p&&ViaLanguage.source(p)!==copy[title])p.textContent=copy[title];
    }
   }
  }
  input.addEventListener('input',()=>{clearSuccess();sync()});
  input.addEventListener('via:address',e=>{
   clearSuccess();
   const d=e.detail;
   if(d?.source==='gps'&&d.postalStatus==='suggested'&&d.numberIsApproximate===true&&Number(d.gpsAccuracy)<=100){
    success=true;successTimer=setTimeout(()=>{success=false;sync()},2200);
   }
   sync();
  });
  // Observe real state only; no click handler, no location requests, no storage.
  new MutationObserver(sync).observe(host,{subtree:true,childList:true,characterData:true,attributes:true,attributeFilter:['aria-busy','disabled','hidden','data-via-wait']});
  sync();
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();
})();
/* Overlay enhancement; no address requests, sorting, metadata or selection writes. */
(()=>{'use strict';
 function initSearch(){
  const panel=document.getElementById('address-suggestions');
  const fields=['home-origin','home-destination'].map(id=>document.getElementById(id)).filter(Boolean);
  if(!panel||!fields.length)return;
  let active=null,frame=0,touchStart=null,hideTimer=0,editGeneration=0,pendingEdit=0;
  const touchDevice=()=>navigator.maxTouchPoints>0||matchMedia('(pointer:coarse)').matches;
  const cancelHide=()=>{clearTimeout(hideTimer);hideTimer=0};
  function layout(){
   frame=0;
   if(!active||panel.classList.contains('hidden'))return;
   const field=active.closest('.reference-field');if(!field)return;
   const r=field.getBoundingClientRect(),v=window.visualViewport;
   const left=v?.offsetLeft||0,top=v?.offsetTop||0,w=v?.width||innerWidth,h=v?.height||innerHeight;
   const width=Math.min(r.width,w-16),x=Math.max(left+8,Math.min(r.left,left+w-width-8));
   if(width<=0)return;
   if(panel.dataset.viaResultsReady==='true'){
    const nav=document.querySelector('.reference-tabs');
    const nr=nav?.getBoundingClientRect();
    const navVisible=nr&&nr.height>0&&nr.top>r.bottom&&nr.top<top+h&&nr.bottom>top;
    const lower=navVisible?nr.top:top+h;
    const above=Math.max(0,r.top-top-8),below=Math.max(0,lower-r.bottom-8);
    panel.style.setProperty('--via-suggest-left',x+'px');
    panel.style.setProperty('--via-suggest-width',width+'px');
    // Measure actual content at its final width. Prefer below if every result fits;
    // otherwise pick the roomier side. No fixed 360px ceiling after keyboard closes.
    const content=panel.scrollHeight+Math.max(0,panel.offsetHeight-panel.clientHeight);
    const useAbove=below<content&&above>below;
    const available=Math.floor(useAbove?above:below);
    const height=Math.max(0,available);
    panel.style.setProperty('--via-suggest-height',height+'px');
    const actual=Math.min(height,content);
    panel.style.setProperty('--via-suggest-top',Math.max(top+4,useAbove?r.top-4-actual:r.bottom+4)+'px');
    panel.dataset.viaSuggestSide=useAbove?'above':'below';
    panel.dataset.viaCompact='true';return;
   }
   const originalTop=parseFloat(panel.style.top);
   const y=Number.isFinite(originalTop)?originalTop:r.bottom;
   const available=panel.dataset.placement==='above'?Math.max(42,Math.min(r.top-top-12,parseFloat(panel.style.maxHeight)||260)):Math.max(42,top+h-y-8);
   panel.style.setProperty('--via-suggest-left',x+'px');
   panel.style.setProperty('--via-suggest-width',width+'px');
   panel.style.setProperty('--via-suggest-height',Math.min(320,available)+'px');
   panel.dataset.viaCompact='true';
  }
  function schedule(){if(!frame)frame=requestAnimationFrame(layout)}
  fields.forEach(el=>{
   el.addEventListener('focus',()=>{cancelHide();pendingEdit=0;active=el;delete panel.dataset.viaResultsReady;schedule()});
   el.addEventListener('input',()=>{cancelHide();active=el;pendingEdit=++editGeneration;delete panel.dataset.viaResultsReady;schedule()});
  });
  ['origin','destination'].forEach(id=>document.getElementById(id)?.addEventListener('focus',()=>{cancelHide();pendingEdit=0;active=null;delete panel.dataset.viaCompact;delete panel.dataset.viaResultsReady}));
  function onResults(){
   schedule();cancelHide();
   if(panel.classList.contains('hidden')||!panel.querySelector('.address-choice')){
    delete panel.dataset.viaResultsReady;return;
   }
   if(!active||!pendingEdit||!touchDevice()||document.activeElement!==active)return;
   const input=active,generation=pendingEdit,value=input.value;
   // Only after actual selectable results and a brief typing pause.
   hideTimer=setTimeout(()=>{
    hideTimer=0;
    if(active!==input||pendingEdit!==generation||input.value!==value||
       document.activeElement!==input||panel.classList.contains('hidden')||
       !panel.querySelector('.address-choice'))return;
    pendingEdit=0;
    panel.dataset.viaResultsReady='true';
    input.blur();schedule();
    // Android/iOS keyboard closes asynchronously; visualViewport also triggers layout.
    setTimeout(schedule,250);
   },420);
  }
  new MutationObserver(onResults).observe(panel,{attributes:true,attributeFilter:['class'],childList:true});
  window.addEventListener('resize',schedule,{passive:true});
  window.addEventListener('scroll',schedule,{passive:true,capture:true});
  window.visualViewport?.addEventListener('resize',schedule,{passive:true});
  window.visualViewport?.addEventListener('scroll',schedule,{passive:true});
  panel.addEventListener('touchstart',e=>{touchStart=e.touches.length===1?e.touches[0].clientY:null},{passive:true});
  panel.addEventListener('touchmove',e=>{
   if(touchStart===null||!active||document.activeElement!==active||e.touches.length!==1)return;
   if(Math.abs(e.touches[0].clientY-touchStart)>14&&panel.scrollHeight>panel.clientHeight+2){touchStart=null;active.blur();schedule()}
  },{passive:true});
  for(const event of ['touchend','touchcancel'])panel.addEventListener(event,()=>{touchStart=null},{passive:true});
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',initSearch,{once:true});else initSearch();
})();

/* V31.4.12: noninteractive home-only location hint. No location or storage access. */
(()=>{
 'use strict';
 let idleTimer=0,stop=null,activeAt=0;
 function eligible(){const e=document.activeElement;return !document.hidden&&!document.querySelector('dialog[open]')&&!e?.matches('input,textarea,select,[contenteditable=true]')&&!document.getElementById('inicio')?.classList.contains('hidden')}
 function retry(){clearTimeout(idleTimer);if(!document.hidden)idleTimer=setTimeout(()=>{if(eligible())init();else retry()},5000)}
 function activity(){activeAt=Date.now();stop?.();retry()}
 for(const type of ['pointerdown','keydown','touchstart','wheel','input','focusin'])document.addEventListener(type,activity,{passive:true,capture:true});
 document.addEventListener('visibilitychange',()=>{if(document.hidden){clearTimeout(idleTimer);stop?.()}else retry()});
 function init(){
  if(!eligible()){retry();return}
  const button=document.querySelector('.reference-home #location-shortcut');
  if(!button||document.getElementById('via-home-location-hint-v31411'))return;
  const legacy=document.getElementById('via-location-hint');if(legacy)legacy.hidden=true;
  const hint=document.createElement('div');
  hint.id='via-home-location-hint-v31411';const text=document.createElement('span');text.className='via-hint-text';text.textContent='Mi ubicación';hint.append(text);const arrow=document.createElement('span');arrow.className='via-hint-pointer';hint.append(arrow);hint.setAttribute('aria-hidden','true');
  document.body.append(hint);
  let timer=0,removal=0,frame=0,finished=false,started=false;
  function place(){
   frame=0;if(finished)return;
   const r=button.getBoundingClientRect(),v=window.visualViewport;
   const left=v?.offsetLeft||0,top=v?.offsetTop||0,width=v?.width||innerWidth,height=v?.height||innerHeight;
   if(!r.width||!r.height||r.bottom<=top||r.top>=top+height||button.disabled||button.getAttribute('aria-busy')==='true'){hint.style.visibility='hidden';schedule();return}
   const w=hint.offsetWidth,h=hint.offsetHeight,c=r.left+r.width/2;
   const x=Math.max(left+8,Math.min(c-w/2,left+width-w-8));
   const above=r.top-h-10>=top+4;
   if(!above){hint.style.visibility='hidden';schedule();return}
   hint.dataset.side=above?'above':'below';
   hint.style.left=x+'px';hint.style.top=(above?r.top-h-10:r.bottom+10)+'px';
   // Correct fixed containing-block offsets and late mobile layout changes using actual rendered rectangles.
   const measured=hint.getBoundingClientRect();
   hint.style.left=(x+x-measured.left)+'px';
   const y=above?r.top-h-10:r.bottom+10;
   hint.style.top=(y+y-measured.top)+'px';
   const actual=hint.getBoundingClientRect();
   hint.style.setProperty('--via-hint-arrow',Math.max(10,Math.min(actual.width-10,c-actual.left))+'px');
   const tip=arrow.getBoundingClientRect();
   hint.style.setProperty('--via-hint-arrow',(parseFloat(hint.style.getPropertyValue('--via-hint-arrow'))+c-(tip.left+tip.width/2))+'px');
   hint.style.visibility='visible';
   if(!started){started=true;clearTimeout(timer);timer=setTimeout(hide,5000)}
   schedule();
  }
  function schedule(){if(!frame&&!finished)frame=requestAnimationFrame(place)}
  function hide(){
   if(finished)return;finished=true;clearTimeout(timer);cancelAnimationFrame(frame);
   window.removeEventListener('resize',schedule);window.removeEventListener('scroll',schedule,true);
   window.visualViewport?.removeEventListener('resize',schedule);window.visualViewport?.removeEventListener('scroll',schedule);
   window.removeEventListener('pagehide',hide);button.removeEventListener('pointerdown',hide);button.removeEventListener('click',hide);
   stop=null;hint.classList.add('via-location-hint-out');removal=setTimeout(()=>{hint.remove();retry()},180);
  }
  window.addEventListener('resize',schedule,{passive:true});window.addEventListener('scroll',schedule,{passive:true,capture:true});
  window.visualViewport?.addEventListener('resize',schedule,{passive:true});window.visualViewport?.addEventListener('scroll',schedule,{passive:true});
  window.addEventListener('pagehide',hide,{once:true});button.addEventListener('pointerdown',hide,{once:true});button.addEventListener('click',hide,{once:true});
  stop=hide;place();if(!started)timer=setTimeout(hide,5000);
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});else init();
})();