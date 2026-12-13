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


class Evidence(unittest.TestCase):
    def test_no_proposal_on_noop(self):
        with patch.dict(mod,jobs_for=lambda run:{'plan':{'conclusion':'success'}}):
            self.assertIsNone(mod['propose'](data,dict(path=mod['BUILD'])))

    def test_exact_git_blob(self):
        expected = subprocess.check_output(['git','hash-object','releases/android/ledger.json'],cwd=ROOT,text=True)
        self.assertEqual(mod['blob_sha'](data),expected.strip())

    def test_reject_fork_other_actor_wrong_ref_and_failure(self):
        repo = dict(id=1448189774,owner=dict(id=1))
        good = dict(repository=repo,head_repository=repo,id=5,path=mod['BUILD'],
                    status='completed',conclusion='success',actor=dict(id=1),triggering_actor=dict(id=1),event='push')
        for changes in (dict(head_repository=dict(id=2)),dict(triggering_actor=dict(id=2)),
                        dict(path='unexpected'),dict(conclusion='failure'),dict(event='pull_request')):
            with patch.dict(mod,gh=lambda path:dict(good,**changes)), self.assertRaises(ValueError):
                mod['completed'](5)

    def test_proposals_and_replay(self):
        history = dict(data,releases=data['releases'][:-1])
        unsigned = dict(history,releases=history['releases']+[pending])
        def completed(n):
            return dict(id=n,path=mod['BUILD'],run_attempt=1)
        def ledger(ref):
            value=unsigned if ref==signed['signingCommit'] else data
            return value, mod['blob_sha'](value)
        def inventory(run):
            return {'build (x)':dict(conclusion='success')}
        with patch.dict(mod,completed=completed,tip=lambda:'b'*40,ledger_at=ledger,jobs_for=inventory), \
             patch.dict(mod['helper'],review=lambda n,h:copy.deepcopy(pending)):
            self.assertEqual(mod['propose'](history,completed(signed['buildRun'])),('unsigned-record',unsigned))
            with patch.dict('os.environ',{'GITHUB_STEP_SUMMARY':''}), contextlib.redirect_stdout(io.StringIO()) as out:
                mod['main']('')
            self.assertIn('REPLAY_MATCH',out.getvalue())
            with patch.dict(mod,ledger_at=lambda ref:(data,'a'*40)), self.assertRaises(ValueError):
                mod['main']('')


if __name__ == '__main__':
    unittest.main()
