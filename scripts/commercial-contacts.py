"""Read-only production check and synthetic replay of the actual contact endpoint."""
import hashlib
import json
import os
from pathlib import Path
import runpy
import subprocess
import tempfile

app=runpy.run_path('scripts/apk-publish.py')
api=app['API']
require=app['require']
version=app['active'](api)
require(version=='a8e70135-04e2-40dc-917e-2bbe1158724d','Unexpected live revision')
source=app['files_on_worker'](api,version)['index.mjs']
require(hashlib.sha256(source).hexdigest()=='bdce7ce5015579672d6d6a8ce3a90f944af64a6593289cbaad561d602ab6e1ae','Live digest differs')
require(source.count(b'/api/admin/commercial-contacts')==1,'Unexpected contact route')
with tempfile.TemporaryDirectory() as work:
    module=Path(work,'index.mjs')
    module.write_bytes(source)
    check=subprocess.run(['node','tests/commercial-contacts.mjs',str(module)],env={'PATH':os.environ['PATH']},capture_output=True,text=True)
    require(check.returncode==0 and 'CONTACTS_OK 26' in check.stdout,'Live code failed offline check')
    print(check.stdout.strip())
host=app['live_url'](api)
app['check_gateway'](host)
for method in ('GET','PATCH'):
    code=app['probe'](host,'api/admin/commercial-contacts',method)[0]
    require(code==403,'Unexpected anonymous response')
    print('Anonymous contact route',method,code)
general=json.loads(app['setting']('driver_app_active'))
require(general['code']==4206,'Unexpected general channel')
offer=json.loads(app['setting']('driver_app_founder_offer'))
require(offer['channel']=='founder' and offer['activeCode']==4206 and offer['activeSha256']==general['sha256'],'Unexpected channel')
require(app['active'](api)==version,'Concurrent deployment')
print('COMMERCIAL_API_OK',version,'traffic 100%, general',general['code'],'private',offer['code'])
