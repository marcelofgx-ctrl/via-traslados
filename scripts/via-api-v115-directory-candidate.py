#!/usr/bin/env python3
"""Read-only candidate package; never uploads or activates."""
import os,pathlib,runpy,json,subprocess,shutil,tempfile
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
os.chdir('/tmp/via-v115-api-tools')
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P'];v=m['M']['version'];API=m['API'];WEB=m['WEB']
before={n:v(n) for n in (API,WEB)}
assert P['latest_uploaded_version'](API)==before[API],'API source ambiguous'
b=m['contract'](API,before[API]);rt=m['meta'](API,before[API])['resources']['script_runtime']
assert b.get('DB',{}).get('type')=='d1'
assert b.get('GMAIL_CLIENT_SECRET',{}).get('type')=='secret_text'
# Report names/types only. This is a source-only dry run; no deployable
# binding config or secret material is generated. Full contract equivalence
# must be checked separately before any inactive upload or activation.
print('LIVE_BINDING_INVENTORY',json.dumps({name:x.get('type') for name,x in b.items()},sort_keys=True),flush=True)
code=runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source']()
assert all(x in code for x in ['/api/health','/api/operator/requests','/api/admin/app-versions','/api/admin/commercial-mail/','/api/admin/team']),'Missing live routes'
with tempfile.TemporaryDirectory() as tmp:
 out=pathlib.Path(tmp)
 shutil.copytree(root/'backend',out/'backend')
 (out/'api.mjs').write_text(m['split'](code,'__viaV115ApiBase')+"\nimport {wrapTeamDirectory} from './backend/team-directory-live-adapter.mjs';\nexport default wrapTeamDirectory(__viaV115ApiBase);\n")
 cfg={'name':API,'main':'./api.mjs','compatibility_date':rt['compatibility_date'],'compatibility_flags':rt.get('compatibility_flags') or [],'workers_dev':True,'keep_vars':True}
 (out/'wrangler.jsonc').write_text(json.dumps(cfg))
 assert subprocess.run(['node','--check',str(out/'api.mjs')],capture_output=True).returncode==0,'API syntax error'
 # No live source or credentials to logs; never upload.
 proc=subprocess.run(['npx','--yes','wrangler@4.160.1','deploy','--dry-run','--config',str(out/'wrangler.jsonc'),'--outdir',str(out/'dist')],cwd=out,capture_output=True,timeout=150)
 assert proc.returncode==0,'API dry-run bundle failed'
 assert any((out/'dist').iterdir()),'No bundle produced'
assert all(v(n)==before[n] for n in (API,WEB)) and P['latest_uploaded_version'](API)==before[API],'Concurrent production change'
print('API_V115_DIRECTORY_SOURCE_ONLY_DRY_RUN_OK_NO_DEPLOY')
