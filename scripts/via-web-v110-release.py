import runpy,pathlib,json,urllib.parse,urllib.request,urllib.error,time,sys,subprocess,concurrent.futures,re,os
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf'];H=m['H']
out=pathlib.Path('v31420');assets=out/'assets';state=out/'state.json';root=pathlib.Path(os.environ['GITHUB_WORKSPACE']);W=json.loads(state.read_text())['web'] if state.exists() else v(WEB)
def guard(s):assert v(WEB)==W and v(API)==s['api'],'Concurrent production change'
def prepare():
 s={'api':v(API),'web':W};guard(s);assert P['latest_uploaded_version'](WEB)==W,'Unexpected uploaded candidate'
 assets.mkdir(parents=True,exist_ok=True)
 live=P['get']('https://viatraslados.com/?via-release-check=110')[0].decode();assert 'V1.0.0' in live and 'via-hour-v3144' in live and 'via-gps-premium.js' in live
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
 for name in ('index.html','mis-reservas.html','reserva.html'):
  page=assets/name;h=page.read_text();assert 'V1.0.0' in h
  h=h.replace('V1.0.0','V1.1.0').replace('Versión 1.0.0','Versión 1.1.0')
  page.write_text(h)
 p=assets/'sw.js';sw=p.read_text();assert 'via-traslados-v1.0.0-prod-r31425' in sw
 p.write_text(sw.replace('via-traslados-v1.0.0-prod-r31425','via-traslados-v1.1.0-prod'))
 changed={str(p.relative_to(assets)) for p in assets.rglob('*') if p.is_file() and before.get(str(p.relative_to(assets)))!=hashlib.sha256(p.read_bytes()).hexdigest()}
 assert changed=={'index.html','mis-reservas.html','reserva.html','sw.js'},changed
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
 (out/'web.mjs').write_text(m['split'](source,'__viaV110WebBase')+"\nimport {wrapTrafficWeb} from './backend/traffic-live-adapter.mjs';\nexport default wrapTrafficWeb(__viaV110WebBase);\n")
 subprocess.run(['node','--check',str(out/'web.mjs')],check=True)
 b=m['contract'](WEB,W);uid=b['POI_CACHE'].get('id') or b['POI_CACHE'].get('database_id');rt=m['meta'](WEB,W)['resources']['script_runtime']
 c={'name':WEB,'main':'web.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'vars':{'VIA_PLACES_ENABLED':'true','VIA_TRAFFIC_CAPTURE':'false','VIA_TRAFFIC_ENABLED':'false'},'services':[{'binding':'VIA_POI_API','service':API}],'d1_databases':[{'binding':'POI_CACHE','database_name':'via-poi-cache-prod','database_id':uid}],'assets':{'directory':'./assets','binding':'ASSETS','run_worker_first':['/api/*']}}
 (out/'wrangler.jsonc').write_text(json.dumps(c));guard(s);state.write_text(json.dumps(s))

def verify():
 s=json.loads(state.read_text());guard(s);t=P['latest_uploaded_version'](WEB);assert t!=W
 a=m['contract'](WEB,t);b=m['contract'](WEB,W);added={'VIA_TRAFFIC_CAPTURE','VIA_TRAFFIC_ENABLED'}
 assert set(a)-set(b)==added and {k:x for k,x in a.items() if k not in added}==b
 assert all(a[k]['type']=='plain_text' for k in added)
 for k in ('compatibility_date','compatibility_flags'):assert m['meta'](WEB,t)['resources']['script_runtime'].get(k)==m['meta'](WEB,W)['resources']['script_runtime'].get(k)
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
   assert b'V1.1.0' in P['get']('https://viatraslados.com/?v=31.4.20')[0]
   assert b"const DRAFT_KEY='via-passenger-draft-v2'" in P['get']('https://viatraslados.com/app.js?v=31.4.10')[0]
   assert b'via:booking-completed' in P['get']('https://viatraslados.com/reference.js?v=31.4.10')[0]
   assert b'via-traslados-v1.1.0-prod' in P['get']('https://viatraslados.com/sw.js?v=31.4.20')[0]
   assert b'via-home-location-hint-v31411' in P['get']('https://viatraslados.com/via-gps-premium.js?v=31.4.12')[0]
   assert b'via-home-value-readout' in P['get']('https://viatraslados.com/via-hour-v3144.js?v=31.4.14')[0]
   assert b'p.passengers>4' in P['get']('https://viatraslados.com/app.js?v=31.4.14')[0]
   assert b'via-date-dialog' in P['get']('https://viatraslados.com/via-hour-v3144.js?v=31.4.14')[0]
   assert b'via-passenger-notifications-v31423.js' in P['get']('https://viatraslados.com/?v=31423')[0]
   assert b'via-passenger-notifications-v31423.js' in P['get']('https://viatraslados.com/mis-reservas.html?v=31423')[0]
   assert b'badge(nav,activeCount' in P['get']('https://viatraslados.com/via-passenger-notifications-v31422.js?v=31422')[0]
   assert b'max-height:min(46dvh,380px)' in P['get']('https://viatraslados.com/via-passenger-notifications-v31423.css?v=31423')[0]
   assert b'reminderRules' in P['get']('https://viatraslados.com/via-passenger-notifications-v31417.js')[0]
   assert b'via-pn-state-pulse' in P['get']('https://viatraslados.com/via-passenger-notifications-v31417.css')[0]
   assert b'via-mine-v31418.css' in P['get']('https://viatraslados.com/mis-reservas.html?v=31.4.19')[0]
   assert b'Cotizaci' in P['get']('https://viatraslados.com/via-mine-v31418.js')[0]
   assert b'via-schedule-v100.js' in P['get']('https://viatraslados.com/reserva.html?v=100')[0]
   assert b'V1.1.0' in P['get']('https://viatraslados.com/reserva.html?v=100')[0]
   assert b'#244f6a' in P['get']('https://viatraslados.com/via-schedule-v100.css?v=100')[0]
   assert b'via-editor-edit-label' in P['get']('https://viatraslados.com/via-schedule-v100.js?v=100')[0]
   assert b'async function reschedule' in P['get']('https://viatraslados.com/store.js?v=31419')[0]
   assert b'via-home-nav-v31420' in P['get']('https://viatraslados.com/reserva.html?v=31420')[0]
   assert b'#08664f' in P['get']('https://viatraslados.com/via-tracking-actions-v31420.css?v=31420')[0]
   assert b'V1.1.0' in P['get']('https://viatraslados.com/?v=31.4.21')[0]
   assert b'via-location-blue-pulse' in P['get']('https://viatraslados.com/via-gps-premium.css?v=31421')[0]
   assert b'via-editor-picker' in P['get']('https://viatraslados.com/via-schedule-v31422.js?v=31422')[0]
   assert v(API)==s['api']
   break
  except Exception:
   if i==7:raise
   time.sleep(2)
 print('WEB_V110_PRODUCTION_ACTIVE_CAPTURE_OFF '+t+' ROLLBACK '+W)
def rollback():
 if state.exists():
  s=json.loads(state.read_text())
  if s.get('candidate') and v(WEB)==s['candidate']:promote(W,s['candidate'],s)
{'prepare':prepare,'verify':verify,'activate':activate,'rollback':rollback}[sys.argv[1]]()
