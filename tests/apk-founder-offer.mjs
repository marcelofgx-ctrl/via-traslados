import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {withPrivateApk} from '../backend/private-apk.js';
import {createHash} from 'node:crypto';

const db=new DatabaseSync(':memory:');
db.exec("CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT); CREATE TABLE staff_users(id TEXT PRIMARY KEY,role TEXT,status TEXT); CREATE TABLE staff_sessions(staff_id TEXT,token_hash TEXT,revoked_at INTEGER,expires_at INTEGER);");
const env={DB:{prepare(sql){return{bind(...args){return{first:async()=>db.prepare(sql).get(...args),all:async()=>({results:db.prepare(sql).all(...args)}),run:async()=>({meta:{changes:db.prepare(sql).run(...args).changes}})}} ,all:async()=>({results:db.prepare(sql).all()})}},batch:async qs=>{db.exec('BEGIN');try{const out=[];for(const q of qs)out.push(await q.run());db.exec('COMMIT');return out;}catch(e){db.exec('ROLLBACK');throw e;}}}};

const hash=s=>createHash('sha256').update(s).digest('hex');
const founder='test-session-founder-145',admin='test-session-other-admin',driver='test-session-driver-145';
const active={code:4178,version:'0.1.4.5',sha256:'14b22226cc57a6a248261310de9e8d399cd1135184af8918ee6eae42244b46fe',url:'https://via-traslados-apk-v129.marcelof-gx.workers.dev/via-traslados-conductor-v145.apk'};
const candidate={code:4180,version:'0.1.4.6',sha256:'5432047947b0d6a821703bf450e60808a1f13a0ed5c1a1dacde4029a0a6689f2',url:active.url.replace('145','146'),notes:'Pilot'};
const set=(key,v)=>db.prepare('INSERT OR REPLACE INTO service_settings(setting_key,setting_value) VALUES(?,?)').run(key,JSON.stringify(v));
const key='driver_app_candidate:'+candidate.code;
const policy={channel:'founder',code:candidate.code,sha256:candidate.sha256,activeCode:active.code,activeSha256:active.sha256,from:[active.code,candidate.code]};
set('driver_app_founder_offer',policy);
set('driver_app_active',active);set(key,candidate);
const ids=[];
for(const session of [founder,admin,driver]){
 const id=crypto.randomUUID();ids.push(id);
 db.prepare("INSERT INTO staff_users VALUES(?,?,'approved')").run(id,session===driver?'driver':'admin');
 db.prepare('INSERT INTO staff_sessions VALUES(?,?,NULL,unixepoch()+900)').run(id,hash(session));
 set('driver_app_seen:'+id,active);
}
let can=true;
const base={fetch:async req=>{
 const path=new URL(req.url).pathname;
 if(path==='/api/admin/app-versions'){
  assert.equal(req.method,'GET');assert.ok(!req.headers.has('X-Via-Download-Token'));
  const allowed=can&&req.headers.get('Authorization')==='Bearer '+founder;
  return Response.json(allowed?{active,devices:ids.map(id=>({id,offered:{code:active.code,version:active.version}})),candidates:[candidate],catalogAvailable:true,canDistribute:true}:{canDistribute:false});
 }
 if(path==='/api/app/version')return Response.json({release:JSON.parse(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active'").get().setting_value)});
 return Response.json({},409);
}};
const bytes=Buffer.from('synthetic');
env.VIA_PRIVATE_APKS={async fetch(req){
 assert.equal(req.url,candidate.url);
 assert.ok(!req.headers.has('Authorization')&&!req.headers.has('X-Via-Download-Token'));
 return new Response(bytes,{headers:{'X-APK-SHA256':candidate.sha256}});
}};
const api=withPrivateApk(base);
const call=(user,path='',payload,headers={})=>api.fetch(new Request('https://example.invalid/api/app/version'+path,{headers:{Authorization:'Bearer '+user,...headers},...(payload?{method:'POST',body:JSON.stringify(payload)}:{})}),env,{});
const code=async user=>(await (await call(user)).json()).release.code;
assert.equal(await code(founder),4180);
const center=await api.fetch(new Request('https://example.invalid/api/admin/app-versions',{headers:{Authorization:'Bearer '+founder}}),env,{});
assert.deepEqual((await center.json()).devices.map(d=>d.offered.code),[4180,4178,4178]);
for(const u of [admin,driver]){
 assert.equal(await code(u),4178);
 assert.equal((await call(u,'/download-token',candidate)).status,409);
 assert.equal((await call(u,'/download-token',active)).status,200);
}
assert.equal((await call(founder,'/download-token',{...candidate,sha256:'a'.repeat(64)})).status,409);
assert.equal((await call(founder,'/download-token',candidate,{Origin:'https://example.invalid'})).status,403);
set('driver_app_founder_offer',{...policy,channel:'general'});
assert.equal(await code(founder),active.code);
set('driver_app_founder_offer',policy);
const ticket=await (await call(founder,'/download-token',candidate)).json();
assert.ok(ticket.token);
const get=u=>call(u,'/download',null,{'X-Via-Download-Token':ticket.token});
assert.equal((await get(admin)).status,403);
const resp=await get(founder);
assert.equal(resp.status,200);assert.equal(resp.headers.get('cache-control'),'private, no-store');
const actual=hash(Buffer.from(await resp.arrayBuffer()));
assert.equal(actual,hash(bytes));
console.log('FOUNDER_PILOT_TRANSFER_OK',bytes.length,actual);
assert.equal((await call(founder,'/report',{code:4178,version:'0.1.4.5',target:4180,stage:'detected',detail:''})).status,200);
set('driver_app_founder_offer',null);
assert.equal(await code(founder),active.code);
assert.equal((await get(founder)).status,403);
set('driver_app_founder_offer',policy);
can=false;assert.equal(await code(founder),4178);assert.equal((await get(founder)).status,403);
can=true;set(key,{...candidate,url:active.url});assert.equal(await code(founder),4178);
set(key,candidate);set('driver_app_active',{...active,code:4179});
assert.equal(await code(founder),4179);assert.equal((await get(founder)).status,403);
set('driver_app_active',active);
db.prepare("UPDATE staff_sessions SET revoked_at=unixepoch() WHERE staff_id=?").run(ids[0]);
assert.equal((await get(founder)).status,401);
console.log('FOUNDER_DENIALS_AND_GLOBAL_DISTRIBUTION_OK');
