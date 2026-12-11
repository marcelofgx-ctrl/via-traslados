'use strict';
// Pure release metadata checks. No deployment, credentials, network, or catalog writes.
const assert=require('node:assert/strict');
const sha=/^[a-f0-9]{64}$/;
const file=/^via-traslados-conductor-v([0-9]+)(?:-recovery([0-9]+))?\.apk$/;
const semver=/^0\.(\d+)\.(\d+)\.(\d+)(-rollback)?$/;
function packageInfo(p){
 assert(p&&Number.isSafeInteger(p.code)&&p.code>0,'invalid versionCode');
 const m=file.exec(p.name||''),v=semver.exec(p.version||'');
 assert(m&&v&&sha.test(p.sha256||''),'invalid package metadata');
 assert(!m[2]||Number(m[2])===p.code,'recovery filename/code mismatch');
 assert(Boolean(m[2])===Boolean(v[4]),'recovery version mismatch');
 if(!m[2])assert(m[1]===v.slice(1,4).join(''),'filename/version mismatch');
 assert(Number.isSafeInteger(p.bytes)&&p.bytes>0,'invalid APK size');
 return {name:p.name,code:p.code,version:p.version,sha256:p.sha256,bytes:p.bytes,private:Number(m[1])>=139};
}
function inspectRelease(input){
 assert(input&&Array.isArray(input.inventory),'verified inventory required');
 const {candidate,recovery,previous,signing}=input;
 const c=packageInfo(candidate),r=packageInfo(recovery),p=packageInfo(previous);
 assert(c.private&&r.private,'new APKs must be private');
 assert(!c.version.endsWith('-rollback')&&!p.version.endsWith('-rollback'),'ordinary release expected');
 assert(r.version===p.version+'-rollback','rollback does not restore predecessor version');
 assert(r.name===c.name.replace('.apk','-recovery'+r.code+'.apk'),'rollback filename mismatch');
 assert(p.code<c.code&&r.code===c.code+1,'non-monotonic release pair');
 assert(c.sha256!==r.sha256&&c.sha256!==p.sha256,'unexpected identical APK hash');
 assert(signing&&Number.isSafeInteger(signing.runId)&&signing.runId>0&&/^[a-f0-9]{40}$/.test(signing.sourceCommit||''),'signing provenance missing');
 assert(signing.conclusion==='success','signing run incomplete');
 const jobs=signing.jobs||{};
 for(const n of ['candidate-verified','sign','validate (28)','validate (32)','validate (35)','validate (36)'])assert(jobs[n]==='success','missing successful check: '+n);
 const byName=new Map(),codes=new Set();
 for(const raw of input.inventory){
  const item=packageInfo(raw);
  assert(!byName.has(item.name)&&!codes.has(item.code),'duplicate package identity');
  assert(raw.private===item.private,'privacy classification mismatch: '+item.name);
  byName.set(item.name,item);codes.add(item.code);
 }
 const old=byName.get(p.name);
 assert(old&&old.code===p.code&&old.sha256===p.sha256&&old.version===p.version&&old.bytes===p.bytes,'predecessor missing or changed');
 assert(!codes.has(c.code)&&!codes.has(r.code)&&!byName.has(c.name)&&!byName.has(r.name),'release identity already in inventory');
 assert([...codes].every(code=>code<c.code),'candidate must exceed all retained version codes');
 return {mode:'READ_ONLY',candidate:c,recovery:r,previous:p,signingRun:signing.runId,existingCount:byName.size,proposedCount:byName.size+2,protectedCount:[...byName.values(),c,r].filter(x=>x.private).length,proposedInventory:[...byName.values(),c,r]};
}
module.exports={packageInfo,inspectRelease};
