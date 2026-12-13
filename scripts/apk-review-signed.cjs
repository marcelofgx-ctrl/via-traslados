'use strict';
// No secrets, job logs, binaries or writes. The two public hashes come from the
// same sign outputs supplied to all four successful Android validation jobs.
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const fs = require('node:fs');
const crypto = require('node:crypto');
const classify = require('./apk-ledger-transition.cjs');
const branch = 'via-production-release';
const path = 'releases/android/ledger.json';
const repo = 'marcelofgx-ctrl/via-traslados';
const gh = route => JSON.parse(execFileSync('gh',['api','repos/'+repo+'/'+route],{encoding:'utf8'}));
const encode = data => JSON.stringify(data,null,2)+'\n';

function blob(data) {
  const buf = Buffer.from(encode(data));
  return crypto.createHash('sha1').update('blob '+buf.length+'\0').update(buf).digest('hex');
}

function proposal(before, run, inventory, hashes) {
  const [previous, row] = before.releases.slice(-2);
  assert.equal(run.repository.id,1448189774);
  assert.equal(run.head_repository.id,run.repository.id);
  assert.equal(run.head_branch,branch);
  assert.equal(run.path,'.github/workflows/apk-sign.yml');
  assert(['push','workflow_dispatch'].includes(run.event));
  for (const actor of [run.actor,run.triggering_actor]) assert.equal(actor.id,run.repository.owner.id);
  assert.equal(inventory.total_count,inventory.artifacts.length);
  const name = 'via-v'+row.version.slice(2).replaceAll('.','')+'-and-recovery-encrypted';
  const matches = inventory.artifacts.filter(a=>a.name===name);
  assert.equal(matches.length,1);
  const a = matches[0];
  assert.equal(a.expired,false);
  assert(a.size_in_bytes>0);
  assert.match(a.digest,/^sha256:[0-9a-f]{64}$/);
  assert.equal(a.workflow_run.id,run.id);
  assert.equal(a.workflow_run.head_sha,run.head_sha);
  assert.equal(a.workflow_run.head_branch,branch);
  const after=structuredClone(before);
  Object.assign(after.releases.at(-1),{
    signingRun:run.id, signingCommit:run.head_sha, signingWorkflow:'apk-sign.yml',
    artifactId:a.id, artifactName:name, artifactDigest:a.digest.slice(7),
    sha256:hashes.sha256, recoverySha256:hashes.recoverySha256,
    testedPreviousCode:previous.code, testedPreviousSha256:previous.sha256
  });
  assert.equal(classify(before,after).stage,'signed-record');
  return after;
}

function review(env, get=gh, live=JSON.parse(fs.readFileSync(path))) {
  const current=live.releases.at(-1);
  const replay=!env.REVIEW_CODE;
  if (replay && !current.signingRun) return {mode:'NO_TRANSITION'};
  const id=replay ? current.signingRun : Number(env.GITHUB_RUN_ID);
  assert(Number.isSafeInteger(id) && id>0);
  const run=get('actions/runs/'+id);
  assert.equal(run.id,id);
  assert.match(run.head_sha,/^[0-9a-f]{40}$/);
  if (replay) {
    assert.equal(run.status,'completed');
    assert.equal(run.conclusion,'success');
  } else {
    assert.equal(String(current.code),env.REVIEW_CODE);
    assert.equal(run.head_sha,env.GITHUB_SHA);
    assert.equal(run.status,'in_progress');
    assert.equal(String(run.run_attempt),env.GITHUB_RUN_ATTEMPT);
  }
  const snapshot=get('contents/'+path+'?ref='+run.head_sha);
  assert.equal(snapshot.encoding,'base64');
  const before=JSON.parse(Buffer.from(snapshot.content,'base64'));
  if (!replay) assert.deepEqual(before,live);
  const inventory=get('actions/runs/'+id+'/artifacts?per_page=100');
  const after=proposal(before,run,inventory,replay ? current :
    {sha256:env.CANDIDATE_SHA,recoverySha256:env.RECOVERY_SHA});
  if (replay) {
    assert.deepEqual(after,live);
    return {mode:'REPLAY_MATCH',stage:'signed-record',signature:id,code:current.code,signedLedgerBlob:blob(after)};
  }
  const ref=get('branches/'+branch);
  assert.equal(ref.protected,true);
  assert.equal(ref.commit.sha,env.GITHUB_SHA,'Control branch changed during signing');
  return {mode:'REVIEW_ONLY',stage:'signed-record',base:env.GITHUB_SHA,baseBlob:snapshot.sha,
          expectedBlob:blob(after),release:after.releases.at(-1)};
}

if (require.main===module) {
  const result=review(process.env);
  console.log('APK_EVIDENCE '+JSON.stringify(result));
  if(process.env.GITHUB_STEP_SUMMARY)fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY,
    '### Revisión de firma\n\n    '+JSON.stringify(result,null,2).replaceAll('\n','\n    ')+'\n');
}
module.exports={proposal,blob,review};
