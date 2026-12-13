"""Read-only evidence. Only booleans, version codes, byte counts and digests leave the runner."""
import json

# Only the authenticated founder route accepts events for private targets above general.
# Previous private activity is evidence of an upgrade path, not a current authorization.
EVENTS = """
WITH pilot AS (
 SELECT json_extract(e.setting_value,'$.target') target,
        json_extract(e.setting_value,'$.hits') hits,
        json_extract(s.setting_value,'$.code') installed
 FROM service_settings e
 JOIN staff_users a ON e.setting_key='driver_app_update:'||a.id
 LEFT JOIN service_settings s ON s.setting_key='driver_app_seen:'||a.id
 WHERE a.role='admin' AND a.status='approved'
)
SELECT EXISTS(SELECT 1 FROM pilot WHERE target=?1 AND installed=?1 AND ?1>?3
              AND (json_extract(hits,'$.download_verified')>0 OR json_extract(hits,'$.installer_opened')>0)) prior_verified,
 EXISTS(SELECT 1 FROM pilot WHERE target=?2 AND json_extract(hits,'$.detected')>0) detected,
 EXISTS(SELECT 1 FROM pilot WHERE target=?2 AND json_extract(hits,'$.notice_posted')>0) notice,
 EXISTS(SELECT 1 FROM pilot WHERE target=?2 AND json_extract(hits,'$.screen_presented')>0) presented,
 EXISTS(SELECT 1 FROM pilot WHERE target=?2 AND json_extract(hits,'$.download_verified')>0) verified,
 EXISTS(SELECT 1 FROM pilot WHERE target=?2 AND json_extract(hits,'$.verification_error')>0) verification_error,
 EXISTS(SELECT 1 FROM pilot WHERE target=?2 AND installed=?2) installed,
 EXISTS(SELECT 1 FROM service_settings WHERE setting_key GLOB 'driver_app_seen:*'
        AND json_extract(setting_value,'$.code')=?1) predecessor_seen
"""


def proof(row, general, selector, packages, setting, sql, origin):
    code, previous = row['code'], row['testedPreviousCode']
    pair = []
    tag = 'via-traslados-conductor-v' + row['version'][2:].replace('.', '')
    for n, version, sha, suffix in (
        (code, row['version'], row['sha256'], ''),
        (row['recoveryCode'], row['recoveryVersion'], row['recoverySha256'], '-recovery'+str(row['recoveryCode'])),
    ):
        name = tag + suffix + '.apk'
        item = packages.get(name) or {}
        entry = json.loads(setting('driver_app_candidate:'+str(n)) or '{}')
        if not (entry.get('code') == n and entry.get('version') == version and entry.get('url') == origin+name
                and entry.get('sha256') == item.get('sha') == sha and item.get('private') is True
                and isinstance(entry.get('bytes'), int) and entry['bytes'] == item.get('size') and entry['bytes'] > 0):
            raise ValueError('Private ledger, catalog or live origin mismatch for '+str(n))
        pair.append(dict(code=n, sha256=sha, bytes=entry['bytes']))
    recovery = selector.get('code') == row['recoveryCode']
    expected = pair[int(recovery)]
    sources = [code, row['recoveryCode']] if recovery else [previous, code]
    if not (selector.get('channel') == 'founder' and selector.get('activeCode') == general['code']
            and selector.get('activeSha256') == general['sha256'] and selector.get('code') == expected['code']
            and selector.get('sha256') == expected['sha256'] and selector.get('from') == sources):
        raise ValueError('Selector does not match the signed private upgrade path')
    flags = sql(EVENTS, [sources[0], expected['code'], general['code']])[0]
    return dict(mode='private-offer-proof', general=general['code'], selected=expected['code'],
                allowedFrom=sources, verifiedPair=pair, signals={k:bool(v) for k,v in dict(flags).items()})
