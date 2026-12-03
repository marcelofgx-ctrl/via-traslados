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