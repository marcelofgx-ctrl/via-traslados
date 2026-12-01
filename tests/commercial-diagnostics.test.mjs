import test from 'node:test';
import assert from 'node:assert/strict';
import {gmailCallback} from '../backend/commercial-gmail.js';
const req=()=>new Request('https://viatraslados.com/oauth/gmail/callback?state='+'a'.repeat(64)+'&code=TEST_CODE_NEVER_ECHO');
const env=()=>({GMAIL_OAUTH_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'mock-secret-never-echo',GMAIL_TOKEN_KEY:'b'.repeat(64),VIA_FOUNDER_PHONE:'099123456',VIA_FOUNDER_EMAIL:'founder@example.invalid',DB:{prepare(sql){return {bind(){return this},async first(){return sql.startsWith('DELETE')?{actor_id:'test',session_hash:'hash',verifier:'mock'}:{email:'founder@example.invalid',phone:'+59899123456',email_verified_at:1}},async run(){return {}}}}}});
test('fixed Google error codes, no secret leakage, successful authorization mock',async()=>{
 const original=globalThis.fetch;
 try{
  globalThis.fetch=async()=>new Response(JSON.stringify({error:'invalid_client',error_description:'mock-secret-never-echo'}),{status:401});
  let r=await gmailCallback(req(),env());let body=await r.text();
  assert.equal(r.status,400);assert.match(body,/GOOGLE_CLIENT/);assert.ok(!body.includes('mock-secret-never-echo'));assert.ok(!body.includes('TEST_CODE_NEVER_ECHO'));
  globalThis.fetch=async()=>new Response(JSON.stringify({access_token:'synthetic',scope:'https://www.googleapis.com/auth/gmail.send'}));
  r=await gmailCallback(req(),env());assert.match(await r.text(),/REFRESH/);
  globalThis.fetch=async(url)=>new Response(JSON.stringify(url.includes('oauth2')?{access_token:'synthetic',refresh_token:'synthetic-refresh',scope:'https://www.googleapis.com/auth/gmail.send'}:{email:'other@example.invalid',email_verified:true,sub:'mock'}));
  r=await gmailCallback(req(),env());assert.match(await r.text(),/ACCOUNT/);
  globalThis.fetch=async(url)=>new Response(JSON.stringify(url.includes('oauth2')?{access_token:'synthetic',refresh_token:'synthetic-refresh',scope:'https://www.googleapis.com/auth/gmail.send'}:{email:'via.traslados.uy@gmail.com',email_verified:true,sub:'mock'}));
  r=await gmailCallback(req(),env());assert.equal(r.status,200);assert.match(await r.text(),/Cuenta institucional autorizada/);
 }finally{globalThis.fetch=original;}
});

test('manual redirect mode preserves compatibility and never follows upstream redirect',async()=>{const original=globalThis.fetch;let calls=0;try{globalThis.fetch=async(url,init)=>{calls++;assert.equal(init.redirect,'manual');assert.equal(typeof init.body,'string');return new Response(null,{status:302,headers:{Location:'https://example.invalid'}});};let r=await gmailCallback(req(),env());assert.match(await r.text(),/GOOGLE_REDIRECT/);assert.equal(calls,1);globalThis.fetch=async()=>{throw new TypeError('mock network failure')};r=await gmailCallback(req(),env());assert.match(await r.text(),/GOOGLE_NETWORK/);}finally{globalThis.fetch=original}});
