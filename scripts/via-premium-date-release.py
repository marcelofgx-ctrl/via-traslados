import runpy,pathlib,json,urllib.parse,urllib.request,time,sys,subprocess,concurrent.futures,re,os
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf'];H=m['H']
W='c2b2a8b5-d611-42d1-bd19-c7483ed0572b';out=pathlib.Path('v31414');assets=out/'assets';state=out/'state.json';root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
def guard(s):assert v(WEB)==W and v(API)==s['api'],'Concurrent production change'
def prepare():
 s={'api':v(API),'web':W};guard(s);assert P['latest_uploaded_version'](WEB)==W
 assets.mkdir(parents=True,exist_ok=True)
 live=P['get']('https://viatraslados.com/?via-release-check=31414')[0].decode();assert 'V31.4.13' in live and 'via-hour-v3144' in live and 'via-gps-premium.js' in live
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());names=set(r['hashes'])|{'via-gps-premium.js','via-gps-premium.css','v31-tracking.css','via-brand-v312.css','via-brand-v313.css','via-brand-v314.css','via-hour-v3144.css','via-hour-v3144.js'}
 for n in ['via-brand-v3141.css','via-brand-v3142.css','via-brand-v3143.css']:
  if n in live:names.add(n)
 def copy(n):
  b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,names))
 p=assets/'app.js';s0=p.read_text();assert 'via-pickup-notice' in s0 and "const DRAFT_KEY='via-passenger-draft-v2'" in s0
 # Only the existing hour presentation assets, main HTML and SW cache version change.
 import hashlib
 before={str(p.relative_to(assets)):hashlib.sha256(p.read_bytes()).hexdigest() for p in assets.rglob('*') if p.is_file()}
 for ext in ['js','css']:
  p=assets/('via-hour-v3144.'+ext);old=p.read_text()
  assert 'via-home-value-readout' in old and 'via-date-dialog' not in old
  p.write_text(old+'\n'+(root/'scripts'/('via-premium-date-v31414.'+ext)).read_text())
 p=assets/'index.html';h=p.read_text()
 assert h.count('V31.4.13')==1 and 'id="location-shortcut"' in h
 h=h.replace('V31.4.13','V31.4.14').replace('Versión 31.4.13','Versión 31.4.14')
 def cap(m):
  t=m.group(0);t,n=re.subn(r'<option(?:\s[^>]*)?>[5-8]</option>','',t);assert n==4,n;return t
 h,n=re.subn(r'<select\b[^>]*\bid=["\x27](?:home-passengers|passengers)["\x27][^>]*>.*?</select>',cap,h,flags=re.S);assert n==2,n
 p0=assets/'app.js';a=p0.read_text();assert a.count('p.passengers>8')==1;a=a.replace('p.passengers>8','p.passengers>4');p0.write_text(a)
 h,n=re.subn(r'(app\.js\?v=)[^"\x27\s<>]+',r'\g<1>31.4.14',h);assert n==1,n
 h,n=re.subn(r'(via-hour-v3144\.(?:js|css)\?v=)[^"\x27\s<>]+',r'\g<1>31.4.14',h);assert n==2,n
 p.write_text(h)
 p=assets/'sw.js';sw=p.read_text();sw,n=re.subn(r"const VERSION='[^']+'","const VERSION='via-traslados-v31.4.14-prod'",sw,count=1);assert n==1;p.write_text(sw)
 changed={str(p.relative_to(assets)) for p in assets.rglob('*') if p.is_file() and before[str(p.relative_to(assets))]!=hashlib.sha256(p.read_bytes()).hexdigest()}
 assert changed=={'index.html','sw.js','via-hour-v3144.js','via-hour-v3144.css','app.js'},changed
 for p in [assets/'app.js',assets/'reference.js',assets/'sw.js',assets/'via-gps-premium.js',assets/'via-hour-v3144.js']:subprocess.run(['node','--check',str(p)],check=True)
 subprocess.run(['node',str(root/'tests/via-pwa-cold-resume-browser.mjs'),str(assets.resolve())],check=True)
 subprocess.run(['node',str(root/'tests/via-location-hint-v31411.mjs'),str(assets.resolve()),'V31.4.14'],check=True)
 subprocess.run(['node',str(root/'tests/via-premium-date-v31414.mjs'),str(assets.resolve())],check=True)
 subprocess.run(['node',str(root/'tests/via-home-time-v31413.mjs'),str(assets.resolve())],check=True)
 print('WEB_CALENDAR_CAPACITY_CHANGED',sorted(changed),'ROLLBACK',W,flush=True)
 (out/'web.mjs').write_text(R['O']['get_live_worker_source']());b=m['contract'](WEB,W);uid=b['POI_CACHE'].get('id') or b['POI_CACHE'].get('database_id');rt=m['meta'](WEB,W)['resources']['script_runtime']
 c={'name':WEB,'main':'web.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'vars':{'VIA_PLACES_ENABLED':'true'},'services':[{'binding':'VIA_POI_API','service':API}],'d1_databases':[{'binding':'POI_CACHE','database_name':'via-poi-cache-prod','database_id':uid}],'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':['/api/*']}}
 (out/'wrangler.jsonc').write_text(json.dumps(c));guard(s);state.write_text(json.dumps(s))
def verify():
 s=json.loads(state.read_text());guard(s);t=P['latest_uploaded_version'](WEB);assert t!=W and m['contract'](WEB,t)==m['contract'](WEB,W)
 u='https://'+t[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
 def compare(p):
  n=str(p.relative_to(assets));b,_=P['get'](u+'/'+urllib.parse.quote(n,safe='/'));assert (H['html_tokens'](b)==H['html_tokens'](p.read_bytes()) if n.endswith('.html') else b==p.read_bytes()),n
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(compare,[p for p in assets.rglob('*') if p.is_file()]))
 s['candidate']=t;s['preview']=u;state.write_text(json.dumps(s));guard(s)
def promote(t,old,s):
 assert v(WEB)==old and v(API)==s['api']
 cf(WEB,'/deployments',{'strategy':'percentage','versions':[{'version_id':t,'percentage':100}]})
 for _ in range(15):
  if v(WEB)==t:return
  time.sleep(2)
 raise AssertionError('activation')
def activate():
 s=json.loads(state.read_text());guard(s);t=s['candidate'];assert P['latest_uploaded_version'](WEB)==t
 promote(t,W,s)
 for i in range(8):
  try:
   assert b'V31.4.14' in P['get']('https://viatraslados.com/?v=31.4.14')[0]
   assert b"const DRAFT_KEY='via-passenger-draft-v2'" in P['get']('https://viatraslados.com/app.js?v=31.4.10')[0]
   assert b'via:booking-completed' in P['get']('https://viatraslados.com/reference.js?v=31.4.10')[0]
   assert b'via-traslados-v31.4.14-prod' in P['get']('https://viatraslados.com/sw.js?v=31.4.14')[0]
   assert b'via-home-location-hint-v31411' in P['get']('https://viatraslados.com/via-gps-premium.js?v=31.4.12')[0]
   assert b'via-home-value-readout' in P['get']('https://viatraslados.com/via-hour-v3144.js?v=31.4.14')[0]
   assert b'p.passengers>4' in P['get']('https://viatraslados.com/app.js?v=31.4.14')[0]
   assert b'via-date-dialog' in P['get']('https://viatraslados.com/via-hour-v3144.js?v=31.4.14')[0]
   break
  except Exception:
   if i==7:raise
   time.sleep(2)
 print('PREMIUM_CALENDAR_PRODUCTION_ACTIVE '+t+' ROLLBACK '+W)
def rollback():
 if state.exists():
  s=json.loads(state.read_text())
  if s.get('candidate') and v(WEB)==s['candidate']:promote(W,s['candidate'],s)
{'prepare':prepare,'verify':verify,'activate':activate,'rollback':rollback}[sys.argv[1]]()
