const words = {
 es:{title:'Tu solicitud QA',status:'Estado',origin:'Recogida',date:'Fecha',time:'Hora',mode:'Modalidad',duration:'Minutos solicitados',passengers:'Pasajeros',bags:'Valijas',notes:'Itinerario',price:'Precio',quote:'Cotización',included_duration_minutes:'Minutos incluidos',included_km:'Kilómetros incluidos',extra_time_terms:'Tiempo adicional',extra_km_terms:'Kilómetros adicionales',quote_notes:'Condiciones',accept:'Aceptar cotización',cancel:'Cancelar solicitud',refresh:'Actualizar detalle',list:'Ver solicitudes por horas',loading:'Consultando…',error:'No se pudo verificar. Actualizá el detalle antes de intentar nuevamente.',changed:'Revisá el estado actualizado antes de continuar.',empty:'Sin solicitudes por horas.',requested:'Solicitada',quoted:'Cotizada',accepted:'Aceptada',confirmed:'Confirmada',cancelled:'Cancelada'},
 en:{title:'Your QA request',status:'Status',origin:'Pickup',date:'Date',time:'Time',mode:'Service',duration:'Requested minutes',passengers:'Passengers',bags:'Bags',notes:'Itinerary',price:'Price',quote:'Quote',included_duration_minutes:'Included minutes',included_km:'Included kilometers',extra_time_terms:'Extra time',extra_km_terms:'Extra kilometers',quote_notes:'Terms',accept:'Accept quote',cancel:'Cancel request',refresh:'Refresh details',list:'View hourly requests',loading:'Loading…',error:'Could not verify. Refresh the details before trying again.',changed:'Check the updated status before continuing.',empty:'No hourly requests.',requested:'Requested',quoted:'Quoted',accepted:'Accepted',confirmed:'Confirmed',cancelled:'Cancelled'},
 pt:{title:'Sua solicitação QA',status:'Estado',origin:'Embarque',date:'Data',time:'Hora',mode:'Modalidade',duration:'Minutos solicitados',passengers:'Passageiros',bags:'Malas',notes:'Roteiro',price:'Preço',quote:'Cotação',included_duration_minutes:'Minutos incluídos',included_km:'Quilômetros incluídos',extra_time_terms:'Tempo adicional',extra_km_terms:'Quilômetros adicionais',quote_notes:'Condições',accept:'Aceitar cotação',cancel:'Cancelar solicitação',refresh:'Atualizar detalhes',list:'Ver solicitações por hora',loading:'Consultando…',error:'Não foi possível verificar. Atualize os detalhes antes de tentar novamente.',changed:'Confira o estado atualizado antes de continuar.',empty:'Sem solicitações por hora.',requested:'Solicitada',quoted:'Cotada',accepted:'Aceita',confirmed:'Confirmada',cancelled:'Cancelada'}
};
Object.assign(words.es,{hours:'Por horas',day:'Por jornada',custom:'A medida',price:'Precio (UYU)',quote:'Cotización (UYU)'});
Object.assign(words.en,{hours:'By the hour',day:'By the day',custom:'Tailored',price:'Price (UYU)',quote:'Quote (UYU)'});
Object.assign(words.pt,{hours:'Por horas',day:'Por diária',custom:'Sob medida',price:'Preço (UYU)',quote:'Cotação (UYU)'});
const states = ['requested','quoted','accepted','confirmed','cancelled'];
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const validId = id => typeof id === 'string' && id.length > 0 && id.length <= 200 && id !== '.' && id !== '..';

