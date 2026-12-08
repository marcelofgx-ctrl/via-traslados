"""Release the exact reviewed HD candidate, changing only entrypoint and PWA cache; safe rollback."""
import concurrent.futures, hashlib, json, os, pathlib, runpy, shutil, sys, time, urllib.parse, subprocess
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P']; R=m['M']; H=m['H']; WEB=m['WEB']; API=m['API']; version=R['version']; cf=R['cf']
old='dd807593-3884-4907-8f0a-8da19fa52afe'
base=pathlib.Path(sys.argv[2]); assets=pathlib.Path(sys.argv[3]); out=assets.parent
qa=json.loads(pathlib.Path(sys.argv[4]).read_text())
api=qa['api']; before=qa['before']
def sha(b):return hashlib.sha256(b).hexdigest()
def inv(p):return {str(f.relative_to(p)):sha(f.read_bytes()) for f in p.rglob('*') if f.is_file()}
def guard():
 assert version(WEB)==old and version(API)==api,'Concurrent production change'
def url(t):return 'https://'+t[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
def read(b,n,q=''):return P['get'](b+'/'+urllib.parse.quote(n,safe='/')+q)[0]
def check(b,expected,htmlref=None):
 def one(n):
  data=read(b,n)
  if n.endswith('.html'):
   data=R['O']['sanitize_html'](data)
   if htmlref:
    ref=R['O']['sanitize_html'](read(htmlref,n));assert sha(ref)==expected[n],n
    assert H['html_tokens'](data)==H['html_tokens'](ref),n
    return
  assert sha(data)==expected[n],f'Asset mismatch {n} at {b}'
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as p:list(p.map(one,expected))
def retry(f):
 for i in range(8):
  try:return f()
  except Exception:
   if i==7:raise
   time.sleep(8)
def prepare():
 guard()
 assert P['latest_uploaded_version'](WEB)==old
 assert inv(base)==before and inv(assets)==qa['after']
 assert qa['after']['via-home-v120.css']=='4a2b17f5f9530a6788ec9e24d3b206c52dbeb57f825a27a898b54a6e65d8cdd1'
 assert qa['after']['via-home-v120.js']=='42e24af107edc4ec298c8fff5e51622591a9b6ed315a77a462dfb6aef3db6936'
 assert qa['after']['via-home-pocitos-hd-v121.webp']=='a46dbf39b05f1564497f137f49de69eb092908ee811bd3aa607540d66b79d41b'
 for ext in ('css','js'):
  shutil.copyfile(assets/('via-home-v120.'+ext),assets/('via-home-v121.'+ext))
  shutil.copyfile(base/('via-home-v120.'+ext),assets/('via-home-v120.'+ext))
 p=assets/'index.html';s=p.read_text()
 assert 'V1.2.0' in s
 s=s.replace('V1.2.0','V1.2.1')
 for ext in ('css','js'):
  a='via-home-v120.'+ext+'?v=120'
  assert s.count(a)==1,a
  s=s.replace(a,'via-home-v121.'+ext+'?v=121')
 p.write_text(s)
 p=assets/'sw.js';s=p.read_text()
 assert s.count('via-traslados-v1.2.0-prod')==1 and s.count('const ASSETS=[')==1
 s=s.replace('via-traslados-v1.2.0-prod','via-traslados-v1.2.1-prod').replace('const ASSETS=[',"const ASSETS=['./via-home-v121.css?v=121','./via-home-v121.js?v=121','./via-home-pocitos-hd-v121.webp',",1)
 p.write_text(s)
 after=inv(assets); added=set(after)-set(before); changed={k for k in before if after[k]!=before[k]}
 assert changed=={'index.html','sw.js'} and added=={'via-home-v121.css','via-home-v121.js','via-home-pocitos-hd-v121.webp'}
 assert after['via-home-v121.css']==qa['after']['via-home-v120.css'] and after['via-home-v121.js']==qa['after']['via-home-v120.js']
 assert len(after)==82
 root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 source=R['O']['get_live_worker_source']()
 assert 'VIA_TRAFFIC_CAPTURE' in source and 'TRAFFIC_BUDGET' in source
 (out/'web.mjs').write_text(source)
 b=m['contract'](WEB,old);uid=b['POI_CACHE'].get('id') or b['POI_CACHE'].get('database_id');rt=m['meta'](WEB,old)['resources']['script_runtime']
 c={'name':WEB,'main':'web.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'vars':{'VIA_PLACES_ENABLED':'true','VIA_TRAFFIC_CAPTURE':'true','VIA_TRAFFIC_ENABLED':'false'},'services':[{'binding':'VIA_POI_API','service':API}],'d1_databases':[{'binding':'POI_CACHE','database_name':'via-poi-cache-prod','database_id':uid},{'binding':'TRAFFIC_DB','database_name':'via-traffic-prod','database_id':'1cdec3de-5faf-4b24-9b30-81830d748d65','jurisdiction':'eu'}],'ratelimits':[{'name':'TRAFFIC_BUDGET','namespace_id':'11020261204','simple':{'limit':30,'period':60}}],'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':['/api/*']}}
 (out/'wrangler.jsonc').write_text(json.dumps(c))
 (out/'release.json').write_text(json.dumps({'before':before,'after':after,'rollback':old,'api':api},indent=2))
 guard();print('HD_RELEASE_PREPARED',len(after),'rollback',old,flush=True)
def activate():
 guard(); state=json.loads((out/'release.json').read_text());after=state['after']
 new=P['latest_uploaded_version'](WEB);assert new!=old
 assert m['contract'](WEB,new)==m['contract'](WEB,old)
 for k in ('compatibility_date','compatibility_flags'):
  assert m['meta'](WEB,new)['resources']['script_runtime'].get(k)==m['meta'](WEB,old)['resources']['script_runtime'].get(k)
 retry(lambda:check(url(new),after))
 check('https://viatraslados.com',before,url(old))
 guard()
 def switch(t,expected):
  assert version(WEB)==expected and version(API)==api
  cf(WEB,'/deployments',{'strategy':'percentage','versions':[{'version_id':t,'percentage':100}]})
  retry(lambda: assert_version(t))
 def assert_version(t):
  assert version(WEB)==t and version(API)==api
 print('HD_CANDIDATE_VERIFIED',new,'ROLLBACK',old,flush=True)
 try:
  switch(new,old)
  retry(lambda:check('https://viatraslados.com',after,url(new)))
  # Verify the versioned URLs referenced by the updated HTML and service worker.
  for n in ('via-home-v121.css','via-home-v121.js'):
   assert sha(read('https://viatraslados.com',n,'?v=121'))==after[n]
  html=read('https://viatraslados.com','index.html').decode()
  assert 'V1.2.1' in html and 'via-home-v121.css?v=121' in html and 'via-home-v121.js?v=121' in html
  assert_version(new)
  state.update({'candidate':new,'production_verified':True});(out/'release.json').write_text(json.dumps(state,indent=2))
  print('WEB_V121_PRODUCTION_VERIFIED',new,'ROLLBACK',old,'API_UNCHANGED',api,flush=True)
 except Exception:
  if version(WEB)==new:
   switch(old,new);retry(lambda:check('https://viatraslados.com',before,url(old)))
   print('WEB_V121_ROLLBACK_VERIFIED',old,flush=True)
  raise
{'prepare':prepare,'activate':activate}[sys.argv[1]]()
