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

if __name__=='__main__':prepare();print('WEB_V110_LOCAL_CANDIDATE_PREPARED_NO_DEPLOY')
