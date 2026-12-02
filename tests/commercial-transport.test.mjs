import {cardFetch,cardBytes} from './commercial-card-fixture.mjs';
import {CARD_URL} from '../backend/commercial-cards.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {buildCommercialMime,sendCommercialViaGmail} from '../backend/commercial-transport.js';
import {commercialPreview} from '../backend/commercial-gmail.js';
const message={email:'contact@example.invalid',subject:'Vía Traslados | Propuesta',text:'Hola',html:'<p>Hola<img src="cid:qr"></p>',assets:[{mime:'image/png',filename:'qr.png',cid:'qr',data:'YWJjZA=='},{mime:'application/pdf',filename:'card.pdf',data:'YWJjZA=='}]};
test('recovers reference QR and sanitized real vehicle photos without example hotel',()=>{
 const p=commercialPreview({hotel:'Hotel QA',email:'qa@example.invalid'});
 assert.ok(p.html.includes('A la atención de la Gerencia del Hotel QA:'));assert.ok(p.html.includes('Les presentamos <b>Vía Traslados</b>'));assert.ok(/^A la atención de la Gerencia del Hotel QA:\n\nBuen(?:os|as) (?:días|tardes|noches),\n\nLes presentamos Vía Traslados/.test(p.text));assert.ok(p.html.includes('Escaneá para cotizar'));
 assert.equal((p.html.match(/data:image\//g)||[]).length,4);assert.ok(!p.html.includes('Fotografía por validar'));assert.ok(!/sofitel/i.test(p.html));assert.equal(p.canSend,false);
});
test('MIME has related inline assets and separate attachments',()=>{
 const raw=buildCommercialMime(message);const decoded=Buffer.from(raw,'base64url').toString();
 assert.match(decoded,/multipart\/mixed/);assert.match(decoded,/multipart\/related/);assert.match(decoded,/multipart\/alternative/);assert.match(decoded,/Content-ID: <qr>/);assert.match(decoded,/attachment; filename="card.pdf"/);assert.match(decoded,/To: contact@example.invalid/);
 assert.throws(()=>buildCommercialMime({...message,email:'a@b.com\r\nBcc: x@y.com'}));
 assert.throws(()=>buildCommercialMime({...message,assets:[]}));
 assert.throws(()=>buildCommercialMime({...message,html:'<img src="https://example.invalid/tracker.png">'}));
});
test('Gmail transport mocked end-to-end: exact sender checked, one submission',async()=>{
 const calls=[];const mock=async(url,opts)=>{calls.push({url,opts});const j=url.includes('oauth2.googleapis.com')?{access_token:'synthetic'}:url.includes('openidconnect')?{email:'via.traslados.uy@gmail.com',email_verified:true}:{id:'mock-msg'};return new Response(JSON.stringify(j),{status:200});};
 const env={GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_CLIENT_ID:'mock',GMAIL_CLIENT_SECRET:'mock'};
 const raw=buildCommercialMime(message);
 assert.deepEqual(await sendCommercialViaGmail(env,'mock-refresh',raw,mock),{id:'mock-msg'});assert.equal(calls.length,3);assert.equal(JSON.parse(calls[2].opts.body).raw,raw);
 let attempts=0;
 await assert.rejects(sendCommercialViaGmail(env,'mock-refresh',raw,async(url)=>{attempts++;return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'synthetic'}:{email:'other@example.invalid',email_verified:true}));}));
 assert.equal(attempts,2);
});

import {commercialCards,commercialMessage} from '../backend/commercial-cards.js';
test('real template creates four CID images and exact approved PDF',async()=>{const p=commercialPreview({hotel:'Hotel QA',email:'qa@example.invalid'});const m=await commercialMessage(p,cardFetch);assert.equal(m.assets.length,5);assert.equal(m.assets.filter(a=>a.cid).length,4);const cards=m.assets.filter(a=>a.mime==='application/pdf');assert.equal(cards.length,1);assert.equal(cards[0].filename,'Via_Traslados_Imprenta_Ambos.pdf');assert.deepEqual(Buffer.from(cards[0].data,'base64'),cardBytes);assert.ok(!m.html.includes('data:image'));const mime=Buffer.from(buildCommercialMime(m),'base64url').toString();const match=mime.match(/Content-Disposition: attachment; filename="Via_Traslados_Imprenta_Ambos.pdf"\r\n\r\n([A-Za-z0-9+/=\r\n]+?)\r\n--/);assert.ok(match);assert.deepEqual(Buffer.from(match[1],'base64'),cardBytes);await assert.rejects(commercialCards(async()=>new Response(new Uint8Array(cardBytes.length))),/integrity mismatch/);});

test('V38.7 RFC message headers and unique identity',()=>{
 const decode=()=>Buffer.from(buildCommercialMime(message),'base64url').toString();
 const first=decode(),second=decode();
 assert.match(first,/^Date: .+ \+0000\r$/m);
 assert.match(first,/^Reply-To: via\.traslados\.uy@gmail\.com\r$/m);
 const id=/^Message-ID: <([a-f0-9-]+@gmail\.com)>\r$/m;
 assert.ok(id.test(first));assert.notEqual(first.match(id)[1],second.match(id)[1]);
 assert.match(first,/multipart\/related; type="multipart\/alternative"/);
});
