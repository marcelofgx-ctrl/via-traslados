import os, pathlib, re, runpy, json, subprocess, urllib.request, urllib.error, time, sys
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
out=pathlib.Path('/tmp/via-route-eta');out.mkdir(exist_ok=True)
state=out/'state.json'
helper=runpy.run_path('scripts/via-resilience-api-build.py')
M=helper['M'];P=helper['P'];API='via-traslados-api';WEB='via-traslados-web-prod'
version=M['version'];cf=M['cf']
def contract(v):return helper['contract'](API,v)
def meta(v):return helper['meta'](API,v)
def guard(s):
 assert version(API)==s['previous'] and version(WEB)==s['web'],'Concurrent production change'
def patch(code):
 # Patch only the actual bundled Geoapify routing call. Refuse ambiguous source.
 pattern=r'(https://api\.geoapify\.com/v1/routing["\']\s*\);)([\s\S]{0,1800}?)(\b([\w$]+)\.searchParams\.set\(["\']mode["\'],\s*["\']drive["\']\);)'
 hits=list(re.finditer(pattern,code))
 assert len(hits)==1, 'Expected exactly one routing call, found '+str(len(hits))
 h=hits[0]; assert not re.search(r'\.searchParams\.set\(["\']traffic["\']',code[h.start():h.end()+500]),'Already traffic-aware'
 code=code[:h.end()]+ '\n'+h.group(4)+'.searchParams.set("traffic", "approximated");'+code[h.end():]
 assert code.count('via-route-preview:')==1,'Unexpected public route cache key'
 code=code.replace('via-route-preview:','via-route-preview:traffic-v2:')
 # Preserve existing provider ID, API shape and cached historical bookings.
 # Expire old booking-route cache for explicit recalculation; don't delete records.
 pat=r'(\.provider\s*===\s*["\']geoapify["\']\s*&&\s*)([^;\n]{0,200}?\.updated_at\))'
 # The previous source is checked before any upload; leave historical cache readable.
 print('Live routing URL patched; public cache namespace advanced; legacy bookings retained')
 return code
def prepare():
 s={'previous':version(API),'web':version(WEB)}
 guard(s);assert s['previous']=='85b8690d-7ed1-4f3d-95f4-4f9ec3bf1b67','API baseline changed'
 assert P['latest_uploaded_version'](API)==s['previous'],'Latest API source differs from active'
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ('/api/health','/api/public/route-preview','/api/admin/commercial-mail/'))
 code=patch(code)
 (out/'api.mjs').write_text(code)
 subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 b=contract(s['previous']);rt=meta(s['previous'])['resources']['script_runtime']
 assert b['DB']['type']=='d1' and b['VIA_GEOAPIFY_API_KEY']['type']=='secret_text'
 assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values())
 db=[]
 for n,x in b.items():
  if x['type']=='d1':
   assert n in ('DB','POI_CACHE')
   db.append({'binding':n,'database_name':'via-traslados-db' if n=='DB' else 'via-poi-cache-prod','database_id':x.get('id') or x.get('database_id')})
 cfg={'name':API,'main':'./api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg));guard(s);state.write_text(json.dumps(s))
def request(base,path,body=None,expected=200):
 req=urllib.request.Request(base+path,data=None if body is None else json.dumps(body).encode(),headers={'Origin':'https://viatraslados.com','Content-Type':'application/json','Cache-Control':'no-cache','User-Agent':'Via-ETA-Safe-Test/1'})
 try:
  with urllib.request.urlopen(req,timeout=35) as r:status=r.status;j=json.load(r)
 except urllib.error.HTTPError as e:status=e.code;j=json.load(e)
 assert status==expected,(path,status,expected)
 return j
def smoke(base):
 assert request(base,'/api/health')['ok']
 request(base,'/api/operator/requests',expected=401)
 request(base,'/api/admin/commercial-mail/status',expected=403)
 assert 'release' in request(base,'/api/app/version')
def verify():
 s=json.loads(state.read_text());guard(s)
 v=P['latest_uploaded_version'](API);assert v!=s['previous']
 assert contract(v)==contract(s['previous'])
 assert all(meta(v)['resources']['script_runtime'].get(k)==meta(s['previous'])['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 base='https://'+v[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 smoke(base)
 # Public landmarks, not customer data. Public preview only; no reservations.
 pairs=[('Costa Urbana Shopping','World Trade Center Montevideo',-34.8409909,-55.9933919,-34.9057,-56.1364),('Montevideo Shopping','Aeropuerto Internacional de Carrasco',-34.9086802,-56.1380179,-34.83696,-56.01638),('Montevideo Shopping','Punta del Este',-34.9086802,-56.1380179,-34.9615,-54.9444)]
 for a,b,x,y,z,w in pairs:
  j=request(base,'/api/public/route-preview',{'origin':a,'destination':b,'originLocation':{'lat':x,'lng':y},'destinationLocation':{'lat':z,'lng':w}})
  d=float(j['distanceKm']);t=float(j['durationMinutes'])
  assert d>0 and t>0 and d/t*60<=130
  print('ETA_REAL',a,b,d,t,flush=True)
 guard(s);s['candidate']=v;state.write_text(json.dumps(s));print('ETA_CANDIDATE',v,'ROLLBACK',s['previous'],flush=True)
if __name__=='__main__':{'prepare':prepare,'verify':verify}[sys.argv[1]]()
