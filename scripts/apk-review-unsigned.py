"""Verify unsigned APK artifacts and emit review metadata without signing or deploying."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

REPO = "marcelofgx-ctrl/via-traslados"

def gh(path):
    return json.loads(subprocess.check_output(["gh", "api", "repos/"+REPO+"/"+path]))

def require(condition, message):
    if not condition:
        raise ValueError(message)

def review(run_id, expected_history=None):
    run = gh("actions/runs/"+str(run_id))
    require(run["repository"]["id"] == run["head_repository"]["id"] == 1448189774 and
            run["path"] == ".github/workflows/apk-build.yml" and
            run["status"] == "completed" and run["conclusion"] == "success", "No successful compiler run")
    owner = run["repository"]["owner"]["id"]
    require(run["actor"]["id"] == owner and run["triggering_actor"]["id"] == owner, "Not owner-triggered")
    commit = run["head_sha"]
    require(re.fullmatch("[a-f0-9]{40}", commit), "Invalid source revision")
    import base64
    file = gh("contents/releases/android/ledger.json?ref="+commit)
    ledger = json.loads(base64.b64decode(file["content"]))
    row = ledger["releases"][-1]
    if expected_history is not None:
        require(run["id"] == run_id and run["event"] == "push", "A reservation push is required")
        require(dict(ledger, releases=ledger["releases"][:-1]) == expected_history, "Stale development ledger")
        require(set(row) == {"code","version","source","recoveryCode","recoveryVersion","recoverySource","channel"}
                and row["channel"] == "founder" and re.fullmatch(r"0[.]\d+[.]\d+[.]\d+", row["version"]),
                "Unexpected reservation")
    workflow = gh("contents/.github/workflows/apk-build.yml?ref="+commit)
    if expected_history is not None:
        require(workflow["sha"] == "946b506e03a2150622ff24dfc94785e26a0432e5", "Compiler change requires review")
    tag = "v"+row["version"][2:].replace(".","")
    require(run["head_branch"].startswith("via-"+tag+"-"), "Unexpected development branch")
    jobs = gh(f"actions/runs/{run_id}/attempts/{run['run_attempt']}/jobs?per_page=100")
    names = {j["name"] for j in jobs["jobs"]}
    require(len(names)==jobs["total_count"]==7 and all(j["conclusion"]=="success" for j in jobs["jobs"])
            and {"plan",*(f"alert-regression ({api})" for api in (28,32,35,36))}<=names, "Incomplete QA")
    inv = gh(f"actions/runs/{run_id}/artifacts?per_page=100")
    require(inv["total_count"]==len(inv["artifacts"]), "Incomplete artifact inventory")
    if expected_history is not None:
        for api in (28, 32, 35, 36):
            evidence = [a for a in inv["artifacts"] if a["name"] == f"native-regression-{row['code']}-android-{api}"]
            require(len(evidence)==1 and not evidence[0]["expired"] and evidence[0]["size_in_bytes"]>0,
                    "Missing visual QA evidence")
    result=dict(row,buildRun=run_id,buildBranch=run["head_branch"],buildCommit=commit,
                approvedBuildWorkflowBlob=workflow["sha"],approvedBuildEvent=run["event"],
                approvedBuildAttempt=run["run_attempt"],approvedBuildLedgerBlob=file["sha"],
                buildWorkflow="apk-build.yml")
    for field,name,code,source in (("unsignedCandidate",tag,row["code"],row["source"]),
            ("unsignedRecovery",tag+"-recovery"+str(row["recoveryCode"]),row["recoveryCode"],row["recoverySource"])):
        require(any(n.startswith("build (") and f", {code}, " in n and source in n for n in names), "Missing exact build job")
        matches=[a for a in inv["artifacts"] if a["name"]=="via-unsigned-"+name and not a["expired"]]
        require(len(matches)==1, "Missing unique unsigned artifact")
        artifact=matches[0]
        require(re.fullmatch("sha256:[a-f0-9]{64}",artifact["digest"]), "Invalid archive digest")
        require(0 < artifact["size_in_bytes"] <= 310*1024*1024 and artifact["workflow_run"]["id"] == run_id
                and artifact["workflow_run"]["head_sha"] == commit, "Unexpected unsigned archive provenance")
        with tempfile.TemporaryDirectory() as tmp:
            bundle=Path(tmp)/"unsigned.zip"
            with bundle.open("wb") as stream:
                subprocess.run(["gh","api",f"repos/{REPO}/actions/artifacts/{artifact['id']}/zip"],stdout=stream,check=True)
            with bundle.open("rb") as stream:
                archive_hash=hashlib.file_digest(stream,"sha256").hexdigest()
            require("sha256:"+archive_hash==artifact["digest"],"Archive digest differs")
            with zipfile.ZipFile(bundle) as z:
                require(sorted(z.namelist())==sorted([name+".apk",name+".epoch","SHA256SUMS.txt"]), "Unexpected members")
                require(all(i.file_size<=300*1024*1024 for i in z.infolist()),"Oversized member")
                require(z.getinfo("SHA256SUMS.txt").file_size < 1024 and z.getinfo(name+".apk").file_size>0, "Invalid manifest or APK size")
                with z.open(name+".apk") as stream:
                    apk_hash=hashlib.file_digest(stream,"sha256").hexdigest()
                require(z.read("SHA256SUMS.txt").decode().strip().split()==[apk_hash,name+".apk"],"APK digest differs")
            result[field]={"id":artifact["id"],"archiveSha256":archive_hash,"apkSha256":apk_hash}
    return result

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("run",type=int)
    print(json.dumps({"mode":"REVIEW_ONLY","release":review(p.parse_args().run)},indent=2))
