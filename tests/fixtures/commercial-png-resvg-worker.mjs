import {Resvg} from '@cf-wasm/resvg/workerd';
import {previewTemplate} from '../../backend/commercial-template.js';

const quoteLink='https://viatraslados.com';
const assets=[...previewTemplate.matchAll(/data:image\/(?:png|jpeg);base64,([A-Za-z0-9+/=]+)/g)].map(m=>m[1]);
const escape=value=>String(value).replace(/[&<>"']/g,char=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&apos;'}[char]));
const wrap=(value,width=54)=>{const lines=[];let line='';for(const word of String(value).split(/\s+/)){if(line&&Array.from(line+' '+word).length>width){lines.push(line);line=word}else line+=(line?' ':'')+word}if(line)lines.push(line);return lines.slice(0,4)};
const lines=(items,x,y,size,color,bold=false)=>items.map((line,index)=>`<text x="${x}" y="${y+index*(size+8)}" font-size="${size}"${bold?' font-weight="700"':''} fill="${color}">${escape(line)}</text>`).join('');

export default {async fetch(request,env){
 if(request.method!=='POST')return new Response('POST only',{status:405});
 if(assets.length!==4||typeof env.FONT_B64!=='string')return new Response('QA fixture not configured',{status:500});
 const {hotel,salutation}=await request.json();
 if(typeof hotel!=='string'||hotel.trim().length<2||hotel.length>120||typeof salutation!=='string')return new Response('Invalid synthetic preview',{status:400});
 const name=hotel.trim(),recipient=/^el\s+/i.test(name)?'del '+name.slice(3):/^(la|los|las)\s+/i.test(name)?'de '+name:/^(sofitel|hotel)(\s|$)/i.test(name)?'del '+name:'de '+name;
 const title=wrap('A la atención de la Gerencia '+recipient,49);
 const intro=wrap('Les presentamos Vía Traslados, una propuesta de traslados privados programados, con atención personalizada, comodidad y tarifas competitivas para sus huéspedes.',78);
 const destinations=wrap('Coordinamos viajes desde y hacia el Aeropuerto de Carrasco, Montevideo, Punta del Este, Maldonado y Colonia, con cotizaciones y reservas anticipadas.',78);
 const titleY=205,introY=titleY+title.length*31+26,destinationsY=introY+intro.length*23+38,photosY=destinationsY+destinations.length*23+32,footerY=photosY+300,height=footerY+150;
 const svg=`<svg xmlns="http://www.w3.org/2000/svg" width="680" height="${height}" viewBox="0 0 680 ${height}"><rect width="680" height="${height}" fill="#edf2f1"/><rect x="8" y="8" width="664" height="${height-16}" rx="16" fill="white"/><image x="24" y="20" width="632" height="120" href="data:image/jpeg;base64,${assets[0]}" preserveAspectRatio="xMidYMid meet"/><text x="34" y="177" font-size="15" fill="#07594d">${escape(salutation)},</text>${lines(title,34,titleY,22,'#07594d',true)}${lines(intro,34,introY+25,15,'#203a37')}${lines(destinations,34,destinationsY+25,15,'#203a37')}<image x="24" y="${photosY}" width="305" height="205" href="data:image/jpeg;base64,${assets[1]}" preserveAspectRatio="xMidYMid meet"/><image x="351" y="${photosY}" width="305" height="205" href="data:image/jpeg;base64,${assets[2]}" preserveAspectRatio="xMidYMid meet"/><rect x="24" y="${photosY+216}" width="632" height="66" rx="10" fill="#e8f5f1"/><text x="42" y="${photosY+255}" font-size="16" fill="#0a6555">Reserva anticipada · Movilidad eléctrica · Atención directa</text><text x="34" y="${footerY+28}" font-size="18" font-weight="700" fill="#084d43">Equipo de Vía Traslados</text><text x="34" y="${footerY+58}" font-size="15" fill="#203a37">Tu destino. Nuestro compromiso.</text><a href="${quoteLink}"><text x="34" y="${footerY+98}" font-size="15" fill="#087565">Solicitar cotización: viatraslados.com</text></a><image x="530" y="${footerY+10}" width="112" height="112" href="data:image/png;base64,${assets[3]}"/><text x="530" y="${footerY+142}" font-size="11" fill="#087565">Escaneá para cotizar</text></svg>`;
 const started=performance.now();
 const resvg=await Resvg.async(svg,{fitTo:{mode:'width',value:680},font:{fontBuffers:[Uint8Array.from(atob(env.FONT_B64),char=>char.charCodeAt(0))],defaultFontFamily:'DejaVu Sans',sansSerifFamily:'DejaVu Sans'},imageRendering:0});
 try{const image=resvg.render();try{const png=image.asPng();return new Response(png,{headers:{'Content-Type':'image/png','X-Render-Ms':String((performance.now()-started).toFixed(2))}})}finally{image.free()}}finally{resvg.free()}
}};
