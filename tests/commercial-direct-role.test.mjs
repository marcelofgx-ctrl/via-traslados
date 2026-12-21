import {cardFetch,cardBytes,withCardDB} from './commercial-card-fixture.mjs';
import {CARD_URL} from '../backend/commercial-cards.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {commercialRoutes,seal} from '../backend/commercial-gmail.js';
const route='/api/admin/commercial-mail/', actor={id:'admin-qa',role:'admin',status:'approved',master:false}, auth='Bearer '+'a'.repeat(64), send=(data,status=200)=>({data,status}),err=(error,status=400)=>send({error},status);
const req=(id,consent=true)=>new Request('https://example.invalid'+route+'send',{method:'POST',headers:{Authorization:auth,'Content-Type':'application/json'},body:JSON.stringify({hotel:'Hotel QA',email:'test@example.invalid',previewId:id,confirmation:'ENVIAR',consent})});
test('admins send individually; founder alone configures; no cooldown; exact preview cannot send twice',async()=>{
 const calls=[],states=new Map();let encrypted;
 const env={GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'mock-secret-never-echo',GMAIL_TOKEN_KEY:'b'.repeat(64),DB:{prepare(sql){return {bind(...args){this.args=args;return this},async first(){
 if(sql.startsWith('SELECT sender'))return {sender:'via.traslados.uy@gmail.com'};
 if(sql.startsWith('SELECT encrypted_refresh'))return {sender:'via.traslados.uy@gmail.com',encrypted_refresh:encrypted};
 if(sql.startsWith('UPDATE')){assert.doesNotMatch(sql,/86400|2592000|recipient_hash/);assert.match(sql,/actor_id=\? AND session_hash=\? AND content_hash=\?/);const id=this.args[1];if(states.has(id))return null;states.set(id,{state:'sending'});return {id};}
 if(sql.startsWith('SELECT state'))return states.get(this.args[0]);throw Error('Unexpected SQL '+sql);
 },async run(){states.set(this.args[1],{state:'sent',gmail_id:this.args[0],expired:0});return {success:true,meta:{changes:1}}}}}}};
 withCardDB(env);encrypted=await seal(env,'mock-refresh');const original=globalThis.fetch;
 try{globalThis.fetch=async(url,init)=>{if(url===CARD_URL)return cardFetch(url);calls.push(url);if(url.endsWith('/messages/send')){const raw=JSON.parse(init.body).raw;assert.match(Buffer.from(raw,'base64url').toString(),/To: test@example.invalid/);}
 return new Response(JSON.stringify(url.includes('oauth2')?{access_token:'mock'}:url.includes('openidconnect')?{email:'via.traslados.uy@gmail.com',email_verified:true}:{id:'mock-id-'+calls.length}));};
 const statusReq=new Request('https://example.invalid'+route+'status');
 let r=await commercialRoutes(statusReq,env,route+'status',send,err,actor,false);assert.equal(r.data.canSend,true);assert.equal(r.data.canManageGmail,false);assert.equal(r.data.connected,undefined);assert.equal(r.data.configured,undefined);
 r=await commercialRoutes(statusReq,env,route+'status',send,err,actor,true);assert.equal(r.data.canManageGmail,true);assert.equal(r.data.connected,true);
 assert.equal((await commercialRoutes(req('b'.repeat(64)),env,route+'authorize',send,err,actor,false)).status,403);
 assert.equal((await commercialRoutes(req('b'.repeat(64)),env,route+'send',send,err,{...actor,role:'driver'},false)).status,403);
 assert.equal((await commercialRoutes(req('b'.repeat(64)),env,route+'send',send,err,{...actor,status:'blocked'},false)).status,403);
 assert.equal((await commercialRoutes(req('b'.repeat(64),false),env,route+'send',send,err,actor,false)).status,400);
 assert.equal(calls.length,0);
 for(const id of ['b','c','d','e','f','1'].map(c=>c.repeat(64))){r=await commercialRoutes(req(id),env,route+'send',send,err,actor,false);assert.equal(r.data.sent,true);}
 r=await commercialRoutes(req('b'.repeat(64)),env,route+'send',send,err,actor,false);assert.equal(r.data.alreadySent,true);assert.equal(calls.filter(u=>u.endsWith('/messages/send')).length,6);assert.ok(!calls.some(u=>u.endsWith('/drafts')));
 }finally{globalThis.fetch=original;}
});

for(const failure of ['zero-changes','throw','blank-id','invalid-json','timeout','401','403','429','503'])test('unconfirmed provider submission never returns success or retries: '+failure,async()=>{
 let encrypted,state='preview',submissions=0;
 const env={GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'mock-secret-never-echo',GMAIL_TOKEN_KEY:'b'.repeat(64),DB:{prepare(sql){return {bind(...args){this.args=args;return this},async first(){
  if(sql.startsWith('SELECT encrypted_refresh'))return {sender:env.GMAIL_SENDER_EMAIL,encrypted_refresh:encrypted};
  if(sql.startsWith('UPDATE')){if(state!=='preview')return null;state='sending';return {id:this.args[1]};}
  if(sql.startsWith('SELECT state'))return {state,gmail_id:null,expired:0};
  throw Error('Unexpected query');
 },async run(){
  if(sql.includes("SET state='sent'")){if(failure==='throw')throw Error('synthetic D1 failure');return {success:true,meta:{changes:0}};}
  if(sql.includes("SET state='uncertain'")){state='uncertain';return {success:true,meta:{changes:1}};}
  throw Error('Unexpected write');
 }}}}};
 withCardDB(env);encrypted=await seal(env,'mock-refresh');const original=globalThis.fetch;
 try{
  globalThis.fetch=async url=>{
   if(url===CARD_URL)return cardFetch(url);
   if(url.includes('oauth2'))return Response.json({access_token:'mock'});
   if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
   assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/messages/send');submissions++;
   if(failure==='timeout')throw Error('synthetic timeout');
   if(failure==='invalid-json')return new Response('invalid json');
   if(/^\d+$/.test(failure))return Response.json({id:'ignored'},{status:Number(failure)});
   return Response.json({id:failure==='blank-id'?'  ':'mock-id'});
  };
  const first=await commercialRoutes(req('b'.repeat(64)),env,route+'send',send,err,actor,false);
  assert.equal(first.status,502);assert.notEqual(first.data.sent,true);assert.equal(state,'uncertain');
  const repeated=await commercialRoutes(req('b'.repeat(64)),env,route+'send',send,err,actor,false);
  assert.equal(repeated.status,409);assert.equal(submissions,1);
 }finally{globalThis.fetch=original;}
});
