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

    def test_visual_receipt_after_selective_retry(self):
        verify=mod["helper"]["visual_evidence"]
        run=dict(id=90,run_attempt=2,head_sha="b"*40)
        job=dict(id=12,run_id=90,head_sha=run["head_sha"],conclusion="success",
                 started_at="2026-12-13T12:05:00Z",completed_at="2026-12-13T12:08:00Z")
        name="native-regression-42-android-35"
        ref=dict(id=90,repository_id=1448189774,head_repository_id=1448189774,head_sha=run["head_sha"])
        good=dict(id=3,name=name,digest="sha256:"+"d"*64,expired=False,size_in_bytes=10,
                  workflow_run=ref,created_at="2026-12-13T12:07:00Z")
        partial=dict(good,id=2,created_at="2026-12-13T12:00:00Z")
        log=("2026-12-13T12:07:00.500Z SHA256 digest of uploaded artifact zip is "+"d"*64+
             "\n2026-12-13T12:07:00.600Z Artifact "+name+".zip successfully finalized. Artifact ID 3\n").encode()
        with patch.object(subprocess,"check_output",return_value=log) as read:
            self.assertEqual(verify(run,job,[good],name),good)
            read.assert_not_called()
            for inventory in ([partial,good],[good,partial]):
                self.assertEqual(verify(run,job,inventory,name),good)
            for change in (dict(expired=True),dict(size_in_bytes=0),dict(digest="sha256:"+"f"*64),
                           dict(workflow_run=dict(ref,id=91)),dict(id=4),dict(id=2)):
                with self.assertRaises(ValueError):
                    verify(run,job,[partial,dict(good,**change)],name)
            with self.assertRaises(ValueError):
                verify(dict(run,run_attempt=1),job,[good,partial],name)
            with self.assertRaises(ValueError):
                verify(run,job,[good,dict(partial,created_at=good["created_at"])],name)
            for output in (b"",log+log):
                read.return_value=output
                with self.assertRaises(ValueError):
                    verify(run,job,[partial,good],name)

    def test_incomplete_or_corrupt_visual_archive(self):
        import hashlib, zipfile
        raw=io.BytesIO()
        with zipfile.ZipFile(raw,"w") as z:
            z.writestr("normal.png",b"just one screenshot")
        item=dict(id=1,size_in_bytes=len(raw.getvalue()),digest="sha256:"+hashlib.sha256(raw.getvalue()).hexdigest())
        with patch.object(subprocess,"check_output",return_value=raw.getvalue()):
            for candidate in (item,dict(item,digest="sha256:"+"e"*64)):
                with self.assertRaises(ValueError):
                    mod["helper"]["verify_visual_archive"](candidate)


if __name__ == '__main__':
    unittest.main()
