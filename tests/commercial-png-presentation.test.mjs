import test from 'node:test';
import assert from 'node:assert/strict';
import {commercialPreview} from '../backend/commercial-gmail.js';
import {commercialPngPresentation} from '../backend/commercial-png-presentation.js';
import {buildCommercialMime,createCommercialDraft,sendCommercialViaGmail} from '../backend/commercial-transport.js';
import {cardBytes,cardFetch} from './commercial-card-fixture.mjs';

const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/l9sAAAAASUVORK5CYII=','base64');
const preview=()=>commercialPreview({hotel:'Hotel Ñandú 安心',email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
test('one inline PNG and the original PDF retain an accessible summary and quotation link',async()=>{
 const p=preview(),message=await commercialPngPresentation(p,png,cardFetch);
 assert.equal(message.text,p.text);
 assert.equal(message.assets.length,2);
 assert.deepEqual(message.assets.map(a=>a.cid).filter(Boolean),['via-presentacion']);
 assert.deepEqual(Buffer.from(message.assets.find(a=>a.mime==='application/pdf').data,'base64'),cardBytes);
 assert.deepEqual(Buffer.from(message.assets.find(a=>a.cid==='via-presentacion').data,'base64'),png);
 assert.match(message.html,/<img src="cid:via-presentacion" alt="[^"]+"/);
 assert.match(message.html,/<a href="https:\/\/viatraslados\.com"[^>]*>Solicitar cotización: https:\/\/viatraslados\.com<\/a>/);
 assert.ok(message.html.includes('Hotel Ñandú 安心'));
 assert.ok(message.html.includes('Buenas tardes'));
 assert.ok(!message.html.includes('Les presentamos Vía Traslados, una propuesta pensada'));
 assert.ok(!message.html.includes('cid:via-qr'));
 assert.ok(!message.html.includes('<table'));
 assert.equal((message.html.match(/<img\b/g)||[]).length,1);
 assert.ok(p.html.includes('data:image/'));
 const raw=buildCommercialMime(message),mime=Buffer.from(raw,'base64url').toString('utf8');
 assert.match(mime,/multipart\/mixed/);assert.match(mime,/multipart\/related/);assert.match(mime,/multipart\/alternative/);
 assert.equal((mime.match(/Content-ID: </g)||[]).length,1);
 assert.equal((mime.match(/Content-Type: image\/png/g)||[]).length,1);
 assert.equal((mime.match(/Content-Type: application\/pdf/g)||[]).length,1);
 assert.equal((mime.match(/Content-Disposition: (?:inline|attachment)/g)||[]).length,2);
 assert.match(mime,/Content-Disposition: attachment; filename="contacto.pdf"/);
 assert.match(mime,/Content-ID: <via-presentacion>/);
 const encodedPdf=mime.match(/Content-Disposition: attachment; filename="contacto\.pdf"\r\n\r\n([\s\S]*?)\r\n--/)[1];
 assert.deepEqual(Buffer.from(encodedPdf.replace(/\s/g,''),'base64'),cardBytes);
 const encodedText=mime.match(/Content-Type: text\/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n([\s\S]*?)\r\n--/)[1];
 assert.equal(Buffer.from(encodedText.replace(/\s/g,''),'base64').toString(),p.text);
 assert.match(p.text,/Si prefieren no recibir nuevas propuestas/);
 assert.equal(p.html,preview().html);
});
test('one fixed artwork is reusable while synthetic recipient and greeting remain visible',async()=>{
 const fixedArtwork=Uint8Array.from(png);
 const first=await commercialPngPresentation(preview(),fixedArtwork,cardFetch);
 const secondPreview=commercialPreview({hotel:'Hotel Costa Sintético',email:'qa2@example.invalid'},new Date('2026-12-22T09:00:00Z'));
 const second=await commercialPngPresentation(secondPreview,fixedArtwork,cardFetch);
 assert.equal(first.assets[0].data,second.assets[0].data);
 assert.match(first.html,/Hotel Ñandú 安心/);
 assert.match(first.html,/Buenas tardes/);
 assert.match(second.html,/Hotel Costa Sintético/);
 assert.match(second.html,/Buenos días/);
 assert.equal((second.html.match(/<img\b/g)||[]).length,1);
 assert.ok(!second.html.includes('A la atención de la Gerencia de Hotel Ñandú'));
 for(const message of [first,second]){
  assert.deepEqual(Buffer.from(message.assets.find(a=>a.mime==='application/pdf').data,'base64'),cardBytes);
  const mime=Buffer.from(buildCommercialMime(message),'base64url').toString('utf8');
  assert.equal((mime.match(/Content-ID: </g)||[]).length,1);
  assert.equal((mime.match(/Content-Type: image\/png/g)||[]).length,1);
  assert.equal((mime.match(/Content-Type: application\/pdf/g)||[]).length,1);
 }
});
test('real PDF and PNG byte limits fit MIME budget exactly',async()=>{
 const large=Buffer.alloc(2250000);png.copy(large);
 const message=await commercialPngPresentation(preview(),large,cardFetch);
 assert.equal(message.assets[0].data.length,3000000);
 assert.ok(message.assets.reduce((n,a)=>n+a.data.length,0)<=8000000);
 assert.doesNotThrow(()=>buildCommercialMime(message));
 const tooLarge=Buffer.alloc(2250001);png.copy(tooLarge);
 await assert.rejects(commercialPngPresentation(preview(),tooLarge,cardFetch),/Invalid presentation PNG/);
});
test('escapes the accessible summary without altering the preview',async()=>{
 const p=commercialPreview({hotel:'Hotel <img src=x>',email:'qa@example.invalid'});
 const original=p.html,message=await commercialPngPresentation(p,png,cardFetch);
 assert.ok(message.html.includes('&lt;img src=x&gt;'));
 assert.ok(!message.html.includes('<img src=x>'));
 assert.ok(message.html.includes('Hotel &lt;img src=x&gt;'));
 assert.match(message.html,/<a href="https:\/\/viatraslados\.com"[^>]*>Solicitar cotización: https:\/\/viatraslados\.com<\/a>/);
 assert.equal(p.html,original);
});
test('rejects invalid PNG, missing quotation or absent PDF source',async()=>{
 await assert.rejects(commercialPngPresentation(preview(),new Uint8Array(33),cardFetch),/Invalid presentation PNG/);
 await assert.rejects(commercialPngPresentation({...preview(),text:'sin enlace'},png,cardFetch),/Missing quotation link/);
 await assert.rejects(commercialPngPresentation({...preview(),text:'https://viatraslados.com.example.invalid'},png,cardFetch),/Missing quotation link/);
 await assert.rejects(commercialPngPresentation({...preview(),html:preview().html.replaceAll('href="https://viatraslados.com"','href="https://example.invalid"')},png,cardFetch),/Missing quotation link/);
 await assert.rejects(commercialPngPresentation({...preview(),html:preview().html.replaceAll('href="https://viatraslados.com"','href="https://viatraslados.com.example.invalid"')},png,cardFetch),/Missing quotation link/);
 await assert.rejects(commercialPngPresentation(preview(),png),/Explicit PDF source/);
});
test('prototype MIME is passed unchanged to simulated separate draft and send transports',async()=>{
 const raw=buildCommercialMime(await commercialPngPresentation(preview(),png,cardFetch));
 const calls=[],fetcher=async(url,options)=>{
  calls.push({url,options});
  return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'synthetic'}:url.includes('openidconnect')?{email:'via.traslados.uy@gmail.com',email_verified:true}:{id:'synthetic-id'}));
 };
 const env={GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_CLIENT_ID:'synthetic',GMAIL_CLIENT_SECRET:'synthetic'};
 await createCommercialDraft(env,'synthetic',raw,fetcher);
 await sendCommercialViaGmail(env,'synthetic',raw,fetcher);
 assert.match(calls[2].url,/\/drafts$/);assert.deepEqual(JSON.parse(calls[2].options.body),{message:{raw}});
 assert.match(calls[5].url,/\/messages\/send$/);assert.deepEqual(JSON.parse(calls[5].options.body),{raw});
});
