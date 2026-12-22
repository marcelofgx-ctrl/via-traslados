// Isolated QA experiment; not connected to commercial routes.
import {CommercialAuthorizationRequired} from '../../backend/commercial-transport.js';
const enc=new TextEncoder();
const email='via.traslados.uy@gmail.com';
const quote='https://viatraslados.com';
const escape=s=>s.replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const hex=bytes=>Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,'0')).join('');
const digest=async bytes=>hex(await crypto.subtle.digest('SHA-256',bytes));
const fold=s=>s.match(/.{1,76}/g)?.join('\r\n')||'';
const b64=s=>btoa(Array.from(enc.encode(s),b=>String.fromCharCode(b)).join(''));
const part=(type,text)=>`Content-Type: ${type}; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n${fold(b64(text))}`;
const boundary=()=>`via_${crypto.randomUUID().replaceAll('-','')}`;
const address=s=>typeof s==='string'&&s.length<=254&&/^[a-z0-9.!#$%&'*+/=?^_{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$/i.test(s)&&!s.includes('..')&&!s.startsWith('.')&&!s.includes('.@');

async function verified(bytes,expected){
 if(!(bytes instanceof Uint8Array)||!expected||!Number.isSafeInteger(expected.size)||expected.size<4||!/^[a-f0-9]{64}$/.test(expected.sha256)||bytes.length!==expected.size)throw Error('Invalid prepared asset');
 const copy=Uint8Array.from(bytes);
 if(await digest(copy)!==expected.sha256)throw Error('Prepared asset integrity mismatch');
 return copy;
}

export async function buildCommercialMedia(preview,assets,manifest){
 if(!address(preview?.email)||typeof preview.subject!=='string'||!preview.subject||preview.subject.length>240||/[\x00-\x1f\x7f]/.test(preview.subject)||typeof preview.text!=='string'||preview.text.length>20000||typeof preview.html!=='string'||preview.html.length>500000)throw Error('Invalid commercial message');
 if(!preview.text.split(/\s+/).includes(quote)||!Array.from(preview.html.matchAll(/\bhref\s*=\s*["']([^"']+)["']/gi)).some(m=>m[1]===quote))throw Error('Missing quotation link');
 if(!assets||!manifest||manifest.png?.size>3078948||manifest.pdf?.size>5336842)throw Error('Invalid prepared asset');
 const [png,pdf]=await Promise.all([verified(assets.png,manifest.png),verified(assets.pdf,manifest.pdf)]);
 const summary=escape(preview.text.split('\n\n').slice(0,2).join('\n\n')).replace(/\n/g,'<br>');
 const html=`<!doctype html><html lang="es"><head><meta charset="utf-8"></head><body><main><p><img src="cid:via-presentacion" alt="Presentación comercial de Vía Traslados. Datos personalizados y enlace de cotización en texto." style="max-width:100%;height:auto"></p><p>${summary}</p><p>Se adjunta el PDF institucional original.</p><p><a href="${quote}">Solicitar cotización: ${quote}</a></p></main></body></html>`;
 const mix=boundary(),rel=boundary(),alt=boundary();
 const chunks=[];let word='';
 for(const char of preview.subject){if(enc.encode(word+char).length>42){chunks.push(word);word=''}word+=char}
 if(word)chunks.push(word);
 const subject=chunks.map(x=>`=?UTF-8?B?${b64(x)}?=`).join('\r\n ');
 const head=[`From: =?UTF-8?B?${b64('Equipo de Vía Traslados')}?= <${email}>`,`To: ${preview.email}`,`Subject: ${subject}`,`Date: ${new Date().toUTCString().replace('GMT','+0000')}`,`Message-ID: <${crypto.randomUUID()}@gmail.com>`,`Reply-To: ${email}`,'MIME-Version: 1.0',`Content-Type: multipart/mixed; boundary="${mix}"`,'',`--${mix}`,`Content-Type: multipart/related; type="multipart/alternative"; boundary="${rel}"`,'',`--${rel}`,`Content-Type: multipart/alternative; boundary="${alt}"`,'',`--${alt}`,part('text/plain',preview.text),`--${alt}`,part('text/html',html),`--${alt}--`,`--${rel}`,'Content-Type: image/png; name="presentacion.png"','Content-Transfer-Encoding: base64','Content-Disposition: inline; filename="presentacion.png"','Content-ID: <via-presentacion>','',''].join('\r\n');
 const middle=`\r\n--${rel}--\r\n--${mix}\r\nContent-Type: application/pdf; name="contacto.pdf"\r\nContent-Transfer-Encoding: base64\r\nContent-Disposition: attachment; filename="contacto.pdf"\r\n\r\n`;
 const blob=new Blob([head,png,middle,pdf,`\r\n--${mix}--\r\n`],{type:'message/rfc822'});
 if(blob.size>36700160)throw Error('Commercial message too large');
 return blob;
}

export async function submitCommercialMedia(env,refreshToken,blob,fetcher,asDraft=false){
 if(env?.GMAIL_SENDER_EMAIL!==email||typeof refreshToken!=='string'||!refreshToken||!(blob instanceof Blob)||blob.type!=='message/rfc822'||blob.size>36700160||typeof fetcher!=='function'||typeof asDraft!=='boolean')throw Error('Gmail not configured');
 const token=await fetcher('https://oauth2.googleapis.com/token',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({client_id:env.GMAIL_CLIENT_ID,client_secret:env.GMAIL_CLIENT_SECRET,refresh_token:refreshToken,grant_type:'refresh_token'}).toString(),redirect:'manual'});
 if(!token.ok){
  const reason=await token.json().catch(()=>({}));
  if((token.status===400||token.status===401)&&reason?.error==='invalid_grant')throw new CommercialAuthorizationRequired('Gmail reauthorization required');
  throw Error('Gmail token unavailable');
 }
 const t=await token.json();
 if(typeof t.access_token!=='string'||!t.access_token)throw Error('Gmail token unavailable');
 if(typeof t.scope==='string'&&!t.scope.split(/\s+/).some(s=>['https://www.googleapis.com/auth/gmail.send','https://www.googleapis.com/auth/gmail.compose','https://www.googleapis.com/auth/gmail.modify','https://mail.google.com/'].includes(s)))throw new CommercialAuthorizationRequired('Gmail reauthorization required');
 const user=await fetcher('https://openidconnect.googleapis.com/v1/userinfo',{headers:{Authorization:'Bearer '+t.access_token},redirect:'manual'});
 if(!user.ok)throw Error('Could not validate sender');
 const u=await user.json();if(u.email!==email||u.email_verified!==true)throw Error('Sender mismatch');
 const url=`https://gmail.googleapis.com/upload/gmail/v1/users/me/${asDraft?'drafts':'messages/send'}?uploadType=media`;
 const response=await fetcher(url,{method:'POST',headers:{Authorization:'Bearer '+t.access_token,'Content-Type':'message/rfc822'},body:blob,redirect:'manual'});
 if(!response.ok)throw Error(asDraft?'Gmail did not confirm draft creation; do not retry automatically':'Gmail did not confirm submission; do not retry automatically');
 const result=await response.json();if(typeof result?.id!=='string'||!result.id.trim())throw Error('Gmail result unconfirmed');
 return {id:result.id};
}
