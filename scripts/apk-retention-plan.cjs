'use strict';
// Read-only planning: never deletes APKs, modifies catalogs, or accesses credentials.
// Inventory must be an independently verified snapshot. Times are Unix seconds.
function plan(input){
  if(!input || !Array.isArray(input.packages))throw new Error("packages inventory required");
  const required=["active","previousStable","productionRecovery","candidate","candidateRecovery","installed","offered","pending","referenced","workflowDependencies","pinned"];
  const complete=input.complete===true && required.every(k=>Array.isArray(input[k])&&input[k].every(n=>Number.isSafeInteger(n)&&n>0)) && input.active?.length===1 && input.previousStable?.length>=1 && input.productionRecovery?.length>=1;
  const protectedCodes=new Map();
  for(const k of required)for(const c of (Array.isArray(input[k])?input[k]:[])){
    if(!protectedCodes.has(c))protectedCodes.set(c,[]);
    protectedCodes.get(c).push(k);
  }
  const seen=new Set();
  for(const p of input.packages){if(!Number.isSafeInteger(p.code)||p.code<=0||seen.has(p.code))throw new Error("invalid or duplicate versionCode");seen.add(p.code)}
  const missing=[...protectedCodes.keys()].filter(c=>!seen.has(c));
  const now=Number(input.asOf);
  const ready=complete&&missing.length===0&&Number.isFinite(now);
  const rows=input.packages.map(p=>{
    const reasons=[...(protectedCodes.get(p.code)||[])];
    if(!ready)reasons.push("inventory-incomplete");
    if(!Number.isFinite(p.builtAt)||now-p.builtAt<7*86400)reasons.push("retention-window");
    if(!Number.isSafeInteger(p.bytes)||p.bytes<=0||!(/^[a-f0-9]{64}$/i.test(p.sha256||""))||!(/^[a-f0-9]{40}$/i.test(p.commit||"")))reasons.push("metadata-unverified");
    if(p.historyPreserved!==true)reasons.push("history-not-preserved");
    if(p.exactArchiveVerified!==true)reasons.push("exact-archive-not-verified");
    return {code:p.code,version:p.version||null,bytes:Number.isSafeInteger(p.bytes)&&p.bytes>0?p.bytes:0,status:reasons.length?"KEEP":"REVIEW",reasons};
  }).sort((a,b)=>b.code-a.code);
  return {mode:"READ_ONLY",inventoryComplete:ready,missingProtectedCodes:missing,retained:rows.filter(r=>r.status==="KEEP").length,review:rows.filter(r=>r.status==="REVIEW").length,potentialBytes:rows.filter(r=>r.status==="REVIEW").reduce((s,r)=>s+r.bytes,0),rows};
}
module.exports=plan;
if(require.main===module){const fs=require('node:fs');if(process.argv.length!==3){console.error('Usage: node scripts/apk-retention-plan.cjs inventory.json');process.exit(2)}try{console.log(JSON.stringify(plan(JSON.parse(fs.readFileSync(process.argv[2],'utf8'))),null,2))}catch(e){console.error(e.message);process.exitCode=1}}
