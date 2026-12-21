import test from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {createHash} from 'node:crypto';
import {seal} from '../backend/commercial-gmail.js';
import {CARD_URL} from '../backend/commercial-cards.js';
import {cardFetch,withCardDB} from './commercial-card-fixture.mjs';

const require=createRequire(import.meta.url);
const build=require('../scripts/via-mail-bridge.cjs');
const patch=require('../scripts/patch-integrated-gmail-qa.cjs');
const fixture=`
async function drainBookingMail(env){return bookingMail(env, 'trip_status_mail', 'commercial_gmail_token')}
function bookingMail(){}
async function commercialRoutes(req,env,path,send,err,actor,founder,qa){
  const contract='commercial_gmail_outbox consent ENVIAR';
  return {legacy:true,contract};
}
const __viaGuestBaseV1427={};
function scheduleMissingRoutes(){}
const __viaGuestAddonV1427={withGuestAccess:()=>({})};
const __viaPassengerLanguage123={withLanguage:x=>x};
export {commercialRoutes};
export default __viaPassengerLanguage123.withLanguage(__viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes));
`;
const replacements=[
 ['if (typeof result?.id !== "string" || !result.id.trim()) throw Error("Gmail result unconfirmed");','if (typeof result.id !== "string" || !result.id) throw Error("Gmail result unconfirmed");'],
 ['if (current?.state === "sent" && typeof current.gmail_id === "string" && current.gmail_id.trim()) return asDraft ?','if (current?.state === "sent" && current.gmail_id) return asDraft ?'],
 ['const saved = await env.DB.prepare("UPDATE commercial_gmail_outbox SET state=\'sent\',gmail_id=? WHERE id=? AND state=\'sending\'").bind(asDraft ? "draft:" + result.id : result.id, claim.id).run();\n        if (!saved?.success || saved.meta?.changes !== 1) throw Error("Gmail outbox confirmation unpersisted");','await env.DB.prepare("UPDATE commercial_gmail_outbox SET state=\'sent\',gmail_id=? WHERE id=? AND state=\'sending\'").bind(asDraft ? "draft:" + result.id : result.id, claim.id).run();'],
 ['if(path==="/api/admin/commercial-mail/status"||path==="/api/admin/commercial-mail/send"||path==="/api/admin/commercial-mail/draft")return __viaGmail1433.commercialRoutes(...arguments);','if(path==="/api/admin/commercial-mail/status"||path==="/api/admin/commercial-mail/send")return __viaGmail1433.commercialRoutes(...arguments);']
];
const hash=s=>createHash('sha256').update(s).digest('hex');
function previousBundle(current){
 let old=current;
 for(const [newValue,oldValue] of replacements){assert.equal(old.split(newValue).length,2);old=old.replace(newValue,oldValue);}
 return old;
}

test('integrated draft reaches the current authorization guard',async()=>{
 const worker=await import('data:text/javascript;base64,'+Buffer.from(build(fixture)).toString('base64'));
 const path='/api/admin/commercial-mail/draft';
 const result=await worker.commercialRoutes(new Request('https://example.invalid'+path),{},path,x=>x,(error,status)=>({error,status}),{role:'driver'},false,false);
 assert.equal(result.status,403);
});

test('offline patch is hash-bound and refuses missing or ambiguous anchors',()=>{
 const current=build(fixture);
 const old=previousBundle(current);
 assert.equal(patch(old,hash(old)),current);
 assert.throws(()=>patch(old,'0'.repeat(64)),/SHA-256/);
 assert.throws(()=>patch(current,hash(current)),/anchor|guard/);
 const duplicate=old.replace(replacements[0][1],replacements[0][1]+'\n// '+replacements[0][1]);
 assert.throws(()=>patch(duplicate,hash(duplicate)),/ambiguous/);
});

function multipleHandlers(){
 const extra=`
async function commercialRoutes12(req,env,route,send,err,actor,founder,qa){
  const contract='commercial_gmail_outbox consent ENVIAR';
  return {legacy:true,contract};
}
`;
 const current=build(fixture.replace('const __viaGuestBaseV1427={};',extra+'const __viaGuestBaseV1427={};'));
 let old=previousBundle(current);
 const guard='if(route==="/api/admin/commercial-mail/status"||route==="/api/admin/commercial-mail/send"||route==="/api/admin/commercial-mail/draft")return __viaGmail1433.commercialRoutes(...arguments);';
 const previous='if(route==="/api/admin/commercial-mail/status"||route==="/api/admin/commercial-mail/send")return __viaGmail1433.commercialRoutes(...arguments);';
 assert.equal(old.split(guard).length,2);
 old=old.replace(guard,previous);
 return {old,current,previous};
}

test('offline patch scopes anchors to the IIFE and updates every eligible handler only',()=>{
 const {old,current}=multipleHandlers();
 const external='\nfunction legacyId(result){'+replacements[0][1]+'}\n'+
  'function legacySent(current,asDraft){'+replacements[1][1]+' 1:0;}\n'+
  'async function legacyOutbox(env,asDraft,result,claim){'+replacements[2][1]+'}\n';
 const comments='\n/* historical anchors:\n'+replacements.slice(0,3).map(([,value])=>value).join('\n')+'\n*/\n';
 const input=external+old+comments;
 assert.equal(patch(input,hash(input)),external+current+comments);
});

