"""Inspect only the currently served API. No credentials, source or phone numbers in logs."""
import hashlib, json, re, runpy

app = runpy.run_path('scripts/apk-publish.py')
api = app['API']
active = app['active'](api)
files = app['files_on_worker'](api,active)
app['require'](set(files) <= {'index.mjs','metadata'}, 'Unknown API module set')
src = files['index.mjs'].decode()
print('API at 100%',active,hashlib.sha256(files['index.mjs']).hexdigest())
print('route count',src.count('/api/admin/commercial-contacts'),'setting count',src.count('commercial_contacts_v1'))
print('Anchors',[(x,src.count(x)) for x in ('/api/admin/team-directory','async function staffRoutes(', 'function founderAuthorized(', 'function bodyLimit(', 'function audit(')])
print('Staff handler signature', re.findall(r'async function staffRoutes\([\w, ]+\)',src))
print('Directory anchor',re.findall(r'''if *\([^()\n]{0,50}/api/admin/team-directory[^()\n]{0,40}\)''',src))
print('General',json.loads(app['setting']('driver_app_active'))['code'])
print('Reserved rows',app['sql']("SELECT COUNT(*) AS n FROM service_settings WHERE setting_key IN ('driver_app_candidate:4216','driver_app_candidate:4217','driver_app_release:4216','driver_app_release:4217')"))
print('Contacts configured',bool(app['setting']('commercial_contacts_v1')))
for method in ('GET','PATCH'):
    status=app['probe'](app['live_url'](api),'api/admin/commercial-contacts',method)[0]
    print('Anonymous',method,status)
    app['require'](status in (401,403),'Expected authentication')
app['require'](active==app['active'](api),'Concurrent deployment')
