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
            and run['path'] == BUILD and run['event'] == 'push',
            'Expected a successful owner run')
    return run


def jobs_for(run):
    data = gh(f"actions/runs/{run['id']}/attempts/{run['run_attempt']}/jobs?per_page=100")
    jobs = {j['name']:j for j in data['jobs']}
    require(len(jobs) == len(data['jobs']) == data['total_count'], 'Ambiguous job inventory')
    return jobs


def classify(before, after, stage):
    js = """const [a,b]=JSON.parse(require('fs').readFileSync(0,'utf8'));
    process.stdout.write(require('./scripts/apk-ledger-transition.cjs')(a,b).stage)"""
    transition = subprocess.check_output(['node','-e',js],cwd=ROOT,text=True,
                                         input=json.dumps([before,after]),stderr=subprocess.DEVNULL)
    require(transition == stage, 'Incorrect ledger transition')


def propose(history, run):
    jobs = jobs_for(run)
    require(run['path'] == BUILD, 'Not an Android build')
    if not any(name.startswith('build (') and j['conclusion']=='success' for name,j in jobs.items()):
        return None
    row = helper['review'](run['id'], history)
    require(re.fullmatch(r'via-v[0-9]+-[a-zA-Z0-9._/-]+',row['buildBranch']), 'Unexpected release branch')
    result = dict(history, releases=history['releases']+[row])
    classify(history,result,'unsigned-record')
    return 'unsigned-record', result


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
        signature = last['signingCommit']
        approved, approved_blob = ledger_at(signature)
        require(pending[1]==approved and blob_sha(approved)==approved_blob,
                'Review replay does not match the approval at signing')
        result = dict(mode='REPLAY_MATCH',stage='unsigned-record',code=last['code'],
                      build=last['buildRun'],approval=signature,approvedLedgerBlob=approved_blob)
    else:
        require(re.fullmatch('[1-9][0-9]{0,18}',source), 'Expected numeric run ID')
        run = completed(int(source))
        proposal = propose(history,run)
        if not proposal:
            print('NO_TRANSITION - no build selected')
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
