'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {DatabaseSync}=require('node:sqlite');
const register=require('../scripts/apk-private-catalog.cjs');
function setup() {
 const db=new DatabaseSync(':memory:');
 db.exec('CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT NOT NULL,updated_at INTEGER,updated_by TEXT)');
 const pkg=(name,code,version,hash)=>({name:'via-traslados-conductor-'+name+'.apk',code,version,sha256:hash.repeat(64),bytes:100,private:true,builtAt:1,notes:''});
 const candidate=pkg('v146',4180,'0.1.4.6','a'),recovery=pkg('v146-recovery4181',4181,'0.1.4.5-rollback','b');
 const activeRaw=JSON.stringify({code:4178,sha256:'c'.repeat(64)});
 const input={activeRaw,previousOfferRaw:null,candidate,recovery,apiFromCodes:[4178],verifiedOrigin:Object.fromEntries([candidate,recovery].map(p=>[p.name,p]))};
 const set=(key,value)=>db.prepare('INSERT OR REPLACE INTO service_settings(setting_key,setting_value) VALUES(?,?)').run(key,value);
 set('driver_app_active',activeRaw);
 const {sql,params,entries}=register(input);
 return {db,run:()=>db.prepare(sql).run(...params).changes,set,entries,input};
}
test('publish once, replay, and preserve exact general catalog bytes',()=>{
 const s=setup();assert.equal(s.run(),3);assert.equal(s.run(),0);
 for(const [k,v] of s.entries)assert.equal(s.db.prepare('SELECT setting_value FROM service_settings WHERE setting_key=?').get(k).setting_value,v);
 assert.equal(s.db.prepare("SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active'").get().setting_value,s.input.activeRaw);
});
test('conflict or concurrent promotion cannot register a partial pair',()=>{
 for(const [key,value] of [['driver_app_active','{}'],['driver_app_founder_offer','{}'],['driver_app_candidate:4181','{}'],['driver_app_release:4181','{}'],['driver_app_candidate:4183','{"code":4183}']]){
  const s=setup();s.set(key,value);assert.equal(s.run(),0);assert.equal(s.db.prepare("SELECT count(*) n FROM service_settings WHERE setting_key='driver_app_candidate:4180'").get().n,0);
 }
});
test('missing origin evidence fails before any catalog operation',()=>{
 const {input}=setup();delete input.verifiedOrigin[input.recovery.name];assert.throws(()=>register(input),/Verified private origin/);
});
