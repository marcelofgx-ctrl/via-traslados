import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {withPrivateApk} from '../backend/private-apk-v145.js';
import {createHash} from 'node:crypto';
import fs from 'node:fs';
const db=new DatabaseSync(':memory:');
db.exec("CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT); CREATE TABLE staff_users(id TEXT PRIMARY KEY,role TEXT,status TEXT); CREATE TABLE staff_sessions(staff_id TEXT,token_hash TEXT,revoked_at INTEGER,expires_at INTEGER);");
const env={DB:{prepare(sql){return{bind(...args){return{first:async()=>db.prepare(sql).get(...args),all:async()=>({results:db.prepare(sql).all(...args)}),run:async()=>({meta:{changes:db.prepare(sql).run(...args).changes}})}} ,all:async()=>({results:db.prepare(sql).all()})}},batch:async qs=>{db.exec('BEGIN');try{const out=[];for(const q of qs)out.push(await q.run());db.exec('COMMIT');return out;}catch(e){db.exec('ROLLBACK');throw e;}}}};

const hash=s=>createHash('sha256').update(s).digest('hex');
const founder=hash('test-session-founder-145'),admin=hash('test-session-other-admin'),driver=hash('test-session-driver-145');
const active={code:4176,version:'0.1.4.4',sha256:'cdef01a0800cfcf91c1d2e2b56abc3c684a4f30d1d24dcd64e76bf003cad1b45',url:'https://via-traslados-apk-v129.marcelof-gx.workers.dev/via-traslados-conductor-v144.apk'};
const candidate={code:4178,version:'0.1.4.5',sha256:'14b22226cc57a6a248261310de9e8d399cd1135184af8918ee6eae42244b46fe',url:active.url.replace('144','145'),notes:'Pilot'};
const set=(key,v)=>db.prepare('INSERT OR REPLACE INTO service_settings(setting_key,setting_value) VALUES(?,?)').run(key,JSON.stringify(v));
const key='driver_app_candidate:4178';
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
  return Response.json(allowed?{active,candidates:[candidate],catalogAvailable:true,canDistribute:true}:{canDistribute:false});
 }
 if(path==='/api/app/version')return Response.json({release:JSON.parse(db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active'").get().setting_value)});
 return Response.json({},409);
}};
const bytes=process.argv[2]?fs.readFileSync(process.argv[2]):Buffer.from('synthetic');
env.VIA_PRIVATE_APKS={async fetch(req){
 assert.equal(req.url,candidate.url);
 assert.ok(!req.headers.has('Authorization')&&!req.headers.has('X-Via-Download-Token'));
 return new Response(bytes,{headers:{'X-APK-SHA256':candidate.sha256}});
}};

// Run the full staged Worker in an isolated process with in-memory D1 only.
db.exec("ALTER TABLE staff_users ADD COLUMN email TEXT; ALTER TABLE staff_users ADD COLUMN display_name TEXT; CREATE TABLE staff_contacts(staff_id TEXT PRIMARY KEY,phone TEXT,email_verified_at INTEGER);");
env.VIA_FOUNDER_EMAIL='founder@example.invalid';env.VIA_FOUNDER_PHONE='+59899123456';
for(const [i,id] of ids.entries()){
 db.prepare('UPDATE staff_users SET email=?,display_name=? WHERE id=?').run(i?'other'+i+'@example.invalid':env.VIA_FOUNDER_EMAIL,'Test',id);
 db.prepare('INSERT INTO staff_contacts VALUES(?,?,unixepoch())').run(id,i?'+59899222222':env.VIA_FOUNDER_PHONE);
}
const prepare=env.DB.prepare;
env.DB.prepare=sql=>{
 const stmt=prepare(sql);
 const wrap=(obj)=>{for(const k of ['first','all','run'])if(obj[k]){const f=obj[k];obj[k]=async(...args)=>{try{return await f(...args)}catch(e){console.log('SQL_FIXTURE_ERROR',e.message);throw e;}}}return obj};
 const bind=stmt.bind;
 stmt.bind=(...args)=>wrap(bind(...args));return wrap(stmt);
};
globalThis.fetch=async()=>{throw Error('external requests disabled during isolated QA')};
const worker=(await import(process.argv[3])).default;
const api={fetch:async(req,env)=>worker.fetch(Object.assign(req,{cf:{country:"UY"}}),env,{waitUntil(p){p.catch(()=>{})}})};
const call=(user,path='',payload,headers={})=>api.fetch(new Request('https://via-traslados-api.marcelof-gx.workers.dev/api/'+(path==='admin'?'admin/app-versions':'app/version'+path),{headers:{Authorization:'Bearer '+user,'User-Agent':'okhttp/4.12.0','CF-IPCountry':'UY','Content-Type':'application/json',...headers},...(payload?{method:'POST',body:JSON.stringify(payload)}:{})}),env,{});
const center=await call(founder,'admin');
const view=await center.json();
console.log('V145_EXACT_CENTER',center.status,view.error,view.canDistribute,view.catalogAvailable,view.candidates?.map(r=>r.code));
assert.equal(view.canDistribute,true);
assert.ok(view.candidates.some(r=>r.code===4178));
const code=async user=>{const r=await call(user);const j=await r.json();console.log('V145_EXACT_OFFER',r.status,j.error,j.release?.code);return j.release?.code};
assert.equal(await code(founder),4178);
for(const u of [admin,driver]){
 assert.equal(await code(u),4176);
 assert.equal((await call(u,'/download-token',candidate)).status,409);
 assert.equal((await call(u,'/download-token',active)).status,200);
}
assert.equal((await call(founder,'/download-token',{...candidate,sha256:'a'.repeat(64)})).status,409);
assert.equal((await call(founder,'/download-token',candidate,{Origin:'https://example.invalid'})).status,403);
const ticket=await (await call(founder,'/download-token',candidate)).json();
assert.ok(ticket.token);
const get=u=>call(u,'/download',null,{'X-Via-Download-Token':ticket.token});
assert.equal((await get(admin)).status,403);
const resp=await get(founder);
assert.equal(resp.status,200);assert.equal(resp.headers.get('cache-control'),'private, no-store');
const actual=hash(Buffer.from(await resp.arrayBuffer()));
assert.equal(actual,process.argv[2]?candidate.sha256:hash(bytes));
console.log('V145_PILOT_TRANSFER_OK',bytes.length,actual);
assert.equal((await call(founder,'/report',{code:4176,version:'0.1.4.4',target:4178,stage:'detected',detail:''})).status,200);

db.prepare("UPDATE staff_contacts SET email_verified_at=NULL WHERE staff_id=?").run(ids[0]);
assert.equal(await code(founder),4176);assert.equal((await get(founder)).status,403);
console.log('V145_EXACT_GATEWAY_OK');
