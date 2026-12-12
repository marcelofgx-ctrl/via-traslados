"""Owner-dispatched static asset staging and guarded publication. No signing or pruning."""
import argparse
import base64
import email
from email import policy
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import shutil
import subprocess
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[1]
API = 'via-traslados-api'
ORIGIN = 'via-traslados-apk-v129'
WEB = 'via-traslados-web-prod'
DOMAIN = '.marcelof-gx.workers.dev'
DB = '/d1/database/dfc6a732-4817-4c49-8f2b-16ecaff3ecc0/query'
REPO = 'marcelofgx-ctrl/via-traslados'
CHUNK = 16*1024*1024
LEGACY = json.loads((ROOT/'releases/android/legacy-origin.json').read_text())
PUBLIC = json.loads((ROOT/'releases/android/legacy-public.json').read_text())
module = lambda name: runpy.run_path(str(ROOT/'scripts'/name))
verify_pair = module('apk-read-signed-pair.py')['inspect']
combine = module('apk-origin-delta.py')['combine']


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def provider(path, data=None, *, content_type='application/json', token=None, raw=False):
    require(path.startswith('/'), 'Invalid provider path')
    endpoint = 'https://api.cloudflare.com/client/v4/accounts/' + os.environ['CLOUDFLARE_ACCOUNT_ID']
    headers = {'Authorization':'Bearer '+(token or os.environ['CLOUDFLARE_API_TOKEN']), 'Content-Type':content_type}
    if data is not None and not isinstance(data,bytes):
        data = json.dumps(data).encode()
    try:
        with urllib.request.urlopen(urllib.request.Request(endpoint+path, data=data, headers=headers),timeout=180) as res:
            if raw:
                return res.headers.get('Content-Type',''),res.read()
            body=json.load(res)
    except urllib.error.HTTPError as exc:
        try:
            codes=[item.get('code') for item in json.load(exc).get('errors',[])]
        except (TypeError,ValueError,KeyError):
            codes=[]
        raise RuntimeError(f'Cloudflare HTTP {exc.code} ({codes}) on {path}') from None
    require(body.get('success'), 'Provider operation failed on '+path)
    return body['result']


def worker_path(worker):
    return '/workers/scripts/'+worker


def active(worker):
    obj=provider(worker_path(worker)+'/deployments')
    rows=obj['deployments'] if isinstance(obj,dict) else obj
    versions=rows[0]['versions']
    require(len(versions)==1 and versions[0]['percentage']==100,'Split deployment on '+worker)
    return versions[0]['version_id']


def version(worker,vid):
    return provider(worker_path(worker)+'/versions/'+vid)


def latest(worker):
    obj=provider(worker_path(worker)+'/versions')
    return (obj['items'] if isinstance(obj,dict) else obj)[0]['id']


def sql(statement,params=()):
    obj=provider(DB,{'sql':statement,'params':list(params)})
    require(len(obj)==1 and obj[0]['success'],'Catalog query failed')
    return obj[0]['results']


def setting(key):
    rows=sql('SELECT setting_value FROM service_settings WHERE setting_key=?',[key])
    return rows[0]['setting_value'] if rows else None


def multipart(parts):
    boundary='via'+uuid.uuid4().hex
    blocks=[]
    for name,filename,mime,payload in parts:
        field='Content-Disposition: form-data; name="'+name+'"'
        if filename:
            field+='; filename="'+filename+'"'
        blocks.extend([('--'+boundary+'\r\n'+field+'\r\nContent-Type: '+mime+'\r\n\r\n').encode(),payload,b'\r\n'])
    blocks.append(('--'+boundary+'--\r\n').encode())
    return 'multipart/form-data; boundary='+boundary,b''.join(blocks)


def files_on_worker(worker,expected,staged=None):
    require(active(worker)==expected and latest(worker)==(staged or expected),'Live and latest worker identities differ')
    mime,raw=provider(worker_path(worker),raw=True)
    message=email.message_from_bytes(('Content-Type: '+mime+'\r\nMIME-Version: 1.0\r\n\r\n').encode()+raw,policy=policy.default)
    if not message.is_multipart() and worker==API and 'javascript' in mime:
        return {'index.mjs':raw}
    require(message.is_multipart(),'Unrecognized Workers module response')
    result={}
    for part in message.iter_parts():
        name=part.get_filename() or part.get_param('name',header='content-disposition')
        require(name and name not in result,'Ambiguous Worker module')
        result[name]=part.get_payload(decode=True)
    return result


