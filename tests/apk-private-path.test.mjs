// Exercise the latest signed pair against the real catalog SQL and private gateway.
// All sessions, service bindings, version reports and tickets live in memory.
import assert from 'node:assert/strict';
import {createHash, randomUUID} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {DatabaseSync} from 'node:sqlite';
import {test} from 'node:test';
import {withPrivateApk} from '../backend/private-apk.js';
import checkPR from '../scripts/apk-check-pr.cjs';
import classify from '../scripts/apk-ledger-transition.cjs';
import registration from '../scripts/apk-private-catalog.cjs';
import successor from '../scripts/apk-private-successor.cjs';

const signature = ['signingRun','signingCommit','signingWorkflow','artifactId','artifactName',
  'artifactDigest','sha256','recoverySha256','testedPreviousCode','testedPreviousSha256'];
const ledger = JSON.parse(readFileSync(new URL('../releases/android/ledger.json', import.meta.url)));
const rows = ledger.releases.filter(r => r.signingRun);
const [anchor, previous, current] = rows.slice(-3);
const origin = 'https://via-traslados-apk-v129.marcelof-gx.workers.dev/';
const filename = r => 'via-traslados-conductor-v' + r.version.slice(2).replaceAll('.', '') + '.apk';
const metadata = r => ({code:r.code, version:r.version, sha256:r.sha256, url:origin+filename(r), bytes:4096});

test('replay every approval after the initial migration and allow only a pending tail', () => {
  const names = new Set();
  const ids = new Set();
  let before = {...ledger, releases:ledger.releases.slice(0,1)};
  for (const [i, r] of ledger.releases.entries()) {
    assert(!names.has(filename(r)), 'Duplicate APK filename');
    names.add(filename(r));
    if (r.signingRun) {
      assert(!ids.has(r.artifactId), 'Duplicate signed artifact');
      ids.add(r.artifactId);
    } else {
      assert.equal(i, ledger.releases.length-1);
    }
    if (i===0) continue; // historical compiler
    const reservation = {...r};
    if (r.signingRun) for (const key of signature) delete reservation[key];
    const pending = {...ledger, releases:[...before.releases, reservation]};
    assert.equal(classify(before,pending).stage, 'unsigned-record');
    before = {...ledger, releases:ledger.releases.slice(0,i+1)};
    if (r.signingRun) assert.equal(classify(pending,before).stage, 'signed-record');
  }
  assert.deepEqual(before, ledger);
});

