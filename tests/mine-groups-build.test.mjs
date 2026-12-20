import {test} from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {cpSync, mkdtempSync, readFileSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join, resolve} from 'node:path';
import {createHash} from 'node:crypto';

const fixture = process.env.VIA_WEB_SNAPSHOT;
const script = resolve('scripts/via-mine-groups-build.py');
const hash = data => createHash('sha256').update(data).digest('hex');
const run = (source, output) => spawnSync('python3',[script,source,output],{encoding:'utf8'});

test('QA build preserves the reviewed inventory and rejects tampering', {skip:!fixture}, () => {
 const temp = mkdtempSync(join(tmpdir(),'via-mine-build-'));
 try {
  const output = join(temp,'candidate');
  const manifest = JSON.parse(readFileSync(join(fixture,'manifest.json')));
  assert.equal(Object.keys(manifest.assetHashes).length,99);
  assert.equal(run(fixture,output).status,0);
  assert.equal(run(fixture,output).status,0);
  for(const [name,expected] of Object.entries(manifest.assetHashes))
   assert.equal(hash(readFileSync(join(output,name))),expected,name);
  const page = readFileSync(join(output,'mis-reservas-agrupadas-qa.html'),'utf8');
  assert.match(page,/via123-app-groups-qa\.js/);
  assert.match(page,/mine-guest-v2918\.js/);
  assert.match(readFileSync(join(output,'via123-app-groups-qa.js'),'utf8'),/mineGroups\.render/);
  writeFileSync(join(output,'via-mine-groups.js'),'tampered');
  assert.notEqual(run(fixture,output).status,0);
  const bad = join(temp,'bad');
  cpSync(fixture,bad,{recursive:true});
  writeFileSync(join(bad,'assets','mis-reservas.html'),'tampered');
  assert.notEqual(run(bad,join(temp,'bad-output')).status,0);
  assert.notEqual(run(fixture,join(fixture,'nested')).status,0);
 } finally { rmSync(temp,{recursive:true,force:true}); }
});
