const test = require('node:test');
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const {transition, select} = require('../scripts/apk-push-stage.cjs');
const head = execFileSync('git',['rev-parse','HEAD'],{encoding:'utf8'}).trim();
const owner = 'marcelofgx-ctrl';
const ref = 'refs/heads/via-production-release';
const event = {after:head,before:'a'.repeat(40),ref,forced:false,created:false,deleted:false,
  repository:{id:1448189774,owner:{id:1}},sender:{id:1,login:owner}};
const compare = files=>({status:'ahead',merge_base_commit:{sha:event.before},files:files.map(filename=>({filename,status:'modified'}))});
test('code and documentation alone do not start a release',()=>{
  assert.deepEqual(transition(event,head,()=>compare(['docs/APK_OPERACION.md'])),{stage:'none'});
});
test('a release entry cannot authorize code in the same push',()=>{
  assert.throws(()=>transition(event,head,()=>compare(['releases/android/ledger.json','scripts/apk-publish.py'])));
});
test('force push, wrong actor, branch and ref are rejected',()=>{
  for(const patch of [{forced:true},{created:true},{deleted:true},{sender:{id:2,login:owner}},{ref:'refs/heads/main'},{after:'b'.repeat(40)}])
    assert.throws(()=>transition({...event,...patch},head,()=>compare([])));
});
test('contingency requires the owner, triggering owner, protected ref and numeric code',()=>{
  const env={GITHUB_REF:ref,GITHUB_REF_PROTECTED:'true',GITHUB_ACTOR:owner,GITHUB_TRIGGERING_ACTOR:owner,GITHUB_EVENT_NAME:'workflow_dispatch',MANUAL_CODE:'4182'};
  assert.equal(select('signed-record',env),'4182');
  for(const patch of [{GITHUB_REF_PROTECTED:'false'},{GITHUB_TRIGGERING_ACTOR:'other'},{MANUAL_CODE:'4182 shell'},{GITHUB_REF:'refs/heads/main'}])
    assert.throws(()=>select('signed-record',{...env,...patch}));
});