def fetch_archive(artifact,digest,dest):
    with dest.open('wb') as output:
        subprocess.run(['gh','api',f'repos/{REPO}/actions/artifacts/{artifact}/zip'],stdout=output,check=True)
    with dest.open('rb') as f:
        require(hashlib.file_digest(f,'sha256').hexdigest()==digest,'Encrypted archive digest mismatch')


def split_package(src,name,sha,private,folder):
    digest=hashlib.sha256()
    parts=[]
    size=0
    while block:=src.read(CHUNK):
        digest.update(block)
        size+=len(block)
        part=name+'.part'+str(len(parts))
        (folder/part).write_bytes(block)
        parts.append(part)
    require(size>0 and digest.hexdigest()==sha,'Invalid APK bytes for '+name)
    return dict(sha=sha,size=size,chunk=CHUNK,parts=parts,private=private)


def bootstrap_origin(directory,assets):
    packages={}
    for name,sha in PUBLIC.items():
        req=urllib.request.Request('https://'+ORIGIN+DOMAIN+'/'+name,headers={'Accept-Encoding':'identity','User-Agent':'Via-APK-Migration/1.0'})
        with urllib.request.urlopen(req,timeout=100) as stream:
            require(stream.status==200,'Unavailable historical public package')
            packages[name]=split_package(stream,name,sha,False,assets)
    for tag,spec in LEGACY['archives'].items():
        with tempfile.TemporaryDirectory(dir=directory) as tmp:
            p=Path(tmp)
            fetch_archive(spec['artifact'],spec['digest'],p/'source.zip')
            with zipfile.ZipFile(p/'source.zip') as z:
                expected=tag+'-signed.via'
                require(z.namelist()==[expected],'Unexpected bootstrap archive')
                z.extract(expected,p)
            subprocess.run(['node',ROOT/'scripts/v139-artifact-envelope.cjs','decrypt',p/expected,p/'pair.tar'],check=True)
            with tarfile.open(p/'pair.tar','r:') as archive:
                for item in archive.getmembers():
                    name=item.name.removeprefix('./')
                    if not name.endswith('.apk'):
                        continue
                    require(item.isreg() and name not in packages and name in LEGACY['privateHashes'] and
                            re.fullmatch('via-traslados-conductor-'+tag+r'(?:-recovery\d+)?\.apk',name),'Unknown historical package')
                    with archive.extractfile(item) as stream:
                        packages[name]=split_package(stream,name,LEGACY['privateHashes'][name],True,assets)
    require(set(packages)==set(PUBLIC)|set(LEGACY['privateHashes']),'Bootstrap inventory incomplete')
    return packages


def asset_session(index,assets):
    script=worker_path(ORIGIN)
    session=provider(script+'/assets-upload-session',{'manifest':index['assets']})
    token=session['jwt']
    by_hash={v['hash']:k[1:] for k,v in index['assets'].items()}
    pending=session.get('buckets',[])
    completed=token if not pending else None
    for bucket in pending:
        parts=[]
        for key in bucket:
            require(key in by_hash,'Unknown requested asset')
            path=assets/by_hash[key]
            require(path.is_file(),'Provider requires an earlier part; restore only the referenced package before retry')
            block=path.read_bytes()
            require(hashlib.sha256(block).hexdigest()[:32]==key,'Changed part')
            parts.append((key,key,'application/octet-stream',base64.b64encode(block)))
        mime,body=multipart(parts)
        reply=provider('/workers/assets/upload?base64=true',body,content_type=mime,token=token)
        if reply and reply.get('jwt'):
            completed=reply['jwt']
    require(completed,'Incomplete asset upload')
    return completed


def staged_version(worker,metadata,files):
    parts=[('metadata',None,'application/json',json.dumps(metadata).encode())]
    for name,(mime,blob) in files.items():
        parts.append((name,name,mime,blob))
    mime,body=multipart(parts)
    result=provider(worker_path(worker)+'/versions'+('?bindings_inherit=strict' if worker==API else ''),body,content_type=mime)
    vid=result['id']
    require(str(uuid.UUID(vid))==vid,'Unrecognized staged version ID')
    return vid


