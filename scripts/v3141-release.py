import runpy,pathlib,json,urllib.parse,urllib.request,time,sys,subprocess,concurrent.futures,re
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf']
A='c862c083-4567-43b2-8670-1486a9eb3746';out=pathlib.Path('v3141');assets=out/'assets';state=out/'state.json';baseline=out/'baseline.txt'
W=baseline.read_text().strip() if baseline.exists() else v(WEB)
def guard():assert v(WEB)==W and v(API)==A
def prepare():
 guard();assert P['latest_uploaded_version'](WEB)==W
 assert P['get']('https://viatraslados.com/via-brand-v314.css?v=31.4')[0]==pathlib.Path('v314.css').read_bytes(),'Active stylesheet differs from reviewed V31.4'
 out.mkdir(parents=True,exist_ok=True);baseline.write_text(W);print('Web rollback baseline '+W+'; API '+A)
 assets.mkdir(parents=True,exist_ok=True)
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());names=set(r['hashes'])|{'v31-tracking.css','via-brand-v312.css','via-brand-v313.css','via-brand-v314.css'}
 def copy(n):
  b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,names))
 # Only the home page and cache version change; retain every functional asset.
 p=assets/'index.html';s=p.read_text()
 assert 'V31.4.1' not in s and 'V31.4' in s and 'reference-booking' in s and 'premium-brand' in s and '</head>' in s
 s=s.replace('aria-label="Versión 30.4.10.26"','aria-label="Versión 31.4.1"').replace('V31.4','V31.4.1').replace('/via-brand-v314.css?v=31.4','/via-brand-v3141.css?v=31.4.1')
 assert '/via-brand-v3141.css?v=31.4.1' in s
 p.write_text(s)
 (assets/'via-brand-v3141.css').write_bytes(pathlib.Path('v3141.css').read_bytes())
 p=assets/'sw.js';s=p.read_text()
 # A new cache namespace prevents stale HTML after the release.
 s,n=re.subn(r"const VERSION='[^']+'", "const VERSION='via-traslados-v31.4.1-prod'",s,count=1);assert n==1
 p.write_text(s)
 (out/'web.mjs').write_text(R['O']['get_live_worker_source']());b=m['contract'](WEB,W);uid=b['POI_CACHE'].get('id') or b['POI_CACHE'].get('database_id');rt=m['meta'](WEB,W)['resources']['script_runtime']
 c={'name':WEB,'main':'web.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'vars':{'VIA_PLACES_ENABLED':'true'},'services':[{'binding':'VIA_POI_API','service':API}],'d1_databases':[{'binding':'POI_CACHE','database_name':'via-poi-cache-prod','database_id':uid}],'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':['/api/*']}}
 (out/'wrangler.jsonc').write_text(json.dumps(c));guard()
def promote(t,old):
 assert v(WEB)==old and v(API)==A
 cf(WEB,'/deployments',{'strategy':'percentage','versions':[{'version_id':t,'percentage':100}]})
 for _ in range(15):
  if v(WEB)==t:return
  time.sleep(2)
 raise AssertionError('activation')
def activate():
 guard();t=P['latest_uploaded_version'](WEB);assert t!=W and m['contract'](WEB,t)==m['contract'](WEB,W)
 state.write_text(t);promote(t,W)
 for i in range(12):
  try:
   assert b'V31.4.1' in P['get']('https://viatraslados.com/?v=31.4.1')[0]
   assert b'via-brand-v3141.css' in P['get']('https://viatraslados.com/?v=31.4.1')[0]
   assert b'via-brand-v3141' in P['get']('https://viatraslados.com/via-brand-v3141.css?v=31.4.1')[0]
   assert b'via-driver-bottom' in P['get']('https://viatraslados.com/app.js?v=31.1')[0]
   break
  except Exception:
   if i==11:raise
   time.sleep(2)
 assert v(API)==A
 print('V31.4.1 production verified '+t+'; rollback '+W+'; API unchanged '+A)
def rollback():
 if state.exists() and v(WEB)==state.read_text():promote(W,state.read_text())
{'prepare':prepare,'activate':activate,'rollback':rollback}[sys.argv[1]]()
