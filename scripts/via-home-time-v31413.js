/* V31.4.13: readable home date/time values, original inputs remain authoritative. */
(()=>{
 'use strict';
 const controls=[];
 function setup(id){
  const input=document.getElementById(id);if(!input)return;
  const card=input.closest('.reference-option');if(!card)return;
  let wrap=input.parentElement;
  if(!wrap.classList.contains('via-clock-input-wrap')){
   wrap=document.createElement('span');input.before(wrap);wrap.append(input);
  }
  card.classList.add('via-home-value-card',id==='home-time'?'via-home-time-card':'via-home-date-card');
  wrap.classList.add('via-home-value-wrap');
  const output=document.createElement('span');output.className='via-home-value-readout';output.setAttribute('aria-hidden','true');wrap.append(output);
  const update=()=>{
   const value=input.value;
   const label=id==='home-date'&&/^\d{4}-\d{2}-\d{2}$/.test(value)?value.split('-').reverse().join('/'):id==='home-time'&&/^\d{2}:\d{2}/.test(value)?value.slice(0,5):'—';
   if(output.textContent!==label)output.textContent=label;
  };
  controls.push(update);input.addEventListener('input',update);input.addEventListener('change',update);update();
 }
 function refresh(){controls.forEach(update=>update())}
 function start(){
  setup('home-date');setup('home-time');refresh();
  // Also cover programmatic draft restoration/defaults without modifying native input setters.
  let timer=0;
  const resume=()=>{clearInterval(timer);refresh();if(!document.hidden)timer=setInterval(refresh,250)};
  document.addEventListener('visibilitychange',resume);window.addEventListener('pageshow',resume);
  window.addEventListener('pagehide',()=>clearInterval(timer));resume();
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',start,{once:true});else start();
})();
