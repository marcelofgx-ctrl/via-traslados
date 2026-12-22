import {commercialCards} from './commercial-cards.js';

const signature=[137,80,78,71,13,10,26,10];
const quoteLink='https://viatraslados.com';
const escape=s=>s.replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));

// Experimental composition only: callers must separately enforce preview and send authorization.
export async function commercialPngPresentation(preview,png,source){
 if(!(png instanceof Uint8Array)||png.length<33||png.length>2250000||signature.some((b,i)=>png[i]!==b)||String.fromCharCode(...png.subarray(12,16))!=='IHDR')throw Error('Invalid presentation PNG');
 if(typeof preview?.html!=='string'||typeof preview.text!=='string'||!Array.from(preview.html.matchAll(/\bhref\s*=\s*["']([^"']+)["']/gi)).some(m=>m[1]===quoteLink)||!preview.text.split(/\s+/).some(word=>word===quoteLink))throw Error('Missing quotation link');
 if(!source)throw Error('Explicit PDF source required');
 const pdf=await commercialCards(source);
 let binary='';for(let i=0;i<png.length;i+=16384)binary+=String.fromCharCode(...png.subarray(i,i+16384));
 const summary=escape(preview.text.split(/\n\n/).slice(0,2).join('\n\n')).replace(/\n/g,'<br>');
 const html='<!doctype html><html lang="es"><head><meta charset="utf-8"></head><body>'+
  '<main style="max-width:680px;margin:0 auto;padding:16px;background:#fff;font-family:Arial,Helvetica,sans-serif;color:#203a37">'+
  '<p style="margin:0 0 16px"><img src="cid:via-presentacion" alt="Presentación comercial de Vía Traslados con información de servicios y código QR. Los datos personalizados y el enlace para cotizar aparecen en texto." style="display:block;max-width:100%;height:auto"></p>'+
  '<p style="margin:0 0 16px;color:#07594d;font-weight:700">'+summary+'</p><p style="margin:0 0 16px">La imagen contiene la presentación comercial; se adjunta el PDF institucional original.</p>'+
  '<p style="margin:0"><a href="'+quoteLink+'" style="color:#087565;font-weight:700">Solicitar cotización: '+quoteLink+'</a></p></main></body></html>';
 return {...preview,html,assets:[{cid:'via-presentacion',filename:'presentacion.png',mime:'image/png',data:btoa(binary)},...pdf]};
}
