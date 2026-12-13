"""Rotate private origin packages whose exact recovery, archived metadata and inactivity can be established."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import zipfile
from datetime import datetime
import subprocess
import tempfile
import time

ROOT=Path(__file__).resolve().parents[1]
P=runpy.run_path(str(ROOT/'scripts/apk-publish.py'))
require,sql,setting=P['require'],P['sql'],P['setting']
ORIGIN,API=P['ORIGIN'],P['API']
WORKER_SOURCE=(ROOT/'scripts/v138-private-download-worker.mjs').read_text().replace("import manifest from './manifest.json';",
    "import rawIndex from './origin-index.txt';\nconst manifest=JSON.parse(rawIndex).packages;")


def artifactspec(tag):
    legacy=P['LEGACY']['archives'].get(tag)
    if legacy:
        return legacy['signing']['commit'],legacy['artifact'],legacy['digest'],legacy['run']
    for r in json.loads((ROOT/'releases/android/ledger.json').read_text())['releases']:
        if r.get('signingRun') and 'v'+r['version'][2:].replace('.','')==tag:
            return r['signingCommit'],r['artifactId'],r['artifactDigest'],r['signingRun']
    return None


def rows():
    return sql("""SELECT setting_key,setting_value FROM service_settings WHERE
        setting_key GLOB 'driver_app_candidate:*' OR setting_key GLOB 'driver_app_release:*'
        OR setting_key GLOB 'driver_app_archived:candidate:*' OR setting_key GLOB 'driver_app_archived:release:*'""")


def references():
    # A returned code identifies only an APK. Device and session identifiers stay in D1.
    return sql("""SELECT DISTINCT code FROM (
      SELECT json_extract(setting_value,'$.code') code FROM service_settings WHERE setting_key GLOB 'driver_app_seen:*'
      UNION ALL SELECT json_extract(setting_value,'$.code') FROM service_settings WHERE setting_key GLOB 'driver_app_download_ticket:*'
        AND json_extract(setting_value,'$.expiresAt')>unixepoch()
      UNION ALL SELECT json_extract(u.setting_value,'$.target') FROM service_settings u
        LEFT JOIN service_settings s ON s.setting_key='driver_app_seen:'||substr(u.setting_key,length('driver_app_update:')+1)
        WHERE u.setting_key GLOB 'driver_app_update:*' AND
        COALESCE(json_extract(s.setting_value,'$.code'),0)<json_extract(u.setting_value,'$.target')
      UNION ALL SELECT json_extract(setting_value,'$.code') FROM service_settings WHERE setting_key GLOB 'driver_app_retain:*'
      UNION ALL SELECT json_extract(setting_value,'$.target') FROM service_settings WHERE setting_key GLOB 'driver_app_pilot145:*'
    )""")


def gh(path):
    return json.loads(subprocess.check_output(['gh','api','repos/'+P['REPO']+'/'+path]))


def inventory(index):
    current,offer=setting('driver_app_active'),setting('driver_app_founder_offer')
    active,founder=json.loads(current),json.loads(offer)
    require(founder['activeCode']==active['code'] and founder['activeSha256']==active['sha256'] and founder['channel']=='founder','Unreconciled channel')
    require(founder['code']>active['code'],'No live private candidate')
    dbrows=rows()
    byname={}
    for item in dbrows:
        rec=json.loads(item['setting_value'])
        if not isinstance(rec,dict) or not isinstance(rec.get('url'),str) or not rec['url'].startswith(P['live_url'](ORIGIN)):
            continue
        name=rec['url'].split('/')[-1]
        prior=byname.setdefault(name,rec)
        require(all(prior[k]==rec[k] for k in ('code','sha256','url','version')),'Conflicting historical rows')
    packs=[]
    retained=set()
    exact={}
    for name,item in index['packages'].items():
        if not item['private']:
            retained.add(name) # direct public downloads have no authenticated ticket
            continue
        rec=byname.get(name)
        if not rec:
            raise RuntimeError('Private origin package without catalog history')
        require(rec['sha256']==item['sha'],'Catalog/origin digest mismatch')
        tag=re.fullmatch(r'via-traslados-conductor-(v\d+)(?:-recovery\d+)?\.apk',name).group(1)
        spec=artifactspec(tag)
        code=rec['code']
        packs.append(dict(code=code,name=name,version=rec['version'],sha256=item['sha'],bytes=item['size'],private=True,
            builtAt=rec.get('builtAt',0),historyPreserved=bool(spec),commit=spec[0] if spec else '',archiveId=tag,exactArchiveVerified=False))
        if spec:exact[tag]=spec
    req=[r['code'] for r in references()]
    require(all(type(c) is int for c in req),'Incomplete release reference')
    ordinary=sorted([p for p in packs if not p['version'].endswith('-rollback')],key=lambda p:p['code'],reverse=True)
    require(len(ordinary)>=3 and founder['code']==ordinary[0]['code'],'Unexpected candidate or incomplete history')
    bycode={p['code']:p for p in packs}
    require(bycode[founder['code']]['sha256']==founder['sha256'] and bycode[active['code']]['sha256']==active['sha256'],'Channel bytes differ')
    cutoff=min(ordinary[2]['code'],active['code'])
    origins={name:p for p in packs for name in [p['name']]}
    # A whole generation is kept if any member is installed, offered or still in use.
    for p in packs:
        if p['code']>=cutoff or p['code'] in req:
            continue
        spec=exact.get(p['archiveId'])
        if not spec:
            continue
        _,aid,digest,run=spec
        if any(q['archiveId']==p['archiveId'] and q['exactArchiveVerified'] for q in packs):
            p['exactArchiveVerified']=True
            continue
        found=gh('actions/runs/'+str(run)+'/artifacts?per_page=100')
        require(len(found['artifacts'])==found['total_count'],'Incomplete recovery inventory')
        evidence=next((a for a in found['artifacts'] if a['id']==aid),None)
        if not evidence:continue
        p['exactArchiveVerified']=(not evidence['expired'] and evidence['digest']=='sha256:'+digest and evidence['workflow_run']['id']==run)
    input=dict(complete=True,asOf=int(time.time()),packages=packs,active=[active['code']],installed=[],
        offered=[founder['code']],pending=[n for n in req if n in bycode],candidate=[founder['code']],
        requiredRecovery=[ordinary[0]['code']+1,ordinary[1]['code']+1,ordinary[2]['code']+1],
        workflowDependencies=[],pinned=[],downloadsInProgress=[])
    # Check the live origin hash where an input reference denotes a package outside the private set.
    othercodes={byname[n]['code'] for n in retained if n in byname}
    require(set(req)<=bycode.keys()|othercodes,'Unknown active APK reference')
    js="console.log(JSON.stringify(require('./scripts/apk-rotation-plan.cjs')(JSON.parse(require('fs').readFileSync(0)))))"
    plan=json.loads(subprocess.check_output(['node','-e',js],cwd=ROOT,input=json.dumps(input),text=True))
    require(plan['complete'],'Incomplete retention evidence')
    reviewed={r['code'] for r in plan['rows'] if r['live']=='REVIEW'}
    retire={name:rec for name,rec in origins.items() if rec['code']<cutoff and rec['code'] in reviewed and
            all(q['code'] in reviewed for q in packs if q['archiveId']==rec['archiveId'])}
    return current,offer,retire,dbrows


def summary(data):
    print(json.dumps(data,sort_keys=True),flush=True)
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'],'a') as output: print('\n```json\n'+json.dumps(data,indent=2)+'\n```',file=output)


def rotate(apply):
    old=P['active'](ORIGIN)
    require(P['latest'](ORIGIN)==old,'Resolve staged Worker version before retention')
    parts=P['files_on_worker'](ORIGIN,old)
    require(parts.get('worker.mjs')==WORKER_SOURCE.encode(),'Unknown private origin implementation')
    index=json.loads(parts['origin-index.txt'])
    current,offer,retire,dbrows=inventory(index)
    summary(dict(mode='plan',origin=old,remove={n:{'sha256':p['sha256'],'bytes':p['bytes'],'code':p['code']} for n,p in retire.items()},
                 retain=sorted(set(index['packages'])-retire.keys())))
    if not apply or not retire: return
    # Require evidence through the existing app before the first destructive operation.
    founder=json.loads(offer)
    confirmed=sql("""SELECT count(*) n FROM service_settings WHERE
        (setting_key GLOB 'driver_app_seen:*' AND json_extract(setting_value,'$.code')=?)
        OR (setting_key GLOB 'driver_app_update:*' AND json_extract(setting_value,'$.target')=?
            AND json_extract(setting_value,'$.hits.download_verified')>0)""",[founder['code'],founder['code']])
    if not confirmed[0]['n']:
        summary(dict(mode='deferred',reason='Pending authenticated application download or installation evidence'))
        return
    remaining={k:v for k,v in index['packages'].items() if k not in retire}
    keep={'/'+part for item in remaining.values() for part in item['parts']}
    new_index={'packages':remaining,'assets':{k:v for k,v in index['assets'].items() if k in keep}}
    require(len(keep)==len(new_index['assets']),'Incomplete retained assets')
    with tempfile.TemporaryDirectory() as d:
        token=P['asset_session'](new_index,Path(d))
    runtime=P['version'](ORIGIN,old)['resources']['script_runtime']
    meta={'main_module':'worker.mjs','compatibility_date':runtime['compatibility_date'],'compatibility_flags':runtime.get('compatibility_flags') or [],
          'assets':{'jwt':token,'config':{'run_worker_first':True}},'bindings':[{'type':'assets','name':'ASSETS'}],
          'annotations':{'workers/message':'APK rotation from '+old}}
    require(P['active'](ORIGIN)==P['latest'](ORIGIN)==old,'Origin changed while planning')
    new=P['staged_version'](ORIGIN,meta,{'worker.mjs':('application/javascript+module',WORKER_SOURCE.encode()),
                                  'origin-index.txt':('text/plain',json.dumps(new_index,separators=(',',':')).encode())})
    P['check_origin'](P['live_url'](ORIGIN,new),remaining,False)
    require(inventory(index)[:3]==(current,offer,retire),'Release references changed during retention')
    codes={p['code'] for p in retire.values()}
    # Preserve original row bytes and actor metadata. The lower codes cannot supersede the general.
    changes=[]
    for item in dbrows:
        key=item['setting_key']
        if not key.startswith('driver_app_archived:') and int(key.split(':')[1]) in codes:
            changes.append([key,key.replace('driver_app_','driver_app_archived:',1),item['setting_value']])
    def move(entries):
        if not entries:return
        changed=sql("""WITH desired(old,new,raw) AS MATERIALIZED (
            SELECT json_extract(value,'$[0]'),json_extract(value,'$[1]'),json_extract(value,'$[2]') FROM json_each(?)),
            allowed AS MATERIALIZED (SELECT 1 WHERE
              (SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active')=? AND
              (SELECT setting_value FROM service_settings WHERE setting_key='driver_app_founder_offer')=? AND
              NOT EXISTS(SELECT 1 FROM desired d LEFT JOIN service_settings s ON s.setting_key=d.old
                WHERE s.setting_value IS NOT d.raw OR EXISTS(SELECT 1 FROM service_settings t WHERE t.setting_key=d.new)))
            UPDATE service_settings SET setting_key=(SELECT new FROM desired WHERE old=service_settings.setting_key)
            WHERE setting_key IN (SELECT old FROM desired) AND EXISTS(SELECT 1 FROM allowed) RETURNING setting_key""",
            [json.dumps(entries),current,offer])
        require(len(changed)==len(entries),'Catalog changed during archival')
    try:
        move(changes)
        require(inventory(index)[:3]==(current,offer,retire) and P['latest'](ORIGIN)==new,'Concurrent change before retirement')
        P['promote'](ORIGIN,old,new)
        P['check_origin'](P['live_url'](ORIGIN),remaining,False)
        require(setting('driver_app_active')==current and setting('driver_app_founder_offer')==offer,'Catalog changed during switch')
        deployed=P['read_index'](new)
        require(deployed==new_index,'Live origin index differs from verified plan')
    except Exception:
        if P['active'](ORIGIN)==new:P['promote'](ORIGIN,new,old)
        if P['active'](ORIGIN)==old and all(setting(dest)==raw for _,dest,raw in changes):
            move([[dest,src,raw] for src,dest,raw in changes])
        raise
    summary(dict(mode='retired',codes=sorted(codes),origin=new,previous=old,
                 removedFromLiveManifestBytes=sum(v['bytes'] for v in retire.values()),retained=len(remaining),
                 physicalStorageFreed='not reported by Cloudflare'))



def channel_evidence(index):
    """Read-only aggregate diagnostics; never print actor IDs, tickets or credentials."""
    general=json.loads(setting('driver_app_active') or 'null')
    offer=json.loads(setting('driver_app_founder_offer') or 'null')
    require(isinstance(general,dict) and isinstance(offer,dict),'Missing distribution channel')
    records=json.loads((ROOT/'releases/android/ledger.json').read_text())['releases']
    expected=max(r['code'] for r in records if r.get('channel')=='founder' and r.get('signingRun'))
    candidate=json.loads(setting('driver_app_candidate:'+str(expected)) or 'null')
    counts=sql("""SELECT
      (SELECT count(*) FROM service_settings WHERE setting_key GLOB 'driver_app_seen:*'
        AND json_extract(setting_value,'$.code')=?) AS seen_expected,
      (SELECT count(*) FROM service_settings WHERE setting_key GLOB 'driver_app_update:*'
        AND json_extract(setting_value,'$.target')=? AND json_extract(setting_value,'$.hits.download_started')>0) AS download_started,
      (SELECT count(*) FROM service_settings WHERE setting_key GLOB 'driver_app_update:*'
        AND json_extract(setting_value,'$.target')=? AND json_extract(setting_value,'$.hits.download_verified')>0) AS download_verified,
      (SELECT count(*) FROM service_settings WHERE setting_key GLOB 'driver_app_update:*'
        AND json_extract(setting_value,'$.target')=? AND json_extract(setting_value,'$.hits.download_error')>0) AS download_error,
      (SELECT count(*) FROM service_settings WHERE setting_key GLOB 'driver_app_update:*'
        AND json_extract(setting_value,'$.target')=? AND json_extract(setting_value,'$.hits.installer_opened')>0) AS installer_opened
      """,[expected]*5)
    summary(dict(mode='channel-diagnostic',generalCode=general.get('code'),
                 offerCode=offer.get('code'),offerBaselineCode=offer.get('activeCode'),
                 founderChannel=offer.get('channel')=='founder',
                 baselineCodeMatches=offer.get('activeCode')==general.get('code'),
                 baselineHashMatches=bool(general.get('sha256')) and offer.get('activeSha256')==general.get('sha256'),
                 expectedCode=expected,expectedCandidatePresent=isinstance(candidate,dict),
                 offerHashMatchesExpected=isinstance(candidate,dict) and bool(candidate.get('sha256')) and offer.get('sha256')==candidate.get('sha256'),
                 telemetry=counts[0]))

    record=next(r for r in records if r['code']==expected)
    proof=runpy.run_path(str(ROOT/'scripts/apk-channel-proof.py'))['proof']
    summary(proof(record,general,offer,index['packages'],setting,sql,P['live_url'](ORIGIN)))


def guarded_publication(run_id):
    require(run_id.isdigit(),'A successful private publication run is required')
    run=gh('actions/runs/'+run_id)
    require(run['repository']['id']==run['head_repository']['id']==1448189774 and (run['conclusion']=='success' or
            (str(run['id'])==os.environ.get('GITHUB_RUN_ID') and run['status']=='in_progress' and
             any(j['name']=='publish' and j['conclusion']=='success' for j in gh('actions/runs/'+run_id+'/jobs?per_page=100')['jobs']))) and
            run['head_branch']=='via-production-release' and run['actor']['login']=='marcelofgx-ctrl' and
            run['event'] in ('workflow_dispatch','push') and run['path']=='.github/workflows/apk-private-publish.yml',
            'Missing owner-authorized release')
    active=P['active'](ORIGIN)
    index=P['read_index'](active)
    require(index is not None and P['active'](ORIGIN)==active,'Expected the verified incremental origin')
    channel_evidence(index)
    return index


def duplicate_cleanup(index,apply):
    current=json.loads(setting('driver_app_active'))
    founder=json.loads(setting('driver_app_founder_offer'))
    require(founder['channel']=='founder' and founder['activeCode']==current['code'] and
            founder['activeSha256']==current['sha256'],'Unstable distribution channels')
    byname={json.loads(r['setting_value']).get('url','').split('/')[-1]:json.loads(r['setting_value']) for r in rows()}
    ordinary=sorted({r['code'] for name,r in byname.items() if name in index['packages'] and not r['version'].endswith('-rollback')},reverse=True)
    require(len(ordinary)>=3 and founder['code']==ordinary[0],'Incomplete three generation cycle')
    protected={r['code'] for r in references()}|{current['code'],founder['code']}
    require(all(type(n) is int for n in protected),'Incomplete protected references')
    receipt=[]
    for tag,backup in P['LEGACY']['archives'].items():
        name='via-traslados-conductor-'+tag+'.apk'
        require(name in byname,'Missing archive history')
        n=byname[name]['code']
        if n>=min(ordinary[2],current['code']) or {n,n+1}&protected:
            continue
        orig=backup['signing']
        inventory=gh('actions/runs/'+str(orig['run'])+'/artifacts?per_page=100')
        require(len(inventory['artifacts'])==inventory['total_count'],'Incomplete signing archive inventory')
        candidates=[a for a in inventory['artifacts'] if a['id']==orig['originalId']]
        if not candidates or candidates[0]['expired']:continue
        original=candidates[0]
        preserved=gh('actions/artifacts/'+str(backup['artifact']))
        if preserved['expired'] or datetime.fromisoformat(preserved['expires_at'])<datetime.fromisoformat(original['expires_at']):
            continue
        require(not preserved['expired'] and preserved['workflow_run']['id']==backup['run'] and
                original['name']=='via-'+tag+'-and-recovery-encrypted' and original['workflow_run']['head_sha']==orig['commit'] and
                original['digest']=='sha256:'+orig['originalDigest'] and preserved['digest']=='sha256:'+backup['digest'] and
                original['id']!=preserved['id'] and datetime.fromisoformat(preserved['expires_at'])>=datetime.fromisoformat(original['expires_at']),
                'Archive copy does not replace the exact original')
        if not apply:
            receipt.append(dict(original=original['id'],copy=preserved['id'],size=original['size_in_bytes']))
            continue
        with tempfile.TemporaryDirectory() as temp:
            def cipher(artifact):
                target=Path(temp)/'source.zip'
                P['fetch_archive'](artifact['id'],artifact['digest'][7:],target)
                with zipfile.ZipFile(target) as archive:
                    require(archive.namelist()==[tag+'-signed.via'],'Unexpected encrypted backup format')
                    with archive.open(archive.namelist()[0]) as src:
                        require(src.read(8)==b'VIA139E1','Unknown envelope')
                        return hashlib.file_digest(src,'sha256').hexdigest()
            require(cipher(original)==cipher(preserved),'Encrypted payloads differ')
        require(json.loads(setting('driver_app_active'))==current and json.loads(setting('driver_app_founder_offer'))==founder
                and not {n,n+1}&{r['code'] for r in references()},'Distribution changed before cleanup')
        summary(dict(operation='verified-equivalent-before-deletion',artifact=original['id'],
                     bytes=original['size_in_bytes'],preserved=preserved['id']))
        subprocess.run(['gh','api','--method','DELETE','repos/'+P['REPO']+'/actions/artifacts/'+str(original['id'])],check=True)
        def absent():
            remaining=gh('actions/runs/'+str(orig['run'])+'/artifacts?per_page=100')
            require(remaining['total_count']==len(remaining['artifacts']),'Incomplete post-delete inventory')
            return all(a['id']!=original['id'] for a in remaining['artifacts'])
        for delay in (0,2,4,8,16,24):
            if delay:time.sleep(delay)
            if absent():break
        else:
            raise RuntimeError('Deletion submitted. Reconcile the original ID before accounting for its size.')
        require(gh('actions/artifacts/'+str(preserved['id']))['digest']==preserved['digest'],'Preserved backup differs')
        entry=dict(removed=original['id'],bytes=original['size_in_bytes'],equivalentCopy=preserved['id'])
        summary(entry)
        receipt.append(entry)
    summary(dict(operation='deduplicate' if apply else 'plan-duplicates',artifacts=receipt,
                 verifiedRemovedBytes=sum(x.get('bytes',0) for x in receipt)))


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--apply',action='store_true')
    parser.add_argument('operation',choices=['origin','archives'])
    parser.add_argument('publication')
    args=parser.parse_args()
    index=guarded_publication(args.publication)
    if args.operation=='origin':rotate(args.apply)
    else:duplicate_cleanup(index,args.apply)
