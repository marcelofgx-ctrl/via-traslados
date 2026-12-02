import os,pathlib,runpy,json,subprocess,sys,shutil,secrets,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
m=runpy.run_path(str(root/'scripts/via-eta-balanced.py'))
version=m['version'];contract=m['contract'];meta=m['meta'];P=m['P'];promote=m['promote']
API=m['API'];WEB=m['WEB'];out=pathlib.Path('/tmp/via-admin-driving');out.mkdir(exist_ok=True)
state=out/'state.json'
commercial=runpy.run_path(str(root/'scripts/v386-commercial.py'))
base='https://via-traslados-api.marcelof-gx.workers.dev'
def guard(s):assert version(API)==s['previous'] and version(WEB)==s['web'] and commercial['schedules']()==s['schedules'],'Concurrent production change'
def smoke(url):
 commercial['smoke'](url,True)
 return commercial['http'](url,'/api/app/version',200)
def prepare():
 s={'previous':version(API),'web':version(WEB),'schedules':commercial['schedules'](),'active':smoke(base)}
 assert P['latest_uploaded_version'](API)==s['previous'],'Active source differs from latest upload'
 guard(s)
 code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
 assert all(x in code for x in ['/api/admin/app-versions','/api/app/version','via-route-preview:traffic-v3:'])
 helper=runpy.run_path('scripts/via-resilience-api-build.py')
 shutil.copytree(root/'backend',out/'backend',dirs_exist_ok=True)
 # Replace only the exact assignment queries found in the reviewed sources.
 import re
 staff=(root/'backend/staff.js').read_text()
 gate=(root/'scripts/v371-addon.js').read_text()
 predicate="u.role IN ('driver','admin') AND u.status='approved'"
 queries=[q for q in re.findall(r'"([^"\n]+)"',staff) if predicate in q]
 assert len(queries)==3
 for new in queries:
  old=new.replace(predicate,"u.role='driver' AND u.status='approved'")
  assert old in code,'Missing assignment SQL: '+old[:80]
  code=code.replace(old,new)
 new=re.search(r'prepare\("(SELECT 1 AS ok WHERE EXISTS[^"]+)"\)',gate)[1]
 old=new.replace("EXISTS(SELECT 1 FROM staff_users WHERE id=?1 AND role='admin' AND status='approved') OR ","").replace("staff_id=?1 AND enabled","staff_id=? AND enabled")
 assert old in code,'Missing operational eligibility SQL'
 code=code.replace(old,new)
 (out/'api.mjs').write_text(code)
 subprocess.run(['node','--check',str(out/'api.mjs')],check=True)
 b=contract(s['previous']);rt=meta(s['previous'])['resources']['script_runtime'];db=[]
 assert all(x.get('type') in ('d1','plain_text','secret_text') for x in b.values())
 for name,x in b.items():
  if x['type']=='d1':
   assert name in ('DB','POI_CACHE')
   db.append({'binding':name,'database_name':'via-traslados-db' if name=='DB' else 'via-poi-cache-prod','database_id':x.get('id') or x.get('database_id')})
 cfg={'name':API,'main':'api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True,'d1_databases':db}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg));state.write_text(json.dumps(s));guard(s)
def activate():
 s=json.loads(state.read_text());guard(s)
 v=sys.argv[2];assert v==P['latest_uploaded_version'](API);assert v!=s['previous'] and contract(v)==contract(s['previous'])
 assert all(meta(v)['resources']['script_runtime'].get(k)==meta(s['previous'])['resources']['script_runtime'].get(k) for k in ('compatibility_date','compatibility_flags'))
 preview='https://'+v[:8]+'-via-traslados-api.marcelof-gx.workers.dev'
 assert smoke(preview)==s['active']
 commercial['http'](preview,'/api/admin/requests/VIA-TEST/assignment-options',403)
 commercial['http'](preview,'/api/admin/requests/VIA-TEST/assign',403,'POST')
 guard(s)
 try:
  promote(v,s['previous']);assert smoke(base)==s['active']
  assert version(API)==v and version(WEB)==s['web'] and commercial['schedules']()==s['schedules']
  print('ADMIN_ASSIGNMENT_ACTIVE',v,'ROLLBACK',s['previous'],flush=True)
 except Exception:
  if version(API)==v:promote(s['previous'],v)
  raise
if __name__=='__main__':{'prepare':prepare,'activate':activate}[sys.argv[1]]()
