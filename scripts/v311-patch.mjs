import fs from 'node:fs';
const p=process.argv[2];let s=fs.readFileSync(p,'utf8');
const a=s.indexOf('function viaDriverCard(b){'),b=s.indexOf('function statusHTML(b){',a);if(a<0||b<a)throw Error('profile anchor');
s=s.slice(0,a)+`function viaDriverCard(b){
 if(!['confirmed','en_route','arrived','in_progress'].includes(b.status))return '';
 const p=b.driverProfile;
 if(!p?.reviewed)return '<section class="via-driver-card via-driver-pending"><h3>Tu conductor</h3><p>La ficha verificada estará disponible cuando se complete la validación.</p></section>';
 const img=(key,label)=>{const raw=p.photos?.[key];return typeof raw==='string'&&/^[A-Za-z0-9+/]+={0,2}$/.test(raw)&&raw.length<=240000?'<button type="button" class="via-profile-photo via-profile-'+key+'" aria-label="'+esc(label)+'"><img alt="'+esc(label)+'" src="data:image/jpeg;base64,'+raw+'"></button>':''};
 return '<section class="via-driver-card" aria-label="Tu conductor verificado"><h3><span aria-hidden="true">✓</span> Tu conductor</h3><div class="via-driver-main"><div class="via-driver-person">'+img('driver','Foto del conductor')+'<div class="via-driver-info"><small>Conductor verificado</small><strong>'+esc(p.name)+'</strong></div></div><div class="via-car-photos">'+img('front','Frente del vehículo')+img('rear','Parte trasera del vehículo')+'</div></div><div class="via-driver-bottom"><span>Matrícula</span><b class="via-plate">'+esc(p.plate)+'</b><div><strong>'+esc([p.make,p.model].filter(Boolean).join(' '))+'</strong><small>'+esc(p.color||'')+'</small></div></div></section>';
}
`+s.slice(b);
const old="viaDriverCard(b)+ '<div class=\"via-trip-summary\"";if(!s.includes(old))throw Error('placement');s=s.replace(old,"'<div class=\"via-trip-summary\"");
const end="'<p class=\"status-banner\">Este enlace se actualiza mientras está abierto.</p></div>';";if(!s.includes(end))throw Error('end anchor');s=s.replace(end,"'<p class=\"status-banner\">Este enlace se actualiza mientras está abierto.</p></div>'+viaDriverCard(b);");
fs.writeFileSync(p,s);