test('offline patch scopes identical guards independently in multiple handlers',()=>{
 const extra=fixture.match(/async function commercialRoutes\(.*?\n}\n/s)[0].replace('commercialRoutes(','commercialRoutes12(');
 const current=build(fixture.replace('const __viaGuestBaseV1427={};',extra+'const __viaGuestBaseV1427={};'));
 let old=current;
 for(const [newValue,oldValue] of replacements.slice(0,3))old=old.replace(newValue,oldValue);
 assert.equal(old.split(replacements[3][0]).length,3);
 old=old.replaceAll(replacements[3][0],replacements[3][1]);
 assert.equal(patch(old,hash(old)),current);
});

test('offline patch rejects incompatible or unassociated route guards',()=>{
 const {old,previous}=multipleHandlers();
 const invalid=[
  old.replace(previous,''),
  old.replace(previous,'const unrelated=true;'+previous),
  old.replace(previous,previous+previous),
  old.replace(previous,previous.replace('send','draft')),
  old.replace('commercialRoutes12(req,env,route,send,err,actor,founder,qa)','commercialRoutes12(req,env,{route},send,err,actor,founder,qa)'),
  old.replace('commercialRoutes12(req,env,route,send,err,actor,founder,qa)','commercialRoutes12(req,env,route,send,err,actor,founder,...qa)'),
  old+'\nasync function unrelated(){'+previous+'}\n',
  old+'\nasync function commercialRoutes99(req,env,route,send,err,actor,founder){'+previous+'}\n'
 ];
 for(const input of invalid)assert.throws(()=>patch(input,hash(input)),/guard|parameters|anchor/);
});

test('offline patch rejects duplicated anchors inside the IIFE',()=>{
 const {old}=multipleHandlers();
 for(const [,anchor] of replacements.slice(0,3)){
  const input=old.replace('var __viaGmail1433 = (() => {','var __viaGmail1433 = (() => {\n// '+anchor+'\n');
  assert.throws(()=>patch(input,hash(input)),/ambiguous/);
 }
});

for(const failure of ['none','blank-id','zero-changes'])test('integrated draft is isolated and protects confirmation: '+failure,async()=>{
 const worker=await import('data:text/javascript;base64,'+Buffer.from(build(fixture)).toString('base64'));
 const base='/api/admin/commercial-mail/',actor={id:'founder',role:'admin',status:'approved',master:false};
 const send=(data,status=200)=>({data,status}),err=(error,status=400)=>send({error},status);
 const req=(action,consent=true)=>new Request('https://example.invalid'+base+action,{method:'POST',headers:{Authorization:'Bearer '+'a'.repeat(64),'Content-Type':'application/json'},body:JSON.stringify({hotel:'Hotel QA',email:'test@example.invalid',previewId:'b'.repeat(64),confirmation:action==='draft'?'BORRADOR':'ENVIAR',consent})});
 let encrypted,state='preview',id=null,submissions=0;
 const env={GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true',GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'mock.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'mock-secret-never-echo',GMAIL_TOKEN_KEY:'b'.repeat(64),DB:{prepare(sql){return {bind(...args){this.args=args;return this},async first(){
  if(sql.startsWith('SELECT encrypted_refresh'))return {sender:env.GMAIL_SENDER_EMAIL,encrypted_refresh:encrypted};
  if(sql.startsWith('UPDATE')){if(state!=='preview')return null;state='sending';return {id:this.args[1]};}
  if(sql.startsWith('SELECT state'))return {state,gmail_id:id,expired:0};
  throw Error('Unexpected query');
 },async run(){
  if(sql.includes("SET state='sent'")){if(failure==='zero-changes')return {success:true,meta:{changes:0}};state='sent';id=this.args[0];return {success:true,meta:{changes:1}};}
  if(sql.includes("SET state='uncertain'")){state='uncertain';return {success:true,meta:{changes:1}};}
  throw Error('Unexpected write');
 }}}}};
 withCardDB(env);encrypted=await seal(env,'mock-refresh');const original=globalThis.fetch;
 try{
  globalThis.fetch=async(url,init)=>{
   if(url===CARD_URL)return cardFetch(url);
   if(url.includes('oauth2'))return Response.json({access_token:'mock'});
   if(url.includes('openidconnect'))return Response.json({email:env.GMAIL_SENDER_EMAIL,email_verified:true});
   assert.equal(url,'https://gmail.googleapis.com/gmail/v1/users/me/drafts');submissions++;
   const mime=Buffer.from(JSON.parse(init.body).message.raw,'base64url').toString();
   assert.match(mime,/To: test@example.invalid/);
   assert.equal((mime.match(/Content-ID: </g)||[]).length,4);
   assert.equal((mime.match(/Content-Type: application\/pdf/g)||[]).length,1);
   return Response.json({id:failure==='blank-id'?'  ':'opaque-id'});
  };
  const run=(action='draft',who=actor,founder=true,consent=true)=>worker.commercialRoutes(req(action,consent),env,base+action,send,err,who,founder,false);
  assert.equal((await run('draft',{...actor,role:'driver'},false)).status,403);
  assert.equal((await run('draft',actor,false)).status,403);
  assert.equal((await run('draft',actor,true,false)).status,400);
  assert.equal(submissions,0);
  const first=await run();
  if(failure==='none'){
   assert.equal(first.status,200);assert.equal(first.data.drafted,true);assert.equal(first.data.sent,undefined);
   assert.equal((await run()).data.alreadyCreated,true);
   assert.equal((await run('send')).status,409);
  }else{
   assert.equal(first.status,502);assert.equal(state,'uncertain');
   assert.equal((await run()).status,409);
  }
  assert.equal(submissions,1);
 }finally{globalThis.fetch=original;}
});
