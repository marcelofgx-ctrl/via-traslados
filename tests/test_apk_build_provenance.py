import copy
import runpy
import unittest
from pathlib import Path

validate = runpy.run_path(str(Path(__file__).resolve().parents[1] / "scripts/apk-build-provenance.py"))["validate_build"]


def fixture():
    row = dict(code=4182, version="0.1.4.7", source="a"*40, recoveryCode=4183,
               recoveryVersion="0.1.4.6-rollback", recoverySource="b"*40, channel="founder",
               approvedBuildEvent="push", buildRun=123, buildBranch="via-v147-session",
               buildCommit="c"*40, approvedBuildWorkflowBlob="d"*40,
               approvedBuildLedgerBlob="e"*40, approvedBuildAttempt=1)
    run = dict(id=123, path=".github/workflows/apk-build.yml", event="push",
               repository={"id":1448189774,"owner":{"id":2}},head_repository={"id":1448189774},
               actor={"id":2},triggering_actor={"id":2},head_branch=row["buildBranch"],
               head_sha=row["buildCommit"],status="completed",conclusion="success",run_attempt=1)
    manifest = {"sha":"e"*40,"entry":{k:row[k] for k in ("code","version","source","recoveryCode","recoveryVersion","recoverySource","channel")}}
    return row, run, {"sha":"d"*40}, manifest


class Provenance(unittest.TestCase):
    def test_explicit_push_approval(self):
        validate(*fixture())

    def test_legacy_dispatch(self):
        row,run,w,m=fixture()
        del row["approvedBuildEvent"]
        run["event"]="workflow_dispatch"
        validate(row,run,w,{})

    def test_unapproved_push_rejected(self):
        row,run,w,m=fixture()
        del row["approvedBuildEvent"]
        with self.assertRaises(ValueError):
            validate(row,run,w,m)

    def test_mismatch_rejected(self):
        for which,key,value in [
            (0,"approvedBuildEvent","pull_request"),(0,"buildRun",999),
            (0,"approvedBuildAttempt",2),(0,"approvedBuildLedgerBlob","f"*40),
            (1,"actor",{"id":3}),(1,"triggering_actor",{"id":3}),
            (1,"head_repository",{"id":1}),(1,"head_sha","f"*40),
            (1,"head_branch","via-v147-other"),(1,"run_attempt",2),
            (1,"event","pull_request"),(1,"conclusion","failure"),
            (1,"status","in_progress"),(2,"sha","f"*40),(3,"sha","f"*40)]:
            args=list(fixture())
            args[which][key]=value
            with self.subTest(key=key), self.assertRaises(ValueError):
                validate(*args)

    def test_reservation_changes_rejected(self):
        for key,value in [("source","f"*40),("recoveryCode",4185),("channel","general"),("signingRun",1)]:
            row,run,w,m=fixture()
            m["entry"][key]=value
            with self.subTest(key=key), self.assertRaises(ValueError):
                validate(row,run,w,m)

if __name__ == "__main__":
    unittest.main()