def read_index(active_origin):
    if active_origin==LEGACY['workerVersion']:
        return None
    deployed=files_on_worker(ORIGIN,active_origin)
    if 'origin-index.txt' in deployed:
        return json.loads(deployed['origin-index.txt'])
    require(active_origin==LEGACY['workerVersion'],'Unknown legacy origin, refusing to replace contents')
    return None


def probe(base,path,method='GET',headers=None):
    req=urllib.request.Request(base+path,method=method,headers={'User-Agent':'Via-APK-Publication/1.0',**(headers or {})})
    try:
        with urllib.request.urlopen(req,timeout=25) as res:
            return res.status,res.headers
    except urllib.error.HTTPError as exc:
        return exc.code,exc.headers


def check_origin(host,packages,exhaustive):
    for name,item in packages.items():
        if item['private']:
            require(probe(host,name,'HEAD')[0] in (403,404),'Private file exposed')
            # Each raw asset must go through the Worker first.
            for part in (item['parts'] if exhaustive else item['parts'][:1]):
                require(probe(host,part,'GET',{'Range':'bytes=0-0'})[0] in (403,404),'Private part exposed')
        else:
            code,headers=probe(host,name,'HEAD')
            require(code==200 and headers.get('X-APK-SHA256')==item['sha'] and
                    headers.get('Content-Length')==str(item['size']),'Public contract mismatch')


def select_record(code):
    rows=json.loads((ROOT/'releases/android/ledger.json').read_text())['releases']
    matches=[r for r in rows if str(r['code'])==code and r.get('signingRun') and r.get('channel')=='founder']
    require(len(matches)==1,'No unique approved signed release')
    return matches[0]


def package_info(record,directory,stage):
    archive=directory/'current.zip'
    fetch_archive(record['artifactId'],record['artifactDigest'],archive)
    package_dir=directory/'signed'
    package_dir.mkdir()
    items=verify_pair(record,archive,package_dir)
    with tarfile.open(package_dir/'pair.tar','r:') as bundle:
        for p in items:
            filename=p['name'].removeprefix('via-traslados-conductor-').removesuffix('.apk')+'.epoch'
            entries=[m for m in bundle.getmembers() if m.name in (filename,'./'+filename)]
            require(len(entries)==1 and entries[0].isreg() and entries[0].size<32,'Invalid build time')
            p['builtAt']=int(bundle.extractfile(entries[0]).read().strip())
            p['notes']='Actualización privada del fundador.' if p['code']==record['code'] else 'Recuperación privada de la versión anterior.'
    manifest={}
    for p in items:
        with (package_dir/p['name']).open('rb') as f:
            manifest[p['name']]=split_package(f,p['name'],p['sha256'],True,stage/'assets')
    return items,manifest


def origin_stage(old,record,directory):
    stage=directory/'stage'
    (stage/'assets').mkdir(parents=True)
    items,pair=package_info(record,directory,stage)
    mark='APK origin '+old+' '+record['sha256'][:16]+' '+record['recoverySha256'][:16]
    last=latest(ORIGIN)
    if last!=old:
        meta=version(ORIGIN,last)
        require(meta.get('annotations',{}).get('workers/message')==mark,'Unrelated staged origin')
        parts=files_on_worker(ORIGIN,old,last)
        index=json.loads(parts['origin-index.txt'])
        require(all(index['packages'].get(k)==v for k,v in pair.items()),'Staged pair differs')
        if old==LEGACY['workerVersion']:
            prior={**PUBLIC,**LEGACY['privateHashes']}
            require(set(index['packages'])==set(prior)|set(pair) and
                    all(index['packages'][k]['sha']==v and index['packages'][k]['private']==(k not in PUBLIC)
                        for k,v in prior.items()),'Staged migration differs')
        return last,items,index['packages']
    index=read_index(old)
    if index is None:
        packages=bootstrap_origin(directory,stage/'assets')
        packages.update(pair)
        index={'packages':{},'assets':{}}
    else:
        packages=pair
    (stage/'manifest.json').write_text(json.dumps(packages))
    shutil.copyfile(ROOT/'scripts/v138-private-download-worker.mjs',stage/'worker.mjs')
    subprocess.run(['node',ROOT/'scripts/apk-verify-origin.cjs',stage],check=True)
    full=combine(index,stage,PUBLIC)
    if full==index:
        return old,items,full['packages']
    token=asset_session(full,stage/'assets')
    runtime=version(ORIGIN,old)['resources']['script_runtime']
    require(active(ORIGIN)==old and latest(ORIGIN)==old,'Concurrent origin change')
    meta={'main_module':'worker.mjs','compatibility_date':runtime['compatibility_date'],
          'compatibility_flags':runtime.get('compatibility_flags') or [],'bindings':[{'name':'ASSETS','type':'assets'}],
          'annotations':{'workers/message':mark},'assets':{'jwt':token,'config':{'run_worker_first':True}}}
    source=(stage/'worker.mjs').read_text().replace("import manifest from './manifest.json';",
        "import rawIndex from './origin-index.txt';\nconst manifest=JSON.parse(rawIndex).packages;")
    require('const manifest=JSON.parse(rawIndex).packages;' in source,'Unknown origin module')
    vid=staged_version(ORIGIN,meta,{'worker.mjs':('application/javascript+module',source.encode()),
        'origin-index.txt':('text/plain',json.dumps(full,separators=(',',':')).encode())})
    return vid,items,full['packages']


