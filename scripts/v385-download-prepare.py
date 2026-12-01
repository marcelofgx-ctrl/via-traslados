import pathlib,json,hashlib
root=pathlib.Path('apk385-download');assets=root/'assets';assets.mkdir(parents=True,exist_ok=True)
expected={}
for line in pathlib.Path('signed/verified-sha256.txt').read_text().splitlines():
 sha,name=line.split(maxsplit=1);expected[pathlib.Path(name).name]=sha
assert set(expected)=={'via-traslados-conductor-v385.apk','via-traslados-conductor-v384-rollback.apk'}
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
(root/'wrangler.jsonc').write_text(json.dumps({'name':'via-traslados-apk-v385','main':'./worker.mjs','compatibility_date':'2026-11-10','workers_dev':True,'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':True}}))
