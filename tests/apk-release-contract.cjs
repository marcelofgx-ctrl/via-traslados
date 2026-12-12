'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {packageInfo,inspectRelease}=require('../scripts/apk-release-contract.cjs');
// Synthetic sizes and hashes: these fixtures are not production publication evidence.
function pkg(v,code,version,hash,recovery=false){return {name:'via-traslados-conductor-v'+v+(recovery?'-recovery'+code:'')+'.apk',code,version,sha256:hash.repeat(64),bytes:100,private:v>=139};}
function fixture(){
 const previous=pkg(145,4178,'0.1.4.5','a');
 return {previous,candidate:pkg(146,4180,'0.1.4.6','b'),recovery:pkg(146,4181,'0.1.4.5-rollback','c',true),
 inventory:[{...pkg(138,4164,'0.1.3.8','d'),sha256:require('../releases/android/legacy-public.json')['via-traslados-conductor-v138.apk']},pkg(144,4176,'0.1.4.4','e'),previous,pkg(145,4179,'0.1.4.4-rollback','f',true)],
 signing:{runId:123,sourceCommit:'a'.repeat(40),conclusion:'success',jobs:Object.fromEntries(['candidate-verified','sign','validate (28)','validate (32)','validate (35)','validate (36)'].map(n=>[n,'success']))}};
}
test('preserve inventory and append exactly two private APKs',()=>{const x=fixture(),before=JSON.stringify(x);const r=inspectRelease(x);assert.equal(r.mode,'READ_ONLY');assert.equal(r.proposedCount,6);assert.equal(r.protectedCount,5);assert.deepEqual(r.proposedInventory.slice(0,4),x.inventory);assert.equal(JSON.stringify(x),before);});
test('privacy independent of folder and release generation',()=>{for(const v of [139,144,145,146,147,199])assert.equal(packageInfo(pkg(v,5000,'0.'+String(v).split('').join('.'),'b')).private,true);});
test('reject accidentally public predecessor',()=>{const x=fixture();x.inventory[1].private=false;assert.throws(()=>inspectRelease(x),/privacy classification mismatch/);});
test('reject missing predecessor',()=>{const x=fixture();x.inventory.splice(2,1);assert.throws(()=>inspectRelease(x),/predecessor missing/);});
test('reject rollback of wrong version',()=>{const x=fixture();x.recovery.version='0.1.4.4-rollback';assert.throws(()=>inspectRelease(x),/rollback does not restore/);});
test('reject failed or incomplete signature validation',()=>{const x=fixture();x.signing.jobs['validate (28)']='failure';assert.throws(()=>inspectRelease(x),/missing successful check/);delete x.signing.jobs['validate (28)'];assert.throws(()=>inspectRelease(x),/missing successful check/);});
test('reject duplicate code and reused candidate',()=>{const x=fixture();x.inventory.push(x.previous);assert.throws(()=>inspectRelease(x),/duplicate/);x.inventory.pop();x.inventory.push(x.candidate);assert.throws(()=>inspectRelease(x),/already in inventory/);});
test('reject incorrect filename/hash/rollback code',()=>{const x=fixture();assert.throws(()=>packageInfo({...x.candidate,name:'via-traslados-conductor-v147.apk'}),/filename\/version/);assert.throws(()=>packageInfo({...x.candidate,sha256:'bad'}),/invalid package/);assert.throws(()=>packageInfo({...x.recovery,code:4182}),/recovery filename\/code/);});

test('replaying a complete immutable pair preserves the inventory',()=>{
 const input=fixture();
 input.inventory=inspectRelease(input).proposedInventory;
 const replay=inspectRelease(input);
 assert.equal(replay.state,'already-present');
 assert.deepEqual(replay.proposedInventory,input.inventory);
 input.inventory.at(-1).bytes++;
 assert.throws(()=>inspectRelease(input),/conflicting/);
});
test('candidate and recovery must explicitly require authenticated storage',()=>{
 const input=fixture();
 input.recovery.private=false;
 assert.throws(()=>inspectRelease(input),/privacy classification|explicitly private/);
});

test('future build uses a new pair and sealed 4180 cannot be rebuilt',()=>{
 const makePlan=require('../scripts/apk-build-plan.cjs');
 const ledger=structuredClone(require('../releases/android/ledger.json'));
 // Freeze this historical test fixture; real reservations must not change its expectation.
 ledger.releases=ledger.releases.filter(r=>r.code<=4180);
 const existing=ledger.releases.at(-1);
 assert.equal(existing.code,4180);
 assert.throws(()=>makePlan(ledger,existing.code),/already exists/);
 const future={version:'0.1.4.7',code:4182,source:'f'.repeat(40),recoveryCode:4183,
   recoveryVersion:existing.version+'-rollback',recoverySource:existing.source,channel:'founder'};
 ledger.releases.push(future);
 assert.deepEqual(makePlan(ledger,4182).include.map(p=>p.name),['v147','v147-recovery4183']);
 future.code=4181;assert.throws(()=>makePlan(ledger,4181),/Reused/);
});