def binding_map(meta):
    bindings=meta['resources']['bindings']
    if isinstance(bindings,dict):
        return {name:dict(b,name=name) for name,b in bindings.items()}
    return {b['name']:b for b in bindings}


def gateway_stage(old):
    after=module('apk-prepare-gateway.py')['embedded'](ROOT/'backend/private-apk.js')
    last=latest(API)
    if last!=old:
        prior=version(API,old)
        staged=version(API,last)
        mark='APK gateway '+old+' '+hashlib.sha256(after.encode()).hexdigest()[:16]
        require(staged.get('annotations',{}).get('workers/message')==mark,'Unrelated staged gateway')
        require(binding_map(prior)==binding_map(staged) and prior['resources']['script_runtime']==staged['resources']['script_runtime'],'Staged gateway differs')
        return last
    parts=files_on_worker(API,old)
    require('index.mjs' in parts and set(parts)<= {'index.mjs','metadata'},'Unsupported API module set')
    current=parts['index.mjs'].decode()
    embed=module('apk-prepare-gateway.py')['embedded']
    before=embed(ROOT/'backend/private-apk-v145.js')
    after=embed(ROOT/'backend/private-apk.js')
    if current.count(after)==1 and before not in current:
        return old
    require(current.count(before)==1 and after not in current and
            hashlib.sha256(parts['index.mjs']).hexdigest()=='d18d169d73683b0376723d4ec7d0b6b94a5d27539f9bc2e45b9e70ad1df64d47',
            'Unexpected deployed gateway content')
    replacement=current.replace(before,after,1)
    require(replacement.replace(after,before,1)==current,'Non-local API change')
    old_meta=version(API,old)
    bindings=binding_map(old_meta)
    require(bindings.get('VIA_PRIVATE_APKS',{}).get('service')==ORIGIN and
            bindings['VIA_PRIVATE_APKS'].get('entrypoint')=='PrivateDownloads','Unknown APK service binding')
    require((bindings.get('DB',{}).get('id') or bindings.get('DB',{}).get('database_id'))=='dfc6a732-4817-4c49-8f2b-16ecaff3ecc0','Unknown application database')
    runtime=old_meta['resources']['script_runtime']
    # Source, binding identity and compatibility are checked before and after the inactive upload.
    # Inheritance leaves all binding values inside Cloudflare.
    metadata={'main_module':'index.mjs','compatibility_date':runtime['compatibility_date'],
              'compatibility_flags':runtime.get('compatibility_flags') or [],
              'bindings':[{'name':key,'type':'inherit'} for key in bindings]}
    for key in ['usage_model','limits','placement','observability']:
        if runtime.get(key) is not None:
            metadata[key]=runtime[key]
    require(latest(API)==old and active(API)==old,'API changed during preparation')
    metadata['annotations']={'workers/message':'APK gateway '+old+' '+hashlib.sha256(after.encode()).hexdigest()[:16]}
    new=staged_version(API,metadata,{'index.mjs':('application/javascript+module',replacement.encode())})
    updated=version(API,new)
    require(binding_map(updated)==bindings and updated['resources']['script_runtime']==runtime,'Runtime or binding drift in preview')
    return new


def live_url(worker,vid=None):
    prefix=vid[:8]+'-' if vid else ''
    return 'https://'+prefix+worker+DOMAIN+'/'


