"""Sign a reserved pair from a reviewed build, once, on the protected release runner."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import subprocess
import tarfile
import tempfile
import time
import zipfile

ROOT = Path(__file__).resolve().parents[1]
SIGN = runpy.run_path(str(ROOT/'scripts/apk-read-signed-pair.py'))


def require(ok, problem):
    if not ok:
        raise ValueError(problem)


def gh(path):
    repository = 'marcelofgx-ctrl/via-traslados'
    return json.loads(subprocess.check_output(['gh','api','repos/'+repository+'/'+path]))


def select(code):
    rows=json.loads((ROOT/'releases/android/ledger.json').read_text())['releases']
    require(len(rows)>=2 and str(rows[-1]['code'])==code,'Current unsigned reservation required')
    previous,row=rows[-2:]
    require(previous.get('signingRun') and row['code']>max(r['recoveryCode'] for r in rows[:-1])
            and row['recoveryCode']==row['code']+1 and row['channel']=='founder','Invalid reserved codes')
    require(all(k not in row for k in ('signingRun','sha256','recoverySha256','artifactId')),'Pair already signed')
    require(previous['source']==row['recoverySource'] and previous['version']+'-rollback'==row['recoveryVersion'],
            'Rollback source is not the prior release')
    require(re.fullmatch(r'0\.\d+\.\d+\.\d+',row['version']) and
            all(re.fullmatch(r'[0-9a-f]{40}',row[k]) for k in ('source','recoverySource','buildCommit')),
            'Invalid source record')
    tag='v'+row['version'][2:].replace('.','')
    require(tag not in {'v'+r['version'][2:].replace('.','') for r in rows[:-1]},'Reused package name')
    return row,previous,tag


def plan(code):
    row,prev,tag=select(code)
    run=gh('actions/runs/'+str(row['buildRun']))
    require(run['repository']['id']==run['head_repository']['id']==1448189774 and
            run['path']=='.github/workflows/apk-build.yml' and run['event']=='workflow_dispatch' and
            run['head_branch']==row['buildBranch'] and run['head_sha']==row['buildCommit'] and
            run['conclusion']=='success','Build provenance mismatch')
    from urllib.parse import quote
    workflow=gh('contents/.github/workflows/apk-build.yml?ref='+quote(row['buildCommit'],safe=''))
    require(workflow['sha']==row['approvedBuildWorkflowBlob'] and
            re.fullmatch('[a-f0-9]{40}',row['approvedBuildWorkflowBlob']),'Unreviewed compiler workflow')
    jobs=gh(f"actions/runs/{run['id']}/attempts/{run['run_attempt']}/jobs?per_page=100")
    names={j['name'] for j in jobs['jobs']}
    require(len(names)==jobs['total_count']==7 and all(j['conclusion']=='success' for j in jobs['jobs']) and
            {'plan',*(f'alert-regression ({n})' for n in (28,32,35,36))}<=names,'Incomplete build QA')
    for n,source in [(row['code'],row['source']),(row['recoveryCode'],row['recoverySource'])]:
        require(any(name.startswith('build (') and str(n) in name and source in name for name in names),
                'Build job does not match approved source and code')
    artifacts=gh(f"actions/runs/{run['id']}/artifacts?per_page=100")
    require(len(artifacts['artifacts'])==artifacts['total_count'],'Incomplete artifact inventory')
    for name,spec in [(tag,row['unsignedCandidate']),(tag+'-recovery'+str(row['recoveryCode']),row['unsignedRecovery'])]:
        found=[a for a in artifacts['artifacts'] if a['id']==spec['id'] and a['name']=='via-unsigned-'+name]
        require(len(found)==1 and not found[0]['expired'] and found[0]['digest']=='sha256:'+spec['archiveSha256']
                and re.fullmatch('[a-f0-9]{64}',spec['apkSha256']),'Unsigned approval mismatch')
    print('Approved build and QA',run['id'],row['code'],row['recoveryCode'],flush=True)
    return row,prev,tag


def sign(code,output):
    r,prev,tag=plan(code)
    pub=runpy.run_path(str(ROOT/'scripts/apk-publish.py'))
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp)
        android=Path(os.environ['ANDROID_HOME'])/'build-tools/35.0.0'
        items=[(tag,r['code'],r['version'],r['unsignedCandidate']),
               (tag+'-recovery'+str(r['recoveryCode']),r['recoveryCode'],r['recoveryVersion'],r['unsignedRecovery'])]
        for name,n,version,spec in items:
            bundle=root/(name+'.zip')
            pub['fetch_archive'](spec['id'],spec['archiveSha256'],bundle)
            with zipfile.ZipFile(bundle) as z:
                require(sorted(z.namelist())==sorted([name+'.apk',name+'.epoch','SHA256SUMS.txt']),'Unexpected build artifact members')
                require(all(i.file_size<=300*1024*1024 for i in z.infolist()),'Oversized member')
                apk=Path(z.extract(name+'.apk',root))
                epoch=int(z.read(name+'.epoch').strip())
                require(0<epoch<=time.time()+300,'Invalid build time')
                (root/(name+'.epoch')).write_text(str(epoch)+'\n')
            with apk.open('rb') as f:
                require(hashlib.file_digest(f,'sha256').hexdigest()==spec['apkSha256'],'Unsigned bytes differ')
            info=subprocess.check_output([android/'aapt','dump','badging',apk],text=True)
            identity=f"package: name='uy.viatraslados.conductor.production' versionCode='{n}' versionName='{version}'"
            require(info.startswith(identity+' ') and {"sdkVersion:'28'","targetSdkVersion:'35'"}<=set(info.splitlines()),'Package identity mismatch')
            perms=subprocess.check_output([android/'aapt','dump','permissions',apk],text=True)
            require('DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION' not in perms,'Unexpected package permission')
        store=root/'key.p12'
        lineage=root/'lineage'
        for key,dest in [('VIA_SIGNING_KEYSTORE_B64',store),('VIA_SIGNING_LINEAGE_B64',lineage)]:
            dest.write_bytes(base64.b64decode(os.environ.pop(key)))
        signed=root/'signed'
        signed.mkdir()
        # One unique claim per code prevents signing again after an ambiguous or interrupted run.
        claim=pub['sql']("""INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by)
            SELECT ?,?,unixepoch(),'system' WHERE NOT EXISTS (
              SELECT 1 FROM service_settings WHERE
              (setting_key GLOB 'driver_app_candidate:*' OR setting_key GLOB 'driver_app_release:*'
               OR setting_key='driver_app_active' OR setting_key GLOB 'driver_app_signing_claim:*')
              AND CAST(json_extract(setting_value,'$.code') AS INTEGER)>=?)
            ON CONFLICT DO NOTHING RETURNING setting_key""",
            ['driver_app_signing_claim:'+str(r['code']),json.dumps({'code':r['recoveryCode'],'run':os.environ['GITHUB_RUN_ID']}),r['code']])
        require(len(claim)==1,'Codes already reserved or superseded in production')
        for name,n,version,spec in items:
            dest=signed/('via-traslados-conductor-'+name+'.apk')
            subprocess.run([android/'apksigner','sign','--ks',store,'--ks-key-alias','via-prod-v2','--ks-pass','env:VIA_SIGNING_PASSWORD',
                '--key-pass','env:VIA_SIGNING_PASSWORD','--lineage',lineage,'--min-sdk-version','28','--rotation-min-sdk-version','28',
                '--v1-signing-enabled','false','--v2-signing-enabled','false','--v3-signing-enabled','true','--v4-signing-enabled','false',
                '--debuggable-apk-permitted','false','--out',dest,root/(name+'.apk')],check=True)
            (root/(name+'.epoch')).rename(signed/(name+'.epoch'))
        for p in (store,lineage): p.unlink()
        os.environ.pop('VIA_SIGNING_PASSWORD')
        with (signed/'SHA256SUMS.txt').open('w') as manifest:
            for p in sorted(signed.glob('*.apk')):
                with p.open('rb') as f: h=hashlib.file_digest(f,'sha256').hexdigest()
                print(h,p.name,file=manifest,sep='  ')
                print(p.name,h)
                with open(os.environ['GITHUB_OUTPUT'],'a') as outputs:
                    print(('recovery_sha' if '-recovery' in p.name else 'candidate_sha')+'='+h,file=outputs)
        with open(os.environ['GITHUB_OUTPUT'],'a') as outputs:
            print('tag='+tag,file=outputs)
        tar=root/'pair.tar'
        with tarfile.open(tar,'w') as archive:
            for item in signed.iterdir(): archive.add(item,arcname=item.name)
        output.mkdir()
        subprocess.run(['node',ROOT/'scripts/v139-artifact-envelope.cjs','encrypt',tar,output/(tag+'-signed.via')],check=True)

def validate(code):
    row,prev,tag=select(code)
    pub=runpy.run_path(str(ROOT/'scripts/apk-publish.py'))
    predecessor=Path('previous.zip')
    pub['fetch_archive'](prev['artifactId'],prev['artifactDigest'],predecessor)
    def verify(record,archive,target):
        target.mkdir()
        return SIGN['inspect'](record,archive,target)
    earlier=verify(prev,predecessor,Path('previous-signed'))
    (Path('previous-signed')/earlier[0]['name']).rename('old.apk')
    artifacts=gh('actions/runs/'+os.environ['GITHUB_RUN_ID']+'/artifacts?per_page=100')
    selected=[a for a in artifacts['artifacts'] if a['name']=='via-'+tag+'-and-recovery-encrypted' and not a['expired']]
    require(len(selected)==1 and re.fullmatch(r'sha256:[0-9a-f]{64}',selected[0]['digest']),'Missing signed pair')
    a=selected[0]
    archive=Path('official.zip')
    row=dict(row,artifactDigest=a['digest'][7:])
    pub['fetch_archive'](a['id'],row['artifactDigest'],archive)
    for field,env in [('sha256','CANDIDATE_SHA'),('recoverySha256','RECOVERY_SHA')]:
        row[field]=os.environ[env]
        require(re.fullmatch('[0-9a-f]{64}',row[field]),'Missing signing evidence')
    verify(row,archive,Path('signed'))
    with open(os.environ['GITHUB_ENV'],'a') as env:
        for key,value in [('PREVIOUS_CODE',prev['code']),('CODE',row['code']),('RECOVERY_CODE',row['recoveryCode']),('TAG',tag)]:
            print(f'{key}={value}',file=env)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('operation',choices=['plan','sign','validate'])
    parser.add_argument('code')
    args=parser.parse_args()
    os.umask(0o077)
    if args.operation=='plan': plan(args.code)
    elif args.operation=='sign': sign(args.code,Path('encrypted'))
    else: validate(args.code)
