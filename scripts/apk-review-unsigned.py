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


def visual_evidence(run, job, inventory, name):
    """Select the unique upload from the successful job, never the newest by name."""
    candidates = [a for a in inventory if a["name"] == name]
    require(candidates and job["conclusion"] == "success" and job["run_id"] == run["id"]
            and job["head_sha"] == run["head_sha"], "Missing successful visual QA job: "+name)
    for a in candidates:
        ref = a["workflow_run"]
        require(ref["id"] == run["id"] and ref["head_sha"] == run["head_sha"]
                and ref["repository_id"] == ref["head_repository_id"] == 1448189774,
                "Wrong visual evidence origin: "+name)
    if len(candidates) > 1:
        # GitHub keeps partial uploads from failed jobs across selective retries.
        # Only the successful job in the approved seven-job inventory can identify its ZIP.
        require(run["run_attempt"] > 1 and len({a["id"] for a in candidates}) == len(candidates),
                "Ambiguous visual evidence: "+name)
        log = subprocess.check_output(["gh","api",f"repos/{REPO}/actions/jobs/{job['id']}/logs"])
        lines = log.decode("utf-8",errors="replace").splitlines()
        ids = [m[1] for line in lines if (m:=re.fullmatch(
            r"\S+Z Artifact "+re.escape(name)+r"\.zip successfully finalized\. Artifact ID ([1-9]\d*)",line))]
        hashes = [m[1] for line in lines if (m:=re.fullmatch(
            r"\S+Z SHA256 digest of uploaded artifact zip is ([a-f0-9]{64})",line))]
        require(len(ids)==len(hashes)==1, "Missing unique job upload receipt: "+name)
        current = [a for a in candidates if str(a["id"])==ids[0]]
        require(len(current)==1 and current[0]["digest"]=="sha256:"+hashes[0]
                and job["started_at"] <= current[0]["created_at"] <= job["completed_at"]
                and all(a["created_at"] < job["started_at"] for a in candidates if a not in current),
                "Conflicting visual evidence: "+name)
        candidates = current
    require(len(candidates)==1 and not candidates[0]["expired"] and candidates[0]["size_in_bytes"]>0
            and re.fullmatch(r"sha256:[a-f0-9]{64}",candidates[0]["digest"]),
            "Missing visual QA evidence: "+name)
    return candidates[0]


def verify_visual_archive(item):
    import io
    expected = {"requests-v145.png","trips-v146.png","reservation-selection.png","reservation-nav.png",
                "normal.png","compact.png","largefont.png","quote-compact.png","quote-normal.png",
                "quote-large.png","quote-largefont.png"}
    require(item["size_in_bytes"] <= 64*1024*1024,"Oversized visual archive")
    raw = subprocess.check_output(["gh","api",f"repos/{REPO}/actions/artifacts/{item['id']}/zip"])
    require(len(raw)==item["size_in_bytes"] and "sha256:"+hashlib.sha256(raw).hexdigest()==item["digest"],
            "Visual archive digest mismatch")
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        require(sorted(z.namelist())==sorted(expected),"Incomplete visual archive")
        for info in z.infolist():
            require(32 < info.file_size <= 16*1024*1024,"Invalid visual member size")
            png = z.read(info)
            require(png.startswith(b"\x89PNG\r\n\x1a\n") and png.endswith(b"IEND\xaeB\x60\x82"),
                    "Invalid visual member")
    print("Verified visual QA",item["name"],item["id"],item["digest"])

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
        # Exact reviewed compiler revisions only. The second adds bounded ADB calls,
        # mandatory separate commercial and native-resolver tests on all four APIs,
        # and API35 emulator resource settings; all original evidence checks remain.
        require(workflow["sha"] in {
            "946b506e03a2150622ff24dfc94785e26a0432e5",
            "4637bae0088322073d7d6ddc0bddf787907921b2",
            # Cold AVD for sharing, separate visual AVD, bounded commands and host memory diagnostics.
            "acfca0365d22642d5730c4bb59713e05355dcdec",
        }, "Compiler change requires review")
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
            job = next(j for j in jobs["jobs"] if j["name"] == f"alert-regression ({api})")
            evidence = visual_evidence(run, job, inv["artifacts"], f"native-regression-{row['code']}-android-{api}")
            verify_visual_archive(evidence)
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
