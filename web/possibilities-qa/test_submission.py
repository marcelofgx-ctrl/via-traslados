from pathlib import Path
from playwright.sync_api import sync_playwright
import json, os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread

p = Path(__file__).resolve().parent
checks = 0

def check(value, message):
 global checks
 assert value, message
 checks += 1

with sync_playwright() as pw:
 engine = os.environ.get('VIA_BROWSER_ENGINE', 'chromium')
 executable = os.environ.get('VIA_BROWSER_EXECUTABLE')
 browser = getattr(pw, engine).launch(headless=True, **({'executable_path': executable} if executable else {}))
 for width in (320, 390, 430):
  context = browser.new_context(viewport={'width': width, 'height': 850})
  page = context.new_page()
  errors, requests = [], []
  page.on('pageerror', lambda error: errors.append(str(error)))
  page.route('**/*', lambda route: route.fulfill(status=200, content_type='text/html', body=(p / 'index.html').read_text(encoding='utf-8')) if route.request.url == 'http://localhost/qa' else route.abort())
  page.goto('http://localhost/qa', wait_until='load')
  page.on('request', lambda request: requests.append(request.url) if request.url.startswith(('http:', 'https:')) else None)
  page.locator('#openMobility').click()
  for index, duration in enumerate(('2 h', '4 h', '8 h')):
   page.locator('#pills button').nth(index).click()
   check(page.locator('#durationResult').inner_text() == duration, 'hourly duration')
   check(page.evaluate("payload().mobilityMode") == 'hours' and page.evaluate("payload().requestedDurationMinutes") == (120,240,480)[index], 'hourly payload')
  page.locator('[data-mode=day]').click()
  for index, duration in enumerate(('4 h', '8 h')):
   page.locator('#pills button').nth(index).click()
   check(page.locator('#durationResult').inner_text() == duration, 'day duration')
   check(page.evaluate("payload().mobilityMode") == 'day' and page.evaluate("payload().requestedDurationMinutes") == (240,480)[index], 'day payload')
  page.locator('[data-mode=custom]').click()
  page.evaluate("""() => {
    const date=document.querySelector('#date').value;
    document.querySelector('#start').value='23:30';
    const next=new Date(date+'T12:00:00Z'); next.setUTCDate(next.getUTCDate()+1);
    document.querySelector('#endDate').value=next.toISOString().slice(0,10);
    document.querySelector('#end').value='01:00';
    calculate();
  }""")
  check(page.locator('#durationResult').inner_text() == '1 h 30 min', 'overnight custom duration')
  check(page.evaluate("""() => {
    const original=Date.now, start=windowData().start;
    Date.now=()=>start-86400000;
    const exact=windowData().valid;
    Date.now=()=>start-86400000+1;
    const late=windowData().valid;
    Date.now=original;
    return exact && !late;
  }"""), '24 real hour boundary')
  check(page.evaluate("""() => {
    const original=Date.now, start=windowData().start;
    Date.now=()=>start-366*86400000;
    const exact=windowData().valid;
    Date.now=()=>start-366*86400000-1;
    const early=windowData().valid;
    Date.now=original;
    return exact && !early;
  }"""), '366 day exact boundary')
  page.locator('#next1').click()
  page.locator('#origin').fill('abc')
  page.locator('#next2').click()
  check(page.locator('#step2').is_visible(), 'pickup minimum enforced')
  page.locator('#origin').fill('Hotel sintético QA')
  page.locator('#bags').select_option('4')
  check(page.locator('#bags option').count() == 5, 'at most four bags')
  page.locator('#notes').fill('Itinerario sintético')
  page.locator('#next2').click()
  check('bloqueado' in page.locator('#result').inner_text(), 'missing configuration')
  check(page.locator('#result').get_attribute('role') == 'status' and page.locator('#result').get_attribute('aria-live') == 'polite', 'accessible status')
  page.evaluate("""() => {
    window.calls=[]; window.behavior='session'; window.session=crypto.randomUUID();
    window.viaMobilityQA={
      getSessionKey:()=>window.session,
      subscribeSessionChanges:callback=>window.sessionChanged=callback,
      withAttemptLock:async callback=>callback(),
      isAuthenticated: async()=>window.behavior!=='session',
      request: async(path,options)=>{
        window.calls.push({path,body:JSON.parse(options.body),method:options.method});
        if(window.behavior==='network') throw Error('offline');
        if(window.behavior==='timeout') return await new Promise((_,reject)=>options.signal.addEventListener('abort',()=>{window.abortObserved=true;reject(Error('aborted'))}));
        if(window.behavior==='hold') await new Promise(resolve=>window.release=resolve);
        if(window.behavior==='invalid') return new Response('{}',{status:201});
        if(window.behavior==='badReplay') return new Response(JSON.stringify({id:'QA-123',status:'requested',serviceType:'hourly'}),{status:200});
        if(window.behavior==='badStatus') return new Response(JSON.stringify({id:'QA-123',status:'unrecognized',serviceType:'hourly',replayed:true}),{status:200});
        const status=window.behavior==='hold'?window.replyStatus:(Number(window.behavior)||201);
        const data={id:'QA-123',status:status===200?'quoted':'requested',serviceType:'hourly'};
        if(status===200)data.replayed=true;
        return new Response(JSON.stringify(data),{status,headers:{'Content-Type':'application/json'}});
      }
    };
  }""")
  page.locator('#simulate').click()
  check('sesión' in page.locator('#result').inner_text() and page.evaluate('calls.length') == 0, 'missing session')
  for behavior, expected in (('400', 'Revisá'), ('401', 'sesión'), ('403', 'permiso'), ('409', 'conflicto'), ('500', 'confirmar'), ('invalid', 'verificable'), ('badReplay', 'verificable'), ('badStatus', 'verificable'), ('network', 'confirmar')):
   page.evaluate('(value)=>window.behavior=value', behavior)
   page.locator('#simulate').click()
   page.wait_for_function("(text)=>document.querySelector('#result').textContent.includes(text)", arg=expected)
   check(expected in page.locator('#result').inner_text(), 'error ' + behavior)
   check(page.locator('#origin').input_value() == 'Hotel sintético QA', 'preserve origin on error')
  calls = page.evaluate('calls')
  check(len(set(call['body']['requestId'] for call in calls)) == 1, 'same UUID on retry')
  body = calls[0]['body']
  check(calls[0]['path'] == '/api/requests' and calls[0]['method'] == 'POST', 'documented endpoint')
  check(body['requestedDurationMinutes'] == 90 and body['serviceType'] == 'hourly', 'overnight payload')
  check(body['mobilityMode'] == 'custom', 'custom mode included in payload')
  check(page.locator('#origin').get_attribute('maxlength') == '200', 'pickup length limited')
  check(body['passengers'] == 1 and body['bags'] == 4 and body['itineraryNotes'] == 'Itinerario sintético', 'payload details')
  check('destination' not in body and 'email' not in body, 'no fabricated destination or identity')
  page.evaluate("""() => {
    window.behavior='timeout'; window.realTimeout=window.setTimeout;
    window.setTimeout=(fn,ms,...args)=>window.realTimeout(fn,ms===15000?10:ms,...args);
  }""")
  page.locator('#simulate').click()
  page.wait_for_function("window.abortObserved===true")
  page.wait_for_function("document.querySelector('#result').textContent.includes('confirmar')")
  check(page.evaluate('calls[calls.length-1].body.requestId') == body['requestId'], 'timeout preserves UUID')
  page.evaluate("window.setTimeout=window.realTimeout")
  calls = page.evaluate('calls')
  page.evaluate("""({status,upper})=>{
    window.replyStatus=status; window.behavior='hold';
    const start=windowData().start; Date.now=()=>upper?start-366*86400000-1:start-86400000+1;
  }""", {'status': 200 if width == 390 else 201, 'upper': width == 430})
  page.locator('#simulate').click()
  check(page.locator('#simulate').is_disabled() and page.locator('#back').is_disabled(), 'in-flight lock')
  page.evaluate("document.querySelector('#simulate').click()")
  check(page.evaluate('calls.length') == len(calls)+1, 'multiple taps produce one request')
  page.evaluate("window.release()")
  page.wait_for_function("document.querySelector('#result').textContent.includes('recibida') || document.querySelector('#result').textContent.includes('ya existe')")
  check(page.locator('#simulate').is_disabled(), 'success prevents resubmission')
  check('QA-123' in page.locator('#receipt').inner_text(), 'receipt identifier visible')
  for language in ('en', 'pt', 'es'):
   page.locator('[data-lang='+language+']').click()
   check(page.locator('#simulate').is_disabled(), 'language preserves success')
   check(page.evaluate('document.documentElement.scrollWidth<=innerWidth+1'), 'no horizontal overflow')
  page.evaluate('window.session=crypto.randomUUID(); window.sessionChanged()')
  check(page.locator('#receipt').inner_text() == '' and page.locator('#origin').input_value() == '', 'success receipt hidden after session change')
  check(not requests and not errors, 'no external requests or browser errors')
  context.close()
 context = browser.new_context(viewport={'width': 390, 'height': 850})
 page = context.new_page()
 page.route('**/*', lambda route: route.fulfill(status=200, content_type='text/html', body=(p / 'index.html').read_text(encoding='utf-8')) if route.request.url == 'http://localhost/qa' else route.abort())
 page.goto('http://localhost/qa')
 setup = """owner => {
  window.session=owner; window.calls=[]; window.behavior='network'; window.resolved=false;
  window.viaMobilityQA={
   getSessionKey:()=>window.session,
   subscribeSessionChanges:callback=>window.notifySession=callback,
   withAttemptLock:async callback=>callback(),
   isAuthenticated:async()=>true,
   reconcileAttempt:async()=>window.resolved,
   request:async(path,options,expected)=>{
    if(expected!==window.session)throw Error('wrong session');
    window.calls.push(JSON.parse(options.body));
    if(window.behavior==='network')throw Error('network');
    if(window.behavior==='hold')await new Promise(resolve=>window.release=resolve);
    return new Response(JSON.stringify({id:'<img src=x>',status:'requested',serviceType:'hourly'}),{status:201});
   }
  };
 }"""
 owner = page.evaluate('crypto.randomUUID()')
 other = page.evaluate('crypto.randomUUID()')
 page.evaluate(setup, owner)
 page.locator('#openMobility').click(); page.locator('#next1').click()
 page.locator('#origin').fill('Origen privado sintético'); page.locator('#notes').fill('Nota privada sintética')
 page.locator('#next2').click(); page.locator('#simulate').click()
 page.wait_for_function("document.querySelector('#result').textContent.includes('confirmar')")
 request_id = page.evaluate('calls[0].requestId')
 stored = page.evaluate('JSON.stringify(localStorage)')
 check(request_id in stored and 'privado' not in stored and 'sintética' not in stored, 'only opaque recovery identifiers stored')
 page.locator('#back').click(); page.locator('#origin').fill('Otro origen sintético')
 page.locator('#next2').click(); page.locator('#simulate').click()
 check(page.evaluate('calls.length') == 1, 'editing uncertain attempt cannot create a new UUID')
 page.reload(); page.evaluate(setup, owner)
 page.locator('#openMobility').click(); page.locator('#next1').click()
 page.locator('#origin').fill('Nuevo origen sintético'); page.locator('#next2').click()
 page.locator('#simulate').click()
 check(page.evaluate('calls.length') == 0, 'reload cannot silently create a new UUID')
 check(page.evaluate('localStorage.length') == 1, 'reload retains unresolved protection')
 check(page.locator('#reconcile').count() == 0, 'no invented reconciliation endpoint')
 page.evaluate("(other)=>{window.session=other;window.notifySession()}", other)
 page.locator('#openMobility').click(); page.locator('#next1').click()
 page.locator('#origin').fill('Origen de otra sesión'); page.locator('#next2').click()
 page.locator('#simulate').click()
 check(page.evaluate('calls.length') == 0, 'other session cannot resend uncertain attempt')
 page.evaluate("(owner)=>{window.session=owner;window.notifySession();window.resolved=true}", owner)
 page.locator('#openMobility').click(); page.locator('#next1').click()
 page.locator('#origin').fill('Origen reconciliado'); page.locator('#next2').click()
 page.locator('#simulate').click()
 check(page.evaluate('calls.length') == 0 and page.evaluate('localStorage.length') == 1, 'returning session and invented adapter cannot clear marker')
 # Reset synthetic storage solely to exercise a separate in-flight session test.
 page.evaluate('localStorage.clear()')
 page.evaluate("window.behavior='hold'")
 page.locator('#simulate').click()
 check(page.evaluate('calls[0].requestId') != request_id, 'new UUID only after reconciliation')
 page.evaluate("(other)=>{window.session=other;window.notifySession()}", other)
 check(page.locator('#receipt').inner_text() == '' and page.locator('#origin').input_value() == '', 'session change clears private display')
 page.evaluate('window.release()')
 page.wait_for_timeout(50)
 check(page.locator('#receipt').inner_text() == '' and page.evaluate('localStorage.length') == 1, 'late response cannot leak or clear pending attempt')
 context.close()
 context = browser.new_context()
 page = context.new_page()
 page.route('**/*', lambda route: route.fulfill(status=200, content_type='text/html', body=(p / 'index.html').read_text(encoding='utf-8')) if route.request.url == 'http://localhost/qa' else route.abort())
 page.goto('http://localhost/qa')
 page.locator('#openMobility').click(); page.locator('#next1').click()
 page.locator('#origin').fill('Origen de sesión anterior'); page.locator('#next2').click()
 page.evaluate("""() => {
  const key=crypto.randomUUID(); window.calls=0;
  window.viaMobilityQA={getSessionKey:()=>key,subscribeSessionChanges:callback=>callback(),
   withAttemptLock:async callback=>callback(),isAuthenticated:async()=>true,
   request:async()=>{window.calls++;throw Error('must not send')}};
 }""")
 page.locator('#simulate').click()
 check(page.evaluate('calls') == 0 and page.locator('#origin').input_value() == '', 'synchronous session notification prevents stale submission')
 context.close()
 context = browser.new_context()
 page = context.new_page()
 page.route('**/*', lambda route: route.fulfill(status=200, content_type='text/html', body=(p / 'index.html').read_text(encoding='utf-8')) if route.request.url == 'http://localhost/qa' else route.abort())
 page.goto('http://localhost/qa')
 page.evaluate("""() => {
  const key=crypto.randomUUID(); window.calls=0;
  window.viaMobilityQA={getSessionKey:()=>key,subscribeSessionChanges:()=>{},
   withAttemptLock:async callback=>callback(),isAuthenticated:async()=>true,
   request:async()=>{window.calls++;throw Error('must not send')}};
  Storage.prototype.setItem=()=>{throw Error('blocked')};
 }""")
 page.locator('#openMobility').click(); page.locator('#next1').click()
 page.locator('#origin').fill('Origen sintético'); page.locator('#next2').click()
 page.locator('#simulate').click()
 page.wait_for_function("document.querySelector('#result').textContent.includes('dispositivo')")
 check(page.evaluate('calls') == 0, 'unavailable persistence fails closed before dispatch')
 context.close()
 for state in ('requested','quoted','accepted','confirmed','cancelled'):
  context = browser.new_context()
  page = context.new_page()
  page.route('**/*', lambda route: route.fulfill(status=200, content_type='text/html', body=(p / 'index.html').read_text(encoding='utf-8')) if route.request.url == 'http://localhost/qa' else route.abort())
  page.goto('http://localhost/qa')
  page.evaluate("""state => {
   const key=crypto.randomUUID(); window.requests=[]; window.state=state;
   window.viaMobilityQA={getSessionKey:()=>key,subscribeSessionChanges:()=>{},withAttemptLock:async callback=>callback(),isAuthenticated:async()=>true,
    request:async(path,options)=>{requests.push(JSON.parse(options.body));if(requests.length===1)throw Error('uncertain');return new Response(JSON.stringify({id:'QA-replay',status:window.state,serviceType:'hourly',replayed:true}),{status:200})}};
  }""",state)
  page.locator('#openMobility').click(); page.locator('#next1').click()
  page.locator('#origin').fill('Origen sintético'); page.locator('#next2').click()
  page.locator('#simulate').click()
  page.wait_for_function("document.querySelector('#result').textContent.includes('confirmar')")
  page.locator('#simulate').click()
  page.wait_for_function("document.querySelector('#result').textContent.includes('ya existe')")
  check(page.evaluate('requests.length===2 && requests[0].requestId===requests[1].requestId') and 'QA-replay' in page.locator('#receipt').inner_text(), 'documented replay state '+state)
  context.close()
 context = browser.new_context()
 page = context.new_page()
 page.route('**/*', lambda route: route.fulfill(status=200, content_type='text/html', body=(p / 'index.html').read_text(encoding='utf-8')) if route.request.url == 'http://localhost/qa' else route.abort())
 page.goto('http://localhost/qa')
 page.evaluate("""() => {
  const key=crypto.randomUUID(); window.requests=[];
  window.viaMobilityQA={getSessionKey:()=>key,subscribeSessionChanges:()=>{},withAttemptLock:async callback=>callback(),isAuthenticated:async()=>true,
   request:async(path,options)=>{requests.push(JSON.parse(options.body));throw Error('uncertain')}};
 }""")
 page.locator('#openMobility').click(); page.locator('#pills button').nth(1).click()
 page.locator('#next1').click();page.locator('#origin').fill('Origen sintético');page.locator('#next2').click()
 page.locator('#simulate').click();page.wait_for_function("document.querySelector('#result').textContent.includes('confirmar')")
 page.locator('#back').click();page.locator('#back').click();page.locator('[data-mode=day]').click()
 page.locator('#next1').click();page.locator('#next2').click();page.locator('#simulate').click()
 check(page.evaluate('requests.length===1 && requests[0].requestedDurationMinutes===240 && requests[0].mobilityMode==="hours"'), 'changing mode with same duration cannot resend uncertain request')
 page.locator('#back').click();page.locator('#back').click();page.locator('[data-mode=hours]').click()
 page.locator('#pills button').nth(1).click();page.locator('#next1').click();page.locator('#next2').click();page.locator('#simulate').click()
 page.wait_for_function("requests.length===2")
 check(page.evaluate('requests[0].requestId===requests[1].requestId && requests[1].mobilityMode==="hours"'), 'identical intent replay keeps UUID and mode')
 context.close()
 class Handler(BaseHTTPRequestHandler):
  def do_GET(self):
   if self.path == '/owner-component.js':
    data=(p / 'owner-component.js').read_bytes(); content_type='text/javascript'
   elif self.path.startswith('/api/requests/'):
    data=json.dumps({'id':'<img src=x>','status':'quoted','serviceType':'hourly','origin':'Origen sintético','destination':None,'date':'2027-01-02','time':'10:00','passengers':1,'bags':0,'mobilityMode':'hours','requestedDurationMinutes':120,'itineraryNotes':'','price':500,'assigned':None,'quote':{'price_uyu':500,'included_duration_minutes':120,'included_km':None,'extra_time_terms':'','extra_km_terms':'','quote_notes':'QA'}}).encode(); content_type='application/json'
   else:
    data=(p / 'index.html').read_bytes(); content_type='text/html; charset=utf-8'
   self.send_response(200); self.send_header('Content-Type', content_type); self.end_headers(); self.wfile.write(data)
  def do_POST(self):
   self.server.received.append((self.path, json.loads(self.rfile.read(int(self.headers['Content-Length'])))))
   data = json.dumps({'id': '<img src=x>', 'status': 'requested', 'serviceType': 'hourly'}).encode()
   self.send_response(201); self.send_header('Content-Type', 'application/json'); self.end_headers(); self.wfile.write(data)
  def log_message(self, *args):
   pass
 server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
 server.received = []
 thread = Thread(target=server.serve_forever, daemon=True); thread.start()
 try:
  origin = 'http://127.0.0.1:' + str(server.server_port)
  context = browser.new_context()
  context.route('**/*', lambda route: route.continue_() if route.request.url.startswith(origin + '/') else route.abort())
  page = context.new_page(); page.goto(origin + '/')
  page.evaluate("""() => {const session=crypto.randomUUID(); window.viaMobilityQA={
    getSessionKey:()=>session,
    subscribeSessionChanges:()=>{},
    withAttemptLock:async callback=>callback(),
    isAuthenticated: async()=>true,
    request: (path,options)=>fetch(path,options)
  }}""")
  page.locator('#openMobility').click(); page.locator('#next1').click()
  page.locator('#origin').fill('Origen sintético'); page.locator('#next2').click()
  page.locator('#simulate').click()
  page.wait_for_function("document.querySelector('#result').textContent.includes('recibida')")
  check(len(server.received) == 1 and server.received[0][0] == '/api/requests', 'real HTTP to local synthetic server')
  check(server.received[0][1]['origin'] == 'Origen sintético', 'local HTTP payload')
  check(page.locator('#receipt').inner_text().endswith('<img src=x>') and page.locator('#receipt img').count() == 0, 'response identifier rendered as text')
  page.locator('#ownerOpen').click()
  page.wait_for_function("document.querySelector('#ownerView').textContent.includes('Cotizada')")
  check('QA' in page.locator('#ownerView').inner_text(), 'owner component integrated after successful creation')
  context.close()
 finally:
  server.shutdown(); server.server_close(); thread.join()
 browser.close()
print(json.dumps({'checks': checks, 'widths': [320, 390, 430], 'network': 'offline or loopback only', 'transport': 'synthetic'}))
