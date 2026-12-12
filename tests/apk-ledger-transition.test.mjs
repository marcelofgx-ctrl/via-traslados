import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import classify from '../scripts/apk-ledger-transition.cjs';

const history=JSON.parse(readFileSync(new URL('../releases/android/ledger.json',import.meta.url),'utf8'));
const copy=structuredClone;
const signed=copy(history);
const unsigned=copy(signed);
for(const k of ['signingRun','signingCommit','signingWorkflow','artifactId','artifactName','artifactDigest','sha256','recoverySha256','testedPreviousCode','testedPreviousSha256'])delete unsigned.releases.at(-1)[k];
const previous=copy(unsigned);previous.releases.pop();

test('classify known successful 4182 build and signing records independently',()=>{
 assert.equal(classify(signed,copy(signed)).stage,'none');
 assert.deepEqual(classify(previous,unsigned),{stage:'unsigned-record',code:4182,recoveryCode:4183});
 assert.deepEqual(classify(unsigned,signed),{stage:'signed-record',code:4182,recoveryCode:4183});
});

test('reject changed history, reused codes, general channel, wrong rollback, absent hashes and extra keys',()=>{
 for(const mutate of [
   x=>x.releases[0].sha256='a'.repeat(64),
   x=>x.releases.at(-1).code=4180,
   x=>x.releases.at(-1).channel='general',
   x=>x.releases.at(-1).recoverySource='a'.repeat(40),
   x=>delete x.releases.at(-1).unsignedCandidate.apkSha256,
   x=>x.releases.at(-1).unreviewed=true,
   x=>x.lastHistoricalCode++
 ]){const x=copy(unsigned);mutate(x);assert.throws(()=>classify(previous,x))}
 assert.throws(()=>classify(previous,signed));
});

test('reject a signing record that alters approved source, predecessor, artifact or code',()=>{
 for(const mutate of [
   x=>x.releases.at(-1).unsignedCandidate.id++,
   x=>x.releases.at(-1).testedPreviousCode=4178,
   x=>x.releases.at(-1).testedPreviousSha256='a'.repeat(64),
   x=>x.releases.at(-1).artifactName='wrong',
   x=>x.releases.at(-1).signingWorkflow='unreviewed.yml',
   x=>delete x.releases.at(-1).recoverySha256
 ]){const x=copy(signed);mutate(x);assert.throws(()=>classify(unsigned,x))}
 assert.throws(()=>classify(signed,unsigned));
});
