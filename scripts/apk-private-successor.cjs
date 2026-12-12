'use strict';
const assert=require('node:assert/strict');
const sha=/^[a-f0-9]{64}$/;
const origin='https://via-traslados-apk-v129.marcelof-gx.workers.dev/';
const ordinary=/^0\.(\d+)\.(\d+)\.(\d+)$/;
const apkName=v=>'via-traslados-conductor-v'+v.slice(2).replace(/\./g,'')+'.apk';
const valid=r=>r&&Number.isSafeInteger(r.code)&&r.code>0&&sha.test(r.sha256||'')&&ordinary.test(r.version||'');
const equal=(a,b)=>valid(a)&&valid(b)&&a.code===b.code&&a.sha256===b.sha256&&a.version===b.version;
const predecessor=(r)=>({code:r.testedPreviousCode,sha256:r.testedPreviousSha256,version:r.recoveryVersion.replace(/-rollback$/,'')});
function policy({rows,code,general,offer,previous,mode='candidate'}){
 assert(valid(general),'Invalid general release');
 const find=c=>{const a=rows.filter(r=>r.code===c&&r.channel==='founder'&&Number.isSafeInteger(r.signingRun)&&r.signingRun>0);assert.equal(a.length,1,'Missing unique signed ledger entry');return a[0]};
 const r=find(code);
 assert(valid(r)&&general.code<r.code&&r.recoveryCode===r.code+1&&sha.test(r.recoverySha256),'Invalid signed successor');
 const p=predecessor(r);
 assert(valid(p)&&p.code<r.code&&r.recoveryVersion===p.version+'-rollback','Invalid tested predecessor');
 // General may be older than the private predecessor. Pin it through the signed
 // historical chain, checking each exact version, digest and recovery source.
 let child=r, parent=p;
 while(!equal(parent,general)){
   assert(parent.code>general.code,'General release differs from signed ancestry');
   const entry=find(parent.code);
   assert(equal(entry,parent)&&entry.source===child.recoverySource,'Signed ancestry differs');
   child=entry;parent=predecessor(child);
   assert(valid(parent)&&parent.code<child.code,'Invalid predecessor chain');
 }
 if(!equal(p,general)){
   assert(equal(previous,p)&&previous.url===origin+apkName(p.version),'Private predecessor catalog differs');
   assert(Number.isSafeInteger(previous.bytes)&&previous.bytes>0,'Invalid predecessor size');
 }
 const sameBaseline=offer&&offer.channel==='founder'&&offer.activeCode===general.code&&offer.activeSha256===general.sha256;
 const previousSelected=sameBaseline&&offer.code===p.code&&offer.sha256===p.sha256&&Array.isArray(offer.from)&&offer.from.includes(p.code);
 const candidateSelected=sameBaseline&&offer.code===r.code&&offer.sha256===r.sha256&&Array.isArray(offer.from)&&offer.from.includes(p.code)&&offer.from.includes(r.code);
 const recoverySelected=sameBaseline&&offer.code===r.recoveryCode&&offer.sha256===r.recoverySha256&&Array.isArray(offer.from)&&offer.from.includes(r.code)&&offer.from.includes(r.recoveryCode);
 if(mode==='recovery')assert(candidateSelected||recoverySelected,'Selector belongs to a different release');
 else {
   assert(mode==='candidate','Invalid publication mode');
   // A different currently offered private package is not a tested source.
   if(!equal(p,general))assert(previousSelected||candidateSelected,'Private offer differs from tested predecessor');
 }
 // Never offer a direct upgrade from an untested general version.
 return {from:[p.code],privatePredecessor:equal(p,general)?null:{...p,name:apkName(p.version),bytes:previous.bytes}};
}
module.exports=policy;
