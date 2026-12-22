import test from 'node:test';
import assert from 'node:assert/strict';
import {commercialPreview} from '../backend/commercial-gmail.js';
import {commercialMessage} from '../backend/commercial-cards.js';
import {commercialPngPresentation} from '../backend/commercial-png-presentation.js';
import {buildCommercialMime,createCommercialDraft,sendCommercialViaGmail} from '../backend/commercial-transport.js';
import {cardBytes,cardFetch} from './commercial-card-fixture.mjs';

const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/l9sAAAAASUVORK5CYII=','base64');
const preview=()=>commercialPreview({hotel:'Hotel Ñandú 安心',email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
test('experimental presentation retains original HTML, quotation, QR, PDF and standard MIME',async()=>{
 const p=preview(),message=await commercialPngPresentation(p,png,cardFetch);
 assert.equal(message.text,p.text);
 assert.equal(message.assets.length,6);
 assert.deepEqual(message.assets.map(a=>a.cid).filter(Boolean),['via-rambla','via-geely','via-byd','via-qr','via-presentacion']);
 assert.deepEqual(Buffer.from(message.assets.find(a=>a.mime==='application/pdf').data,'base64'),cardBytes);
 assert.deepEqual(Buffer.from(message.assets.find(a=>a.cid==='via-presentacion').data,'base64'),png);
 assert.match(message.html,/<a href="https:\/\/viatraslados\.com"><img src="cid:via-presentacion" alt="[^"]+"/);
 assert.match(message.html,/cid:via-qr/);
 assert.ok(message.html.includes('Hotel Ñandú 安心'));
 const withoutImage=message.html.replace(/<p style="text-align:center"><a href="https:\/\/viatraslados\.com"><img src="cid:via-presentacion"[^>]+><\/a><\/p>/,'');
 assert.equal(withoutImage,(await commercialMessage(p,cardFetch)).html);
 const raw=buildCommercialMime(message),mime=Buffer.from(raw,'base64url').toString('utf8');
 assert.match(mime,/multipart\/mixed/);assert.match(mime,/multipart\/related/);assert.match(mime,/multipart\/alternative/);
 assert.equal((mime.match(/Content-ID: </g)||[]).length,5);
 assert.match(mime,/Content-Disposition: attachment; filename="contacto.pdf"/);
 assert.match(mime,/Content-ID: <via-presentacion>/);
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
