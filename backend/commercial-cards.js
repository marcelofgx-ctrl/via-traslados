// Server-owned business cards. The verified institutional address is shared;
// never invent individual phone numbers. The original QR is reused from the template.
import {previewTemplate} from './commercial-template.js';
export const CARD_NAMES=['Marcelo Fernández','Álvaro Da Costa'];
const filenames=['Marcelo-Fernandez-Via-Traslados.pdf','Alvaro-Da-Costa-Via-Traslados.pdf'];
const imagePattern=/data:image\/(jpeg|png);base64,([A-Za-z0-9+/=]+)/g;
const sourceImages=[...previewTemplate.matchAll(imagePattern)];
const QR=sourceImages.at(-1);
function card(name){
 const png=Uint8Array.from(atob(QR[2]),c=>c.charCodeAt(0));
 const view=new DataView(png.buffer),w=view.getUint32(16),h=view.getUint32(20);
 if(png[24]!==8||png[25]!==2||png[28]!==0||w!==396||h!==396)throw Error('Unexpected QR image');
 let data='';
 for(let p=8;p+12<=png.length;){const n=view.getUint32(p);if(p+n+12>png.length)throw Error('Invalid QR');if(String.fromCharCode(...png.subarray(p+4,p+8))==='IDAT')data+=Array.from(png.subarray(p+8,p+8+n),x=>x.toString(16).padStart(2,'0')).join('');p+=n+12;}
 data+='>';
 const pdfText=s=>Array.from(s,c=>{const n=c.charCodeAt(0);return n>127?'\\'+n.toString(8).padStart(3,'0'):['\\','(',')'].includes(c)?'\\'+c:c;}).join('');
 const line=(s,x,y,size,bold=false)=>'BT /'+(bold?'F2':'F1')+' '+size+' Tf '+x+' '+y+' Td ('+pdfText(s)+') Tj ET\n';
 const body='0.025 0.29 0.25 rg 0 0 360 200 re f\n0.83 0.71 0.43 rg 20 170 42 2 re f\n1 1 1 rg\n'+line('VÍA TRASLADOS',20,149,14,true)+line(name,20,115,18,true)+line('Traslados privados programados',20,91,10)+line('Contacto institucional',20,58,9)+line('via.traslados.uy@gmail.com',20,44,10)+line('viatraslados.com',20,27,11,true)+'q 102 0 0 102 240 65 cm /QR Do Q\n'+line('Escaneá para cotizar',247,51,8);
 const objs=['<< /Type /Catalog /Pages 2 0 R >>','<< /Type /Pages /Kids [3 0 R] /Count 1 >>','<< /Type /Page /Parent 2 0 R /MediaBox [0 0 360 200] /Resources << /Font << /F1 4 0 R /F2 5 0 R >> /XObject << /QR 6 0 R >> >> /Contents 7 0 R >>','<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>','<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>','<< /Type /XObject /Subtype /Image /Width '+w+' /Height '+h+' /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter [/ASCIIHexDecode /FlateDecode] /DecodeParms [null << /Predictor 15 /Colors 3 /BitsPerComponent 8 /Columns '+w+' >>] /Length '+data.length+' >>\nstream\n'+data+'\nendstream','<< /Length '+body.length+' >>\nstream\n'+body+'endstream'];
 let out='%PDF-1.4\n';const offsets=[0];objs.forEach((o,i)=>{offsets.push(out.length);out+=(i+1)+' 0 obj\n'+o+'\nendobj\n';});const xref=out.length;
 out+='xref\n0 '+offsets.length+'\n0000000000 65535 f \n'+offsets.slice(1).map(x=>String(x).padStart(10,'0')+' 00000 n \n').join('')+'trailer\n<< /Size '+offsets.length+' /Root 1 0 R >>\nstartxref\n'+xref+'\n%%EOF\n';
 return btoa(out);
}
export function commercialCards(){return CARD_NAMES.map((name,i)=>({filename:filenames[i],mime:'application/pdf',data:card(name)}));}
export function commercialMessage(p){
 const ids=['via-rambla','via-geely','via-byd','via-qr'];let i=0;const assets=[];
 const html=p.html.replace(imagePattern,(_,kind,data)=>{const cid=ids[i++];if(!cid)throw Error('Unexpected image');assets.push({cid,mime:'image/'+kind,filename:cid+'.'+(kind==='jpeg'?'jpg':'png'),data});return 'cid:'+cid;});
 if(i!==4)throw Error('Missing real artwork');
 return {...p,html,assets:[...assets,...commercialCards()]};
}
