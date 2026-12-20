(()=>{'use strict';
 // Only affects the approximate marker's visibility; never changes map coordinates or lookup state.
 function sync(){
  for(const id of ['home-origin','origin']){
   const input=document.getElementById(id);if(!input)continue;
   const field=input.closest('.reference-field')||input.closest('.selected-field')||input.parentElement;
   if(!field)continue;
   const value=String(input.value||'').trim();
   field.classList.toggle('via-v3049-empty-origin',!value);
   // Some wizard markup uses a separate label. Hide only markers in the nearest origin-only wrapper.
   if(!value){for(const el of field.querySelectorAll('.via-selected-accuracy'))el.setAttribute('data-via-empty','1')}
   else{for(const el of field.querySelectorAll('.via-selected-accuracy[data-via-empty]'))el.removeAttribute('data-via-empty')}
  }
 }
 document.addEventListener('input',sync,true);document.addEventListener('change',sync,true);
 document.addEventListener('via:address',sync,true);
 document.addEventListener('click',()=>queueMicrotask(sync),true);
 window.addEventListener('pageshow',sync);
 const observer=new MutationObserver(sync);
 observer.observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['hidden','value']});
 sync();
})();