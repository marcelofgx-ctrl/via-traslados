import test from 'node:test';
import assert from 'node:assert/strict';
import {commercialPreview,commercialRoutes,authorizationUrl,seal,unseal,gmailCallback,TEMPLATE_READY} from '../backend/commercial-gmail.js';
const send=(data,status=200)=>({data,status}),err=(error,status=400)=>send({error},status);
const actor={id:'qa',role:'admin',status:'approved',master:false};
test('preview escapes untrusted hotel name and remains blocked',()=>{
 const p=commercialPreview({hotel:'Hotel <script>',email:'Frontdesk@hotel.example'});
 assert.equal(p.email,'frontdesk@hotel.example');assert.ok(p.html.includes('&lt;script&gt;'));assert.ok(!p.html.includes('<script>'));assert.equal(p.canSend,false);assert.equal(TEMPLATE_READY,true);assert.equal(p.attachments.length,2);
});
test('single recipient, reject header injection and malformed data',()=>{
 for(const email of ['a@b.com\r\nBcc:x@y.com','a@b.com,b@c.com','a@b','a..b@c.com','a @b.com','a@b.com;foo@bar.com'])assert.throws(()=>commercialPreview({hotel:'Hotel',email}));
 assert.throws(()=>commercialPreview({hotel:'Hotel\nTest',email:'a@b.com'}));
});
test('QA cannot send; normal administrators cannot authorize; drivers cannot access commercial panel',async()=>{
 const env={GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true'};
 const path='/api/admin/commercial-mail/';
 const req=new Request('https://qa.invalid',{method:'POST',body:'{}'});
 assert.equal((await commercialRoutes(req,env,path+'authorize',send,err,actor,true,true)).status,503);
 assert.equal((await commercialRoutes(req,env,path+'send',send,err,actor,true,true)).status,403);
 assert.equal((await commercialRoutes(req,env,path+'send',send,err,actor,true,false)).status,403);
 assert.equal((await commercialRoutes(req,env,path+'authorize',send,err,actor,false,false)).status,403);
 assert.equal((await commercialRoutes(req,env,path+'preview',send,err,{...actor,role:'driver'},false,false)).status,403);
 const cb=await gmailCallback(new Request('https://qa.invalid/oauth/gmail/callback?state=bad'),env);
 assert.equal(cb.status,400);assert.equal(cb.headers.get('Cache-Control'),'no-store');
});
test('OAuth requests only sending and verified email identity; state + PKCE',async()=>{
 const u=new URL(await authorizationUrl({GMAIL_CLIENT_ID:'fake.apps.googleusercontent.com'},'a'.repeat(64),'b'.repeat(64)));
 assert.equal(u.origin,'https://accounts.google.com');assert.equal(u.searchParams.get('state'),'a'.repeat(64));assert.equal(u.searchParams.get('code_challenge_method'),'S256');assert.equal(u.searchParams.get('code_challenge').length,43);assert.equal(u.searchParams.get('access_type'),'offline');assert.equal(u.searchParams.get('scope'),'openid email https://www.googleapis.com/auth/gmail.send');assert.equal(u.searchParams.get('redirect_uri'),'https://viatraslados.com/oauth/gmail/callback');
});
test('refresh token is authenticated encrypted, no plaintext, wrong key rejected',async()=>{
 const env={GMAIL_TOKEN_KEY:'a'.repeat(64)},value='synthetic-refresh-token';
 const enc=await seal(env,value);assert.ok(!enc.includes(value));assert.equal(await unseal(env,enc),value);assert.notEqual(await seal(env,value),enc);
 await assert.rejects(unseal({GMAIL_TOKEN_KEY:'b'.repeat(64)},enc));
});

test('institutional greeting preserves approved wording and Uruguay time in both representations',()=>{
 const make=(time,hotel='Sofitel')=>commercialPreview({hotel,email:'frontdesk@example.test'},new Date(time));
 for(const [time,salutation] of [['2026-12-02T08:59:00Z','Buenas noches'],['2026-12-02T09:00:00Z','Buenos días'],['2026-12-02T15:00:00Z','Buenas tardes'],['2026-12-02T23:00:00Z','Buenas noches']]){
  const p=make(time);assert.ok(p.text.startsWith('A la atención de la Gerencia del Sofitel:\n\n'+salutation+','));
  assert.ok(p.html.includes('A la atención de la Gerencia del Sofitel:'));assert.ok(p.html.includes(salutation+','));
  assert.ok(!p.html.includes('Estimado equipo de'));assert.equal(p.attachments.length,2);
 }
 assert.ok(make('2026-12-02T15:00:00Z','Fasano').text.startsWith('A la atención de la Gerencia de Fasano:'));
});
