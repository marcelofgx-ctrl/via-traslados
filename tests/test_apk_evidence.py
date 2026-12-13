import contextlib
import copy
import io
import json
from pathlib import Path
import runpy
import subprocess
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
mod = runpy.run_path(str(ROOT/'scripts/apk-evidence.py'))['main'].__globals__
data = json.loads((ROOT/'releases/android/ledger.json').read_text())
signed = data['releases'][-1]
fields = ('signingRun','signingCommit','signingWorkflow','artifactId','artifactName','artifactDigest',
          'sha256','recoverySha256','testedPreviousCode','testedPreviousSha256')
pending = {k:v for k,v in signed.items() if k not in fields}
tag = 'v'+signed['version'][2:].replace('.','')
lines = ('2026-10-10T00:00:00.100Z via-traslados-conductor-'+tag+'.apk '+signed['sha256']+'\r\n'
         'via-traslados-conductor-'+tag+'-recovery'+str(signed['recoveryCode'])+'.apk '+signed['recoverySha256']+'\n')


class Evidence(unittest.TestCase):
    def test_unique_exact_digests(self):
        extract = mod['signed_hashes']
        self.assertEqual(extract(lines,tag,signed['recoveryCode'])['sha256'],signed['sha256'])
        for bad in (lines+lines,lines.replace(tag,tag+'0'),lines.replace('.apk ','.apk  '),'echo '+lines):
            with self.assertRaises(ValueError):
                extract(bad,tag,signed['recoveryCode'])

    def test_no_proposal_on_noop(self):
        for path, jobs in [(mod['BUILD'],{'plan':{'conclusion':'success'}}),
                           (mod['SIGN'],{'sign':{'conclusion':'skipped'}})]:
            with patch.dict(mod,jobs_for=lambda run:jobs):
                self.assertIsNone(mod['propose'](data,dict(path=path)))

    def test_exact_git_blob(self):
        expected = subprocess.check_output(['git','hash-object','releases/android/ledger.json'],cwd=ROOT,text=True)
        self.assertEqual(mod['blob_sha'](data),expected.strip())

    def test_reject_fork_other_actor_wrong_ref_and_failure(self):
        repo = dict(id=1448189774,owner=dict(id=1))
        good = dict(repository=repo,head_repository=repo,id=5,path=mod['SIGN'],head_branch=mod['CONTROL'],
                    status='completed',conclusion='success',actor=dict(id=1),triggering_actor=dict(id=1),event='push')
        for changes in (dict(head_repository=dict(id=2)),dict(triggering_actor=dict(id=2)),
                        dict(head_branch='main'),dict(conclusion='failure'),dict(event='pull_request')):
            with patch.dict(mod,gh=lambda path:dict(good,**changes)), self.assertRaises(ValueError):
                mod['completed'](5)

    def test_proposals_and_replay(self):
        history = dict(data,releases=data['releases'][:-1])
        unsigned = dict(history,releases=history['releases']+[pending])
        branch = mod['CONTROL']
        def completed(n):
            return dict(id=n,head_branch=branch,path=mod['BUILD'] if n==signed['buildRun'] else mod['SIGN'],
                        head_sha=signed['signingCommit'],run_attempt=1)
        jobs = {name:dict(id=1,conclusion='success') for name in
                ['sign','candidate-verified','release-stage',*(f'validate ({a})' for a in mod['APIS'])]}
        artifact = dict(name=signed['artifactName'],id=signed['artifactId'],digest='sha256:'+signed['artifactDigest'],
                        expired=False,size_in_bytes=1,workflow_run=completed(signed['signingRun']))
        def artifacts(path):
            return dict(total_count=1,artifacts=[artifact])
        def ledger(ref):
            return (unsigned if ref==signed['signingCommit'] else data, 'a'*40)
        def inventory(run):
            return jobs if run['path']==mod['SIGN'] else {'build (x)':dict(conclusion='success')}
        output = subprocess.check_output
        def run(args,**kwargs):
            return lines.encode() if args[0]=='gh' else output(args,**kwargs)
        with patch.dict(mod,gh=artifacts,completed=completed,tip=lambda:'b'*40,ledger_at=ledger,jobs_for=inventory), \
             patch.dict(mod['helper'],review=lambda n,h:copy.deepcopy(pending)),patch.object(subprocess,'check_output',run):
            self.assertEqual(mod['propose'](history,completed(signed['buildRun'])),('unsigned-record',unsigned))
            self.assertEqual(mod['propose'](unsigned,completed(signed['signingRun'])),('signed-record',data))
            with patch.dict('os.environ',{'GITHUB_STEP_SUMMARY':''}), contextlib.redirect_stdout(io.StringIO()) as out:
                mod['main']('')
            self.assertIn('REPLAY_MATCH',out.getvalue())
            artifact['expired']=True
            with self.assertRaises(ValueError):
                mod['propose'](unsigned,completed(signed['signingRun']))
            artifact['expired']=False
            jobs.pop('validate (36)')
            with self.assertRaises(ValueError):
                mod['propose'](unsigned,completed(signed['signingRun']))


if __name__ == '__main__':
    unittest.main()
