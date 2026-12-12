'use strict';
// Read-only classification of a proposed ledger change. This is NOT an authorization,
// GitHub event validator, signing or deployment entry point.
const assert=require('node:assert/strict');
const {isDeepStrictEqual:same}=require('node:util');
const hex=(n,x)=>typeof x==='string'&&new RegExp('^[a-f0-9]{'+n+'}$').test(x);
const positive=x=>Number.isSafeInteger(x)&&x>0;
const version=x=>typeof x==='string'&&/^0\.\d+\.\d+\.\d+$/.test(x);
const approvalKeys=['buildRun','buildBranch','buildCommit','approvedBuildWorkflowBlob','approvedBuildEvent','approvedBuildAttempt','approvedBuildLedgerBlob','buildWorkflow','unsignedCandidate','unsignedRecovery'];
const sealedKeys=['signingRun','signingCommit','signingWorkflow','artifactId','artifactName','artifactDigest','sha256','recoverySha256','testedPreviousCode','testedPreviousSha256'];
const fields=['code','version','source','recoveryCode','recoveryVersion','recoverySource','channel',...approvalKeys];
const validArchive=a=>a&&positive(a.id)&&hex(64,a.archiveSha256)&&hex(64,a.apkSha256);
function approved(r,p){
 assert(positive(r.code)&&r.code>p.recoveryCode&&r.recoveryCode===r.code+1&&r.channel==='founder','Invalid private pair');
 assert(version(r.version)&&r.version!==p.version&&hex(40,r.source)&&r.recoverySource===p.source&&r.recoveryVersion===p.version+'-rollback','Invalid recovery predecessor');
 assert(positive(r.buildRun)&&hex(40,r.buildCommit)&&hex(40,r.approvedBuildWorkflowBlob)&&hex(40,r.approvedBuildLedgerBlob),'Incomplete build evidence');
 assert(r.buildWorkflow==='apk-build.yml'&&r.approvedBuildEvent==='push'&&positive(r.approvedBuildAttempt)&&r.buildBranch.startsWith('via-v'+r.version.slice(2).replaceAll('.','')+'-'),'Unexpected build event');
 assert(validArchive(r.unsignedCandidate)&&validArchive(r.unsignedRecovery)&&r.unsignedCandidate.id!==r.unsignedRecovery.id,'Invalid archive metadata');
}
function classify(before,after){
 assert(before&&after&&Array.isArray(before.releases)&&before.releases.length>0&&Array.isArray(after.releases),'Invalid ledgers');
 assert(same({...before,releases:[]},{...after,releases:[]}),'Ledger header changed');
 if(same(before,after))return {stage:'none'};
 const old=before.releases,next=after.releases;
 if(next.length===old.length+1){
   assert(same(old,next.slice(0,-1)),'Historical release changed');
   const p=old.at(-1),r=next.at(-1);
   assert(positive(p.signingRun)&&hex(64,p.sha256),'Previous release is not sealed');
   approved(r,p);
   assert(Object.keys(r).length===fields.length&&fields.every(k=>Object.hasOwn(r,k)),'Unexpected pending fields');
   return {stage:'unsigned-record',code:r.code,recoveryCode:r.recoveryCode};
 }
 assert(next.length===old.length&&old.length>=2&&same(old.slice(0,-1),next.slice(0,-1)),'Historical release changed');
 const p=old.at(-2),r=old.at(-1),s=next.at(-1);
 approved(r,p);
 assert(Object.keys(r).length===fields.length&&fields.every(k=>Object.hasOwn(r,k)),'Old entry is not an approved unsigned record');
 assert(Object.keys(s).length===fields.length+sealedKeys.length&&fields.every(k=>same(r[k],s[k]))&&sealedKeys.every(k=>Object.hasOwn(s,k)),'Unsigned approval changed');
 assert(positive(s.signingRun)&&hex(40,s.signingCommit)&&s.signingWorkflow==='apk-sign.yml'&&positive(s.artifactId)&&s.artifactName==='via-v'+s.version.slice(2).replaceAll('.','')+'-and-recovery-encrypted'&&hex(64,s.artifactDigest),'Incomplete signing evidence');
 assert(hex(64,s.sha256)&&hex(64,s.recoverySha256)&&new Set([s.sha256,s.recoverySha256,p.sha256]).size===3&&s.testedPreviousCode===p.code&&s.testedPreviousSha256===p.sha256,'Signed pair or tested predecessor differs');
 return {stage:'signed-record',code:s.code,recoveryCode:s.recoveryCode};
}
module.exports=classify;
