'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const rotate=require('../scripts/apk-rotation-plan.cjs');
const plan=input=>rotate(input,2000000);
function fixture(){
 const packages=[];
 for(let v=140;v<=146;v++){
  const code=4168+(v-140)*2,version='0.1.4.'+(v-140),prior=v===140?'0.1.3.9':'0.1.4.'+(v-141);
  const common={bytes:64000000,builtAt:1,commit:'a'.repeat(40),historyPreserved:true,exactArchiveVerified:true,archiveId:'pair-'+v};
  packages.push({...common,name:'via-traslados-conductor-v'+v+'.apk',code,version,sha256:'b'.repeat(64),private:true});
  packages.push({...common,name:'via-traslados-conductor-v'+v+'-recovery'+(code+1)+'.apk',code:code+1,version:prior+'-rollback',sha256:'c'.repeat(64),private:true});
 }
 return {complete:true,asOf:2000000,packages,active:[4176],installed:[4176,4178],offered:[4180],pending:[],candidate:[4180],requiredRecovery:[4181],workflowDependencies:[],pinned:[],downloadsInProgress:[]};
}
test('keep three ordinary generations and two corresponding rollback APKs',()=>{const x=plan(fixture());assert.equal(x.complete,true);assert.deepEqual(x.generations,['0.1.4.6','0.1.4.5','0.1.4.4']);assert.equal(x.retained,6);assert.equal(x.review,8);assert.equal(x.potentialBytes,512000000);});
test('retain older installed and active package as exceptions',()=>{const f=fixture();f.installed.push(4172);f.active=[4170];const x=plan(f);assert.equal(x.retained,8);assert.equal(x.rows.find(p=>p.code===4170).live,'KEEP');});
test('keep all if a required reference or inventory is incomplete',()=>{const f=fixture();f.pending=[9999];assert.equal(plan(f).review,0);f.pending=[];f.complete=false;assert.equal(plan(f).review,0);});
test('keep all if exact cycle recovery is missing or wrong',()=>{const f=fixture();f.packages=f.packages.filter(p=>p.code!==4181);f.requiredRecovery=[];assert.equal(plan(f).review,0);});
test('old workflow dependencies protect until explicitly retired',()=>{const f=fixture();f.workflowDependencies=[4168,4169,4170,4171];assert.equal(plan(f).retained,10);});
test('do not propose archive deletion if its sibling is protected',()=>{const x=plan(fixture());assert.equal(x.rows.find(p=>p.code===4177).live,'KEEP');assert.equal(x.rows.find(p=>p.code===4177).archive,'KEEP');assert.equal(x.rows.find(p=>p.code===4171).archive,'REVIEW_AFTER_LIVE_RETIREMENT');});
test('unverified history, archive or explicit hold prevents retirement',()=>{const f=fixture();f.packages[0].historyPreserved=false;f.packages[1].exactArchiveVerified=false;f.packages[2].protectUntil=f.asOf+100;assert.equal(plan(f).retained,9);});
test('active rollback keeps its exact target even outside recent cycle',()=>{const f=fixture();f.active=[4173];const x=plan(f);assert.equal(x.rows.find(p=>p.code===4170).live,'KEEP');assert.ok(x.rows.find(p=>p.code===4170).reasons.includes('active-recovery-target'));});

test('preserve outstanding tickets and fail closed without verified downloads',()=>{
 const input=fixture();
 input.downloadsInProgress=[4170];
 assert.ok(plan(input).rows.find(row=>row.code===4170).reasons.includes('downloadsInProgress'));
 delete input.downloadsInProgress;
 assert.equal(plan(input).review,0);
});

test('expired or future evidence cannot authorize a retirement',()=>{
 const f=fixture();assert.equal(rotate(f,f.asOf+901).review,0);assert.equal(rotate(f,f.asOf-1).review,0);
});
test('installed exception is released only with verified direct upgrade to active',()=>{
 const f=fixture(),old=f.packages.find(p=>p.code===4168),active=f.packages.find(p=>p.code===4176);
 f.installed.push(old.code);
 const row=()=>plan(f).rows.find(p=>p.code===old.code);
 assert.equal(row().live,'KEEP');
 f.verifiedUpgrades=[{from:old.code,fromSha256:old.sha256,to:active.code,toSha256:active.sha256,runId:1,validatedApis:[28,32,35,36]}];
 assert.equal(row().live,'REVIEW');
 f.downloadsInProgress.push(old.code);assert.equal(row().live,'KEEP');
});
