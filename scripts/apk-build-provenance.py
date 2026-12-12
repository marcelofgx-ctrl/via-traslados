"""Read-only build provenance validation. Does not authorize signing or publication."""
import re

REPOSITORY_ID = 1448189774
WORKFLOW = ".github/workflows/apk-build.yml"
RESERVATION_FIELDS = ("code", "version", "source", "recoveryCode", "recoveryVersion", "recoverySource", "channel")


def require(ok, problem):
    if not ok:
        raise ValueError(problem)


def validate_build(row, run, workflow, manifest):
    # The approved release record is independent of the development branch.
    event = row.get("approvedBuildEvent", "workflow_dispatch")
    require(event in ("workflow_dispatch", "push"), "Unsupported approved build event")
    require(run["repository"]["id"] == run["head_repository"]["id"] == REPOSITORY_ID,
            "Build repository mismatch")
    require(run["id"] == row["buildRun"] and run["path"] == WORKFLOW and
            run["event"] == event and run["head_branch"] == row["buildBranch"] and
            run["head_sha"] == row["buildCommit"] and
            run["status"] == "completed" and run["conclusion"] == "success",
            "Build provenance mismatch")
    require(re.fullmatch("[a-f0-9]{40}", row["approvedBuildWorkflowBlob"]) and
            workflow["sha"] == row["approvedBuildWorkflowBlob"], "Unreviewed compiler workflow")
    if event == "push":
        tag = "v" + row["version"][2:].replace(".", "")
        require(row["buildBranch"].startswith("via-" + tag + "-"), "Invalid release branch")
        owner = run["repository"]["owner"]["id"]
        require(run["actor"]["id"] == owner and run["triggering_actor"]["id"] == owner,
                "Automatic build was not triggered by repository owner")
        require(run["run_attempt"] == row.get("approvedBuildAttempt"),
                "Automatic build attempt not explicitly reviewed")
        require(manifest["sha"] == row.get("approvedBuildLedgerBlob") and
                re.fullmatch("[a-f0-9]{40}", manifest["sha"]), "Unreviewed build reservation")
        reserved = manifest["entry"]
        require(all(row[k] == reserved[k] for k in RESERVATION_FIELDS),
                "Build reservation differs from approved release")
        require(not any(k in reserved for k in ("buildRun", "signingRun", "artifactId", "sha256", "recoverySha256")),
                "Build source is not a pending reservation")
