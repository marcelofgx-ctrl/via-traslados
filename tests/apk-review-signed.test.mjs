import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {blob,review} from '../scripts/apk-review-signed.cjs';

const ledger=JSON.parse(readFileSync(new URL('../releases/android/ledger.json',import.meta.url)));
const sealed={...ledger,releases:ledger.releases.filter(r=>r.signingRun)};
const row=sealed.releases.at(-1);
const pending=structuredClone(sealed);
for(const k of ['signingRun','signingCommit','signingWorkflow','artifactId','artifactName','artifactDigest',
  'sha256','recoverySha256','testedPreviousCode','testedPreviousSha256'])delete pending.releases.at(-1)[k];
const branch='via-production-release';
const env={GITHUB_RUN_ID:String(row.signingRun),GITHUB_RUN_ATTEMPT:'1',GITHUB_SHA:row.signingCommit,
  REVIEW_CODE:String(row.code),CANDIDATE_SHA:row.sha256,RECOVERY_SHA:row.recoverySha256};
function fixture({finished=false,expired=false,head=row.signingCommit,actor=1,inventorySize=1}={}) {
  const repo={id:1448189774,owner:{id:1}};
  const run={id:row.signingRun,head_sha:row.signingCommit,head_branch:branch,run_attempt:1,
    repository:repo,head_repository:repo,actor:{id:1},triggering_actor:{id:actor},event:'push',
    path:'.github/workflows/apk-sign.yml',status:finished?'completed':'in_progress',conclusion:finished?'success':null};
  const pair={name:row.artifactName,id:row.artifactId,digest:'sha256:'+row.artifactDigest,
    expired,size_in_bytes:1000,workflow_run:run};
  const routes=new Map([
    ['actions/runs/'+run.id,run],
    ['contents/releases/android/ledger.json?ref='+run.head_sha,
      {encoding:'base64',sha:blob(pending),content:Buffer.from(JSON.stringify(pending)).toString('base64')}],
    ['actions/runs/'+run.id+'/artifacts?per_page=100',{total_count:inventorySize,artifacts:[pair]}],
    ['branches/'+branch,{protected:true,commit:{sha:head}}]
  ]);
  return path=>{assert(routes.has(path));return routes.get(path)};
}

test('validated outputs restore the approved row and exact sealed Git blob',()=>{
  const result=review(env,fixture(),pending);
  assert.deepEqual(result.release,row);
  assert.equal(result.expectedBlob,blob(sealed));
  assert.equal(result.baseBlob,blob(pending));
  assert.equal(result.mode,'REVIEW_ONLY');
  const replay=review({},fixture({finished:true}),sealed);
  assert.equal(replay.mode,'REPLAY_MATCH');
  assert.equal(replay.signedLedgerBlob,result.expectedBlob);
  assert.equal(replay.release,undefined);
  assert.equal(review({},fixture(),pending).mode,'NO_TRANSITION');
});
test('wrong ref, identity, incomplete or expired inventory and missing or identical hashes fail closed',()=>{
  for(const change of [{head:'0'.repeat(40)},{actor:2},{expired:true},{inventorySize:2},{finished:true}])
    assert.throws(()=>review(env,fixture(change),pending));
  for(const change of [{RECOVERY_SHA:''},{REVIEW_CODE:'1'},{CANDIDATE_SHA:env.RECOVERY_SHA},{GITHUB_RUN_ATTEMPT:'2'}])
    assert.throws(()=>review({...env,...change},fixture(),pending));
});
