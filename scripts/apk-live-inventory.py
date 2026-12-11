"""Read release-related state. Print codes and aggregated counts, never session or user data."""
import json
import os
from urllib.request import Request, urlopen


def read(path, sql=None):
    url = 'https://api.cloudflare.com/client/v4/accounts/' + os.environ['CLOUDFLARE_ACCOUNT_ID'] + path
    headers = {'Authorization':'Bearer ' + os.environ['CLOUDFLARE_API_TOKEN'], 'Content-Type':'application/json'}
    if sql is not None and not sql.lstrip().startswith('SELECT '):
        raise ValueError('Expected SELECT')
    body = json.dumps({'sql':sql,'params':[]}).encode() if sql else None
    with urlopen(Request(url, data=body, headers=headers), timeout=45) as response:
        result = json.load(response)
    if not result.get('success'):
        raise RuntimeError('Cloudflare read failed')
    if sql:
        query = result['result'][0]
        if not query['success']:
            raise RuntimeError('Catalog read failed')
        return query['results']
    return result['result']


def deployment(worker):
    rows = read('/workers/scripts/' + worker + '/deployments')
    if isinstance(rows,dict):
        rows = rows['deployments']
    versions = rows[0]['versions']
    if len(versions) != 1 or versions[0]['percentage'] != 100:
        raise RuntimeError('Origin or API has a split deployment')
    return versions[0]['version_id']


def inventory():
    database = '/d1/database/dfc6a732-4817-4c49-8f2b-16ecaff3ecc0/query'
    workers = ['via-traslados-api','via-traslados-apk-v129','via-traslados-web-prod']
    before = {w:deployment(w) for w in workers}
    # One SELECT sees a consistent SQLite snapshot. The query deliberately excludes IDs, URLs and tokens.
    rows = read(database, """
SELECT category, code, count(*) AS records FROM (
 SELECT CASE
 WHEN setting_key='driver_app_active' THEN 'general'
 WHEN setting_key='driver_app_founder_offer' THEN 'founder'
 WHEN setting_key GLOB 'driver_app_candidate:*' THEN 'candidate'
 WHEN setting_key GLOB 'driver_app_release:*' THEN 'release'
 WHEN setting_key GLOB 'driver_app_seen:*' THEN 'installed'
 WHEN setting_key GLOB 'driver_app_download_ticket:*' THEN 'unexpired_ticket'
 ELSE 'update_event' END AS category,
 CASE WHEN json_valid(setting_value)=0 THEN NULL
 WHEN setting_key GLOB 'driver_app_update:*' OR setting_key GLOB 'driver_app_pilot145:*'
 THEN json_extract(setting_value,'$.target') ELSE json_extract(setting_value,'$.code') END AS code
 FROM service_settings WHERE setting_key IN ('driver_app_active','driver_app_founder_offer')
 OR setting_key GLOB 'driver_app_candidate:*' OR setting_key GLOB 'driver_app_release:*'
 OR setting_key GLOB 'driver_app_seen:*' OR setting_key GLOB 'driver_app_update:*'
 OR setting_key GLOB 'driver_app_pilot145:*'
 OR (setting_key GLOB 'driver_app_download_ticket:*' AND
 CASE WHEN json_valid(setting_value) THEN json_extract(setting_value,'$.expiresAt')>unixepoch() ELSE 1 END)
) GROUP BY category, code ORDER BY category,code""")
    if any(type(item['code']) is not int or item['code'] <= 0 for item in rows):
        raise ValueError('Incomplete release metadata')
    if [v['records'] for v in rows if v['category']=='general'] != [1]:
        raise ValueError('Ambiguous general version')
    if before != {w:deployment(w) for w in workers}:
        raise ValueError('Concurrent deployment, repeat read')
    return {'deployments':before,'catalog':rows}


if __name__ == '__main__':
    print(json.dumps(inventory(), indent=2))
