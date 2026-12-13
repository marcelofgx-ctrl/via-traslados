// Replay the protected ledger without signing or publishing.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import checkPR from '../scripts/apk-check-pr.cjs';
import classify from '../scripts/apk-ledger-transition.cjs';

const signature = ['signingRun','signingCommit','signingWorkflow','artifactId','artifactName',
  'artifactDigest','sha256','recoverySha256','testedPreviousCode','testedPreviousSha256'];
const ledger = JSON.parse(readFileSync(new URL('../releases/android/ledger.json', import.meta.url)));
const rows = ledger.releases.filter(r => r.signingRun);
const filename = r => 'via-traslados-conductor-v' + r.version.slice(2).replaceAll('.', '') + '.apk';

test('replay every approval after the initial migration and allow only a pending tail', () => {
  const names = new Set();
  const ids = new Set();
  let before = {...ledger, releases:ledger.releases.slice(0,1)};
  for (const [i, r] of ledger.releases.entries()) {
    assert(!names.has(filename(r)), 'Duplicate APK filename');
    names.add(filename(r));
    if (r.signingRun) {
      assert(!ids.has(r.artifactId), 'Duplicate signed artifact');
      ids.add(r.artifactId);
    } else {
      assert.equal(i, ledger.releases.length-1);
    }
    if (i===0) continue; // historical compiler
    const reservation = {...r};
    if (r.signingRun) for (const key of signature) delete reservation[key];
    const pending = {...ledger, releases:[...before.releases, reservation]};
    assert.equal(classify(before,pending).stage, 'unsigned-record');
    before = {...ledger, releases:ledger.releases.slice(0,i+1)};
    if (r.signingRun) assert.equal(classify(pending,before).stage, 'signed-record');
  }
  assert.deepEqual(before, ledger);
});

test('pre-merge check binds one canonical transition to the exact base and proposed blob', () => {
  const current=rows.at(-1);
  const base='b'.repeat(40), blob='c'.repeat(40), path='releases/android/ledger.json';
  const data = {...ledger,releases:rows};
  const pending = structuredClone(data);
  for (const field of signature) delete pending.releases.at(-1)[field];
  const encode = v => JSON.stringify(v,null,2)+'\n';
  const previous = {...ledger,releases:rows.slice(0,-1)};
  function check({before=pending,raw=encode(data),files=[path],parent=base}={}) {
    return checkPR(base,(command,...args) => {
      if (command==='diff') return files.join('\0')+'\0';
      if (command==='rev-parse') return args[0]==='HEAD^1'?parent:blob;
      assert.equal(command,'show');
      return args[0]===base+':'+path ? encode(before) : raw;
    });
  }
  assert.equal(check({before:previous,raw:encode(pending)}).stage,'unsigned-record');
  assert.deepEqual(check(),{stage:'signed-record',code:current.code,recoveryCode:current.recoveryCode,base,proposedBlob:blob});
  assert.equal(check({files:['docs/APK_OPERACION.md']}).stage,'none');
  for (const change of [{parent:blob},{files:[path,'scripts/apk-publish.py']},{before:previous},
                        {raw:encode(pending)},{raw:encode(data)+' '},{raw:encode(previous)}]) {
    assert.throws(()=>check(change));
  }
});
