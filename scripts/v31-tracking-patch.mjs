import fs from 'node:fs';
const p=process.argv[2];let s=fs.readFileSync(p,'utf8');
function replace(old,n){if(s.split(old).length!==2)throw Error('Tracking anchor missing or ambiguous: '+old.slice(0,80));s=s.replace(old,n)}
replace('function statusHTML(b){',`function viaDriverCard(b){
 const p=b.driverProfile;if(!p?.reviewed||!['confirmed','en_route','arrived','in_progress'].includes(b.status))return '';
 const img=(key,label)=>{const raw=p.photos?.[key];return typeof raw==='string'&&/^[A-Za-z0-9+/]+={0,2}$/.test(raw)&&raw.length<=240000?'<button type="button" class="via-profile-photo via-profile-'+key+'" aria-label="'+esc(label)+'"><img alt="'+esc(label)+'" src="data:image/jpeg;base64,'+raw+'"></button>':''};
 return '<section class="via-driver-card" aria-label="Tu conductor verificado">'+img('driver','Foto del conductor')+'<div class="via-driver-info"><small>CONDUCTOR VERIFICADO ✓</small><strong>'+esc(p.name)+'</strong><span>'+esc([p.make,p.model,p.color].filter(Boolean).join(' · '))+'</span><b class="via-plate">'+esc(p.plate)+'</b></div><div class="via-car-photos">'+img('front','Frente del vehículo')+img('rear','Parte trasera del vehículo')+'</div></section>';
}
function statusHTML(b){`);
replace("  '<div class=\"via-trip-summary\" aria-label=\"Detalles de tu reserva\">'+","  viaDriverCard(b)+ '<div class=\"via-trip-summary\" aria-label=\"Detalles de tu reserva\">'+");
replace("async function render(){try{const b=await S.get(id);","let rendering=false;async function render(){if(rendering)return;rendering=true;try{const b=await S.get(id);document.getElementById('via-reconnect')?.remove();");
replace("lastRender=signature;document.querySelector('.status-card')","lastRender=signature;document.querySelector('.status-card')");
replace("$('status-container').innerHTML=statusHTML(b);","$('status-container').innerHTML=statusHTML(b);document.querySelectorAll('.via-profile-photo').forEach(btn=>btn.addEventListener('click',()=>{const d=document.createElement('dialog');d.className='via-photo-dialog';const image=btn.querySelector('img').cloneNode();const close=document.createElement('button');close.textContent='Cerrar ×';close.onclick=()=>d.close();d.append(image,close);d.addEventListener('close',()=>d.remove());document.body.append(d);d.showModal()}));");
replace("}catch(err){$('status-container').innerHTML='<p class=\"error-text\">'+esc(err.message)+'</p>'}}await render();",`}catch(err){const box=$('status-container');if([401,403,404].includes(err.status)){lastRender='';box.textContent='No se pudo acceder a esta reserva. Volvé a ingresar.';}else{let note=document.getElementById('via-reconnect');if(!note){note=document.createElement('p');note.id='via-reconnect';note.setAttribute('role','status');box.prepend(note)}note.textContent='Reconectando…';box.querySelectorAll('.via-driver-card,.via-photo-dialog').forEach(x=>x.remove());document.querySelectorAll('.via-photo-dialog').forEach(x=>x.remove());lastRender='';}}finally{rendering=false}}await render();`);
replace("if(session&&Number(session.passkeys)>0){\n   passkeyBox.classList.remove('hidden');","if(session&&Number(session.passkeys)>0){\n   passkeyBox.classList.add('hidden');");
replace("setInterval(render,12000)","window.addEventListener('online',render);document.addEventListener('visibilitychange',()=>{if(!document.hidden)render()});setInterval(render,6000)");
fs.writeFileSync(p,s);
