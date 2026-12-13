// Exercise the production middleware with the latest sealed release metadata.
// SQLite, synthetic actors and in-memory responses only. No external service or APK bytes.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {createHash,randomUUID} from 'node:crypto';
import {withPrivateApk} from '../backend/private-apk.js';

const records=JSON.parse(readFileSync(new URL('../releases/android/ledger.json',import.meta.url))).releases;
const [baseline,previous,current]=records.filter(r=>r.signingRun).slice(-3);
const origin='https://via-traslados-apk-v129.marcelof-gx.workers.dev/';
function release(row,recovery=false) {
  const tag='v'+row.version.slice(2).replaceAll('.','');
  const suffix=recovery?'-recovery'+row.recoveryCode:'';
  return {code:recovery?row.recoveryCode:row.code,version:recovery?row.recoveryVersion:row.version,
    sha256:recovery?row.recoverySha256:row.sha256,url:origin+'via-traslados-conductor-'+tag+suffix+'.apk'};
}
const general=release(baseline), candidate=release(current), rollback=release(current,true);
const hash=s=>createHash('sha256').update(s).digest('hex');

test('latest private pair offers a tested upgrade and recovery only to the authorized founder',async t=>{
  assert.equal(current.testedPreviousCode,previous.code);
  assert.equal(current.testedPreviousSha256,previous.sha256);
  const db=new DatabaseSync(':memory:');
  t.after(()=>db.close());
  db.exec(`CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT);
    CREATE TABLE staff_users(id TEXT PRIMARY KEY,role TEXT,status TEXT);
    CREATE TABLE staff_sessions(staff_id TEXT,token_hash TEXT,revoked_at INTEGER,expires_at INTEGER);`);
  const env={DB:{prepare(sql){const stmt=db.prepare(sql);return {bind(...args){return {
    first:async()=>stmt.get(...args),run:async()=>({meta:{changes:stmt.run(...args).changes}})
  }}}}},VIA_PRIVATE_APKS:{fetch:async()=>{throw Error('Unexpected network request')}}};
  const set=(key,obj)=>db.prepare('INSERT OR REPLACE INTO service_settings(setting_key,setting_value) VALUES(?,?)').run(key,JSON.stringify(obj));
  const read=key=>JSON.parse(db.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').get(key).setting_value);
  const [founder,admin,driver]=[randomUUID(),randomUUID(),randomUUID()];
  const ids=new Map();
  for(const token of [founder,admin,driver]){
    const id=randomUUID();ids.set(token,id);
    db.prepare("INSERT INTO staff_users VALUES(?,?,'approved')").run(id,token===driver?'driver':'admin');
    db.prepare('INSERT INTO staff_sessions VALUES(?,?,NULL,unixepoch()+900)').run(id,hash(token));
    set('driver_app_seen:'+id,release(previous));
  }
  const seen='driver_app_seen:'+ids.get(founder);
  const select=(item,source)=>set('driver_app_founder_offer',{channel:'founder',code:item.code,sha256:item.sha256,
    activeCode:general.code,activeSha256:general.sha256,from:[source,item.code]});
  set('driver_app_active',general);
  for(const item of [candidate,rollback])set('driver_app_candidate:'+item.code,item);
  select(candidate,previous.code);
  const base={fetch:async req=>{
    if(new URL(req.url).pathname==='/api/admin/app-versions')return Response.json({
      canDistribute:req.headers.get('Authorization')==='Bearer '+founder,catalogAvailable:true,
      active:general,candidates:[candidate,rollback],devices:[...ids.values()].map(id=>({id,offered:general}))});
    return Response.json({release:general});
  }};
  const api=withPrivateApk(base);
  const call=(token,suffix='',body)=>api.fetch(new Request('https://example.invalid/api/app/version'+suffix,
    {headers:{Authorization:'Bearer '+token},...(body?{method:'POST',body:JSON.stringify(body)}:{})}),env,{});
  const offered=async token=>(await (await call(token)).json()).release;
  const ticket=(token,item)=>call(token,'/download-token',{code:item.code,sha256:item.sha256});
  assert.equal((await call(randomUUID())).status,401);
  for(const user of [admin,driver]){
    assert.equal((await offered(user)).code,general.code);
    assert.equal((await ticket(user,candidate)).status,409);
  }
  set(seen,general);
  assert.equal((await offered(founder)).code,general.code);
  set(seen,release(previous));
  assert.deepEqual(await offered(founder),{...candidate,privateDownload:true,mode:'optional'});
  const center=await api.fetch(new Request('https://example.invalid/api/admin/app-versions',
    {headers:{Authorization:'Bearer '+founder}}),env,{});
  assert.deepEqual((await center.json()).devices.map(x=>x.offered.code),[candidate.code,general.code,general.code]);
  assert.equal((await call(founder,'/report',{code:previous.code,version:previous.version,target:candidate.code,
    stage:'detected',detail:''})).status,200);
  assert.ok(read('driver_app_update:'+ids.get(founder)).hits.detected>0);
  assert.equal((await ticket(founder,{...candidate,sha256:rollback.sha256})).status,409);
  assert.equal((await ticket(founder,rollback)).status,409);
  assert.equal((await ticket(founder,candidate)).status,200);
  set(seen,candidate);
  select(rollback,candidate.code);
  assert.deepEqual(await offered(founder),{...rollback,privateDownload:true,mode:'optional'});
  assert.equal((await ticket(founder,candidate)).status,409);
  assert.equal((await ticket(founder,rollback)).status,200);
  assert.deepEqual(read('driver_app_active'),general);
  db.exec('UPDATE staff_sessions SET revoked_at=unixepoch()');
  assert.equal((await ticket(founder,rollback)).status,401);
});