export function createOwnerComponent(host, adapter, language='es') {
 const title=document.createElement('h2'), summary=document.createElement('dl'), message=document.createElement('p');
 const accept=document.createElement('button'), cancel=document.createElement('button'), refresh=document.createElement('button'), list=document.createElement('button'), items=document.createElement('div');
 message.setAttribute('role','status'); message.setAttribute('aria-live','polite');
 for(const button of [accept,cancel,refresh,list])button.type='button';
 host.replaceChildren(title,summary,message,accept,cancel,refresh,list,items);
 let active=true, generation=0, busy=false, detail=null, currentId=null, currentLanguage=words[language]?language:'es', messageKey='', listed=null;
 const t=k=>words[currentLanguage][k];
 const session=()=>{try{const key=adapter.getSessionKey();return typeof key==='string'&&uuid.test(key)?key:null}catch(_){return null}};
 const unsubscribe=adapter.subscribeSessionChanges(()=>{generation++;busy=false;detail=null;currentId=null;listed=null;messageKey='';summary.replaceChildren();items.replaceChildren();render()});
 const current=(key,version)=>active&&generation===version&&session()===key;
 function render(){
  title.textContent=t('title');message.textContent=messageKey?t(messageKey):'';
  accept.textContent=t('accept');cancel.textContent=t('cancel');refresh.textContent=t('refresh');list.textContent=t('list');
  accept.disabled=busy||!detail||detail.status!=='quoted'||!detail.quote;
  cancel.disabled=busy||!detail||!['requested','quoted','accepted'].includes(detail.status);
  refresh.disabled=busy||!currentId;list.disabled=busy;
  summary.replaceChildren();
  if(detail){
   const rows=[['status',t(detail.status)],['origin',detail.origin],['date',detail.date],['time',detail.time],['mode',t(detail.mobilityMode)],['duration',detail.requestedDurationMinutes],['passengers',detail.passengers],['bags',detail.bags],['notes',detail.itineraryNotes],['price',detail.price]];
   if(detail.quote){rows.push(['quote',detail.quote.price_uyu]);for(const k of ['included_duration_minutes','included_km','extra_time_terms','extra_km_terms','quote_notes'])rows.push([k,detail.quote[k]])}
   for(const [key,value] of rows){if(value===null||value===undefined||value==='')continue;const dt=document.createElement('dt'),dd=document.createElement('dd');dt.textContent=t(key);dd.textContent=String(value);summary.append(dt,dd)}
  }
  items.replaceChildren();
  if(listed){if(!listed.length)items.textContent=t('empty');for(const entry of listed){const b=document.createElement('button');b.type='button';b.textContent=entry.id+' · '+t(entry.status);b.disabled=busy;b.addEventListener('click',()=>load(entry.id));items.append(b)}}
 }
 async function request(path,options,key){
  const controller=new AbortController();let timer;
  try{
   const timeout=new Promise((_,reject)=>{timer=setTimeout(()=>{controller.abort();reject(Error('timeout'))},15000)});
   const operation=async()=>{if(await adapter.isAuthenticated(key)!==true||session()!==key||!active||controller.signal.aborted)throw Error('session');const r=await adapter.request(path,{...options,signal:controller.signal},key);if(!r.ok)throw Error('response');return r.json()};
   return await Promise.race([operation(),timeout]);
  }finally{clearTimeout(timer)}
 }
 function validDetail(data,id){
  const q=data?.quote,validQuote=q===null||(q&&typeof q==='object'&&!Array.isArray(q)&&Number.isFinite(q.price_uyu)&&Number.isFinite(q.included_duration_minutes)&&(q.included_km===null||Number.isFinite(q.included_km))&&['extra_time_terms','extra_km_terms','quote_notes'].every(k=>q[k]===null||typeof q[k]==='string'));
  return data&&data.id===id&&data.serviceType==='hourly'&&states.includes(data.status)&&data.destination===null&&typeof data.origin==='string'&&typeof data.date==='string'&&typeof data.time==='string'&&['hours','day','custom'].includes(data.mobilityMode)&&Number.isInteger(data.requestedDurationMinutes)&&Number.isInteger(data.passengers)&&Number.isInteger(data.bags)&&validQuote;
 }
 async function load(id,notice=''){
  const key=session(),version=++generation;if(!key||!validId(id)||!active)return;
  currentId=id;detail=null;listed=null;busy=true;messageKey='loading';render();
  try{
   const data=await request('/api/requests/'+encodeURIComponent(id),{method:'GET'},key);
   if(!current(key,version))return;
   if(!validDetail(data,id))throw Error('invalid detail');
   detail=data;messageKey=notice;
  }catch(_){if(current(key,version))messageKey='error'}
  finally{if(current(key,version)){busy=false;render()}}
 }
 async function act(action){
  if(busy||!detail||!currentId)return;
  if(action==='accept'&&(detail.status!=='quoted'||!detail.quote)||action==='cancel'&&!['requested','quoted','accepted'].includes(detail.status))return;
  const id=currentId,key=session(),version=++generation;if(!key)return;
  busy=true;detail=null;messageKey='loading';render();
  try{
   const data=await request('/api/requests/'+encodeURIComponent(id)+'/'+action,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'},key);
   if(!current(key,version))return;
   if(!data||data.id!==id||data.serviceType!=='hourly'||!states.includes(data.status))throw Error('invalid action');
  }catch(_){if(!current(key,version))return}
  if(current(key,version))await load(id,'changed');
 }
 accept.addEventListener('click',()=>act('accept'));cancel.addEventListener('click',()=>act('cancel'));
 refresh.addEventListener('click',()=>load(currentId));
 list.addEventListener('click',async()=>{
  const key=session();if(!key||busy)return;const version=++generation;
  busy=true;detail=null;listed=null;messageKey='loading';render();
  try{const data=await request('/api/customer/bookings',{method:'GET'},key);if(!current(key,version))return;if(!Array.isArray(data))throw Error('invalid list');listed=data.filter(x=>x&&x.serviceType==='hourly'&&validId(x.id)&&states.includes(x.status));messageKey=''}
  catch(_){if(current(key,version))messageKey='error'}
  finally{if(current(key,version)){busy=false;render()}}
 });
 render();
 return {load,setLanguage(language){if(words[language]){currentLanguage=language;render()}},destroy(){active=false;generation++;if(typeof unsubscribe==='function')unsubscribe();host.replaceChildren()}};
}
