// Static UI copy only. Never send page content to a translation service.
(() => {
  'use strict';
  const catalog = /*CATALOG*/{};
  const key = 'via-home-language-v120';
  const locales = {es:'es-UY', en:'en-GB', pt:'pt-BR'};
  const valid = x => Object.hasOwn(locales,x);
  let lang = 'es';
  try { const value=localStorage.getItem(key); if(valid(value)) lang=value; } catch {}
  const urlLang = new URL(location.href).searchParams.get('lang');
  if(valid(urlLang)) {
    lang=urlLang;
    try { localStorage.setItem(key,lang); } catch {}
  }
  document.documentElement.lang=locales[lang];
  const options = ['es','en','pt'];
  const labels = {es:'ESP',en:'ENG',pt:'POR'};
  const original = new WeakMap();
  const norm = s => s.trim().replace(/\s+/g,' ');
  const tr = s => lang==='es' || !Object.hasOwn(catalog,s) ? s : catalog[s][lang==='en'?0:1];
  const prefixes=['Hola,','Código enviado a','Enviamos un código a','Correo vinculado:','Historial de avisos (',
    'Horario modificado:','Punto marcado:','Punto seleccionado:','Dirección:','Tu ubicación todavía es aproximada. Precisión aproximada: ±',
    'El teléfono solo consiguió una precisión de ±','Precisión aproximada: ±','GPS aproximado (±','Elegir'];
  const suffixes=['m. No usamos esa posición como punto de recogida.','m. Confirmá el punto de recogida en el mapa.',
    'm). Ajustá el punto si es necesario.','en el mapa','· Número identificado','· Verificá el número','· Lugar de interés','en línea recta','min aprox.'];
  function translate(s) {
    if(!s || lang==='es')return s;
    const text=norm(s);
    if(Object.hasOwn(catalog,text))return s.replace(s.trim(),()=>tr(text));
    const route=/^(Desde|Hasta|Origen|Destino): (.*)$/.exec(text);
    if(route){
      const label=tr(route[1]+(route[1]==='Desde'||route[1]==='Hasta'?':':''));
      const place=route[2].replace(/(\. Número orientativo)?\. Tocar para editar$/,(_,approx)=>
        (approx?'. '+tr('Número orientativo'):'')+'. '+tr('Tocar para editar'));
      return label+' · '+place;
    }
    if(text.startsWith('Dirección: ')&&text.endsWith(' Tocar para editar')){
      const content=text.slice('Dirección: '.length,-' Tocar para editar'.length).replace(/Número de puerta orientativo/g,tr)
        .replace(/, a unos (\d+) metros\./,lang==='en'?', about $1 metres away.':', a cerca de $1 metros.');
      return tr('Dirección:')+' · '+content.trim()+' '+tr('Tocar para editar');
    }
    if(/^PASO [1-3] DE 3$/.test(text))return tr('PASO')+' '+text[5]+' '+tr('DE 3');
    if(/^(Notificaciones|Reservas): \d+ novedades$/.test(text))return tr(text.split(':')[0])+' · '+text.match(/\d+/)[0];
    for(const key of prefixes)if(text.startsWith(key)){
      let rest=text.slice(key.length);
      if(key==='Hola,')rest=rest.replace(/\. Tu cuenta está verificada\.$/,lang==='en'?'. Your account is verified.':'. Sua conta está verificada.');
      if(key==='Elegir')rest=rest.replace(/origen|destino|en el mapa/g,tr);
      if(key.includes('código')||key.includes('Código'))rest=rest.replace(/tu correo registrado|tu correo asociado|tu correo/g,tr);
      for(const tail of suffixes)if(rest.endsWith(tail))rest=rest.slice(0,-tail.length)+tr(tail);
      return tr(key)+(key.endsWith(':')?' ·':'')+rest;
    }
    for(const tail of suffixes)if(text.endsWith(tail))return text.slice(0,-tail.length)+tr(tail);
    if(text.includes(' · '))return text.split(' · ').map(tr).join(' · ');
    return s;
  }
  function error(s,status) {
    if(lang==='es'||Object.hasOwn(catalog,s))return s;
    if(status===429)return 'Demasiados intentos. Probá más tarde.';
    if(status===401)return 'Tu sesión venció. Volvé a ingresar con tu correo o PIN.';
    if(status===409)return 'Reserva modificada';
    if(status===403)return 'Acceso no autorizado';
    if(status>=500)return 'Servicio no disponible';
    return 'Revisá los datos de tu solicitud';
  }
  window.ViaLanguage={get code(){return lang},get locale(){return locales[lang]},tr,translate,error,
    source(node){const rec=original.get(node?.firstChild)?.text;return rec&&rec.output===node.textContent?rec.raw:node?.textContent}};
  const excluded = 'script,style,svg,textarea,pre,code,[translate=no],[contenteditable],.via-trip-stop strong,.via-trip-code strong,.via-driver-main strong,.via-booking-card__location,.via-confirm-summary strong:not([data-greeting]),.via-suggestion-copy strong,.via-selected-street,.route-readout-text,#via-home-user-name,#via-guest-country option,.via-selected-main,.via-selected-accuracy .via-street-name';
  function render(node,attr) {
    const el=attr?node:node.parentElement;
    if(!el||el.closest(excluded))return;
    let value=attr?el.getAttribute(attr):node.data;
    if(!value||!value.trim())return;
    const records=original.get(node)||{};
    const prev=records[attr||'text'];
    const raw=prev?.output===value?prev.raw:value;
    let output=translate(raw);
    if(attr==='aria-label'&&el.classList.contains('via-booking-card')){
      const parts=raw.split(' · ');
      if(parts.length===2)output=tr(parts[0])+' · '+parts[1].replace(' a ',lang==='es'?' a ':lang==='en'?' to ':' para ');
    }
    if(output!==value){
      records[attr||'text']={raw,output}; original.set(node,records);
      if(attr)el.setAttribute(attr,output);else node.data=output;
    }
  }
  const attrs=['aria-label','title','alt','placeholder'];
  function scan(root){
    if(root.nodeType===3)return render(root);
    if(root.nodeType!==1||root.matches('script,style,svg'))return;
    const walk=document.createTreeWalker(root,NodeFilter.SHOW_ELEMENT|NodeFilter.SHOW_TEXT);
    for(let n=root;n;n=walk.nextNode()){
      if(n.nodeType===3)render(n);
      else for(const attr of attrs)if(n.hasAttribute(attr))render(n,attr);
    }
  }
  function select(value) {
    if(!valid(value))return;
    lang=value;
    document.documentElement.lang=locales[lang];
    try{localStorage.setItem(key,lang)}catch{}
    const url=new URL(location.href);
    if(url.searchParams.has('lang')&&url.searchParams.get('lang')!==lang){
      url.searchParams.set('lang',lang);history.replaceState(history.state,'',url);
    }
    const home=document.getElementById('inicio');
    if(home)home.lang=locales[lang];
    document.querySelectorAll('[data-via-lang]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.viaLang===lang)));
    document.querySelectorAll('.via-date-week span').forEach((d,i)=>d.textContent=({es:'LMMJVSD',pt:'STQQSSD',en:'MTWTFSS'})[lang][i]);
    const country=document.getElementById('via-guest-country');
    if(country&&Intl.DisplayNames){
      const regions=new Intl.DisplayNames([locales[lang]],{type:'region'});
      for(const o of country.options)if(/^[A-Z]{2}$/.test(o.value))o.textContent=o.textContent.split(' · ')[0]+' · '+regions.of(o.value);
    }
    scan(document.body);scan(document.querySelector('title')||document.body);
    const meta=document.querySelector('meta[name=description]');
    if(meta)meta.content=tr('Vía Traslados: reservá un traslado privado programado.');
    document.dispatchEvent(new Event('via-language'));
  }
  document.addEventListener('DOMContentLoaded',()=>{
    const control=document.createElement('div');
    control.className='via120-languages via123-languages';
    control.setAttribute('role','group');control.setAttribute('aria-label','Idioma');
    for(const code of options){
      const b=document.createElement('button');b.type='button';b.dataset.viaLang=code;b.textContent=labels[code];
      b.setAttribute('translate','no');
      b.setAttribute('aria-label',({es:'Español',en:'English',pt:'Português do Brasil'})[code]);
      b.onclick=()=>select(code);control.append(b);
    }
    const header=document.querySelector('.premium-header.design-header');
    if(document.getElementById('inicio')&&header)header.insertBefore(control,header.querySelector('.alert-link'));
    else {
      const bar=document.createElement('div');bar.className='via123-bar';bar.append(control);
      const top=document.querySelector('header');
      if(top)top.after(bar);else document.body.prepend(bar);
    }
    select(lang);
    // Process only changed copy. Existing booking buttons, handlers and field values remain intact.
    const observer=new MutationObserver(changes=>{
      for(const change of changes){
        if(change.type==='attributes')render(change.target,change.attributeName);
        else if(change.type==='characterData')render(change.target);
        else for(const n of change.addedNodes)if(n.isConnected)scan(n);
      }
    });
    observer.observe(document.body,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:attrs});
  });
})();
