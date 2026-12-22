import {commercialMessage} from './commercial-cards.js';

const signature=[137,80,78,71,13,10,26,10];
const quoteLink='https://viatraslados.com';

// Experimental composition only: callers must separately enforce preview and send authorization.
export async function commercialPngPresentation(preview,png,source){
 if(!(png instanceof Uint8Array)||png.length<33||png.length>2250000||signature.some((b,i)=>png[i]!==b)||String.fromCharCode(...png.subarray(12,16))!=='IHDR')throw Error('Invalid presentation PNG');
 if(typeof preview?.html!=='string'||typeof preview.text!=='string'||!Array.from(preview.html.matchAll(/\bhref\s*=\s*["']([^"']+)["']/gi)).some(m=>m[1]===quoteLink)||!preview.text.split(/\s+/).some(word=>word===quoteLink))throw Error('Missing quotation link');
 if(!source)throw Error('Explicit PDF source required');
 const message=await commercialMessage(preview,source);
 let binary='';for(let i=0;i<png.length;i+=16384)binary+=String.fromCharCode(...png.subarray(i,i+16384));
 const image='<p style="text-align:center"><a href="'+quoteLink+'"><img src="cid:via-presentacion" alt="Vista de la presentación comercial; el contenido completo y el enlace de cotización están a continuación." style="max-width:100%;height:auto"></a></p>';
 const html=message.html.replace(/(<body\b[^>]*>)/i,'$1'+image);
 if(html===message.html)throw Error('Missing presentation body');
 return {...message,html,assets:[...message.assets,{cid:'via-presentacion',filename:'presentacion.png',mime:'image/png',data:btoa(binary)}]};
}
