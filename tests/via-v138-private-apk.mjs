import assert from 'node:assert/strict';
import {privateRelease,offerMetadata,privateDownloadRoutes,withPrivateApk} from '../backend/private-apk-v138.js';
const key='driver_app_active', id='aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', user={id,role:'driver',status:'approved'}, other={...user,id:'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'};
const session='session-test-synthetic-0001', hash='a'.repeat(64), now=2000000000;
const release={code:4166,version:'0.1.3.9',url:'https://via-traslados-apk-v129.marcelof-gx.workers.dev/via-traslados-conductor-v139.apk',sha256:hash};
let stored=new Map([[key,JSON.stringify(release)]]), originCalls=0;
const env={
 DB:{
  prepare(sql){
   return {
    bind(...args){
     return {
      async first(){return stored.has(args[0])?{setting_value:stored.get(args[0])}:null;},
      async run(){
       assert.match(sql,/WHERE EXISTS/);
       if(stored.get(args[3])!==args[4])return {meta:{changes:0}};
       stored.set(args[0],args[1]);return {meta:{changes:1}};
      }
     };
    }
   };
  }
 },
 VIA_PRIVATE_APKS:{
  async fetch(req){
   originCalls++;assert.equal(req.url,release.url);assert.equal(req.headers.get('Authorization'),null);assert.equal(req.headers.get('X-Via-Download-Token'),null);
   const ranged=req.headers.has('Range');
   return new Response(req.method==='HEAD'?null:'data',{status:ranged?206:200,headers:{'X-APK-SHA256':hash,'Content-Length':'4',...(ranged?{'Content-Range':'bytes 0-3/4'}:{})}});
  }
 }
};
const tokenPath='/api/app/version/download-token',download='/api/app/version/download';
function call(path,actor=user,{method='GET',token,bearer=session,body,at=now,range}={}){
 const headers={};if(bearer)headers.Authorization='Bearer '+bearer;if(token)headers['X-Via-Download-Token']=token;if(range)headers.Range=range;
 return privateDownloadRoutes(new Request('https://api.example'+path,{method,headers,body:body?JSON.stringify(body):undefined}),env,path.split('?')[0],actor,at);
}
assert.equal(privateRelease(release),true);assert.equal(offerMetadata(release).privateDownload,true);
assert.equal(privateRelease({...release,code:4164}),false);assert.equal(privateRelease({...release,url:'https://evil.invalid/a.apk'}),false);
assert.equal((await call(tokenPath,null,{method:'POST',body:release})).status,401);
assert.equal((await call(tokenPath,{...user,status:'blocked'},{method:'POST',body:release})).status,401);
assert.equal((await call(tokenPath,user,{method:'POST',body:{...release,code:4167}})).status,409);
const issued=await call(tokenPath,user,{method:'POST',body:release});assert.equal(issued.status,200);assert.equal(issued.headers.get('Cache-Control'),'private, no-store');const t=await issued.json();assert.match(t.token,/^[a-f0-9]{64}$/);assert.equal(t.expiresAt,now+900);
assert.ok(![...stored.values()].join('').includes(t.token));assert.ok(![...stored.values()].join('').includes(session));
assert.equal((await call(download,user)).status,403);assert.equal((await call(download,other,{token:t.token})).status,403);
assert.equal((await call(download,user,{token:t.token,bearer:session+'x'})).status,403);
assert.equal((await call(download,user,{token:t.token,at:now+900})).status,403);
assert.equal((await call(download+'?token='+t.token,user,{token:t.token})).status,400);
assert.equal((await call(download,{...user,status:'blocked'},{token:t.token})).status,401);
assert.equal(originCalls,0);
const got=await call(download,user,{token:t.token});assert.equal(got.status,200);assert.equal(await got.text(),'data');assert.equal(got.headers.get('Cache-Control'),'private, no-store');
assert.equal((await call(download,user,{token:t.token,method:'HEAD'})).status,200);
assert.equal((await call(download,user,{token:t.token,range:'bytes=0-3'})).status,206);
const second=await (await call(tokenPath,user,{method:'POST',body:release})).json();
assert.equal((await call(download,user,{token:t.token})).status,403);
assert.equal((await call(download,user,{token:second.token})).status,200);
stored.set(key,'null');assert.equal((await call(download,user,{token:second.token})).status,409);
stored.set(key,JSON.stringify({...release,code:4168}));assert.equal((await call(download,user,{token:second.token})).status,403);
console.log('PRIVATE_APK_QA_OK session binding, expiry, revocation, active version, no plaintext, no redirects, HEAD and Range');

const sessionHash=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',new TextEncoder().encode(session))),b=>b.toString(16).padStart(2,'0')).join('');
const realClock=Math.floor(Date.now()/1000);
const origPrepare=env.DB.prepare;
let revoked=false;
env.DB.prepare=function(sql){
 if(sql.includes('FROM staff_sessions s JOIN staff_users')){
  assert.match(sql,/s.revoked_at IS NULL AND s.expires_at>unixepoch\(\) AND u.status='approved'/);
  return {bind(h){return {async first(){return !revoked&&h===sessionHash?user:null;}}}};
 }
 return origPrepare.call(this,sql);
};
stored.set(key,JSON.stringify(release,null,2));
const base={async fetch(req){return new Response(JSON.stringify(new URL(req.url).pathname==='/api/app/version'?{release}:{legacy:true}),{headers:{'Content-Type':'application/json'}});}};
const wrapped=withPrivateApk(base);
function through(path,options={}){return wrapped.fetch(new Request('https://api.example'+path,options),env,{});}
assert.equal((await through('/api/health')).status,200);
assert.equal((await through('/api/app/version')).status,401);
const authenticated={Authorization:'Bearer '+session};
let metadata=await (await through('/api/app/version',{headers:authenticated})).json();
assert.equal(metadata.release.privateDownload,true);
const t3=await (await through(tokenPath,{method:'POST',headers:authenticated,body:JSON.stringify(release)})).json();
assert.ok(t3.expiresAt>=realClock+899);
assert.equal((await through(download,{headers:{...authenticated,'X-Via-Download-Token':t3.token}})).status,200);
revoked=true;
assert.equal((await through(download,{headers:{...authenticated,'X-Via-Download-Token':t3.token}})).status,401);
assert.equal((await through('/api/app/version',{headers:authenticated})).status,401);
revoked=false;
assert.equal((await through(download,{headers:{...authenticated,Origin:'https://some-site.invalid','X-Via-Download-Token':t3.token}})).status,403);
console.log('PRIVATE_APK_WRAPPER_QA_OK live session validation, legacy passthrough, raw catalog compare, blocked cross-origin');
