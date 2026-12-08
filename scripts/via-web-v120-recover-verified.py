"""Recover and verify the already visually reviewed candidate. Never promote mismatched bytes."""
import pathlib, json, hashlib, runpy, sys, urllib.request, urllib.parse, concurrent.futures, time
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P']; R=m['M']; H=m['H']; WEB=m['WEB']; API=m['API']; version=R['version']; cf=R['cf']
inventory=json.loads(pathlib.Path(sys.argv[1]).read_text())
assert len(inventory['before'])==76 and len(inventory['after'])==79
assert set(inventory['changed'])=={'index.html','sw.js'}
assert set(inventory['added'])=={'via-home-v120.css','via-home-v120.js','via-home-pocitos-v120.jpg'}
old='803bc9c7-9e3e-4932-b430-6c52e606f9d0'; api='1ebe32d6-c59a-4400-8722-23a72b6f8e14'
assert version(WEB)==old and version(API)==api
new=P['latest_uploaded_version'](WEB)
assert new not in (old,'96644387-c4b9-4ee2-9740-c2cd73b49ebb')
assert m['contract'](WEB,new)==m['contract'](WEB,old)
for k in ('compatibility_date','compatibility_flags'):
 assert m['meta'](WEB,new)['resources']['script_runtime'].get(k)==m['meta'](WEB,old)['resources']['script_runtime'].get(k)
print('RECOVERY_CANDIDATE',new,'ROLLBACK',old,flush=True)
preview='https://'+new[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
prod='https://viatraslados.com'
def fetch(base,n,query=''):
 u=base+'/'+urllib.parse.quote(n,safe='/')+query
 b,h=P['get'](u)
 if n.endswith('.html'):b=R['O']['sanitize_html'](b)
 return hashlib.sha256(b).hexdigest(),len(b),h.get('Content-Type',''),h.get('CF-Cache-Status','')
def check(base,expected,stage):
 def one(item):
  n,want=item
  # Check canonical URL, with versioned cache-busting retry if stale. Exact expected hash remains mandatory.
  a=fetch(base,n)
  if a[0]==want:return
  b=fetch(base,n,'?v=120' if n in ('via-home-v120.js','via-home-v120.css') else '?via-release-verify='+new[:8])
  c=fetch(base,n,'?via-release-verify='+new)
  print('ASSET_MISMATCH_DIAGNOSTIC',stage,n,'expected',want,'canonical',a,'versioned',b,'fresh',c,flush=True)
  # Do not accept different canonical bytes, even if query variants match.
  raise AssertionError('Exact asset mismatch: '+n)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(one,expected.items()))
check(prod,inventory['before'],'baseline')
check(preview,inventory['after'],'reviewed-preview')
assert P['latest_uploaded_version'](WEB)==new and version(WEB)==old and version(API)==api
out=pathlib.Path(sys.argv[2]);out.write_text(json.dumps({'candidate':new,'rollback':old,'api':api,'preview':preview}))
print('EXACT_REVIEWED_CANDIDATE_VERIFIED',new,flush=True)
