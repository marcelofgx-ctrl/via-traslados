import {cardFetch,cardBytes,withCardDB} from './commercial-card-fixture.mjs';
import {CARD_URL} from '../backend/commercial-cards.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {commercialRoutes,seal} from '../backend/commercial-gmail.js';
const route='/api/admin/commercial-mail/draft', actor={id:'founder',role:'admin',status:'approved',master:false}, auth='Bearer '+'a'.repeat(64), send=(data,status=200)=>({data,status}), err=(error,status=400)=>send({error},status);
const req=(consent=true)=>new Request('https://example.invalid'+route,{method:'POST',headers:{Authorization:auth,'Content-Type':'application/json'},body:JSON.stringify({hotel:'Hotel QA',email:'test@example.invalid',previewId:'b'.repeat(64),confirmation:'BORRADOR',consent})});
test('authorized reviewed draft uses atomic single-preview claim and does not send; repeated confirmation returns same result',async()=>{
 const calls=[],sqls=[];let claimed=false,finished=false,encrypted;
 const env={GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'mock-secret-never-echo',GMAIL_TOKEN_KEY:'b'.repeat(64),DB:{prepare(sql){sqls.push(sql);return {bind(...args){this.args=args;return this},async first(){if(sql.startsWith('SELECT encrypted_refresh'))return {sender:'via.traslados.uy@gmail.com',encrypted_refresh:encrypted};if(sql.startsWith('UPDATE')){assert.doesNotMatch(sql,/86400|2592000/);if(claimed)return null;assert.equal(this.args[0],'draft:pending');claimed=true;return {id:'claim'};}if(sql.startsWith('SELECT state'))return {state:finished?'sent':'sending',gmail_id:finished?'draft:mock-draft':'draft:pending',expired:0};throw Error('Unexpected query')},async run(){assert.equal(this.args[0],'draft:mock-draft');finished=true;return {success:true,meta:{changes:1}}}}}}};
 withCardDB(env);encrypted=await seal(env,'mock-refresh');const original=globalThis.fetch;
 try{globalThis.fetch=async(url,init)=>{if(url===CARD_URL)return cardFetch(url);calls.push(url);if(url.endsWith('/drafts')){const raw=JSON.parse(init.body).message.raw;const mime=Buffer.from(raw,'base64url').toString();assert.match(mime,/To: test@example.invalid/);assert.equal((mime.match(/Content-ID: </g)||[]).length,4);assert.equal((mime.match(/Content-Type: application\/pdf/g)||[]).length,1);}return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'mock'}:url.includes('openidconnect')?{email:'via.traslados.uy@gmail.com',email_verified:true}:{id:'mock-draft'}));};
 assert.equal((await commercialRoutes(req(),env,route,send,err,actor,false)).status,403);assert.equal((await commercialRoutes(req(),env,route,send,err,actor,true,true)).status,403);assert.equal((await commercialRoutes(req(false),env,route,send,err,actor,true)).status,400);assert.equal(calls.length,0);
 let r=await commercialRoutes(req(),env,route,send,err,actor,true);assert.equal(r.status,200);assert.equal(r.data.drafted,true);assert.equal(r.data.sent,undefined);
 r=await commercialRoutes(req(),env,route,send,err,actor,true);assert.equal(r.data.alreadyCreated,true);assert.equal(calls.length,3);assert.ok(!calls.some(x=>x.endsWith('/messages/send')));
 const sendPath='/api/admin/commercial-mail/send';
 const sendRequest=new Request('https://example.invalid'+sendPath,{method:'POST',headers:{Authorization:auth,'Content-Type':'application/json'},body:JSON.stringify({hotel:'Hotel QA',email:'test@example.invalid',previewId:'b'.repeat(64),confirmation:'ENVIAR',consent:true})});
 r=await commercialRoutes(sendRequest,env,sendPath,send,err,actor,true);assert.equal(r.status,409);assert.ok(!calls.some(x=>x.endsWith('/messages/send')));
 }finally{globalThis.fetch=original}
});
