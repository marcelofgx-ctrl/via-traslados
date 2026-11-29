import os,urllib.request
API='via-traslados-api'
def active_source():
 import email.parser,email.policy,re
 url='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/workers/scripts/'+API
 req=urllib.request.Request(url,headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN']})
 with urllib.request.urlopen(req,timeout=30) as r:ctype=r.headers.get('Content-Type','');raw=r.read()
 if 'multipart/' not in ctype.lower():return raw.decode('utf-8')
 msg=email.parser.BytesParser(policy=email.policy.default).parsebytes(('Content-Type: '+ctype+'\r\nMIME-Version: 1.0\r\n\r\n').encode()+raw)
 candidates=[];modules=[]
 for part in msg.iter_parts():
  name=part.get_param('name',header='content-disposition') or part.get_filename() or ''
  if not name.endswith(('.js','.mjs')):continue
  code=part.get_payload(decode=True).decode('utf-8')
  modules.append(name)
  if '/api/health' in code and '/api/operator/requests' in code and re.search(r'\bexport\s*(?:default|\{)',code):candidates.append(code)
 assert len(candidates)==1 and len(modules)==1,'Unexpected active API module inventory: '+str(modules)
 return candidates[0]
