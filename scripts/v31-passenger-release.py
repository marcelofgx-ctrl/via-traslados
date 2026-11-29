import runpy,pathlib,json,os,sys,time,urllib.parse,urllib.request,subprocess,concurrent.futures
m=runpy.run_path('scripts/via-resilience-api-build.py');P=m['P'];R=m['M'];H=m['H'];API=m['API'];WEB=m['WEB'];v=R['version'];cf=R['cf']
A='3329106a-ddc5-48e9-a80d-34870c4fb186';W='a27c6223-efa3-460f-971b-5151f3f8439f';out=pathlib.Path('v31-release');assets=out/'assets';state=out/'state.json'
def guard():assert v(API)==A and v(WEB)==W,'Production changed'
def cfg(n,base,main):
 rt=m['meta'](n,base)['resources']['script_runtime'];return {'name':n,'main':main,'compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True}
def prepare():
 guard();assert P['latest_uploaded_version'](API)==A and P['latest_uploaded_version'](WEB)==W
 out.mkdir(exist_ok=True);assets.mkdir(exist_ok=True)
 # Preserve the exact current API and authorize by delegating to its existing booking GET.
 V=runpy.run_path('v31-api-source.py');s=V['active_source']()
 assert '/api/staff/driver-profile' in s and '/api/health' in s
 s=m['split'](s,'__viaV31Existing')
 addon=pathlib.Path('v31-passenger-addon.js').read_text()
 (out/'api.mjs').write_text(s+'\n'+addon);subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 c=cfg(API,A,'api.mjs');c['d1_databases']=[{'binding':'DB','database_name':'via-traslados-db','database_id':'dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'}];(out/'api.jsonc').write_text(json.dumps(c))
 r=json.loads(pathlib.Path('home-return-prod/manifest.json').read_text());assert r['candidate']==W and len(r['hashes'])==44
 def copy(n):
  b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
  if n.endswith('.html'):b=R['O']['sanitize_html'](b)
  else:assert P['sha'](b)==r['hashes'][n],n
  p=assets/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(copy,r['hashes']))
 subprocess.run(['node','v31-tracking-patch.mjs',str(assets/'app.js')],check=True)
 subprocess.run(['node','--check',str(assets/'app.js')],check=True)
 (assets/'v31-tracking.css').write_bytes(pathlib.Path('v31-tracking.css').read_bytes())
 for p in assets.glob('*.html'):
  s=p.read_text()
  if 'status-container' in s:
   assert '</head>' in s;s=s.replace('</head>','<link rel="stylesheet" href="/v31-tracking.css?v=31"></head>')
  import re
  s=re.sub(r'app\.js\?v=[^"\x27\s<>]+','app.js?v=31',s)
  if p.name=='index.html':assert 'V30.4.10.26' in s;s=s.replace('V30.4.10.26','V31')
  p.write_text(s)
 p=assets/'sw.js';s=p.read_text();assert '30.4.10.26' in s;p.write_text(s.replace('30.4.10.26','31'))
 source=R['O']['get_live_worker_source']();(out/'web.mjs').write_text(source)
 b=m['contract'](WEB,W);uid=b['POI_CACHE'].get('id') or b['POI_CACHE'].get('database_id')
 c=cfg(WEB,W,'web.mjs');c.update(vars={'VIA_PLACES_ENABLED':'true'},services=[{'binding':'VIA_POI_API','service':API}],d1_databases=[{'binding':'POI_CACHE','database_name':'via-poi-cache-prod','database_id':uid}],assets={'directory':'./assets','binding':'ASSETS','run_worker_first':['/api/*']})
 (out/'web.jsonc').write_text(json.dumps(c));guard()
 state.write_text(json.dumps({'old_api':A,'old_web':W,'hashes':{n:P['sha']((assets/n).read_bytes()) for n in r['hashes'] if not n.endswith('.html')}}))
def promote(n,t,old):
 assert v(n)==old
 cf(n,'/deployments',{'strategy':'percentage','versions':[{'version_id':t,'percentage':100}],'annotations':{'workers/message':'V31 passenger tracking or rollback'}})
 for _ in range(15):
  if v(n)==t:return
  time.sleep(2)
 raise AssertionError('activation not confirmed')
def activate():
 guard();r=json.loads(state.read_text());a=P['latest_uploaded_version'](API);w=P['latest_uploaded_version'](WEB)
 for n,t,old in [(API,a,A),(WEB,w,W)]:
  assert t!=old and m['contract'](n,t)==m['contract'](n,old),n
 r.update(api=a,web=w);state.write_text(json.dumps(r))
 promote(API,a,A)
 def get(url):
  req=urllib.request.Request(url,headers={'User-Agent':'ViaTraslados-ReleaseCheck/31','Cache-Control':'no-cache','Accept':'application/json'})
  with urllib.request.urlopen(req,timeout=20) as x:return x.read()
 assert json.loads(get('https://via-traslados-api.marcelof-gx.workers.dev/api/health'))['ok']
 promote(WEB,w,W)
 for i in range(12):
  try:
   assert b'V31' in get('https://viatraslados.com/?v=31&check='+str(time.time()))
   assert b'viaDriverCard' in get('https://viatraslados.com/app.js?v=31')
   assert b'via-driver-card' in get('https://viatraslados.com/v31-tracking.css?v=31')
   break
  except Exception:
   if i==11:raise
   time.sleep(2)
 print('V31 production verified',a,w,flush=True)
def rollback():
 if not state.exists():return
 r=json.loads(state.read_text())
 for n,k,old in [(WEB,'web',W),(API,'api',A)]:
  if r.get(k) and v(n)==r[k]:promote(n,old,r[k])
 print('V31 rollback checked',flush=True)
{'prepare':prepare,'activate':activate,'rollback':rollback}[sys.argv[1]]()
