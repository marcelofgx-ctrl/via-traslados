"""Read-only delivery diagnosis. No booking or user data in logs."""
import runpy, pathlib, hashlib, json, os, re, urllib.request

def query(sql, params=()):
    assert sql.startswith('SELECT ') and ';' not in sql
    url = 'https://api.cloudflare.com/client/v4/accounts/' + os.environ['CLOUDFLARE_ACCOUNT_ID'] + '/d1/database/dfc6a732-4817-4c49-8f2b-16ecaff3ecc0/query'
    request = urllib.request.Request(url, data=json.dumps({'sql': sql, 'params': list(params)}).encode(),
        headers={'Authorization': 'Bearer ' + os.environ['CLOUDFLARE_API_TOKEN'], 'Content-Type': 'application/json'})
    with urllib.request.urlopen(request, timeout=30) as response:
        res = json.load(response)
    assert res['success'] and len(res['result']) == 1 and res['result'][0]['success']
    return res['result'][0]['results']


# Match in memory. No raw reference, addresses, prices, passenger or driver information in the artifact.
report={}
def inspect_booking():
    global target
    target = next((r['id'] for r in query('SELECT id FROM bookings ORDER BY rowid DESC LIMIT 150') if hashlib.sha256(r['id'].upper().encode()).hexdigest()=='3ca7e72eb6eb04e36fa2012b816add04473e4c4fa168cfcedf1a2fc651fa79de'), None)
    report['found']=bool(target)
    if target:
        rows=query('''SELECT b.status AS state,b.email='' AS guest,
          b.price_uyu>0 AS priced, q.booking_id IS NOT NULL AS hasQuote,
          a.booking_id IS NOT NULL AS assigned, a.driver_id=q.driver_id AS sameDriver,
          q.price_uyu=b.price_uyu AS samePrice,
          (SELECT role FROM staff_users WHERE id=q.driver_id)='admin' AS adminQuote,
          EXISTS(SELECT 1 FROM booking_events WHERE booking_id=b.id AND new_status='quoted') AS everQuoted,
          EXISTS(SELECT 1 FROM service_settings WHERE setting_key='reservation_soft_delete:'||b.id) AS hidden,
          EXISTS(SELECT 1 FROM service_settings WHERE setting_key='passenger_language:'||b.id) AS languageRecorded,
          (b.phone GLOB '+[1-9]*' AND length(b.phone) BETWEEN 9 AND 16 AND substr(b.phone,2) NOT GLOB '*[^0-9]*') AS international,
          (length(b.access_token_hash)=64 AND b.access_token_hash NOT GLOB '*[^a-f0-9]*') AS bookingAccess,
          (unixepoch(b.trip_date||'T'||b.trip_time||':00-03:00')+86400>unixepoch()) AS withinValidity
          FROM bookings b LEFT JOIN booking_quotes q ON q.booking_id=b.id LEFT JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=?''',[target])
        assert len(rows)==1
        row=rows[0]
        assert row['state'] in ('requested','quoted','accepted','confirmed','en_route','arrived','in_progress','completed','cancelled')
        report.update({k:(v if k=='state' else bool(v)) for k,v in row.items()})

def inspect_gmail():
    report['gmail']={
      'connectionAgeDays':query("SELECT CAST((unixepoch()-updated_at)/86400 AS INTEGER) AS days FROM commercial_gmail_token WHERE id=1"),
      'lastDay':query("""SELECT state,count(*) AS n FROM commercial_gmail_outbox WHERE claimed_at>=unixepoch()-86400 AND (gmail_id IS NULL OR gmail_id NOT LIKE 'draft:%') AND state IN ('sent','uncertain','sending') GROUP BY state"""),
      'history':query("""SELECT state,CAST((unixepoch()-max(claimed_at))/86400 AS INTEGER) AS lastDaysAgo FROM commercial_gmail_outbox WHERE (gmail_id IS NULL OR gmail_id NOT LIKE 'draft:%') AND state IN ('sent','uncertain','sending') GROUP BY state""")
    }

