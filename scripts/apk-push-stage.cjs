'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const { execFileSync } = require('node:child_process');
const classify = require('./apk-ledger-transition.cjs');

const ledger = 'releases/android/ledger.json';
const production = 'refs/heads/via-production-release';
const owner = 'marcelofgx-ctrl';
const git = (...args) => execFileSync('git', args, {encoding: 'utf8'});

function github(path) {
  return JSON.parse(execFileSync('gh', ['api','repos/'+owner+'/via-traslados/'+path], {encoding:'utf8',maxBuffer:8388608}));
}

function transition(event, sha, get = github) {
  assert.equal(event.ref, production);
  assert.equal(event.repository.id, 1448189774);
  assert.equal(event.sender.id, event.repository.owner.id);
  assert.equal(event.sender.login, owner);
  for (const field of ['forced', 'created', 'deleted']) assert.equal(event[field], false);
  assert.equal(event.after, sha);
  for (const id of [event.before, event.after]) assert.match(id, /^[0-9a-f]{40}$/);
  assert.equal(git('rev-parse', 'HEAD').trim(), sha);
  const comparison = get('compare/'+event.before+'...'+sha+'?per_page=1');
  assert.equal(comparison.status, 'ahead');
  assert.equal(comparison.merge_base_commit.sha, event.before);
  const files = comparison.files;
  assert(Array.isArray(files) && files.length < 300, 'Incomplete changed file inventory');
  if (!files.some(f => f.filename === ledger)) return {stage:'none'};
  assert.deepEqual(files.map(f => [f.filename,f.status]), [[ledger,'modified']], 'Approve release data independently of implementation changes');
  const previous = get('contents/'+ledger+'?ref='+event.before);
  assert.equal(previous.encoding, 'base64');
  return classify(JSON.parse(Buffer.from(previous.content,'base64')), JSON.parse(fs.readFileSync(ledger)));
}

function select(stage, env) {
  assert(['unsigned-record', 'signed-record'].includes(stage));
  assert.equal(env.GITHUB_REF, production);
  assert.equal(env.GITHUB_REF_PROTECTED, 'true');
  assert.equal(env.GITHUB_ACTOR, owner);
  assert.equal(env.GITHUB_TRIGGERING_ACTOR, owner);
  if (env.GITHUB_EVENT_NAME === 'workflow_dispatch') {
    assert.match(env.MANUAL_CODE, /^[1-9][0-9]{0,9}$/);
    return env.MANUAL_CODE;
  }
  assert.equal(env.GITHUB_EVENT_NAME, 'push');
  const change = transition(JSON.parse(fs.readFileSync(env.GITHUB_EVENT_PATH)), env.GITHUB_SHA);
  return change.stage === stage ? String(change.code) : '';
}

if (require.main === module) {
  const code = select(process.argv[2], process.env);
  fs.appendFileSync(process.env.GITHUB_OUTPUT, 'code=' + code + '\n');
  console.log(code ? 'Selected private release ' + code : 'No applicable release transition');
}

module.exports = {transition, select};
