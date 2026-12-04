import runpy,pathlib,json,urllib.parse,urllib.request,urllib.error,time,sys,subprocess,concurrent.futures,re,os
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf'];H=m['H']
out=pathlib.Path('v31420');assets=out/'assets';state=out/'state.json';root=pathlib.Path(os.environ['GITHUB_WORKSPACE']);W=json.loads(state.read_text())['web'] if state.exists() else v(WEB)
def guard(s):assert v(WEB)==W and v(API)==s['api'],'Concurrent production change'
def prepare():
 s={'api':v(API),'web':W};guard(s);assert W=='5279c224-adf7-4c7c-9b88-3ff6301adbdb' and P['latest_uploaded_version'](WEB)=='a18e38fb-51da-463b-835f-35481a9bf879','Unexpected uploaded candidate'
 assets.mkdir(parents=True,exist_ok=True)
 live=P['get']('https://viatraslados.com/?via-release-check=110')[0].decode();assert 'V1.1.0' in live and 'via-hour-v3144' in live and 'via-gps-premium.js' in live
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());names=set(r['hashes'])|{'via-gps-premium.js','via-gps-premium.css','v31-tracking.css','via-brand-v312.css','via-brand-v313.css','via-brand-v314.css','via-hour-v3144.css','via-hour-v3144.js','via-passenger-notifications-v31415.js','via-passenger-notifications-v31415.css','via-passenger-notifications-v31416.js','via-passenger-notifications-v31416.css','via-passenger-notifications-v31417.js','via-passenger-notifications-v31417.css','via-mine-v31418.js','via-mine-v31418.css','via-schedule-v31419.js','via-schedule-v31419.css','via-tracking-actions-v31420.css','via-passenger-notifications-v31422.js','via-passenger-notifications-v31422.css','via-schedule-v31422.js','via-schedule-v31422.css','via-passenger-notifications-v31423.js','via-passenger-notifications-v31423.css','via-schedule-v31423.js','via-schedule-v31423.css','via-schedule-v31424.js','via-schedule-v31424.css','via-schedule-v100.js','via-schedule-v100.css'}
 for n in ['via-gps-premium-v31421.js','via-gps-premium-v31421.css','via-passenger-notifications-v31421.js','via-passenger-notifications-v31421.css']:
  if n in live:names.add(n)
 for n in ['via-brand-v3141.css','via-brand-v3142.css','via-brand-v3143.css']:
  if n in live:names.add(n)
 def copy(n):
  b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,names))
 p=assets/'app.js';s0=p.read_text();assert 'via-pickup-notice' in s0 and "const DRAFT_KEY='via-passenger-draft-v2'" in s0
 # Keep all existing production assets byte-equivalent except HTML and cache version.
 import hashlib
 before={str(p.relative_to(assets)):hashlib.sha256(p.read_bytes()).hexdigest() for p in assets.rglob('*') if p.is_file()}
 assert all('V1.1.0' in (assets/n).read_text() for n in ('index.html','mis-reservas.html','reserva.html'))
 assert 'via-traslados-v1.1.0-prod' in (assets/'sw.js').read_text()
 assert all(before[str(p.relative_to(assets))]==hashlib.sha256(p.read_bytes()).hexdigest() for p in assets.rglob('*') if p.is_file())
 # Add a nonblocking signal and accessible privacy link; static page routing stays unchanged.
 for name in ('index.html','mis-reservas.html','reserva.html'):
  p=assets/name;html=p.read_text();assert html.lower().count('</body>')==1 and 'via-traffic-view.js' not in html
  html=re.sub(r'</body>', '<div style="text-align:center;padding:8px 12px;font:12px system-ui"><a style="color:inherit" href="/privacidad-seguridad.html">Privacidad y seguridad</a></div><script defer src="/via-traffic-view.js?v=1"></script></body>',html,count=1,flags=re.I)
  p.write_text(html)
 for name in ('via-traffic-view.js','privacidad-seguridad.html'):
  (assets/name).write_bytes((root/'backend/telemetry'/name).read_bytes())
 sw=assets/'sw.js';sw.write_text(sw.read_text().replace('via-traslados-v1.1.0-prod','via-traslados-v1.1.0-prod-traffic-notice'))
 changed={str(p.relative_to(assets)) for p in assets.rglob('*') if p.is_file() and before.get(str(p.relative_to(assets)))!=hashlib.sha256(p.read_bytes()).hexdigest()}
 assert changed=={'index.html','mis-reservas.html','reserva.html','sw.js','via-traffic-view.js','privacidad-seguridad.html'}
 subprocess.run(['node','--check',str(assets/'via-traffic-view.js')],check=True)
 for p in [assets/'app.js',assets/'reference.js',assets/'sw.js',assets/'via-gps-premium.js',assets/'via-hour-v3144.js',assets/'via-passenger-notifications-v31423.js',assets/'via-mine-v31418.js',assets/'via-schedule-v100.js',assets/'store.js']:subprocess.run(['node','--check',str(p)],check=True)
 for test,args in [('via-pwa-cold-resume-browser.mjs',[]),('via-premium-date-v31414.mjs',[]),('via-home-time-v31413.mjs',[]),('via-mine-v31418.mjs',[])]:
  subprocess.run(['node',str(pathlib.Path('/tmp/via-v31418-web-source')/'tests'/test),str(assets.resolve()),*args],check=True)
 subprocess.run(['node',str(root/'tests/via-location-v31421.mjs'),str(assets.resolve()),'V1.1.0'],check=True)
 subprocess.run(['node',str(root/'tests/via-notice-v31423.mjs'),str(assets.resolve())],check=True)
 subprocess.run(['node',str(root/'tests/via-schedule-v100.mjs'),str(assets.resolve())],check=True)
 subprocess.run(['node',str(root/'tests/via-tracking-actions-v31420.mjs'),str(assets.resolve())],check=True)
 print('TRACKING_WEB_ASSETS',sorted(changed),'ROLLBACK',W,flush=True)
 import shutil
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 source=R['O']['get_live_worker_source']()
 (out/'web.mjs').write_text(m['split'](source,'__viaBeaconBase20261204')+"\nimport {wrapTrafficBeacon} from './backend/traffic-beacon.mjs';\nexport default wrapTrafficBeacon(__viaBeaconBase20261204);\n")
 subprocess.run(['node','--check',str(out/'web.mjs')],check=True)
 b=m['contract'](WEB,W);uid=b['POI_CACHE'].get('id') or b['POI_CACHE'].get('database_id');rt=m['meta'](WEB,W)['resources']['script_runtime']
 c={'name':WEB,'main':'web.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'vars':{'VIA_PLACES_ENABLED':'true','VIA_TRAFFIC_CAPTURE':'false','VIA_TRAFFIC_ENABLED':'false'},'services':[{'binding':'VIA_POI_API','service':API}],'d1_databases':[{'binding':'POI_CACHE','database_name':'via-poi-cache-prod','database_id':uid}],'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':['/api/*']}}
 assert 'VIA_TRAFFIC_CAPTURE' in source and 'TRAFFIC_BUDGET' in source,'Active web wrapper missing'
 c['d1_databases'].append({'binding':'TRAFFIC_DB','database_name':'via-traffic-prod','database_id':'1cdec3de-5faf-4b24-9b30-81830d748d65','jurisdiction':'eu'})
 c['ratelimits']=[{'name':'TRAFFIC_BUDGET','namespace_id':'11020261204','simple':{'limit':30,'period':60}}]
 (out/'wrangler.jsonc').write_text(json.dumps(c));guard(s);state.write_text(json.dumps(s))



def verify():
 s=json.loads(state.read_text());guard(s);t=P['latest_uploaded_version'](WEB);assert t!=W
 a=m['contract'](WEB,t);b=m['contract'](WEB,W)
 added={'TRAFFIC_DB','TRAFFIC_BUDGET','VIA_TRAFFIC_HMAC_KEY','VIA_TRAFFIC_AES_KEY'}
 assert set(a)-set(b)==added and {k:x for k,x in a.items() if k not in added}==b,'Changed existing web bindings'
 assert all(a[k]['type']=='secret_text' for k in ('VIA_TRAFFIC_HMAC_KEY','VIA_TRAFFIC_AES_KEY'))
 assert a['TRAFFIC_DB']['type']=='d1' and (a['TRAFFIC_DB'].get('id') or a['TRAFFIC_DB'].get('database_id'))=='1cdec3de-5faf-4b24-9b30-81830d748d65'
 assert a['TRAFFIC_BUDGET']['type']=='ratelimit'
 for k in ('compatibility_date','compatibility_flags'):assert m['meta'](WEB,t)['resources']['script_runtime'].get(k)==m['meta'](WEB,W)['resources']['script_runtime'].get(k)
 u='https://'+t[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
 def compare(p):
  n=str(p.relative_to(assets));b,_=P['get'](u+'/'+urllib.parse.quote(n,safe='/'));assert (H['html_tokens'](b)==H['html_tokens'](p.read_bytes()) if n.endswith('.html') else b==p.read_bytes()),n
 for attempt in range(5):
  try:
   with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(compare,[p for p in assets.rglob('*') if p.is_file()]))
   break
  except Exception:
   if attempt==4:raise
   time.sleep(5)
 guard(s)
 print('WEB_TELEMETRY_INACTIVE',t,'ROLLBACK',W,flush=True)
{'prepare':prepare,'verify':verify}[sys.argv[1]]()