def inspect_tables():
    tables=[r['name'] for r in query("SELECT name FROM sqlite_master WHERE type='table'") if re.fullmatch(r'[A-Za-z0-9_]{1,65}',r['name']) and re.search(r'mail|notif|notice|receipt|outbox|messag|delivery',r['name'],re.I)]
    report['tables']=tables
    report['bookingTriggers']=query("""SELECT count(*) AS n FROM sqlite_master WHERE type='trigger' AND tbl_name IN ('bookings','booking_events','booking_quotes') AND (lower(sql) LIKE '%mail%' OR lower(sql) LIKE '%notif%' OR lower(sql) LIKE '%outbox%' OR lower(sql) LIKE '%receipt%')""")
    report['queues']={}
    for table in tables:
        if not re.search('outbox|delivery|receipts|notifications',table,re.I):continue
        ddl=query("SELECT sql FROM sqlite_master WHERE type='table' AND name=?",[table])[0]['sql']
        cols=set(re.findall(r'(?i)\b(status|state|error_code|booking_id)\b',ddl.lower()))
        col=next((c for c in ('status','state') if c in cols),None)
        if not col:continue
        # Fixed allowlist. Never return recipients, IDs or arbitrary text.
        bucket=f"""CASE WHEN lower({col}) IN ('sent','queued','pending','sending','uncertain','failed','error','skipped','submitted','delivered','retry','blocked','preview') THEN lower({col}) ELSE 'other' END"""
        reason="""CASE WHEN lower(error_code) IN ('invalid_grant','oauth','authorization','unauthorized','interrupted','config','network','expired','gmail','http_401','http_403','http_429') THEN lower(error_code) ELSE 'other' END""" if 'error_code' in cols else "'unknown'"
        report['queues'][table]=query(f'SELECT {bucket} AS bucket,{reason} AS category,count(*) AS n FROM "{table}" GROUP BY 1,2 LIMIT 45')
        if 'booking_id' in cols and report.get('found'):
            report['queues'][table+'Test']=query(f'SELECT {bucket} AS bucket,{reason} AS category,count(*) AS n FROM "{table}" WHERE booking_id=? GROUP BY 1,2 LIMIT 12',[target])

def inspect_worker():
    p=runpy.run_path('scripts/apk-publish.py')
    api=p['API']
    ref=p['active'](api)
    report['expectedApi']=ref=='409d3dae-580b-47d6-b2d8-4690eca664a9'
    report['latestActive']=ref==p['latest'](api)
    if not report['latestActive']:return
    bindings=p['binding_map'](p['version'](api,ref))
    report['flags']={k:bindings.get(k,{}).get('text') in ('1','true') for k in ['GMAIL_OAUTH_ENABLED','GMAIL_COMMERCIAL_SEND_ENABLED']}
    report['present']={k:k in bindings for k in ['GMAIL_SENDER_EMAIL','GMAIL_CLIENT_ID','GMAIL_CLIENT_SECRET','GMAIL_TOKEN_KEY','RESEND_FROM','RESEND_API_KEY']}
    source=runpy.run_path('scripts/v371-api-source.py')['active_source']()
    assert p['active'](api)==ref==p['latest'](api)
    names=re.findall(r'\bfunction\s+([a-zA-Z_$][\w$]{0,85})\s*\(',source)
    report['mailFunctions']=[n for n in names if re.search('mail|notif|notice|receipt|transaction|send.*(trip|request|booking|quote)|outbox|commercial|deliver',n,re.I)][:100]
    report['counts']={s:source.count(s) for s in ['Solicitud recibida','Propuesta disponible','Propuesta aceptada','Reserva confirmada','/messages/send','commercial_gmail_token','Gmail reauthorization required','Gmail token unavailable','api.resend.com/emails','via_trip_notice_outbox','via_passenger_receipts','gmail.googleapis.com','commercialTransport(','sendCommercialViaGmail(']}
    path=pathlib.Path(os.environ['RUNNER_TEMP'])/'via-receipts'
    path.mkdir(mode=0o700,exist_ok=False)
    (path/'baseline.mjs').write_text(source)
    (path/'locations.json').write_text(json.dumps(query("SELECT name,sql FROM sqlite_master WHERE type='table' AND name='booking_locations'")[0]))
    report['relatedWorkers']=[w['id'] for w in p['provider']('/workers/scripts') if re.fullmatch(r'via-[a-z0-9-]{1,62}',w['id']) and re.search('notif|mail|notice|delivery|outbox|receipt|mensaj|aviso',w['id'])][:30]

report['errors']=[]
for check in (inspect_booking,inspect_gmail,inspect_tables,inspect_worker):
    try:check()
    except Exception as exc: report['errors'].append([check.__name__,type(exc).__name__])
with open(os.environ['RUNNER_TEMP']+'/result.json','w') as f:
    json.dump(report,f)
if report['errors']:raise SystemExit('Partial diagnostic. See sanitized report.')
