import pathlib,json,hashlib
root=pathlib.Path('apk384-download');assets=root/'assets';assets.mkdir(parents=True,exist_ok=True)
expected={'via-traslados-conductor-v384.apk':'47505e132191b8b58f0a2adce128cd0bab1ed43a98e7d98ba8ee927c8f8b44f5','via-traslados-conductor-v383-rollback.apk':'8cf9d5aa83263a6a5750a2d15ee0a28060b9ad4adb7199966236c907e8d71980'}
manifest={};chunk=16*1024*1024
for n,sha in expected.items():
 p=pathlib.Path('signed')/n
 assert hashlib.file_digest(p.open('rb'),'sha256').hexdigest()==sha
 parts=[]
 with p.open('rb') as f:
  while b:=f.read(chunk):
   name=n+'.part'+str(len(parts));(assets/name).write_bytes(b);parts.append(name)
 manifest[n]={'sha':sha,'size':p.stat().st_size,'chunk':chunk,'parts':parts}
(root/'manifest.json').write_text(json.dumps(manifest))
(root/'wrangler.jsonc').write_text(json.dumps({'name':'via-traslados-apk-v384','main':'./worker.mjs','compatibility_date':'2026-11-10','workers_dev':True,'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':True}}))
