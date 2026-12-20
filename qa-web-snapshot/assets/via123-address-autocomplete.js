/* Vía Traslados: sugerencias IDE Uruguay para origen y destino.
   La lista no altera el diseño aprobado: se dibuja como superposición. */
(()=>{'use strict';
const ids=['home-origin','home-destination','origin','destination'];
const fields=ids.map(id=>document.getElementById(id)).filter(Boolean);
let gps=null;window.ViaSearchLocation={update(lat,lng){if(Number.isFinite(Number(lat))&&Number.isFinite(Number(lng)))gps={lat:Number(lat),lng:Number(lng)}},get(){return gps}};
// Privacidad: no consultar permisos ni solicitar GPS al cargar la web. El atajo de ubicación es siempre opcional y se activa solo tras tocarlo.
if(!fields.length)return;
let active=null,seq=0,abort=null,timer=null;
const panel=document.createElement('div');panel.id='address-suggestions';panel.className='address-suggestions hidden';panel.setAttribute('role','listbox');document.body.appendChild(panel);
const clear=()=>{panel.replaceChildren();panel.classList.add('hidden');active=null};
document.addEventListener('via:keyboard-dismiss',()=>{++seq;clearTimeout(timer);abort?.abort();clear()});
// La localidad debe proceder de datos del proveedor o confirmación del usuario.
const correctLocality = place => place;

const setMeta=(input,place)=>{
 for(const key of ['lat','lng','accuracy','city','department','kind','source','postalStatus','gpsAccuracy','timestamp','referenceDistance','numberIsApproximate']){
  if(place&&place[key]!=null)input.dataset[key]=String(place[key]);else delete input.dataset[key];
 }
 input.dataset.addressSelected=place?'true':'false';
};
window.ViaAddress={
 set(id,place){const el=document.getElementById(id);if(!el)return;
  const fixed=correctLocality(place);
  el.value=fixed?.label||'';setMeta(el,fixed);
 },
 copy(from,to){const a=document.getElementById(from),b=document.getElementById(to);if(!a||!b)return;
  b.value=a.value;setMeta(b,a.dataset.addressSelected==='true'?a.dataset:null);
  b.dispatchEvent(new CustomEvent('via:address',{bubbles:true,detail:window.ViaAddress.get(to)}));
 },
 get(id){const el=document.getElementById(id);if(!el)return null;
  return {label:el.value,lat:el.dataset.lat!==undefined?Number(el.dataset.lat):null,
   lng:el.dataset.lng!==undefined?Number(el.dataset.lng):null,
   accuracy:el.dataset.accuracy||'unconfirmed',
   source:el.dataset.source||'',postalStatus:el.dataset.postalStatus||'unknown',
   city:el.dataset.city||'',department:el.dataset.department||'',
   gpsAccuracy:el.dataset.gpsAccuracy!==undefined?Number(el.dataset.gpsAccuracy):null,
   timestamp:el.dataset.timestamp?Number(el.dataset.timestamp):null,
   referenceDistance:el.dataset.referenceDistance?Number(el.dataset.referenceDistance):null,
   numberIsApproximate:el.dataset.numberIsApproximate==='true'};
 }
};
// Anclar el desplegable al área REAL visible, no al alto oculto por el teclado Android.
// Pure client ranking: no network, no mutation of address records.
function viaFold(s){return String(s??'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/['’]/g,'').replace(/[^a-z0-9]+/g,' ').trim()}
function viaPoint(p){
 if(!p||p.lat==null||p.lng==null||String(p.lat).trim()===''||String(p.lng).trim()==='')return null;
 const lat=Number(p.lat),lng=Number(p.lng);
 return Number.isFinite(lat)&&Number.isFinite(lng)&&lat>=-36&&lat<=-30&&lng>=-59&&lng<=-52?{lat,lng}:null;
}
function viaKm(a,b){
 a=viaPoint(a);b=viaPoint(b);if(!a||!b)return null;
 const r=Math.PI/180,dp=(b.lat-a.lat)*r,dl=(b.lng-a.lng)*r;
 const h=Math.sin(dp/2)**2+Math.cos(a.lat*r)*Math.cos(b.lat*r)*Math.sin(dl/2)**2;
 return 12742*Math.asin(Math.sqrt(Math.min(1,Math.max(0,h))));
}
function viaRank(q,rows,point,address=false){
 const needle=viaFold(q),compact=s=>s.replace(/ /g,''),root=s=>s.replace(/^(?:shopping|hotel|restaurante|centro comercial) +| +(?:shopping|hotel|restaurante|centro comercial)$/g,'').trim()||s;
 const words=root(needle).split(' ').filter(Boolean);
 const score=p=>{
  const n=viaFold(p.name||String(p.street||p.label||'').split(' · ')[0]);
  const a=compact(needle),b=compact(n),c=compact(root(needle)),d=compact(root(n));
  if(!a||!b)return 9;
  if(a===b||c===d)return 0;
  if(b.includes(a)||d.includes(c)||words.every(w=>n.split(' ').some(x=>x.startsWith(w))))return 1;
  if(words.some(w=>w.length>=3&&n.split(' ').some(x=>x.startsWith(w))))return 3;
  return 9;
 };
 const items=rows.map((p,i)=>({p,i,score:score(p),km:viaKm(point,p)}));
 // Preserve IDE street/portal ordering for explicitly entered addresses.
 if(address)return items.sort((a,b)=>Number(a.p.kind==='place')-Number(b.p.kind==='place')||a.i-b.i).map(x=>x.p);
 const strong=items.some(x=>x.score<=1);
 return items.filter(x=>!strong||x.score<=1).sort((a,b)=>a.score-b.score||
  ((a.km??Infinity)===(b.km??Infinity)?0:(a.km??Infinity)<(b.km??Infinity)?-1:1)||a.i-b.i).map(x=>x.p);
}
function viaDistanceLabel(km){
 if(km==null||!Number.isFinite(km)||km<0)return '';
 if(km<1)return '≈ '+Math.round(km*1000/10)*10+' m';
 return '≈ '+km.toLocaleString(ViaLanguage.locale,{minimumFractionDigits:1,maximumFractionDigits:1})+' km';
}
let layoutFrame=0;
function viewport(){const v=window.visualViewport;return {top:v?.offsetTop||0,left:v?.offsetLeft||0,width:v?.width||window.innerWidth,height:v?.height||window.innerHeight}}
function position(input){
 const v=viewport(),r=input.getBoundingClientRect(),gap=12,edge=8;
 const keyboard=window.innerHeight-v.height>100||v.top>20;
 if(keyboard&&document.activeElement===input&&(r.bottom>v.top+v.height-16||r.top<v.top+16)){
  input.scrollIntoView({block:'center',inline:'nearest',behavior:'instant'});
 }
 const box=(input.closest('.reference-field')||input).getBoundingClientRect(),view=viewport();
 const w=Math.min(Math.max(input.getBoundingClientRect().width,286),view.width-2*edge);
 const below=Math.max(0,view.top+view.height-edge-box.bottom-gap);
 const above=Math.max(0,box.top-view.top-edge-gap);
 const down=below>=Math.min(180,above)||below>=above;
 const h=Math.min(295,down?below:above);
 panel.style.width=Math.max(0,w)+'px';
 panel.style.left=Math.max(view.left+edge,Math.min(input.getBoundingClientRect().left,view.left+view.width-w-edge))+'px';
 panel.style.boxSizing='border-box';
 panel.style.maxHeight=h+'px';panel.style.bottom='auto';
 panel.style.visibility=h<36?'hidden':'visible';
 // Explicit top from measured panel height avoids WebKit bottom/viewport ambiguity.
 panel.style.top=(down?box.bottom+gap:Math.max(view.top+edge,box.top-gap-panel.offsetHeight))+'px';
}
function relayout(){if(layoutFrame)return;layoutFrame=requestAnimationFrame(()=>{layoutFrame=0;if(active&&!panel.classList.contains('hidden'))position(active)})}
window.visualViewport?.addEventListener('resize',relayout);
window.visualViewport?.addEventListener('scroll',relayout);
window.addEventListener('scroll',relayout,{passive:true});
document.addEventListener('scroll',relayout,{passive:true,capture:true});
document.addEventListener('focusin',e=>{if(fields.includes(e.target))relayout()});
const localPoiKey='via-poi-cache-v1';
async function fetchPlaces(endpoint,signal){
 const u=new URL(endpoint,location.origin),q=u.searchParams.get('q')||'';
 let key=null;
 if(q.length>=4&&!/\d/.test(q)&&!/^(calle|avenida|ruta|camino|rambla|av)\b/i.test(q)&&window.crypto?.subtle){
  try{
   const norm=q.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim();
   const cell=['lat','lng'].map(k=>u.searchParams.has(k)?Number(u.searchParams.get(k)).toFixed(3):'').join(',');
   const bytes=await crypto.subtle.digest('SHA-256',new TextEncoder().encode('poi-v1|'+norm+'|'+cell));
   key=[...new Uint8Array(bytes)].map(x=>x.toString(16).padStart(2,'0')).join('');
   const rows=JSON.parse(localStorage.getItem(localPoiKey)||'{}'),hit=rows[key];
   if(hit&&hit.at<=Date.now()&&Date.now()-hit.at<86400000&&Array.isArray(hit.body?.results)&&hit.body.results.length)return hit.body;
  }catch{}
 }
 const res=await fetch(endpoint+'&mode=places',{signal});if(!res.ok)throw Error('POI HTTP '+res.status);
 const body=await res.json();
 if(key&&Array.isArray(body.results)&&body.results.length&&body.results.every(x=>x.kind==='place'&&x.source==='Geoapify Places')&&JSON.stringify(body).length<16000){
  try{const rows=JSON.parse(localStorage.getItem(localPoiKey)||'{}');rows[key]={at:Date.now(),body};
   const kept=Object.entries(rows).filter(([k,v])=>/^[a-f0-9]{64}$/.test(k)&&v.at<=Date.now()&&Date.now()-v.at<86400000).sort((a,b)=>b[1].at-a[1].at).slice(0,32);
   localStorage.setItem(localPoiKey,JSON.stringify(Object.fromEntries(kept)));
  }catch{}
 }
 return body;
}
function line(message,css){const node=document.createElement('div');node.className='address-line '+(css||'');node.textContent=message;panel.appendChild(node)}
function display(input,items,point){if(active!==input)return;panel.replaceChildren();position(input);panel.classList.remove('hidden');if(!items.length){line('No encontramos coincidencias. Probá con calle, número y localidad.','address-empty');return}
 items.map(place=>correctLocality(place,input.value)).forEach(place=>{const btn=document.createElement('button');btn.type='button';btn.className='address-choice';btn.setAttribute('role','option');const main=document.createElement('strong'),sub=document.createElement('small');main.textContent=place.name||place.street;const detail=[place.city,place.department].filter(Boolean).filter((v,i,a)=>i===0||viaFold(v)!==viaFold(a[i-1])).join(' · ')||'Uruguay';
 sub.textContent=detail+(place.kind==='place'?' · Lugar de interés':place.accuracy==='portal'?' · Número identificado':' · Verificá el número');
 if(place.kind==='place'&&place.name&&place.street&&place.street!==place.name){const addr=place.street.replace(/^[^·]+ · /,'');if(addr!==place.street)sub.textContent=addr+' · '+detail}
 const copy=document.createElement('span');copy.className='via-suggestion-copy';copy.append(main,sub);
 const pin=document.createElementNS('http://www.w3.org/2000/svg','svg');pin.setAttribute('viewBox','0 0 24 24');pin.setAttribute('class','via-suggestion-pin');pin.setAttribute('aria-hidden','true');
 pin.innerHTML='<path d="M20 10c0 5-8 11-8 11S4 15 4 10a8 8 0 1 1 16 0Z" fill="none" stroke="currentColor" stroke-width="1.7"/><circle cx="12" cy="10" r="2.5" fill="none" stroke="currentColor" stroke-width="1.7"/>';
 btn.append(pin,copy);
 const km=viaKm(point,place),distance=viaDistanceLabel(km);
 if(distance){const badge=document.createElement('span');badge.className='via-suggestion-distance';badge.textContent=distance;badge.title='Distancia aproximada en línea recta';badge.setAttribute('aria-label',distance+' en línea recta');btn.append(badge)}
 btn.addEventListener('pointerdown',e=>e.preventDefault());btn.addEventListener('click',async()=>{const source=input;
  const written=source.value;const number=(written.split(',')[0].trim().match(/(?:^|\s)(\d{1,6}[a-z]?)$/i)||[])[1];
  let chosen=correctLocality(place,written);
  if(number&&chosen.kind!=='place'){const endNumber=(place.street.match(/(?:^|\s)(\d{1,6}[a-z]?)$/i)||[])[1];
   if(endNumber!==number){const street=place.street.replace(/\s+\d{1,6}[a-z]?$/i, '')+' '+number;
    chosen=correctLocality({...chosen,street,label:[street,chosen.city,chosen.department].filter(Boolean).join(', '),accuracy:'unconfirmed',lat:null,lng:null},written);
   }
  }
  // Una sugerencia no equivale a un portal certificado por IDE.
  if(chosen.kind!=='place'&&chosen.accuracy!=='portal')
   chosen={...chosen,lat:null,lng:null,accuracy:'unconfirmed',postalStatus:'unknown'};
  else chosen=chosen.kind==='place'?{...chosen,source:chosen.source||'place_search',postalStatus:'unknown'}:{...chosen,source:'address_search',postalStatus:'user_confirmed'};
  source.value=chosen.label;setMeta(source,chosen);clear();source.blur();/* resolver portal o calle de manera asíncrona */
  if(chosen.kind==='place'){source.dispatchEvent(new CustomEvent('via:address',{detail:chosen}));return;}
  try{const r=await fetch('/api/direcciones?mode=resolve&q='+encodeURIComponent(chosen.label));if(!r.ok)return;const d=await r.json();const best=(d.results||[])[0];if(best&&source.value===chosen.label&&best.accuracy==='portal'&&best.lat!=null&&best.lng!=null){
   // Si IDE no confirmó la puerta, mantener el texto sin geocodificar.
   const fixed={...best,source:'address_search',postalStatus:'user_confirmed'};setMeta(source,fixed);
   source.dispatchEvent(new CustomEvent('via:address',{detail:fixed}));
  }}catch{/* se conserva la calle escrita sin inventar el portal */}
 });panel.append(btn)})}
function search(input){const q=input.value.trim();clearTimeout(timer);if(abort)abort.abort();const mySeq=++seq;if(q.length<3){clear();return}active=input;position(input);panel.replaceChildren();line('Buscando direcciones…','address-loading');panel.classList.remove('hidden');timer=setTimeout(async()=>{
 abort=new AbortController();try{
  const point=viaPoint(window.ViaSearchLocation.get())||(input.id.includes('destination')?[document.getElementById('home-origin'),document.getElementById('origin')].map(e=>e?.dataset).filter(d=>d?.addressSelected==='true').map(viaPoint).find(Boolean):null);
  const position=point?'&lat='+encodeURIComponent(point.lat)+'&lng='+encodeURIComponent(point.lng):'';
  const endpoint='/api/direcciones?q='+encodeURIComponent(q)+position;
  const legacyPlaceQuery=/\b(aeropuerto|shopping|hotel|hospital|sanatorio|terminal|estadio|universidad|costa urbana|centro comercial|plaza|teatro)\b/i.test(q);
  // POI con nombre propio (Radisson, Hertz, La Perdiz), sin degradar calle/portal.
  const looksLikeStreetInput=/\b\d{3,5}\b/.test(q)||/^\s*(?:calle|avenida|av\.?|ruta|camino|pasaje|bulevar|blvr\.?|rambla)\b/i.test(q);
  const isPlaceQuery=legacyPlaceQuery||(q.length>=4&&!looksLikeStreetInput&&/[a-záéíóúüñ]/i.test(q));
  // Para calles, no bloquear resultados esperando una búsqueda adicional de lugares.
  const [streets,places]=await Promise.allSettled([
   fetch(endpoint+'&mode=suggest',{signal:abort.signal}).then(r=>{if(!r.ok)throw Error();return r.json()}),
   isPlaceQuery?fetchPlaces(endpoint,abort.signal):Promise.resolve({results:[]})
  ]);
  if(mySeq!==seq||active!==input)return;
  if(streets.status==='rejected'&&(!isPlaceQuery||places.status==='rejected'||!(places.value?.results||[]).length)){
   panel.replaceChildren();line('El buscador de direcciones no responde ahora. Reintentá o elegí el punto en el mapa.','address-empty');return;
  }
  const poiResults=places.status==='fulfilled'?places.value.results||[]:[];
  const streetResults=streets.status==='fulfilled'?streets.value.results||[]:[];
  const looksLikePlace=/\b(aeropuerto|shopping|hotel|hospital|terminal|estadio|universidad|centro comercial)\b/i.test(q);
  const looksLikeAddress=/\b\d{3,5}\b/.test(q)||/\b(calle|avenida|av\.?|ruta|camino|pasaje|bulevar|blvr\.?|esquina)\b/i.test(q);
  // Las consultas con calle o número deben priorizar direcciones; los POI, lugares.
  // Mantener direcciones por delante si la búsqueda es ambigua, pero reservar
  // hasta cuatro sugerencias visibles para establecimientos con nombre.
  const results=viaRank(q,[...poiResults,...streetResults],point,looksLikeAddress||looksLikeStreetInput);
  const unique=new Map();for(const p of results){const label=(p.label||'').toLocaleLowerCase('es').normalize('NFD').replace(/[\u0300-\u036f]/g,'');const coords=p.lat!=null&&p.lng!=null&&Number.isFinite(Number(p.lat))&&Number.isFinite(Number(p.lng))?Number(p.lat).toFixed(5)+','+Number(p.lng).toFixed(5):'';const key=p.kind==='place'&&coords?label+'|'+coords:label;if(!unique.has(key))unique.set(key,p)}
  display(input,[...unique.values()].slice(0,12),point);
 }catch(e){if(mySeq!==seq||e.name==='AbortError')return;panel.replaceChildren();line('No se pudo buscar. Podés escribir la dirección manualmente.','address-empty')}
},410)}
// Corregir también direcciones prellenadas por el navegador al volver a Inicio.
function normalizeExistingAddress(input){
 const label=String(input.value||'');
 if(!label.includes(','))return;
 const [street,city,department]=label.split(',').map(part=>part.trim());
 const corrected=correctLocality({label,street,city,department},label);
 if(corrected.label!==label){
  input.value=corrected.label;
  if(input.dataset.addressSelected==='true')input.dataset.city=corrected.city;
 }
}
fields.forEach(normalizeExistingAddress);
window.addEventListener('pageshow',()=>fields.forEach(normalizeExistingAddress));
fields.forEach(input=>{input.setAttribute('autocomplete','off');input.setAttribute('aria-autocomplete','list');input.setAttribute('aria-controls','address-suggestions');input.addEventListener('input',()=>{setMeta(input,null);search(input)});input.addEventListener('focus',()=>{if(input.value.trim().length>=3)search(input)});input.addEventListener('keydown',e=>{if(e.key==='Escape'){clear();return}if(e.key==='ArrowDown'&&!panel.classList.contains('hidden')){e.preventDefault();panel.querySelector('button')?.focus()}})});
document.addEventListener('pointerdown',e=>{if(!panel.contains(e.target)&&!fields.includes(e.target))clear()});
const reposition=()=>{if(active&&!panel.classList.contains('hidden'))position(active)};
window.addEventListener('resize',reposition);
window.addEventListener('orientationchange',reposition);
window.addEventListener('scroll',reposition,{passive:true,capture:true});
window.visualViewport?.addEventListener('resize',reposition,{passive:true});
window.visualViewport?.addEventListener('scroll',reposition,{passive:true});
document.addEventListener('visibilitychange',()=>{if(document.hidden)clear()});
})();
