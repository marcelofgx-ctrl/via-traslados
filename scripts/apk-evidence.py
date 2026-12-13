"""Generate review-only ledger entries from GitHub evidence. No writes to GitHub or production."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import subprocess

ROOT = Path(__file__).resolve().parents[1]
helper = runpy.run_path(str(ROOT/'scripts/apk-review-unsigned.py'))
gh, require = helper['gh'], helper['require']
CONTROL = 'via-production-release'
LEDGER = 'releases/android/ledger.json'
BUILD = '.github/workflows/apk-build.yml'
SIGN = '.github/workflows/apk-sign.yml'
APIS = (28, 32, 35, 36)


def ledger_at(commit):
    require(re.fullmatch('[0-9a-f]{40}', commit), 'Unexpected revision')
    blob = gh('contents/'+LEDGER+'?ref='+commit)
    require(blob['encoding'] == 'base64', 'Unexpected ledger encoding')
    return json.loads(base64.b64decode(blob['content'])), blob['sha']


def tip():
    branch = gh('branches/'+CONTROL)
    require(branch['protected'] and branch['name'] == CONTROL, 'Protected control branch required')
    return branch['commit']['sha']


def completed(run_id):
    require(type(run_id) is int and run_id > 0, 'Invalid run ID')
    run = gh(f'actions/runs/{run_id}')
    require(run['id'] == run_id and run['repository']['id'] == run['head_repository']['id'] == 1448189774
            and run['repository']['owner']['id'] == run['actor']['id'] == run['triggering_actor']['id']
            and run['status'] == 'completed' and run['conclusion'] == 'success'
            and run['path'] in (BUILD, SIGN) and run['event'] in ('push','workflow_dispatch'),
            'Expected a successful owner run')
    if run['path'] == SIGN:
        require(run['head_branch'] == CONTROL, 'Unexpected signing branch')
    return run


def jobs_for(run):
    data = gh(f"actions/runs/{run['id']}/attempts/{run['run_attempt']}/jobs?per_page=100")
    jobs = {j['name']:j for j in data['jobs']}
    require(len(jobs) == len(data['jobs']) == data['total_count'], 'Ambiguous job inventory')
    return jobs


def signed_hashes(raw, tag, recovery):
    # Parse only the two exact public digest records. Never echo job logs, command text or environment.
    result = {}
    for key, suffix in [('sha256',''),('recoverySha256','-recovery'+str(recovery))]:
        name = re.escape('via-traslados-conductor-'+tag+suffix+'.apk')
        pattern = r'^(?:[0-9T:.Z-]+ )?' + name + r' ([a-f0-9]{64})$'
        matches = [m.group(1) for line in raw.splitlines() if (m := re.fullmatch(pattern,line))]
        require(len(matches)==1, 'Missing or ambiguous signed APK digest')
        result[key] = matches[0]
    return result


def seal(history, run, jobs):
    require(run['path'] == SIGN and run['head_branch'] == CONTROL, 'Not a signing run')
    expected = {'release-stage','candidate-verified','sign',*(f'validate ({api})' for api in APIS)}
    require(expected <= set(jobs) and all(j['conclusion']=='success' for j in jobs.values()),
            'Incomplete signing and installation evidence')
    previous, row = history['releases'][-2:]
    require('signingRun' not in row and previous['source']==row['recoverySource'], 'Not pending signature')
    run_id, commit = run['id'], run['head_sha']
    require(ledger_at(commit)[0] == history, 'Different signing approval')
    tag = 'v'+row['version'][2:].replace('.','')
    name = 'via-'+tag+'-and-recovery-encrypted'
    data = gh(f'actions/runs/{run_id}/artifacts?per_page=100')
    pair = [a for a in data['artifacts'] if a['name']==name]
    require(len(data['artifacts'])==data['total_count'] and len(pair)==1, 'Ambiguous signed pair')
    a = pair[0]
    require(not a['expired'] and a['size_in_bytes']>0 and re.fullmatch('sha256:[0-9a-f]{64}',a['digest'])
            and a['workflow_run']['id']==run_id and a['workflow_run']['head_sha']==commit
            and a['workflow_run']['head_branch']==CONTROL, 'Incorrect encrypted artifact provenance')
    url = f"repos/{helper['REPO']}/actions/jobs/{int(jobs['sign']['id'])}/logs"
    logs = subprocess.check_output(['gh','api',url],stderr=subprocess.DEVNULL).decode('utf-8-sig')
    digests = signed_hashes(logs, tag, row['recoveryCode'])
    return dict(row, signingRun=run_id, signingCommit=commit, signingWorkflow='apk-sign.yml',
                artifactId=a['id'], artifactName=name, artifactDigest=a['digest'][7:], **digests,
                testedPreviousCode=previous['code'], testedPreviousSha256=previous['sha256'])


def classify(before, after, stage):
    js = """const [a,b]=JSON.parse(require('fs').readFileSync(0,'utf8'));
    process.stdout.write(require('./scripts/apk-ledger-transition.cjs')(a,b).stage)"""
    transition = subprocess.check_output(['node','-e',js],cwd=ROOT,text=True,
                                         input=json.dumps([before,after]),stderr=subprocess.DEVNULL)
    require(transition == stage, 'Incorrect ledger transition')


def propose(history, run):
    jobs = jobs_for(run)
    if run['path'] == BUILD:
        if not any(name.startswith('build (') and j['conclusion']=='success' for name,j in jobs.items()):
            return None
        row = helper['review'](run['id'], history)
        require(re.fullmatch(r'via-v[0-9]+-[a-zA-Z0-9._/-]+',row['buildBranch']), 'Unexpected release branch')
        result = dict(history, releases=history['releases']+[row])
        stage = 'unsigned-record'
    else:
        if jobs.get('sign',{}).get('conclusion') == 'skipped':
            return None
        row = seal(history,run,jobs)
        result = dict(history, releases=history['releases'][:-1]+[row])
        stage = 'signed-record'
    classify(history,result,stage)
    return stage, result


def blob_sha(data):
    raw = (json.dumps(data,ensure_ascii=False,indent=2)+'\n').encode()
    return hashlib.sha1(b'blob '+str(len(raw)).encode()+b'\0'+raw).hexdigest()


def main(source):
    base = tip()
    history, current = ledger_at(base)
    if not source:
        # On maintenance pushes compare the exact latest pair without proposing another release.
        sealed = [r for r in history['releases'] if r.get('signingRun')]
        last = sealed[-1]
        prior = dict(history,releases=sealed[:-1])
        pending = propose(prior,completed(last['buildRun']))
        require(pending and pending[0]=='unsigned-record', 'Missing build evidence')
        final = propose(pending[1],completed(last['signingRun']))
        require(final and final[0]=='signed-record' and final[1]==dict(history,releases=sealed),
                'Review replay does not match protected records')
        result = dict(mode='REPLAY_MATCH',code=last['code'],build=last['buildRun'],signature=last['signingRun'],
                      signedLedgerBlob=blob_sha(final[1]))
    else:
        require(re.fullmatch('[1-9][0-9]{0,18}',source), 'Expected numeric run ID')
        run = completed(int(source))
        proposal = propose(history,run)
        if not proposal:
            print('NO_TRANSITION - no build or no signature selected')
            return
        stage, target = proposal
        require(completed(run['id'])['run_attempt']==run['run_attempt'], 'Attempt changed during review')
        result = dict(mode='REVIEW_ONLY',stage=stage,base=base,baseBlob=current,
                      expectedBlob=blob_sha(target),release=target['releases'][-1])
    require(tip()==base, 'Control branch changed. Refresh the review')
    print('APK_EVIDENCE '+json.dumps(result,separators=(',',':')))
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'],'a') as f:
            print('### Evidencia para revisión\n\nSin firma, escritura ni publicación.\n\n```json',file=f)
            print(json.dumps(result,indent=2),file=f)
            print('```',file=f)


if __name__ == '__main__':
    main(os.environ.get('SOURCE_RUN','').strip())
