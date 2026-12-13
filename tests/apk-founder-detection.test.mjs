// Exercise the production middleware with the latest sealed release metadata.
// SQLite, synthetic actors and in-memory responses only. No external service or APK bytes.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {createHash,randomUUID} from 'node:crypto';
import registration from '../scripts/apk-private-catalog.cjs';
import successor from '../scripts/apk-private-successor.cjs';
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
const general=release(baseline);
const item=(r)=>({...r,bytes:4096,builtAt:1700000000,notes:'QA'});
const candidate=item(release(current)), rollback=item(release(current,true));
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
  select(release(previous),general.code);
  const prior=read('driver_app_founder_offer');
  const plan=successor({rows:records,code:current.code,general,offer:prior,previous:item(release(previous))});
  const pkg=r=>({...r,name:r.url.slice(origin.length),private:true});
  const verifiedOrigin=Object.fromEntries([candidate,rollback].map(pkg).map(p=>[p.name,p]));
  const stmt=registration({activeRaw:JSON.stringify(general),previousOfferRaw:JSON.stringify(prior),
    candidate:pkg(candidate),recovery:pkg(rollback),verifiedOrigin,apiFromCodes:plan.from,testedPreviousCode:previous.code});
  assert.equal(db.prepare(stmt.sql).run(...stmt.params).changes,3);
  assert.deepEqual(read('driver_app_founder_offer').from,[previous.code,current.code]);
  assert.deepEqual(read('driver_app_candidate:'+rollback.code),rollback);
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
  const granted=await ticket(founder,candidate);
  assert.equal(granted.status,200);
  const access=await granted.json();
  assert.equal(access.downloadPath,'/api/app/version/download');
  const download=token=>api.fetch(new Request('https://example.invalid'+access.downloadPath,
    {headers:{Authorization:'Bearer '+token,'X-Via-Download-Token':access.token}}),env,{});
  assert.equal((await download(admin)).status,403);
  let digest=candidate.sha256;
  env.VIA_PRIVATE_APKS.fetch=async req=>{
    assert.equal(req.url,candidate.url);
    assert(!req.headers.has('Authorization')&&!req.headers.has('X-Via-Download-Token'));
    return new Response(null,{headers:{'X-APK-SHA256':digest}});
  };
  const response=await download(founder);
  assert.equal(response.status,200);
  assert.equal(response.headers.get('X-APK-SHA256'),candidate.sha256);
  digest=rollback.sha256;
  assert.equal((await download(founder)).status,502);
  set(seen,candidate);
  select(rollback,candidate.code);
  assert.equal((await download(founder)).status,403);
  assert.deepEqual(await offered(founder),{...rollback,privateDownload:true,mode:'optional'});
  assert.equal((await ticket(founder,candidate)).status,409);
  assert.equal((await ticket(founder,rollback)).status,200);
  assert.deepEqual(read('driver_app_active'),general);
  db.exec('UPDATE staff_sessions SET revoked_at=unixepoch()');
  assert.equal((await ticket(founder,rollback)).status,401);
});