def check_gateway(host):
    require(probe(host,'api/health')[0]==200,'Health check failed')
    for path,method in [('api/app/version','GET'),('api/app/version/download-token','POST'),('api/app/version/download','GET')]:
        require(probe(host,path,method)[0]==401,'Anonymous access policy mismatch')


def promote(worker,previous,desired):
    if previous==desired:
        require(active(worker)==desired,'Unexpected live version')
        return
    require(active(worker)==previous,'Concurrent deployment')
    provider(worker_path(worker)+'/deployments',{'strategy':'percentage','versions':[{'percentage':100,'version_id':desired}]})
    for _ in range(12):
        if active(worker)==desired:
            return
        time.sleep(3)
    raise RuntimeError('Deployment did not converge')


def successor_policy(record,active_raw,selector_raw,mode='candidate'):
    general=json.loads(active_raw)
    prior=setting('driver_app_candidate:'+str(record['testedPreviousCode'])) if general['code']!=record['testedPreviousCode'] else None
    rows=json.loads((ROOT/'releases/android/ledger.json').read_text())['releases']
    args=dict(rows=rows,code=record['code'],general=general,offer=json.loads(selector_raw) if selector_raw else None,
              previous=json.loads(prior) if prior else None,mode=mode)
    node="const policy=require('./scripts/apk-private-successor.cjs');console.log(JSON.stringify(policy(JSON.parse(require('fs').readFileSync(0,'utf8')))))"
    return json.loads(subprocess.check_output(['node','-e',node],cwd=ROOT,input=json.dumps(args),text=True))


def check_predecessor(plan,packages):
    p=plan['privatePredecessor']
    if p:
        item=packages.get(p['name']) if packages else None
        require(item and item['private'] and item['sha']==p['sha256'] and item['size']==p['bytes'],
                'Tested private predecessor missing from verified origin')


def registration(record,items,active_raw,selector_raw,packages,plan):
    require(successor_policy(record,active_raw,selector_raw)==plan,'Tested predecessor changed during preparation')
    check_predecessor(plan,packages)
    proof={p['name']:{'sha256':packages[p['name']]['sha'],'bytes':packages[p['name']]['size'],'private':packages[p['name']]['private']} for p in items}
    args={'activeRaw':active_raw,'previousOfferRaw':selector_raw,'candidate':items[0],'recovery':items[1],
          'apiFromCodes':plan['from'],'testedPreviousCode':record['testedPreviousCode'],'verifiedOrigin':proof}
    node="const reg=require('./scripts/apk-private-catalog.cjs');console.log(JSON.stringify(reg(JSON.parse(require('fs').readFileSync(0,'utf8')))))"
    return json.loads(subprocess.check_output(['node','-e',node],cwd=ROOT,input=json.dumps(args),text=True))


