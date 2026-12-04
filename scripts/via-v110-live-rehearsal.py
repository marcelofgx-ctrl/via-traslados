#!/usr/bin/env python3
"""Read actual deployed bundle only; no deployment, no mutation, no source printed."""
import os, pathlib, subprocess, runpy, re, json, tempfile, sys, shutil
from contextlib import contextmanager
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
tools=pathlib.Path('/tmp/via-v110-prod-tools')
os.chdir(tools)
p=runpy.run_path('scripts/v30-poi-prod-package.py')
o=runpy.run_path('scripts/via-v291-prepare.py')
names=['via-traslados-api','via-traslados-web-prod']
before={n:p['worker_version'](n) for n in names}
assert all(p['latest_uploaded_version'](n)==before[n] for n in names), 'Latest uploaded differs from active; source ambiguous'
# API and Web helpers validated in previous releases.
sources=[runpy.run_path(str(root/'scripts/v371-api-source.py'))['active_source'](),o['get_live_worker_source']()]
with tempfile.TemporaryDirectory() as tmp:
 d=pathlib.Path(tmp)
 for n in ['traffic.js','traffic-capture.js','traffic-live-adapter.mjs']:
  shutil.copyfile(root/'backend'/n,d/n)
 for source,kind,wrapper in zip(sources,['api','web'],['wrapTrafficApi','wrapTrafficWeb']):
  # Preserve named exports and all existing source. Accept only the recognized esbuild default form.
  groups=list(re.finditer(r'\bexport\s*\{([^}]*)\}\s*;?',source))
  found=[]
  for g in groups:
   entries=[x.strip() for x in g.group(1).split(',') if x.strip()]
   for e in entries:
    match=re.fullmatch(r'([A-Za-z_$][\w$]*)\s+as\s+default',e)
    if match:found.append((g,entries,e,match.group(1)))
  assert len(found)==1, 'Unrecognized default export for '+kind
  g,entries,e,old=found[0];rest=[x for x in entries if x!=e]
  patched=source[:g.start()]+('export {'+','.join(rest)+'};\n' if rest else '')+source[g.end():]
  patched+="\nimport {"+wrapper+" as __viaV110WrapTraffic} from './traffic-live-adapter.mjs';\nexport default __viaV110WrapTraffic("+old+");\n"
  path=d/(kind+'.mjs');path.write_text(patched)
  # Do not expose source even on syntax failure.
  result=subprocess.run(['node','--check',str(path)],capture_output=True)
  assert result.returncode==0,'Candidate syntax check failed for '+kind
  print('LIVE_'+kind.upper()+'_SOURCE_WRAPPER_SYNTAX_OK')
assert all(p['worker_version'](n)==before[n] and p['latest_uploaded_version'](n)==before[n] for n in names),'Concurrent production change'
print('LIVE_SOURCE_REHEARSAL_OK_NO_DEPLOY_NO_MUTATION')
