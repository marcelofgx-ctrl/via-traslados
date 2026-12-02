import os,pathlib,re,runpy,json,subprocess,sys,time
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path(str(root/'scripts/via-eta-live-candidate.py'))
P=m['P'];version=m['version'];cf=m['cf'];contract=m['contract'];meta=m['meta']
API=m['API'];WEB=m['WEB'];request=m['request'];smoke=m['smoke']
OLD='85b8690d-7ed1-4f3d-95f4-4f9ec3bf1b67'
TESTED='53c3efb0-95f4-4dcc-b09b-8d18f4ad224a'
out=pathlib.Path('/tmp/via-eta-balanced');out.mkdir(exist_ok=True);state=out/'state.json'
def guard(s):assert version(API)==OLD and version(WEB)==s['web'],'Concurrent production change'
def prepare():
 s={'web':version(WEB),'previous':OLD};guard(s)
 assert P['latest_uploaded_version'](API)==TESTED and contract(TESTED)==contract(OLD)
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 pat=r'\b([\w$]+)\.searchParams\.set\(["\']traffic["\'],\s*["\']approximated["\']\);'
 def change(match):
  var=match.group(1)
  return var+'.searchParams.set("traffic", (() => { const pts = '+var+'.searchParams.get("waypoints").split("|").map(p => p.split(",").map(Number)); if (pts.length !== 2 || pts.some(p=>p.length!==2 || p.some(n=>!Number.isFinite(n)))) return "approximated"; const [a,b]=pts, r=Math.PI/180, h=Math.sin((b[0]-a[0])*r/2)**2+Math.cos(a[0]*r)*Math.cos(b[0]*r)*Math.sin((b[1]-a[1])*r/2)**2; return 12742*Math.asin(Math.sqrt(Math.min(1,h))) <= 45 ? "approximated" : "free_flow"; })());'
 code,n=re.subn(pat,change,code);assert n==1,'Unexpected traffic call'
 assert code.count('via-route-preview:traffic-v2:')==1
 code=code.replace('via-route-preview:traffic-v2:','via-route-preview:traffic-v3:')
 (out/'api.mjs').write_text(code);subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 b=contract(OLD);rt=meta(OLD)['resources']['script_runtime'];db=[]
 assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values())
 for name,x in b.items():
  if x['type']=='d1':
   assert name in ('DB','POI_CACHE')
   db.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':x.get('id') or x.get('database_id')})
 cfg={'name':API,'main':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg));guard(s);state.write_text(json.dumps(s))
 print('ETA_BALANCED_BUILD: approximated up to 45 km straight-line; existing intercity model retained, no extra provider requests')
def compare():
 s=json.loads(state.read_text());guard(s)
 candidate=P['latest_uploaded_version'](API);assert candidate not in (OLD,TESTED)
 assert contract(candidate)==contract(OLD)
 assert all(meta(candidate)['resources']['script_runtime'].get(k)==meta(OLD)['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 base='https://via-traslados-api.marcelof-gx.workers.dev';preview='https://'+candidate[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 smoke(preview)
 pairs=[('Costa Urbana Shopping','World Trade Center Montevideo',-34.8409909,-55.9933919,-34.9057,-56.1364),('Montevideo Shopping','Aeropuerto Internacional de Carrasco',-34.9086802,-56.1380179,-34.83696,-56.01638),('Montevideo Shopping','Punta del Este',-34.9086802,-56.1380179,-34.9615,-54.9444)]
 results=[]
 for i,(a,b,x,y,z,w) in enumerate(pairs):
  body={'origin':a,'destination':b,'originLocation':{'lat':x,'lng':y},'destinationLocation':{'lat':z,'lng':w}}
  before=request(base,'/api/public/route-preview',body);after=request(preview,'/api/public/route-preview',body)
  bt=float(before['durationMinutes']);at=float(after['durationMinutes']);d=float(after['distanceKm'])
  assert bt>0 and at>0 and d>0 and d/at*60<=130
  if i<2:assert at>=bt,'Urban estimate worsened'
  else:assert at<=bt*1.15+2,'Intercity estimate unexpectedly increased'
  results.append((body,after));print('ETA_COMPARE',a,b,'before',before['distanceKm'],bt,'after',d,at,flush=True)
 assert any(float(r[1]['durationMinutes'])>=25 for r in results[:2])
 guard(s);s['candidate']=candidate;state.write_text(json.dumps(s))
 print('ETA_BALANCED_VERIFIED',candidate,'ROLLBACK',OLD,flush=True)
def promote(target,expected):
 assert version(API)==expected,'Concurrent deployment'
 cf(API,'/deployments',{'strategy':'percentage','versions':[{'version_id':target,'percentage':100}],'annotations':{'workers/message':'Balanced route ETA, validated before activation'}})
 for _ in range(15):
  if version(API)==target:return
  time.sleep(2)
 raise AssertionError('Deployment not confirmed')
def activate():
 s=json.loads(state.read_text());guard(s);v=s['candidate'];assert P['latest_uploaded_version'](API)==v and contract(v)==contract(OLD)
 try:
  promote(v,OLD);smoke('https://via-traslados-api.marcelof-gx.workers.dev')
  assert version(API)==v and version(WEB)==s['web']
  body={'origin':'Costa Urbana Shopping','destination':'World Trade Center Montevideo','originLocation':{'lat':-34.8409909,'lng':-55.9933919},'destinationLocation':{'lat':-34.9057,'lng':-56.1364}}
  j=request('https://via-traslados-api.marcelof-gx.workers.dev','/api/public/route-preview',body)
  assert j['durationMinutes']>=25
  print('ETA_PRODUCTION_ACTIVE',v,'ROLLBACK',OLD,'urban',j['distanceKm'],j['durationMinutes'],flush=True)
 except Exception:
  if version(API)==v:promote(OLD,v);smoke('https://via-traslados-api.marcelof-gx.workers.dev')
  raise
if __name__=='__main__':{'prepare':prepare,'compare':compare,'activate':activate}[sys.argv[1]]()
