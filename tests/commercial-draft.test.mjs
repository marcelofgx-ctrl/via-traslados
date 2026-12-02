import {cardFetch,cardBytes,withCardDB} from './commercial-card-fixture.mjs';
import {CARD_URL} from '../backend/commercial-cards.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {authorizationUrl,gmailCallback,seal,commercialPreview} from '../backend/commercial-gmail.js';
import {buildCommercialMime,createCommercialDraft} from '../backend/commercial-transport.js';
import {commercialMessage} from '../backend/commercial-cards.js';
const scope='https://www.googleapis.com/auth/gmail.compose';
test('draft scope is explicit and legacy authorization URL remains compatible',async()=>{
 const env={GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com'};
 assert.ok(new URL(await authorizationUrl(env,'a'.repeat(64),'b'.repeat(64),true)).searchParams.get('scope').includes(scope));
 assert.ok(!new URL(await authorizationUrl(env,'a'.repeat(64),'b'.repeat(64))).searchParams.get('scope').includes(scope));
});
test('draft API receives the exact MIME with five assets, never calls messages.send',async()=>{
 const p=commercialPreview({hotel:'Hotel Prueba',email:'marcelof.gx@gmail.com'}),raw=buildCommercialMime(await commercialMessage(p,cardFetch));
 const decoded=Buffer.from(raw,'base64url').toString();
 assert.equal((decoded.match(/Content-ID: </g)||[]).length,4);
 assert.equal((decoded.match(/Content-Type: application\/pdf/g)||[]).length,1);
 const calls=[];
 const fetcher=async(url,options)=>{calls.push([url,options]);return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'mock'}:url.includes('openidconnect')?{email:'via.traslados.uy@gmail.com',email_verified:true}:{id:'mock-draft'}));};
 assert.deepEqual(await createCommercialDraft({GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_CLIENT_ID:'mock',GMAIL_CLIENT_SECRET:'mock'},'mock',raw,fetcher),{id:'mock-draft'});
 assert.equal(calls.length,3);assert.match(calls[2][0],/\/drafts$/);assert.deepEqual(JSON.parse(calls[2][1].body),{message:{raw}});assert.ok(!calls.some(([u])=>u.includes('/messages/send')));
});
test('manual callback confirmation is single use, session-bound, and creates only a draft',async()=>{
 const state='a'.repeat(64),url='https://viatraslados.com/oauth/gmail/callback';
 let consumed=false,requests=[],encrypted;
 const env={GMAIL_OAUTH_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:url,GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'mock-secret-never-echo',GMAIL_TOKEN_KEY:'b'.repeat(64),VIA_FOUNDER_PHONE:'099123456',VIA_FOUNDER_EMAIL:'founder@example.invalid',DB:{prepare(sql){return {bind(...args){this.args=args;return this},async first(){if(sql.startsWith('DELETE')){assert.equal(this.args[1],'draft-test-confirmation-v1');if(consumed)return null;consumed=true;return {actor_id:'test',session_hash:'hash',verifier:'draft-test-confirmation-v1'}}if(sql.includes('staff_sessions'))return {email:'founder@example.invalid',phone:'+59899123456',email_verified_at:1};return {sender:'via.traslados.uy@gmail.com',encrypted_refresh:encrypted};}}}}};
 withCardDB(env);encrypted=await seal(env,'mock-refresh');const original=globalThis.fetch;
 const req=()=>new Request(url,{method:'POST',headers:{Origin:'https://viatraslados.com','Content-Type':'application/x-www-form-urlencoded'},body:'draft_state='+state});
 try{globalThis.fetch=async(u)=>{if(u===CARD_URL)return cardFetch(u);requests.push(u);return new Response(JSON.stringify(u.includes('oauth2')?{access_token:'mock'}:u.includes('openidconnect')?{email:'via.traslados.uy@gmail.com',email_verified:true}:{id:'mock-draft'}));};
 let r=await gmailCallback(req(),env);assert.equal(r.status,200);assert.match(await r.text(),/Borrador comercial completo creado/);
 r=await gmailCallback(req(),env);assert.equal(r.status,409);assert.equal(requests.length,3);assert.match(requests[2],/\/drafts$/);
 }finally{globalThis.fetch=original}
});