def perform(code):
    record=select_record(code)
    subprocess.run(['node',ROOT/'scripts/apk-verify-signing.cjs',code],check=True)
    general=setting('driver_app_active')
    previous_offer=setting('driver_app_founder_offer')
    g=json.loads(general)
    plan=successor_policy(record,general,previous_offer)
    initial={w:active(w) for w in (API,ORIGIN,WEB)}
    if plan['privatePredecessor']:
        index=read_index(initial[ORIGIN])
        check_predecessor(plan,index['packages'] if index else None)
    check_gateway(live_url(API))
    with tempfile.TemporaryDirectory() as tmp:
        new_api=gateway_stage(initial[API])
        print('Verified unchanged bindings on staged gateway',new_api,flush=True)
        check_gateway(live_url(API,new_api if new_api!=initial[API] else None))
        new_origin,items,packages=origin_stage(initial[ORIGIN],record,Path(tmp))
        print('Staged private origin',new_origin,flush=True)
        check_origin(live_url(ORIGIN,new_origin if new_origin!=initial[ORIGIN] else None),packages,True)
        stmt=registration(record,items,general,previous_offer,packages,plan)
        keys=dict(stmt['entries'])
        before={k:setting(k) for k in keys}
        require(all(before[k] is None or before[k]==v for k,v in keys.items() if k!='driver_app_founder_offer'),
                'Existing private catalog entry differs')
        require(setting('driver_app_active')==general and setting('driver_app_founder_offer')==previous_offer and
                all(active(w)==v for w,v in initial.items()),'Production changed while staging')
        require(latest(API)==new_api and latest(ORIGIN)==new_origin,'Another version was staged')
        try:
            promote(ORIGIN,initial[ORIGIN],new_origin)
            check_origin(live_url(ORIGIN),packages,False)
            require(active(WEB)==initial[WEB] and setting('driver_app_active')==general,'Concurrent change at activation')
            promote(API,initial[API],new_api)
            check_gateway(live_url(API))
            require(active(ORIGIN)==new_origin and active(API)==new_api and active(WEB)==initial[WEB],
                    'Deployment changed before registration')
            sql(stmt['sql'],stmt['params'])
            require(all(setting(k)==v for k,v in keys.items()) and setting('driver_app_active')==general,
                    'Publication requires catalog reconciliation')
        except Exception:
            # A lost response can follow a successful commit. Leave known binaries in service in that case.
            unchanged=(before=={k:setting(k) for k in keys} and setting('driver_app_active')==general and active(WEB)==initial[WEB])
            if unchanged and previous_offer!=keys['driver_app_founder_offer']:
                if new_api!=initial[API] and active(API)==new_api:
                    promote(API,new_api,initial[API])
                if new_origin!=initial[ORIGIN] and active(ORIGIN)==new_origin:
                    promote(ORIGIN,new_origin,initial[ORIGIN])
            raise
        print(json.dumps({'published':record['code'],'recovery':record['recoveryCode'],'general':g['code'],
                          'originVersion':new_origin,'apiVersion':new_api,'retainedPackages':len(packages),
                          'releaseHashes':[p['sha256'] for p in items]}))


def offer_recovery(code):
    record=select_record(code)
    before={w:active(w) for w in (API,ORIGIN)}
    current=setting('driver_app_active')
    selector=setting('driver_app_founder_offer')
    general=json.loads(current)
    old=json.loads(selector)
    plan=successor_policy(record,current,selector,'recovery')
    require((old['code'],old['sha256']) in [(record['code'],record['sha256']),(record['recoveryCode'],record['recoverySha256'])],
            'Selector belongs to a different release')
    index=read_index(before[ORIGIN])
    require(index is not None,'Verified versioned origin required')
    check_predecessor(plan,index['packages'])
    keys=[]
    for n,sha in [(record['code'],record['sha256']),(record['recoveryCode'],record['recoverySha256'])]:
        key='driver_app_candidate:'+str(n)
        raw=setting(key)
        row=json.loads(raw)
        name=row['url'].removeprefix(live_url(ORIGIN))
        item=index['packages'].get(name)
        require(row['code']==n and row['sha256']==sha and item and item['private'] and item['sha']==sha and
                item['size']==row['bytes'],'Private recovery catalog differs from verified origin')
        check_origin(live_url(ORIGIN),{name:item},False)
        keys.extend([key,raw])
    source=files_on_worker(API,before[API])['index.mjs'].decode()
    require(source.count(module('apk-prepare-gateway.py')['embedded'](ROOT/'backend/private-apk.js'))==1,
            'Expected founder authorization gateway unavailable')
    require(all(active(w)==vid for w,vid in before.items()),'Concurrent deployment')
    wanted=json.dumps(dict(channel='founder',activeCode=general['code'],activeSha256=general['sha256'],
                           code=record['recoveryCode'],sha256=record['recoverySha256'],**{'from':[record['code'],record['recoveryCode']]}),
                      separators=(',',':'))
    sql("""UPDATE service_settings SET setting_value=?, updated_at=unixepoch(),updated_by='system'
        WHERE setting_key='driver_app_founder_offer' AND setting_value=? AND setting_value<>?
        AND (SELECT setting_value FROM service_settings WHERE setting_key='driver_app_active')=?
        AND (SELECT setting_value FROM service_settings WHERE setting_key=?)=?
        AND (SELECT setting_value FROM service_settings WHERE setting_key=?)=?""",[wanted,selector,wanted,current,*keys])
    require(setting('driver_app_founder_offer')==wanted and setting('driver_app_active')==current,'Concurrent catalog change')
    print('Founder recovery selected',record['recoveryCode'],'general',general['code'])


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('code')
    parser.add_argument('--recovery',action='store_true')
    args=parser.parse_args()
    os.umask(0o077)
    if args.recovery:
        offer_recovery(args.code)
    else:
        perform(args.code)