function fixture(t) {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  db.exec(`
    CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT);
    CREATE TABLE staff_users(id TEXT PRIMARY KEY,role TEXT,status TEXT);
    CREATE TABLE staff_sessions(staff_id TEXT,token_hash TEXT,revoked_at INTEGER,expires_at INTEGER);
  `);
  const put = (k,v) => db.prepare('INSERT OR REPLACE INTO service_settings(setting_key,setting_value) VALUES(?,?)').run(k, JSON.stringify(v));
  const read = k => JSON.parse(db.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').get(k)?.setting_value ?? 'null');
  const general = metadata(anchor);
  const oldOffer = {channel:'founder',activeCode:anchor.code,activeSha256:anchor.sha256,
    code:previous.code,sha256:previous.sha256,from:[anchor.code,previous.code]};
  const plan = successor({rows,code:current.code,general,offer:oldOffer,previous:metadata(previous)});
  const pkg = {private:true,bytes:4096,builtAt:1700000000,notes:'QA'};
  const candidate = {...pkg, ...metadata(current), name:filename(current)};
  const recovery = {...pkg,code:current.recoveryCode,version:current.recoveryVersion,sha256:current.recoverySha256,
    name:filename(current).replace('.apk','-recovery'+current.recoveryCode+'.apk')};
  put('driver_app_active',general);
  put('driver_app_founder_offer',oldOffer);
  const stmt = registration({activeRaw:JSON.stringify(general),previousOfferRaw:JSON.stringify(oldOffer),
    candidate,recovery,apiFromCodes:plan.from,testedPreviousCode:current.testedPreviousCode,
    verifiedOrigin:{[candidate.name]:candidate,[recovery.name]:recovery}});
  assert.equal(db.prepare(stmt.sql).run(...stmt.params).changes,3);
  const release = n => read('driver_app_candidate:'+n);
  const actor = role => {
    const id = randomUUID(), token = randomUUID();
    db.prepare("INSERT INTO staff_users VALUES(?,?,'approved')").run(id,role);
    db.prepare('INSERT INTO staff_sessions VALUES(?,?,NULL,unixepoch()+900)').run(id,createHash('sha256').update(token).digest('hex'));
    put('driver_app_seen:'+id, metadata(previous));
    return {id,token};
  };
  const founder = actor('admin'), admin = actor('admin'), driver = actor('driver');
  const env = {
    DB:{prepare(sql) {
      const query = db.prepare(sql);
      return {bind:(...args) => ({
        first:async () => query.get(...args),
        run:async () => ({meta:query.run(...args)})
      })};
    }},
    VIA_PRIVATE_APKS:{async fetch(req) {
      assert.equal(req.headers.has('Authorization'),false);
      assert.equal(req.headers.has('X-Via-Download-Token'),false);
      const selected = release(read('driver_app_founder_offer').code);
      assert.equal(req.url,selected.url);
      return new Response(null,{headers:{'X-APK-SHA256':selected.sha256}});
    }}
  };
  const api = withPrivateApk({async fetch(req) {
    const active = read('driver_app_active');
    if (new URL(req.url).pathname==='/api/admin/app-versions') {
      return Response.json({active, catalogAvailable:true, canDistribute:req.headers.get('Authorization')==='Bearer '+founder.token,
        candidates:[release(candidate.code),release(recovery.code)],devices:[founder,admin,driver].map(({id})=>({id,offered:{code:active.code}}))});
    }
    return Response.json({release:active});
  }});
  const call = (user, path='/api/app/version', body, headers={}) => api.fetch(new Request('https://example.invalid'+path,
    {headers:{...(user?{Authorization:'Bearer '+user.token}:{}),...headers},...(body?{method:'POST',body:JSON.stringify(body)}:{})}),env,{});
  const offer = async user => (await (await call(user)).json()).release;
  return {put,read,call,offer,founder,admin,driver,general};
}

test('private offer, version center, detection and ticket, '+previous.code+' → '+current.code, async t => {
  const {put,read,call,offer,founder,admin,driver,general} = fixture(t);
  const version = '/api/app/version';
  assert.equal((await call(null)).status,401);
  const selected = await offer(founder);
  assert.equal(selected.code,current.code);
  assert.equal(selected.sha256,current.sha256);
  assert.equal(selected.privateDownload,true);
  const center = await (await call(founder,'/api/admin/app-versions')).json();
  assert.deepEqual(center.devices.map(d=>d.offered.code),[current.code,general.code,general.code]);
  const request = {code:selected.code,sha256:selected.sha256};
  for (const other of [admin,driver]) {
    assert.equal((await offer(other)).code,general.code);
    assert.equal((await call(other,version+'/download-token',request)).status,409);
  }
  const event = {code:previous.code,version:previous.version,target:current.code,stage:'detected',detail:''};
  assert.equal((await call(founder,version+'/report',event)).status,200);
  const report = read('driver_app_update:'+founder.id);
  assert.equal(report.target,current.code);
  assert(report.hits.detected>0);
  const ticket = await (await call(founder,version+'/download-token',request)).json();
  assert.equal(ticket.code,current.code);
  const header = {'X-Via-Download-Token':ticket.token};
  assert.equal((await call(admin,ticket.downloadPath,null,header)).status,403);
  const download = await call(founder,ticket.downloadPath,null,header);
  assert.equal(download.status,200);
  assert.equal(download.headers.get('X-APK-SHA256'),current.sha256);
  put('driver_app_seen:'+founder.id,general);
  assert.equal((await offer(founder)).code,general.code);
  assert.equal((await call(founder,ticket.downloadPath,null,header)).status,403);
  assert.deepEqual(read('driver_app_active'),general);
});

test('only the tested candidate receives the selected rollback '+current.recoveryCode, async t => {
  const {put,read,offer,founder,admin,general} = fixture(t);
  put('driver_app_founder_offer',{...read('driver_app_founder_offer'),code:current.recoveryCode,
    sha256:current.recoverySha256,from:[current.code,current.recoveryCode]});
  assert.equal((await offer(founder)).code,general.code);
  for (const user of [founder,admin]) put('driver_app_seen:'+user.id,metadata(current));
  const rollback = await offer(founder);
  assert.equal(rollback.code,current.recoveryCode);
  assert.equal(rollback.version,previous.version+'-rollback');
  assert.equal(rollback.sha256,current.recoverySha256);
  assert.equal(rollback.privateDownload,true);
  assert.equal((await offer(admin)).code,general.code);
  assert.deepEqual(read('driver_app_active'),general);
});


test('pre-merge check binds one canonical transition to the exact base and proposed blob', () => {
  const base='b'.repeat(40), blob='c'.repeat(40), path='releases/android/ledger.json';
  const data = {...ledger,releases:rows};
  const pending = structuredClone(data);
  for (const field of signature) delete pending.releases.at(-1)[field];
  const encode = v => JSON.stringify(v,null,2)+'\n';
  const previous = {...ledger,releases:rows.slice(0,-1)};
  function check({before=pending,raw=encode(data),files=[path],parent=base}={}) {
    return checkPR(base,(command,...args) => {
      if (command==='diff') return files.join('\0')+'\0';
      if (command==='rev-parse') return args[0]==='HEAD^1'?parent:blob;
      assert.equal(command,'show');
      return args[0]===base+':'+path ? encode(before) : raw;
    });
  }
  assert.equal(check({before:previous,raw:encode(pending)}).stage,'unsigned-record');
  assert.deepEqual(check(),{stage:'signed-record',code:current.code,recoveryCode:current.recoveryCode,base,proposedBlob:blob});
  assert.equal(check({files:['docs/APK_OPERACION.md']}).stage,'none');
  for (const change of [{parent:blob},{files:[path,'scripts/apk-publish.py']},{before:previous},
                        {raw:encode(pending)},{raw:encode(data)+' '},{raw:encode(previous)}]) {
    assert.throws(()=>check(change));
  }
});
