"""Activate only a previously reviewed inactive web release; roll back on failed public checks."""
import json, pathlib, runpy, sys, time, urllib.parse, hashlib, concurrent.futures
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P']; R=m['M']; H=m['H']; WEB=m['WEB']; API=m['API']; version=R['version']; cf=R['cf']
state=json.loads(pathlib.Path(sys.argv[1]).read_text())
inventory=json.loads(pathlib.Path(sys.argv[2]).read_text())
old=state['rollback']; new=state['candidate']; api=state['api']
assert old!=new and version(WEB)==old and version(API)==api,'Active release changed; stop'
assert m['meta'](WEB,old)['id']==old and m['meta'](WEB,new)['id']==new
assert m['contract'](WEB,old)==m['contract'](WEB,new),'Binding contract mismatch'
for k in ('compatibility_date','compatibility_flags'):
 assert m['meta'](WEB,old)['resources']['script_runtime'].get(k)==m['meta'](WEB,new)['resources']['script_runtime'].get(k)
before=inventory['before']; after=inventory['after']
assert set(inventory['changed'])=={'index.html','sw.js'}
assert set(inventory['added'])=={'via-home-v120.css','via-home-v120.js','via-home-pocitos-v120.jpg'}
assert set(after)==set(before)|set(inventory['added'])
assert all(before[n]==after[n] for n in before if n not in inventory['changed'])
assert state['preview']=='https://'+new[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
def read(base,n):
 return P['get'](base+'/'+urllib.parse.quote(n,safe='/'))[0]
def digest(body):
 return hashlib.sha256(body).hexdigest()
def check(base,expected,compare_to=None):
 def one(n):
  b=read(base,n)
  if n.endswith('.html'):
   b=R['O']['sanitize_html'](b)
   if compare_to:
    assert H['html_tokens'](b)==H['html_tokens'](read(compare_to,n)),'HTML mismatch '+n
    return
  assert digest(b)==expected[n],'Asset mismatch '+n
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as p:list(p.map(one,expected))
def switch(target,expected):
 assert version(WEB)==expected and version(API)==api,'Concurrent production change'
 cf(WEB,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}]})
 for i in range(15):
  if version(WEB)==target:return
  time.sleep(2)
 raise RuntimeError('Web switch not confirmed')
prod='https://viatraslados.com'
check(state['preview'],after)
check(prod,before)
print('ROLLBACK_AVAILABLE',old,'VERIFIED_INACTIVE',new,flush=True)
try:
 switch(new,old)
 for attempt in range(4):
  try:
   check(prod,after,state['preview'])
   html=read(prod,'index.html').decode()
   assert all(s in html for s in ('V1.2.0','via-home-v120.css','via-home-v120.js','via-gps-premium','via-hour-v3144','location-shortcut'))
   assert version(WEB)==new and version(API)==api
   break
  except Exception:
   if attempt==3:raise
   time.sleep(5)
 print('WEB_V120_PRODUCTION_VERIFIED',new,'ROLLBACK',old,'API_UNCHANGED',api,flush=True)
except Exception:
 if version(WEB)==new:
  switch(old,new)
  check(prod,before)
  print('WEB_V120_ROLLBACK_VERIFIED',old,flush=True)
 raise
