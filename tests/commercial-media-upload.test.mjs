import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {commercialPreview} from '../backend/commercial-gmail.js';
import {CARD_SHA256,CARD_SIZE} from '../backend/commercial-cards.js';
import {CommercialAuthorizationRequired} from '../backend/commercial-transport.js';
import {cardBytes} from './commercial-card-fixture.mjs';
import {buildCommercialMedia,submitCommercialMedia} from './fixtures/commercial-media-upload.mjs';

const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/l9sAAAAASUVORK5CYII=','base64');
const sha=bytes=>createHash('sha256').update(bytes).digest('hex');
function prepare(original,expectedHash,expectedSize){
 assert.equal(original.length,expectedSize);
 assert.equal(sha(original),expectedHash);
 const folded=Buffer.from(original.toString('base64').match(/.{1,76}/g).join('\r\n'));
 assert.deepEqual(Buffer.from(folded.toString().replace(/\r\n/g,''),'base64'),original);
 return {bytes:folded,manifest:{size:folded.length,sha256:sha(folded)}};
}
const pdf=prepare(cardBytes,CARD_SHA256,CARD_SIZE),image=prepare(png,'a38a4ff7320a3d8764ac959b264f15e335360d7c1e23a0627dee7f366c95c58f',68);
const assets={png:image.bytes,pdf:pdf.bytes},manifest={
 png:{size:94,sha256:'05ccae9608bd85758c4660445140c6b723b9c436dae8114600f58c966fa1277c'},
 pdf:{size:5082318,sha256:'f79fcd32da6c7d9680f89d66bf6555a2116cf12d8b9a5897783677c596bec98a'}
};
assert.deepEqual(image.manifest,manifest.png);
assert.deepEqual(pdf.manifest,manifest.pdf);
const preview=()=>commercialPreview({hotel:'Hotel <Ñandú> 安心',email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
const env={GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_CLIENT_ID:'synthetic',GMAIL_CLIENT_SECRET:'synthetic'};
const mock=(calls,submission={id:'synthetic-id'},identity=env.GMAIL_SENDER_EMAIL)=>async(url,options)=>{
 calls.push({url,options});
 return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'synthetic',scope:'https://www.googleapis.com/auth/gmail.compose'}:url.includes('openidconnect')?{email:identity,email_verified:true}:submission));
};

test('preprocessed MIME preserves CID, original PDF, text and escaped variables',async()=>{
 const p=preview(),mime=await buildCommercialMedia(p,assets,manifest),raw=await mime.text();
 assert.equal(mime.type,'message/rfc822');
 assert.equal((raw.match(/Content-ID: </g)||[]).length,1);
 assert.equal((raw.match(/Content-Type: application\/pdf/g)||[]).length,1);
 assert.match(raw,/Content-ID: <via-presentacion>/);
 const body=raw.match(/Content-Disposition: attachment; filename="contacto\.pdf"\r\n\r\n([\s\S]*?)\r\n--/)[1];
 assert.deepEqual(Buffer.from(body.replace(/\r\n/g,''),'base64'),cardBytes);
 const plain=raw.match(/Content-Type: text\/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n([\s\S]*?)\r\n--/)[1];
 assert.equal(Buffer.from(plain.replace(/\r\n/g,''),'base64').toString(),p.text);
 const html=raw.match(/Content-Type: text\/html; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n([\s\S]*?)\r\n--/)[1];
 const decoded=Buffer.from(html.replace(/\r\n/g,''),'base64').toString();
 assert.ok(decoded.includes('Hotel &lt;Ñandú&gt; 安心'));
 assert.ok(decoded.includes('Buenas tardes'));
 assert.match(decoded,/<a href="https:\/\/viatraslados\.com">/);
 assert.ok(!decoded.includes('Hotel <Ñandú>'));
 assert.ok(p.html.includes('data:image/'));
});

test('rejects altered resources and malformed messages before submission',async()=>{
 const changed=Uint8Array.from(assets.pdf);changed[100]^=1;
 await assert.rejects(buildCommercialMedia(preview(),{...assets,pdf:changed},manifest),/integrity/);
 await assert.rejects(buildCommercialMedia(preview(),assets,{...manifest,png:{...manifest.png,size:1}}),/Invalid prepared asset/);
 await assert.rejects(buildCommercialMedia({...preview(),email:'a@example.invalid\r\nBcc: b@example.invalid'},assets,manifest),/Invalid commercial message/);
 await assert.rejects(buildCommercialMedia({...preview(),text:'sin enlace'},assets,manifest),/Missing quotation link/);
});

test('simulated media send and draft validate identity and never retry ambiguous responses',async()=>{
 const blob=await buildCommercialMedia(preview(),assets,manifest);
 for(const draft of [false,true]){
  const calls=[];
  assert.deepEqual(await submitCommercialMedia(env,'synthetic',blob,mock(calls),draft),{id:'synthetic-id'});
  assert.equal(calls.length,3);
  assert.equal(calls[2].url,`https://gmail.googleapis.com/upload/gmail/v1/users/me/${draft?'drafts':'messages/send'}?uploadType=media`);
  assert.equal(calls[2].options.body,blob);
  assert.equal(calls[2].options.headers['Content-Type'],'message/rfc822');
  assert.equal(calls[2].options.redirect,'manual');
  const uncertain=[];
  await assert.rejects(submitCommercialMedia(env,'synthetic',blob,mock(uncertain,{}),draft),/unconfirmed/);
  assert.equal(uncertain.length,3);
 }
 const calls=[];
 await assert.rejects(submitCommercialMedia(env,'synthetic',blob,mock(calls,{},'other@example.invalid')),/Sender mismatch/);
 assert.equal(calls.length,2);
 let count=0;
 await assert.rejects(submitCommercialMedia(env,'synthetic',blob,async()=>{count++;return new Response(JSON.stringify({error:'invalid_grant'}),{status:400})}),CommercialAuthorizationRequired);
 assert.equal(count,1);
 count=0;
 await assert.rejects(submitCommercialMedia(env,'synthetic',blob,async url=>{
  count++;
  return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'synthetic',scope:'unrelated'}:{}));
 }),CommercialAuthorizationRequired);
 assert.equal(count,1);
 count=0;
 await assert.rejects(submitCommercialMedia(env,'synthetic',blob,async(url,options)=>{
  count++;
  if(url.includes('uploadType=media'))throw Error('connection lost');
  return mock([],{})(url,options);
 }),/connection lost/);
 assert.equal(count,3);
});
