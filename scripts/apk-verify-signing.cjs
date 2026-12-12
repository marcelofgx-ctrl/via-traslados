'use strict';
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const ledger = require('../releases/android/ledger.json');
const repo = 'marcelofgx-ctrl/via-traslados';
const repositoryId = 1448189774;

function get(path) {
  return JSON.parse(execFileSync('gh', ['api', 'repos/' + repo + '/' + path], {encoding:'utf8'}));
}
function run(id, sha, branch, workflow) {
  const value = get('actions/runs/' + id);
  assert.equal(value.repository.id, repositoryId);
  assert.equal(value.head_repository.id, repositoryId);
  assert.equal(value.status, 'completed');
  assert.equal(value.conclusion, 'success');
  assert.equal(value.head_sha, sha);
  assert.equal(value.head_branch, branch);
  assert.equal(value.path, '.github/workflows/' + workflow);
  const jobs = get('actions/runs/'+id+'/attempts/'+value.run_attempt+'/jobs?per_page=100');
  assert.equal(jobs.total_count,jobs.jobs.length);
  assert(jobs.jobs.every(job=>job.conclusion==='success'));
  return jobs.jobs.map(job=>job.name);
}
function verify(release) {
  const build = run(release.buildRun,release.buildWorkflow==='apk-build.yml' ? release.buildCommit : release.source,release.buildBranch,release.buildWorkflow);
  for(const api of [28,32,35,36]) assert(build.includes('alert-regression ('+api+')'));
  for(const code of [release.code,release.recoveryCode]) assert(build.some(name=>name.startsWith('build (')&&name.includes(', '+code+', ')));
  const signed = run(release.signingRun,release.signingCommit,'via-production-release',release.signingWorkflow);
  for(const name of ['sign','candidate-verified',...[28,32,35,36].map(api=>'validate ('+api+')')]) assert(signed.includes(name));
  const artifact=get('actions/artifacts/'+release.artifactId);
  assert.equal(artifact.name,release.artifactName);
  assert.equal(artifact.workflow_run.id,release.signingRun);
  assert.equal(artifact.workflow_run.head_sha,release.signingCommit);
  assert.equal(artifact.digest,'sha256:'+release.artifactDigest);
  assert.equal(artifact.expired,false);
  console.log('Verified GitHub build, signing jobs and encrypted artifact',release.code,release.recoveryCode,artifact.id);
}
const sealed=ledger.releases.filter(release=>release.signingRun);
const selected=process.argv[2]?sealed.filter(release=>String(release.code)===process.argv[2]):sealed.slice(-1);
assert.equal(selected.length,1,'No unique signed release record');
verify(selected[0]);
