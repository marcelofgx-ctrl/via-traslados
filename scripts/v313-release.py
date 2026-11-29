import runpy,pathlib,json,urllib.parse,urllib.request,time,sys,subprocess,concurrent.futures,re
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf']
W='8c81a71b-2c75-4091-9a3f-e69423e90323';A='c862c083-4567-43b2-8670-1486a9eb3746';out=pathlib.Path('v313');assets=out/'assets';state=out/'state.json'
def guard():assert v(WEB)==W and v(API)==A
def prepare():
 guard();assert P['latest_uploaded_version'](WEB)==W
 assets.mkdir(parents=True,exist_ok=True)
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());names=set(r['hashes'])|{'v31-tracking.css','via-brand-v312.css'}
 def copy(n):
  b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,names))
 # Only the home page and cache version change; retain every functional asset.
 p=assets/'index.html';s=p.read_text()
 assert 'V31.2' in s and 'reference-booking' in s and 'premium-brand' in s and '</head>' in s
 s=s.replace('V31.2','V31.3').replace('/via-brand-v312.css?v=31.2','/via-brand-v313.css?v=31.3')
 assert '/via-brand-v313.css?v=31.3' in s
 old='<span class="new-brand-emblem">V</span><span class="wordmark">ía Traslados'
 assert old in s,'Unexpected logo markup'
 s=s.replace(old,'<span class="new-brand-emblem" aria-hidden="true"><svg viewBox="0 0 64 54" xmlns="http://www.w3.org/2000/svg"><defs><linearGradient id="viaV313" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#a1fff0"/><stop offset=".38" stop-color="#12cbb0"/><stop offset=".7" stop-color="#087c68"/><stop offset="1" stop-color="#004e43"/></linearGradient><linearGradient id="viaEdge313" x2="1" y2="1"><stop stop-color="#007c67"/><stop offset="1" stop-color="#60f4d4"/></linearGradient></defs><path d="M2 7h15L29 35 46 7 62 2 36 47Q30 56 23 47Z" fill="url(#viaV313)"/><path d="M17 7 29 35 46 7 62 2 32 43Z" fill="url(#viaEdge313)" opacity=".85"/></svg></span><span class="wordmark">Vía Traslados')
 p.write_text(s)
 (assets/'via-brand-v313.css').write_bytes(pathlib.Path('v313.css').read_bytes())
 p=assets/'sw.js';s=p.read_text()
 # A new cache namespace prevents stale HTML after the release.
 s=re.sub(r'(via-traslados-31(?:\.\d+)?)(?![\d.])','via-traslados-31.3',s)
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
   assert b'V31.3' in P['get']('https://viatraslados.com/?v=31.3')[0]
   assert b'via-brand-v313.css' in P['get']('https://viatraslados.com/?v=31.3')[0]
   assert b'via-brand-v313' in P['get']('https://viatraslados.com/via-brand-v313.css?v=31.3')[0]
   assert b'via-driver-bottom' in P['get']('https://viatraslados.com/app.js?v=31.1')[0]
   break
  except Exception:
   if i==11:raise
   time.sleep(2)
 print('V31.3 production verified '+t)
def rollback():
 if state.exists() and v(WEB)==state.read_text():promote(W,state.read_text())
{'prepare':prepare,'activate':activate,'rollback':rollback}[sys.argv[1]]()
