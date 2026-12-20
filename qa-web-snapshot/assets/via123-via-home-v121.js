
(()=>{'use strict';
 const q=(s,r=document)=>r.querySelector(s),all=(s,r=document)=>[...r.querySelectorAll(s)];
 const home=q('.reference-home'),intro=q('.home-intro',home||document),header=q('.premium-header.design-header');
 if(!home||!intro||!header||q('.via120-identity'))return;
 const flag='<svg viewBox="0 0 30 20" aria-hidden="true"><rect width="30" height="20" fill="white"/><path stroke="#2574be" stroke-width="2.2" d="M12 3.4h18M12 7.8h18M0 12.2h30M0 16.6h30"/><g transform="translate(6 5.5)" fill="#efb32c"><path d="M0-5 1-2 3.5-3.5 2-1 5 0 2 1 3.5 3.5 1 2 0 5-1 2-3.5 3.5-2 1-5 0-2-1-3.5-3.5-1-2Z"/><circle r="2"/></g></svg>';
 const ident=document.createElement('div');ident.className='via120-identity';ident.innerHTML='<span class="via120-country">'+flag+' Uruguay</span>';intro.prepend(ident);
 const h=q('h1',intro);if(h)h.innerHTML='<span class="via120-title-lead">Reservá tu </span><em class="via120-title-motion">traslado</em>';
 // The legacy subtitle has its own important paint rules. Scope the approved colors to the new home text nodes only.
 const subtitle=q('p',intro);if(subtitle){subtitle.classList.add('via120-subtitle');subtitle.style.setProperty('color','#fff','important');subtitle.style.setProperty('-webkit-text-fill-color','#fff','important');subtitle.style.setProperty('opacity','1','important');subtitle.style.setProperty('background','none','important');subtitle.style.setProperty('text-shadow','0 1px 4px #102a40','important');}
 const coverage=document.createElement('div');coverage.className='via120-coverage';coverage.innerHTML='<div>Montevideo · Punta del Este · Colonia · Maldonado</div><div class="via120-categories">Aeropuertos · Puertos · Hoteles</div>';intro.append(coverage);
 const perks=q('.home-highlights',home);const credit=document.createElement('div');credit.className='via120-photo-credit';credit.innerHTML='Foto ajustada: <a href="https://commons.wikimedia.org/wiki/File:Atardecer_en_Pocitos,_Montevideo,_Uruguay.jpg" target="_blank" rel="noopener noreferrer">Intendencia de Montevideo</a> · <a href="https://creativecommons.org/licenses/by-sa/4.0/" target="_blank" rel="noopener noreferrer">CC BY-SA 4.0</a>';if(perks)perks.before(credit);

 const ver=q('#via-visible-web-version');if(ver)ident.append(ver);
 const labels=['Servicio<br>privado','Reserva<br>anticipada','Viajes<br>seguros','Equipaje<br>incluido'];
 all('.highlight span',home).forEach((el,i)=>{if(i<labels.length)el.innerHTML=labels[i]});
})();