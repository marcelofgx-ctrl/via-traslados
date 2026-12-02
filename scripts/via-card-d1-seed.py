import os,json,pathlib,hashlib,base64,urllib.request
root=pathlib.Path(os.environ['GITHUB_WORKSPACE'])
digest='5454ef6053d51ba21a171ddfaac0cf9fab00d1c97b4dfaa98d5df07251e8f77a'
parts=[p.read_text('ascii') for p in sorted((root/'assets/commercial/card-parts').glob('*.b64'))]
assert len(parts)==13
pdf=base64.b64decode(''.join(parts),validate=True)
assert len(pdf)==3714001 and hashlib.sha256(pdf).hexdigest()==digest
base='https://api.cloudflare.com/client/v4/accounts/'+os.environ['CLOUDFLARE_ACCOUNT_ID']+'/d1/database/'
headers={'Authorization':'Bearer '+os.environ['CLOUDFLARE_API_TOKEN'],'Content-Type':'application/json'}
def api(url,body=None):
 req=urllib.request.Request(url,data=json.dumps(body).encode() if body is not None else None,headers=headers)
 with urllib.request.urlopen(req,timeout=60) as r:j=json.load(r)
 assert j['success']
 return j['result']
db='dfc6a732-4817-4c49-8f2b-16ecaff3ecc0'
assert any(x['uuid']==db and x['name']=='via-traslados-db' for x in api(base.rstrip('/')+'?name=via-traslados-db'))
def query(sql,params=[]):
 r=api(base+db+'/query',{'sql':sql,'params':params})
 assert all(x['success'] for x in r)
 return r[0]['results']
query('CREATE TABLE IF NOT EXISTS commercial_card_assets (digest TEXT NOT NULL,part INTEGER NOT NULL,content_b64 TEXT NOT NULL,PRIMARY KEY(digest,part))')
for i,p in enumerate(parts):
 query('INSERT OR IGNORE INTO commercial_card_assets(digest,part,content_b64) VALUES(?,?,?)',[digest,i,p])
rows=query('SELECT part,length(content_b64) AS n FROM commercial_card_assets WHERE digest=? ORDER BY part',[digest])
assert rows==[{'part':i,'n':len(p)} for i,p in enumerate(parts)]
for i,p in enumerate(parts):
 row=query('SELECT content_b64 FROM commercial_card_assets WHERE digest=? AND part=?',[digest,i])
 assert len(row)==1 and row[0]['content_b64']==p
print('ORIGINAL_CARD_D1_VERIFIED',digest,len(pdf))
