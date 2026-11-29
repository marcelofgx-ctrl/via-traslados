import runpy,pathlib,json,urllib.parse,urllib.request,time,sys,subprocess,concurrent.futures,re
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf']
out=pathlib.Path('v3144');assets=out/'assets';state=out/'state.json';baseline=out/'baseline.txt'
W=baseline.read_text().strip() if baseline.exists() else v(WEB)
apiBaseline=out/'api-baseline.txt';A=apiBaseline.read_text().strip() if apiBaseline.exists() else v(API)
def guard():assert v(WEB)==W and v(API)==A
def prepare():
 guard()
 live=P['get']('https://viatraslados.com/?via-release-check=3142')[0].decode()
 oldver,oldcss=next(((ver,css) for ver,css in [('31.4.3','v3143'),('31.4.2','v3142'),('31.4.1','v3141'),('31.4','v314')] if '/via-brand-'+css+'.css?v='+ver in live),('',''))
 assert oldver,'Unknown active version'
 assert 'V'+oldver in live and '/via-brand-'+oldcss+'.css?v='+oldver in live,'Unexpected active web release'
 assert P['get']('https://viatraslados.com/via-brand-'+oldcss+'.css?v='+oldver)[0]==pathlib.Path(oldcss+'.css').read_bytes(),'Unexpected active CSS'
 out.mkdir(parents=True,exist_ok=True);(out/'previous-upload.txt').write_text(P['latest_uploaded_version'](WEB))
 (out/'oldver.txt').write_text(oldver);apiBaseline.write_text(A)
 out.mkdir(parents=True,exist_ok=True);baseline.write_text(W);print('Web rollback baseline '+W+'; API '+A)
 assets.mkdir(parents=True,exist_ok=True)
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());names=set(r['hashes'])|{'v31-tracking.css','via-brand-v312.css','via-brand-v313.css','via-brand-v314.css'}
 for n in ['via-brand-v3141.css','via-brand-v3142.css','via-brand-v3143.css']:
  if n in live:names.add(n)
 def copy(n):
  try:b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  except Exception as e:raise RuntimeError('Required production asset failed: '+n) from e
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,names))
 # Only the home page and cache version change; retain every functional asset.
 p=assets/'index.html';s=p.read_text()
 assert 'V31.4.4' not in s and 'V'+oldver in s and 'reference-booking' in s and 'premium-brand' in s and '</head>' in s
 # Keep the active brand sheet and all visual changes already deployed.
 s=s.replace('V'+oldver,'V31.4.4')
 s=re.sub(r'(<span id="via-visible-release" aria-label=")[^"]+(")',r'\g<1>Versión 31.4.4\2',s)
 credit=re.search(r'<small\b[^>]*id="via-geography-credit"[^>]*>.*?</small>',s,re.S);assert credit
 fragment=credit.group(0).replace('>Geoapify</a>','>Powered by Geoapify</a>')
 s=s[:credit.start()]+s[credit.end():]
 anchor=re.search(r'<a\b[^>]*class="reference-reservations"[^>]*>.*?</a>',s,re.S);assert anchor
 s=s[:anchor.end()]+fragment+s[anchor.end():]
 assert 'id="home-time"' in s and 'id="time"' in s
 s=s.replace('</head>','<link rel="stylesheet" href="/via-hour-v3144.css?v=31.4.4"></head>',1)
 assert '</body>' in s
 s=s.replace('</body>','<script src="/via-hour-v3144.js?v=31.4.4"></script></body>',1)
 p.write_text(s)
 (assets/'via-hour-v3144.css').write_bytes(pathlib.Path('v3144-hour.css').read_bytes())
 (assets/'via-hour-v3144.js').write_bytes(pathlib.Path('v3144-hour.js').read_bytes())
 p=assets/'sw.js';s=p.read_text()
 # A new cache namespace prevents stale HTML after the release.
 s,n=re.subn(r"const VERSION='[^']+'", "const VERSION='via-traslados-v31.4.4-prod'",s,count=1);assert n==1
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
 guard();t=P['latest_uploaded_version'](WEB);assert t!=W and t!=(out/'previous-upload.txt').read_text() and m['contract'](WEB,t)==m['contract'](WEB,W)
 state.write_text(t);promote(t,W)
 for i in range(12):
  try:
   assert b'V31.4.4' in P['get']('https://viatraslados.com/?v=31.4.4')[0]
   assert b'via-hour-v3144.css' in P['get']('https://viatraslados.com/?v=31.4.4')[0]
   assert b'via-hour-premium-v3144' in P['get']('https://viatraslados.com/via-hour-v3144.css?v=31.4.4')[0]
   assert b'via-hour-dialog' in P['get']('https://viatraslados.com/via-hour-v3144.js?v=31.4.4')[0]
   assert b'via-driver-bottom' in P['get']('https://viatraslados.com/app.js?v=31.1')[0]
   break
  except Exception:
   if i==11:raise
   time.sleep(2)
 assert v(API)==A
 print('V31.4.4 production verified '+t+'; rollback '+W+'; API unchanged '+A)
def rollback():
 if state.exists() and v(WEB)==state.read_text():promote(W,state.read_text())
{'prepare':prepare,'activate':activate,'rollback':rollback}[sys.argv[1]]()
