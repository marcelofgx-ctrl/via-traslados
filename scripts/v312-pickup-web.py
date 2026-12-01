import runpy,pathlib,json,urllib.parse,urllib.request,time,sys,subprocess,concurrent.futures,re,os
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];WEB=m['WEB'];API=m['API'];v=R['version'];cf=R['cf'];H=m['H']
W='a5f9d8f9-9606-432e-80a2-45b0d4f55732';out=pathlib.Path('v312');assets=out/'assets';state=out/'state.json';root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
def guard(s):assert v(WEB)==W and v(API)==s['api'],'Concurrent production change'
def prepare():
 s={'api':v(API),'web':W};guard(s);assert P['latest_uploaded_version'](WEB)==W
 assets.mkdir(parents=True,exist_ok=True)
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());names=set(r['hashes'])|{'v31-tracking.css'};assert len(names)==45
 def copy(n):
  b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,names))
 p=assets/'app.js';s0=p.read_text();assert 'data-booking-status' in s0 and 'via-driver-bottom' in s0 and 'via-pickup-notice' not in s0
 p.write_text(s0+'\n'+(root/'web/v312-pickup.js').read_text());subprocess.run(['node','--check',str(p)],check=True)
 p=assets/'v31-tracking.css';p.write_text(p.read_text()+(root/'web/v312-pickup.css').read_text())
 for p in assets.glob('*.html'):
  a=p.read_text().replace('app.js?v=31.1','app.js?v=31.2').replace('v31-tracking.css?v=31.1','v31-tracking.css?v=31.2')
  if p.name=='index.html':a=a.replace('V31.1','V31.2')
  p.write_text(a)
 p=assets/'sw.js';sw=p.read_text();p.write_text(re.sub(r'via-traslados-31(?:\\.1)?(?![\\d.])','via-traslados-31.2',sw).replace('app.js?v=31.1','app.js?v=31.2').replace('v31-tracking.css?v=31.1','v31-tracking.css?v=31.2'))
 assert 'V31.2' in (assets/'index.html').read_text()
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
   assert b'V31.2' in P['get']('https://viatraslados.com/?v=31.2')[0]
   assert b'via-pickup-notice' in P['get']('https://viatraslados.com/app.js?v=31.2')[0]
   break
  except Exception:
   if i==7:raise
   time.sleep(2)
 print('V31.2 passenger live notice deployed '+t)
def rollback():
 if state.exists():
  s=json.loads(state.read_text())
  if s.get('candidate') and v(WEB)==s['candidate']:promote(W,s['candidate'],s)
{'prepare':prepare,'verify':verify,'activate':activate,'rollback':rollback}[sys.argv[1]]()
