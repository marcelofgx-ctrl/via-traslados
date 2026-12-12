import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import policy from '../scripts/apk-private-successor.cjs';
import registration from '../scripts/apk-private-catalog.cjs';
const hash=c=>c.repeat(64);
const origin='https://via-traslados-apk-v129.marcelof-gx.workers.dev/';
const general={code:4178,version:'0.1.4.5',sha256:hash('a')};
const first={code:4180,version:'0.1.4.6',sha256:hash('b'),source:'first',channel:'founder',signingRun:1,recoveryCode:4181,recoveryVersion:'0.1.4.5-rollback',recoverySha256:hash('c'),testedPreviousCode:4178,testedPreviousSha256:general.sha256};
const second={code:4182,version:'0.1.4.7',sha256:hash('d'),source:'second',channel:'founder',signingRun:2,recoveryCode:4183,recoveryVersion:'0.1.4.6-rollback',recoverySha256:hash('e'),testedPreviousCode:4180,testedPreviousSha256:first.sha256,recoverySource:first.source};
const previous={...first,url:origin+'via-traslados-conductor-v146.apk',bytes:100};
const offer={channel:'founder',activeCode:4178,activeSha256:general.sha256,code:4180,sha256:first.sha256,from:[4178,4180]};
const input={rows:[first,second],code:4182,general,offer,previous};
test('private successor leaves general unchanged and permits only tested 4180',()=>{
 assert.deepEqual(policy(input),{from:[4180],privatePredecessor:{code:4180,version:'0.1.4.6',sha256:first.sha256,name:'via-traslados-conductor-v146.apk',bytes:100}});
 assert.deepEqual(policy({...input,code:4180,previous:null,offer:null}),{from:[4178],privatePredecessor:null});
});
test('reject drift, absent approval, inconsistent rollback ancestry and wrong live offer',()=>{
 for(const change of [
  {general:{...general,sha256:hash('f')}},
  {general:{...general,code:4176}},
  {previous:null},{previous:{...previous,sha256:hash('f')}},
  {previous:{...previous,url:'https://example.invalid/evil.apk'}},
  {rows:[{...first,signingRun:null},second]},
  {rows:[first,{...second,recoverySource:'different'}]},
  {offer:{...offer,activeSha256:hash('f')}},
  {offer:{...offer,code:4181,sha256:first.recoverySha256}},
  {offer:null}
 ])assert.throws(()=>policy({...input,...change}));
});
test('allow idempotent retry and recovery only for the exact verified pair',()=>{
 const selected={...offer,code:4182,sha256:second.sha256,from:[4180,4182]};
 assert.deepEqual(policy({...input,offer:selected}).from,[4180]);
 assert.deepEqual(policy({...input,offer:selected,mode:'recovery'}).from,[4180]);
 const recovery={...offer,code:4183,sha256:second.recoverySha256,from:[4182,4183]};
 assert.deepEqual(policy({...input,offer:recovery,mode:'recovery'}).from,[4180]);
 assert.throws(()=>policy({...input,offer:recovery}));
 assert.throws(()=>policy({...input,mode:'recovery'}));
});
test('next private generation keeps original general anchor',()=>{
 const third={...second,code:4184,version:'0.1.4.8',sha256:hash('f'),source:'third',signingRun:3,recoveryCode:4185,recoveryVersion:'0.1.4.7-rollback',testedPreviousCode:4182,testedPreviousSha256:second.sha256,recoverySource:second.source};
 const selected={...offer,code:4182,sha256:second.sha256,from:[4180,4182]};
 assert.deepEqual(policy({...input,rows:[first,second,third],code:4184,offer:selected,previous:{...second,url:origin+'via-traslados-conductor-v147.apk',bytes:100}}).from,[4182]);
});
test('SQL registers only the tested private path, leaves general byte-exact and rejects concurrent change',()=>{
 const pkg=(r,name)=>({code:r.code,version:r.version,sha256:r.sha256,name,private:true,bytes:100,builtAt:Math.floor(Date.now()/1000)-10,notes:'QA'});
 const candidate=pkg(second,'via-traslados-conductor-v147.apk');
 const recovery=pkg({code:4183,version:second.recoveryVersion,sha256:second.recoverySha256},'via-traslados-conductor-v147-recovery4183.apk');
 const proof=Object.fromEntries([candidate,recovery].map(p=>[p.name,{sha256:p.sha256,bytes:p.bytes,private:true}]));
 const activeRaw=JSON.stringify(general),previousOfferRaw=JSON.stringify(offer);
 const args={activeRaw,previousOfferRaw,candidate,recovery,verifiedOrigin:proof,apiFromCodes:[4180],testedPreviousCode:4180};
 assert.throws(()=>registration({...args,apiFromCodes:[4178,4180]}));
 assert.throws(()=>registration({...args,apiFromCodes:[4178]}));
 const stmt=registration(args);
 const db=new DatabaseSync(':memory:');
 db.exec('CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT)');
 const put=db.prepare('INSERT INTO service_settings(setting_key,setting_value) VALUES(?,?)');
 const read=k=>db.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').get(k)?.setting_value;
 put.run('driver_app_active',activeRaw);put.run('driver_app_founder_offer',previousOfferRaw);
 db.prepare(stmt.sql).run(...stmt.params);
 assert.equal(read('driver_app_active'),activeRaw);
 assert.deepEqual(JSON.parse(read('driver_app_founder_offer')).from,[4180,4182]);
 assert.equal(JSON.parse(read('driver_app_candidate:4183')).sha256,recovery.sha256);
 db.exec("DELETE FROM service_settings WHERE setting_key GLOB 'driver_app_candidate:*'");
 db.prepare('UPDATE service_settings SET setting_value=? WHERE setting_key=?').run(JSON.stringify({...general,sha256:hash('f')}),'driver_app_active');
 db.prepare(stmt.sql).run(...stmt.params);
 assert.equal(read('driver_app_candidate:4182'),undefined);
 db.close();
});
