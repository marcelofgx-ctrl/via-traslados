"""Add the private APK gateway to the exact V1.3.7 production bundle.
No deployment, no secret or database changes. Fail closed on unknown source.
"""
import hashlib,pathlib,re,sys
source,out,module=map(pathlib.Path,sys.argv[1:4])
s=source.read_text()
assert hashlib.sha256(s.encode()).hexdigest()=='97624ec5047a7ba05b2961d90c1fd15d8e02f2f0e932d912d9f2fa17a0812234'
assert 'via-v391-versions' in s and '/api/app/version' in s
assert '__viaV138PrivateBase' not in s
# Preserve every existing named export, handler, and schedule.
direct=list(re.finditer(r'^export default\s+',s,re.M))
aliases=[]
for g in re.finditer(r'^export\s*\{([^}]*)\}\s*;?',s,re.M):
 entries=[x.strip() for x in g.group(1).split(',') if x.strip()]
 for e in entries:
  m=re.fullmatch(r'([A-Za-z_$][\w$]*)\s+as\s+default',e)
  if m:aliases.append((g,entries,e,m.group(1)))
assert len(direct)+len(aliases)==1,'Unexpected default export'
if direct:
 g=direct[0];s=s[:g.start()]+'const __viaV138PrivateBase = '+s[g.end():]
else:
 g,entries,e,old=aliases[0];rest=[x for x in entries if x!=e]
 s=s[:g.start()]+'const __viaV138PrivateBase = '+old+';\n'+('export {'+','.join(rest)+'};\n' if rest else '')+s[g.end():]
m=module.read_text()
assert m.count('export function withPrivateApk(')==1
m=re.sub(r'^export (?=(?:async )?function )','',m,flags=re.M)
assert not re.search(r'^\s*(?:import|export)\s',m,re.M),'Unexpected external module'
s+='\n;const __viaV138PrivateWrapper=(()=>{\n'+m+'\nreturn withPrivateApk;\n})();\nexport default __viaV138PrivateWrapper(__viaV138PrivateBase);\n'
out.write_text(s)
print('V138_EXACT_PRIVATE_API_SHA256',hashlib.sha256(out.read_bytes()).hexdigest())
