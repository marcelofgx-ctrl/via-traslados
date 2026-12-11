'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');

function buildPlan(ledger, requestedCode) {
  assert(Number.isSafeInteger(ledger.lastHistoricalCode) && ledger.lastHistoricalCode > 0, 'Missing historical code floor');
  assert(Array.isArray(ledger.releases) && ledger.releases.length, 'Missing release ledger');
  let floor = ledger.lastHistoricalCode;
  let previous;
  const names = new Set();
  for (const release of ledger.releases) {
    assert(release.channel === 'founder', 'Unknown channel');
    assert(Number.isSafeInteger(release.code) && release.code > floor, 'Reused or unordered versionCode');
    assert(release.recoveryCode === release.code + 1 && release.recoveryCode <= 2100000000, 'Invalid recovery code');
    const version = /^0\.([1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/.exec(release.version);
    assert(version && /^0\.\d+\.\d+\.\d+-rollback$/.test(release.recoveryVersion), 'Invalid versionName');
    assert([release.source, release.recoverySource].every(ref => typeof ref === 'string' && /^[a-f0-9]{40}$/.test(ref)), 'Invalid source commit');
    if (previous) {
      assert(release.recoveryVersion === previous.version + '-rollback', 'Incorrect recovery version');
      assert(release.recoverySource === previous.source, 'Incorrect recovery source');
    }
    const name = 'v' + version.slice(1).join('');
    assert(!names.has(name), 'Reused APK filename');
    names.add(name);
    previous = release;
    floor = release.recoveryCode;
  }
  const release = ledger.releases.at(-1);
  assert(Number(requestedCode) === release.code, 'Only the current reservation can build');
  assert(!['buildRun','signingRun','artifactId','sha256','recoverySha256'].some(key => Object.hasOwn(release,key)), 'A build or signature already exists for this reservation');
  const name = 'v' + release.version.slice(2).replaceAll('.', '');
  return {include:[
    {name, code:release.code, version:release.version, source:release.source},
    {name:name+'-recovery'+release.recoveryCode, code:release.recoveryCode, version:release.recoveryVersion, source:release.recoverySource}
  ]};
}

module.exports = buildPlan;
if (require.main === module) {
  console.log(JSON.stringify(buildPlan(JSON.parse(fs.readFileSync('releases/android/ledger.json','utf8')),process.argv[2])));
}
