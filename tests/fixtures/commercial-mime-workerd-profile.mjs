import {commercialCards,CARD_SIZE,CARD_SHA256} from '../../backend/commercial-cards.js';
import {commercialPngPresentation} from '../../backend/commercial-png-presentation.js';
import {buildCommercialMime} from '../../backend/commercial-transport.js';

const encode=bytes=>{
 let binary='';
 for(let i=0;i<bytes.length;i+=16384)binary+=String.fromCharCode(...bytes.subarray(i,i+16384));
 return btoa(binary);
};
const fold=s=>s.match(/.{1,76}/g)?.join('\r\n')||'';
const hex=bytes=>Array.from(new Uint8Array(bytes),x=>x.toString(16).padStart(2,'0')).join('');
const input=env=>new Uint8Array(env.PDF);
const pdfSource=env=>async()=>new Response(env.PDF);
const preview={email:'qa@example.invalid',subject:'Vía Traslados | QA',html:'<a href="https://viatraslados.com">Cotizar</a>',text:'Hotel Sintético\n\nBuenas tardes,\n\nhttps://viatraslados.com'};
const check=(condition,message)=>{if(!condition)throw Error(message)};
const repeat=async(fn)=>{for(let i=0;i<5;i++)await fn()};

export const baseline={async test(_,env){await repeat(()=>check(input(env).length===CARD_SIZE,'PDF size'))}};
export const read={async test(_,env){await repeat(async()=>check((await new Response(env.PDF).arrayBuffer()).byteLength===CARD_SIZE,'PDF read'))}};
export const digest={async test(_,env){const bytes=input(env);await repeat(async()=>check(hex(await crypto.subtle.digest('SHA-256',bytes))===CARD_SHA256,'PDF digest'))}};
export const pdfBase64={async test(_,env){const bytes=input(env);await repeat(()=>check(encode(bytes).length===4952004,'PDF base64'))}};
export const pngBase64={async test(_,env){const bytes=new Uint8Array(env.PNG);await repeat(()=>check(encode(bytes).length===499108,'PNG base64'))}};
export const folding={async test(_,env){const encoded=encode(input(env));await repeat(()=>check(fold(encoded).length>encoded.length,'MIME folding'))}};
export const outer={async test(_,env){const entity=fold(encode(input(env)))+fold(encode(new Uint8Array(env.PNG)));const bytes=new TextEncoder().encode(entity);await repeat(()=>check(encode(bytes).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'').length>entity.length,'outer base64url'))}};
export const json={async test(_,env){const entity=fold(encode(input(env)))+fold(encode(new Uint8Array(env.PNG)));const raw=encode(new TextEncoder().encode(entity)).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');await repeat(()=>check(JSON.stringify({raw}).length>raw.length,'JSON'))}};
export const native={async test(_,env){
 const bytes=input(env),available=typeof bytes.toBase64==='function';
 console.log(JSON.stringify({nativeBase64:available,compatibilityDate:'2026-11-04'}));
 if(available){const expected=encode(bytes);await repeat(()=>check(bytes.toBase64()===expected,'native base64 differs'))}
}};
export const nativeOuter={async test(_,env){
 const bytes=new TextEncoder().encode(fold(encode(input(env)))+fold(encode(new Uint8Array(env.PNG))));
 if(typeof bytes.toBase64!=='function'){console.log('Native base64 unavailable');return}
 const expected=encode(bytes).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');
 await repeat(()=>check(bytes.toBase64({alphabet:'base64url',omitPadding:true})===expected,'native base64url differs'));
}};
export const complete={async test(_,env){
 const cards=await commercialCards(pdfSource(env));
 check(cards.length===1&&cards[0].data===encode(input(env)),'PDF integrity');
 const png=new Uint8Array(env.PNG);
 const message=await commercialPngPresentation(preview,png,pdfSource(env));
 check(message.assets.length===2&&message.assets[1].data===cards[0].data,'assets');
 const raw=buildCommercialMime(message),entity=atob(raw.replaceAll('-','+').replaceAll('_','/'));
 check((entity.match(/Content-ID: </g)||[]).length===1,'CID count');
 check((entity.match(/Content-Type: application\/pdf/g)||[]).length===1,'PDF count');
 const pdf=entity.match(/Content-Disposition: attachment; filename="contacto\.pdf"\r\n\r\n([\s\S]*?)\r\n--/);
 check(pdf&&pdf[1].replace(/\s/g,'')===cards[0].data,'PDF changed');
 console.log(JSON.stringify({pdfBytes:CARD_SIZE,pngBytes:png.length,entityBytes:entity.length,rawBytes:raw.length,jsonBytes:JSON.stringify({raw}).length,nativeBase64:typeof png.toBase64==='function'}));
 await repeat(async()=>buildCommercialMime(await commercialPngPresentation(preview,png,pdfSource(env))));
}};
