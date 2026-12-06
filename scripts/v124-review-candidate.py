"""Replace only the isolated V1.2.1 operational module in the exact deployed Worker."""
import re,hashlib,pathlib,runpy,subprocess
base=runpy.run_path('scripts/v371-api-source.py')['active_source']()
assert hashlib.sha256(base.encode()).hexdigest()=='92860569d756721a45c0d11088aa66c7544289e619af92a3417eb7900796db18','Active source changed; manual reconciliation required'
marker='\nconst __viaV121Operational=(()=>{\n'
assert base.count(marker)==1 and base.endswith('\nreturn operationalRoutes;\n})();\n'),'Unexpected isolated module boundary'
prefix=base[:base.index(marker)]
module=re.sub(r'^export ', '', pathlib.Path('backend/operational-v121.js').read_text(),flags=re.M)
candidate=prefix+marker+module+'\nreturn operationalRoutes;\n})();\n'
assert candidate[:len(prefix)]==prefix and candidate!=base
pathlib.Path('/tmp/via-live-api.mjs').write_text(base)
pathlib.Path('/tmp/via-v121-candidate.mjs').write_text(candidate)
subprocess.run(['node','--check','/tmp/via-v121-candidate.mjs'],check=True)
print('EXACT_MODULE_REPLACEMENT_OK',hashlib.sha256(candidate.encode()).hexdigest())
