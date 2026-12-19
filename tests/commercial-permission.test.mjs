import test from 'node:test';
import assert from 'node:assert/strict';
import {checkCommercialPermission,sendCommercialViaGmail,CommercialAuthorizationRequired} from '../backend/commercial-transport.js';
import {commercialRoutes,seal} from '../backend/commercial-gmail.js';
const email='via.traslados.uy@gmail.com',scope='https://www.googleapis.com/auth/gmail.send';
const env={GMAIL_SENDER_EMAIL:email,GMAIL_OAUTH_ENABLED:'true',GMAIL_COMMERCIAL_SEND_ENABLED:'true',GMAIL_REDIRECT_URI:'https://viatraslados.com/oauth/gmail/callback',GMAIL_CLIENT_ID:'fake.apps.googleusercontent.com',GMAIL_CLIENT_SECRET:'x'.repeat(24),GMAIL_TOKEN_KEY:'b'.repeat(64)};
const response=(data,status=200)=>Response.json(data,{status});
test('expired consent and missing scope stop before Gmail submission',async()=>{
 for(const tok of [()=>response({error:'invalid_grant'},400),()=>response({access_token:'hidden',scope:'email openid'})]){
  let n=0;
  const mock=async url=>{n++;assert.equal(url,'https://oauth2.googleapis.com/token');return tok();};
  assert.equal(await checkCommercialPermission(env,'fake',mock),'reconnect');
  await assert.rejects(sendCommercialViaGmail(env,'fake','YWJj',mock),CommercialAuthorizationRequired);
  assert.equal(n,2);
 }
});
test('transient failure and client configuration errors do not suggest expired consent',async()=>{
 for(const mock of [async()=>{throw Error('offline')},async()=>response({error:'invalid_client'},401),async()=>response({},503)])
  assert.equal(await checkCommercialPermission(env,'fake',mock),'unavailable');
});
test('ambiguous Gmail submission never retries or reports expired consent',async()=>{
 let n=0;
 const mock=async url=>{n++;if(n===1)return response({access_token:'hidden',scope});if(n===2)return response({email,email_verified:true});throw Error('connection lost');};
 await assert.rejects(sendCommercialViaGmail(env,'fake','YWJj',mock),/connection lost/);
 assert.equal(n,3);
});
test('founder-only manual check verifies identity and granted scope without sending or disclosing tokens',async t=>{
 const path='/api/admin/commercial-mail/status',actor={id:'test',role:'admin',status:'approved'};
 const encrypted_refresh=await seal(env,'fake');
 const db={prepare:sql=>({first:async()=>({sender:email,...(sql.includes('encrypted_refresh')?{encrypted_refresh}:{})})})};
 const run=async (founder,suffix)=>commercialRoutes(new Request('https://example.invalid'+path+suffix),{...env,DB:db},path,d=>d,()=>assert.fail(),actor,founder);
 const calls=[];
 t.mock.method(globalThis,'fetch',async url=>{calls.push(url);return response(url.includes('oauth2')?{access_token:'sensitive',scope}:{email,email_verified:true});});
 assert.equal((await run(false,'?verify=1')).permission,undefined);
 assert.equal((await run(true,'')).permission,'unchecked');
 assert.deepEqual(calls,[]);
 const result=await run(true,'?verify=1');
 assert.equal(result.permission,'verified');
 assert.doesNotMatch(JSON.stringify(result),/sensitive|encrypted_refresh|@/);
 assert.deepEqual(calls,['https://oauth2.googleapis.com/token','https://openidconnect.googleapis.com/v1/userinfo']);
});
