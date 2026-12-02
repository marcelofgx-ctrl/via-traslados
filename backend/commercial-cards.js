// The original approved PDF, stored independently from the API bundle.
// Never replace this asset with generated individual cards.
export const CARD_FILENAME='contacto.pdf';
const CARD_STORAGE_FILENAME='Via_Traslados_Imprenta_Ambos.pdf';
export const CARD_SHA256='5454ef6053d51ba21a171ddfaac0cf9fab00d1c97b4dfaa98d5df07251e8f77a';
export const CARD_SIZE=3714001;
export const CARD_URL='https://via-traslados-commercial-assets.marcelof-gx.workers.dev/'+CARD_SHA256+'/'+CARD_STORAGE_FILENAME;
const imagePattern=/data:image\/(jpeg|png);base64,([A-Za-z0-9+/=]+)/g;
export async function commercialCards(source=fetch){
 let bytes;
 if(typeof source==='function'){
  const response=await source(CARD_URL,{method:'GET',redirect:'error'});
  if(!response.ok)throw Error('Institutional PDF unavailable');
  bytes=new Uint8Array(await response.arrayBuffer());
 }else{
  const result=await source.DB.prepare('SELECT part,content_b64 FROM commercial_card_assets WHERE digest=? ORDER BY part').bind(CARD_SHA256).all();
  const rows=result.results||[];
  if(rows.length!==13||rows.some((r,i)=>r.part!==i||typeof r.content_b64!=='string'))throw Error('Institutional PDF unavailable');
  const encoded=rows.map(r=>r.content_b64).join('');
  bytes=Uint8Array.from(atob(encoded),c=>c.charCodeAt(0));
 }
 if(bytes.length!==CARD_SIZE)throw Error('Institutional PDF size mismatch');
 const digest=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',bytes)),x=>x.toString(16).padStart(2,'0')).join('');
 if(digest!==CARD_SHA256)throw Error('Institutional PDF integrity mismatch');
 let binary='';for(let i=0;i<bytes.length;i+=16384)binary+=String.fromCharCode(...bytes.subarray(i,i+16384));
 return [{filename:CARD_FILENAME,mime:'application/pdf',data:btoa(binary)}];
}
export async function commercialMessage(p,source=fetch){
 const ids=['via-rambla','via-geely','via-byd','via-qr'];let i=0;const assets=[];
 const html=p.html.replace(imagePattern,(_,kind,data)=>{const cid=ids[i++];if(!cid)throw Error('Unexpected image');assets.push({cid,mime:'image/'+kind,filename:cid+'.'+(kind==='jpeg'?'jpg':'png'),data});return 'cid:'+cid;});
 if(i!==4)throw Error('Missing real artwork');
 return {...p,html,assets:[...assets,...await commercialCards(source)]};
}
