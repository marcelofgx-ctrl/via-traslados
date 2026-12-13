'use strict';
// Read only the local merge tree and its exact base. No credentials, API calls or deployment.
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const classify = require('./apk-ledger-transition.cjs');
const path = 'releases/android/ledger.json';

function check(base, git = (...args) => execFileSync('git', args, {encoding:'utf8'})) {
  assert.match(base, /^[a-f0-9]{40}$/);
  assert.equal(git('rev-parse', 'HEAD^1').trim(), base, 'Unexpected PR base');
  const files = git('diff', '--no-renames', '--name-only', '-z', base, 'HEAD').split('\0').filter(Boolean);
  if (!files.includes(path)) return {stage:'none'};
  assert.deepEqual(files, [path], 'Approve release data separately from implementation changes');
  const before = JSON.parse(git('show', base+':'+path));
  const raw = git('show', 'HEAD:'+path);
  const after = JSON.parse(raw);
  assert.equal(raw, JSON.stringify(after,null,2)+'\n', 'Use the canonical ledger encoding');
  const transition = classify(before,after);
  assert.notEqual(transition.stage,'none','Expected one release transition');
  return {...transition, base, proposedBlob:git('rev-parse','HEAD:'+path).trim()};
}

if (require.main === module) console.log('APK_PR_CHECK', JSON.stringify(check(process.env.APK_BASE_SHA)));
module.exports = check;
