"""Add the private APK gateway to the exact V1.3.7 production bundle.
No deployment, no secret or database changes. Fail closed on unknown source.
"""
import hashlib,pathlib,re,sys
source,out,module=map(pathlib.Path,sys.argv[1:4])
s=source.read_text()
assert hashlib.sha256(s.encode()).hexdigest()=='97624ec5047a7ba05b2961d90c1fd15d8e02f2f0e932d912d9f2fa17a0812234'
assert 'via-v391-versions' in s and '/api/app/version' in s
assert '__viaV138PrivateBase' not in s
# Parse the actual JavaScript grammar, not regex matches in bundled strings/comments.
# Node uses Acorn only in isolated CI, never in the deployed Worker.
import subprocess,json
parser=pathlib.Path(__file__).with_name('via-v138-export-locator.cjs')
loc=json.loads(subprocess.check_output(['node',str(parser),str(source)],text=True))
# Acorn offsets are UTF-16, whereas Python slices Unicode code points.
def offset(n):return len(s.encode('utf-16-le')[:2*n].decode('utf-16-le'))
start,end=offset(loc['start']),offset(loc['end'])
assert 0<=start<end<=len(s)
if loc['kind']=='direct':
 s=s[:start]+'const __viaV138PrivateBase = '+s[end:]
else:
 assert loc['kind']=='alias'
 rest=loc['rest']
 s=s[:start]+'const __viaV138PrivateBase = '+loc['local']+';\n'+('export {'+','.join(rest)+'};\n' if rest else '')+s[end:]
m=module.read_text()
assert m.count('export function withPrivateApk(')==1
m=re.sub(r'^export (?=(?:async )?function )','',m,flags=re.M)
assert not re.search(r'^\s*(?:import|export)\s',m,re.M),'Unexpected external module'
s+='\n;const __viaV138PrivateWrapper=(()=>{\n'+m+'\nreturn withPrivateApk;\n})();\nexport default __viaV138PrivateWrapper(__viaV138PrivateBase);\n'
out.write_text(s)
print('V138_EXACT_PRIVATE_API_SHA256',hashlib.sha256(out.read_bytes()).hexdigest())
