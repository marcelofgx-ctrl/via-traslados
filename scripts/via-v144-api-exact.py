"""Add the private APK gateway to the exact V1.3.8 private production bundle.
No deployment, no secret or database changes. Fail closed on unknown source.
"""
import hashlib,pathlib,re,sys
source,out,module=map(pathlib.Path,sys.argv[1:4])
s=source.read_text()
assert hashlib.sha256(s.encode()).hexdigest()=='f7f4fa682ee71a9206a43388da0e0bd4731177a2fa05e1918aba03949e87920b'
assert 'via-v391-versions' in s and '/api/app/version' in s
assert '__viaV144ReservationBase' not in s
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
 s=s[:start]+'const __viaV144ReservationBase = '+s[end:]
else:
 assert loc['kind']=='alias'
 rest=loc['rest']
 s=s[:start]+'const __viaV144ReservationBase = '+loc['local']+';\n'+('export {'+','.join(rest)+'};\n' if rest else '')+s[end:]
m=module.read_text()
assert m.count('export function withReservationPremium(')==1
m=re.sub(r'^export (?=(?:async )?function )','',m,flags=re.M)
assert not re.search(r'^\s*(?:import|export)\s',m,re.M),'Unexpected external module'
s+='\n;const __viaV144ReservationWrapper=(()=>{\n'+m+'\nreturn withReservationPremium;\n})();\nexport default __viaV144ReservationWrapper(__viaV144ReservationBase);\n'
out.write_text(s)
print('V144_EXACT_RESERVATION_API_SHA256',hashlib.sha256(out.read_bytes()).hexdigest())
