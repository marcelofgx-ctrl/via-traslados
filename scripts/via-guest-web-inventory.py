"""Recover and verify the entire active passenger web package, strictly read only."""
import concurrent.futures,hashlib,json,os,pathlib,runpy,shutil,subprocess,sys,urllib.parse
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
work=pathlib.Path(sys.argv[1]);evidence=pathlib.Path(sys.argv[2]);out=pathlib.Path(sys.argv[3])
os.chdir(work)
m=runpy.run_path('scripts/via-resilience-api-build.py')
P,R,H=m['P'],m['M'],m['H'];WEB,API=m['WEB'],m['API'];version=R['version']
out.mkdir(parents=True,exist_ok=False)
state=json.loads(evidence.read_text());before=state['after'];web=state['candidate'];api=version(API)
assert state['production_verified'] is True and len(before)==82
assert web=='5cea6598-356e-4515-9991-dcd2e88d11e6' and version(WEB)==web
# A known emergency rollback leaves a newer, inactive web version in the inventory.
latest_web=P['latest_uploaded_version'](WEB);latest_api=P['latest_uploaded_version'](API)
assert latest_web in {web,'ded28d05-7343-44e1-b9a6-796fef30bc1b'}
assert api in {'a8e70135-04e2-40dc-917e-2bbe1158724d','fbc18300-5ea7-4ce0-bb76-a322c42f769e'} and latest_api==api
def digest(b):return hashlib.sha256(b).hexdigest()
def inventory(d):return {str(p.relative_to(d)):digest(p.read_bytes()) for p in d.rglob('*') if p.is_file()}
source=out/'baseline';source.mkdir()
preview='https://'+web[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
def read(host,n):return P['get'](host+'/'+urllib.parse.quote(n,safe='/'))[0]
def verify(n):
 assert not pathlib.PurePosixPath(n).is_absolute() and '..' not in pathlib.PurePosixPath(n).parts
 live=read('https://viatraslados.com',n)
 if n.endswith('.html'):
  live=R['O']['sanitize_html'](live)
  if digest(live)!=before[n]:
   exact=R['O']['sanitize_html'](read(preview,n))
   assert digest(exact)==before[n] and H['html_tokens'](live)==H['html_tokens'](exact),n
   live=exact
 assert digest(live)==before[n],f'Active asset differs: {n}'
 p=source/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(live)
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(verify,before))
assert inventory(source)==before
patched=out/'patch'
subprocess.run(['node',str(root/'scripts/via-guest-web-patch.cjs'),str(source),str(patched)],check=True)
candidate=out/'candidate';shutil.copytree(source,candidate)
allowed={'app.js','store.js','sw.js'}
assert set(inventory(patched))==allowed
for n in allowed:
 shutil.copyfile(patched/n,candidate/n)
 subprocess.run(['node','--check',str(candidate/n)],check=True)
after=inventory(candidate)
assert set(after)==set(before) and {k for k in before if before[k]!=after[k]}==allowed
def binding_summary(name,v):
 c=m['contract'](name,v);return {k:x['type'] for k,x in c.items()}
webBindings=binding_summary(WEB,web);apiBindings=binding_summary(API,api)
assert {'ASSETS','VIA_POI_API','POI_CACHE','TRAFFIC_DB','TRAFFIC_BUDGET'}<=set(webBindings)
assert {'DB','PUBLIC_ORIGIN','TURNSTILE_SECRET_KEY','OTP_PEPPER'}<=set(apiBindings)
assert version(WEB)==web and version(API)==api
assert P['latest_uploaded_version'](WEB)==latest_web and P['latest_uploaded_version'](API)==latest_api
report={'apiVersion':api,'webVersion':web,'before':before,'after':after,'modified':sorted(allowed),'bindingNamesAndTypes':{'web':webBindings,'api':apiBindings},'activated':False}
(out/'release-inventory.json').write_text(json.dumps(report,indent=2,sort_keys=True))
print('EXACT_WEB_PACKAGE_READY',len(after),'UNCHANGED',len(after)-len(allowed),'MODIFIED',sorted(allowed))
