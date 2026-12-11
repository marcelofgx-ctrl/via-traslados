'use strict';
// Read-only rotation proposal. Does not access production or delete anything.
// Inventory and references must be complete and independently verified.
const {packageInfo}=require('./apk-release-contract.cjs');
const references=['active','installed','offered','pending','candidate','requiredRecovery','workflowDependencies','pinned','downloadsInProgress'];
function rotation(input,now=Math.floor(Date.now()/1000)){
 if(!input||!Array.isArray(input.packages))throw Error('inventory required');
 const rows=input.packages.map(p=>({...p,...packageInfo(p),reasons:[]}));
 const byCode=new Map(),byName=new Map();
 for(const p of rows){if(byCode.has(p.code)||byName.has(p.name))throw Error('duplicate package identity');byCode.set(p.code,p);byName.set(p.name,p);}
 const ordinary=rows.filter(p=>!p.version.endsWith('-rollback')).sort((a,b)=>b.code-a.code);
 const generations=ordinary.slice(0,3);
 const recent=new Set(generations.map(p=>p.version));
 const missing=[];
 const add=(p,reason)=>{if(!p.reasons.includes(reason))p.reasons.push(reason);};
 for(const p of generations)add(p,'last-three-generations');
 // Retain exact recovery for the two transitions within the three-generation cycle.
 // Older recovery packages survive only if required by a verified operational reference.
 for(const current of generations.slice(0,2)){
  const index=generations.indexOf(current),previous=generations[index+1];
  if(!previous)continue;
  const expected=current.name.replace('.apk','-recovery'+(current.code+1)+'.apk');
  const recovery=byName.get(expected);
  if(!recovery||recovery.code!==current.code+1||recovery.version!==previous.version+'-rollback')missing.push('recovery:'+current.code);
  else add(recovery,'cycle-recovery');
 }
 let complete=input.complete===true&&Number.isSafeInteger(input.asOf)&&input.asOf>0&&input.asOf<=now&&now-input.asOf<=900&&references.every(k=>Array.isArray(input[k])&&input[k].every(n=>Number.isSafeInteger(n)&&n>0))&&input.active.length===1;
 for(const key of references)for(const code of (Array.isArray(input[key])?input[key]:[])){
  const p=byCode.get(code);
  if(!p){missing.push(key+':'+code);continue;}
  if(key==='installed'&&Array.isArray(input.verifiedUpgrades)){
   const target=byCode.get(input.active?.[0]);
   const proven=target&&target.code>code&&input.verifiedUpgrades.some(u=>
    u.from===code&&u.fromSha256===p.sha256&&u.to===target.code&&u.toSha256===target.sha256&&
    Number.isSafeInteger(u.runId)&&u.runId>0&&[28,32,35,36].every(api=>u.validatedApis?.includes(api)));
   if(proven)continue;
  }
  add(p,key);
 }
 const active=Array.isArray(input.active)?byCode.get(input.active[0]):null;
 if(active&&!active.version.endsWith('-rollback')){
  const recovery=byCode.get(active.code+1);
  if(recovery&&recovery.name===active.name.replace('.apk','-recovery'+(active.code+1)+'.apk')&&recovery.version.endsWith('-rollback'))add(recovery,'active-recovery');
  else missing.push('active-recovery:'+active.code);
 }
 if(active&&active.version.endsWith('-rollback')){
  const original=ordinary.find(p=>p.version===active.version.replace(/-rollback$/,''));
  if(original)add(original,'active-recovery-target');else missing.push('active-recovery-target');
 }
 complete=complete&&missing.length===0;
 for(const p of rows){
  if(!complete)add(p,'inventory-incomplete');
  if(p.historyPreserved!==true||!/^[a-f0-9]{40}$/.test(p.commit||''))add(p,'history-not-verified');
  if(!Number.isSafeInteger(p.builtAt)||p.builtAt<=0||p.builtAt>input.asOf)add(p,'invalid-build-time');
  if(p.protectUntil!==undefined&&(!Number.isSafeInteger(p.protectUntil)||p.protectUntil>input.asOf))add(p,'explicit-hold');
  // Exact binary recovery must be verified before a live package is withdrawn.
  if(p.exactArchiveVerified!==true)add(p,'archive-not-verified');
 }
 const bundles=new Map();
 for(const p of rows)if(p.archiveId!==undefined){
  if(typeof p.archiveId!=='string'||!p.archiveId.trim())throw Error('invalid archiveId');
  if(!bundles.has(p.archiveId))bundles.set(p.archiveId,[]);
  bundles.get(p.archiveId).push(p);
 }
 const result=rows.sort((a,b)=>b.code-a.code).map(p=>({
  code:p.code,version:p.version,bytes:p.bytes,live:p.reasons.length?'KEEP':'REVIEW',
  archive:p.archiveId&&bundles.get(p.archiveId).length===2&&bundles.get(p.archiveId).every(x=>!x.reasons.length&&x.exactArchiveVerified===true)?'REVIEW_AFTER_LIVE_RETIREMENT':'KEEP',
  reasons:p.reasons
 }));
 return {mode:'READ_ONLY',complete,generations:[...recent],missing,retained:result.filter(x=>x.live==='KEEP').length,review:result.filter(x=>x.live==='REVIEW').length,potentialBytes:result.filter(x=>x.live==='REVIEW').reduce((n,p)=>n+p.bytes,0),rows:result};
}
module.exports=rotation;
if(require.main===module){try{const fs=require('node:fs');if(process.argv.length!==3)throw Error('Usage: node scripts/apk-rotation-plan.cjs inventory.json');console.log(JSON.stringify(rotation(JSON.parse(fs.readFileSync(process.argv[2],'utf8'))),null,2));}catch(e){console.error(e.message);process.exitCode=1;}}
