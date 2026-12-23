from pathlib import Path
from playwright.sync_api import sync_playwright
import json, os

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
  def route_request(route):
   if route.request.url == 'http://localhost/qa':
    route.fulfill(status=200, content_type='text/html', body=(p/'index.html').read_text(encoding='utf-8'))
   elif route.request.url == 'http://localhost/owner-component.js':
    route.fulfill(status=200, content_type='text/javascript', body=(p/'owner-component.js').read_text(encoding='utf-8'))
   else:
    route.abort()
  page.route('**/*', route_request)
  page.goto('http://localhost/qa')
  owner = page.evaluate('crypto.randomUUID()')
  intent = page.evaluate('crypto.randomUUID()')
  page.evaluate("""({owner,intent})=>{
   localStorage.setItem('via-mobility-qa-pending-v1',JSON.stringify({owner,requestId:intent}));
  }""", {'owner':owner,'intent':intent})
  page.reload()
  page.evaluate("""owner=>{
   window.owner=owner;window.calls=[];window.auth=true;window.behavior='404';window.replyStatus='quoted';window.replyId='QA-canonical';
   window.viaMobilityQA={
    capabilities:{mobilityIntentLookup:false},
    getSessionKey:()=>window.owner,
    subscribeSessionChanges:fn=>window.notify=fn,
    withAttemptLock:async fn=>fn(),
    isAuthenticated:async()=>window.auth,
    request:async(path,options,key)=>{
     calls.push({path,method:options.method,key});
     if(path==='/api/requests/QA-canonical')return new Response(JSON.stringify({
      id:'QA-canonical',status:'quoted',serviceType:'hourly',origin:'Origen QA',
      destination:null,date:'2027-01-02',time:'10:00',passengers:1,bags:0,
      mobilityMode:'hours',requestedDurationMinutes:120,itineraryNotes:'',price:500,
      assigned:null,quote:{price_uyu:500,included_duration_minutes:120,included_km:30,extra_time_terms:'',extra_km_terms:'',quote_notes:'Condiciones QA'}
     }),{status:200});
     if(behavior==='network')throw Error('offline');
     if(behavior==='hold')await new Promise(resolve=>window.release=resolve);
     if(behavior==='expire')window.auth=false;
     if(behavior==='401')return new Response('{}',{status:401});
     if(behavior==='404')return new Response('{}',{status:404});
     if(behavior==='invalid')return new Response(JSON.stringify({id:'QA-id',status:'unknown',serviceType:'hourly'}),{status:200});
     if(behavior==='same')return new Response(JSON.stringify({id:path.split('/').pop(),status:'requested',serviceType:'hourly'}),{status:200});
     return new Response(JSON.stringify({id:replyId,status:replyStatus,serviceType:'hourly'}),{status:200});
    }
   };
  }""",owner)
  page.locator('#openMobility').click()
  check(page.locator('#recoverIntent').is_hidden(), 'capability disabled')
  page.evaluate("viaMobilityQA.capabilities.mobilityIntentLookup=true;renderRecovery()")
  check(page.locator('#recoverIntent').is_visible(), 'explicit capability required')
  page.locator('#recoverIntent').click()
  page.wait_for_function("!document.querySelector('#recoverIntent').disabled")
  check('encontró' in page.locator('#recoveryStatus').inner_text(), '404 explains uncertainty')
  check(page.evaluate("calls.length===1 && calls[0].method==='GET' && calls[0].path==='/api/customer/mobility-intents/'+JSON.parse(localStorage.getItem('via-mobility-qa-pending-v1')).requestId"), '404 uses correct owner lookup')
  check(page.evaluate('localStorage.length')==1 and page.locator('#receipt').inner_text()=='', '404 retains pending marker')
  for behavior in ('network','invalid','same','expire','401'):
   page.evaluate("(behavior)=>{window.behavior=behavior;window.auth=true}",behavior)
   count = page.evaluate('calls.length')
   page.locator('#recoverIntent').click()
   page.wait_for_function("(count)=>calls.length>count && !document.querySelector('#recoverIntent').disabled",arg=count)
   check(page.evaluate('localStorage.length')==1 and page.locator('#receipt').inner_text()=='', behavior+' retains marker')
  page.evaluate("window.auth=false")
  count = page.evaluate('calls.length')
  page.locator('#recoverIntent').click()
  page.wait_for_function("!document.querySelector('#recoverIntent').disabled")
  check(page.evaluate('calls.length')==count and page.evaluate('localStorage.length')==1, 'expired session blocks lookup')
  page.evaluate("window.auth=true;window.behavior='hold';window.release=null")
  page.locator('#recoverIntent').click()
  page.wait_for_function("typeof window.release==='function'")
  page.evaluate("viaMobilityQA.capabilities.mobilityIntentLookup=false;window.release()")
  page.wait_for_function("document.querySelector('#recoverIntent').hidden")
  check(page.evaluate('localStorage.length')==1 and page.locator('#receipt').inner_text()=='', 'capability revocation discards response')
  page.evaluate("viaMobilityQA.capabilities.mobilityIntentLookup=true;window.release=null;renderRecovery()")
  page.locator('#recoverIntent').click()
  page.wait_for_function("typeof window.release==='function'")
  page.evaluate("""() => {
   const marker=JSON.parse(localStorage.getItem('via-mobility-qa-pending-v1'));
   marker.requestId=crypto.randomUUID();
   localStorage.setItem('via-mobility-qa-pending-v1',JSON.stringify(marker));
   window.replacement=marker.requestId;
   window.release();
  }""")
  page.wait_for_function("!document.querySelector('#recoverIntent').disabled")
  check(page.evaluate("JSON.parse(localStorage.getItem('via-mobility-qa-pending-v1')).requestId===replacement") and page.locator('#receipt').inner_text()=='', 'replaced marker is not removed')
  page.evaluate("""({owner,intent})=>{
   localStorage.setItem('via-mobility-qa-pending-v1',JSON.stringify({owner,requestId:intent}));
   window.release=null;
  }""", {'owner':owner,'intent':intent})
  page.evaluate("window.auth=true;window.behavior='hold'")
  page.locator('#recoverIntent').click()
  page.wait_for_function("typeof window.release==='function'")
  count = page.evaluate('calls.length')
  page.evaluate("document.querySelector('#recoverIntent').click()")
  check(page.evaluate('calls.length')==count, 'double activation blocked')
  page.evaluate("window.owner=crypto.randomUUID();window.notify();window.release()")
  page.wait_for_timeout(50)
  check(page.evaluate('localStorage.length')==1 and page.locator('#receipt').inner_text()=='', 'session change discards late response')
  page.locator('#openMobility').click()
  check(page.locator('#recoverIntent').is_hidden(), 'different session cannot access attempt')
  page.evaluate("(owner)=>{window.owner=owner;window.notify();window.behavior='ok';window.auth=true}",owner)
  page.locator('#openMobility').click()
  page.locator('#recoverIntent').click()
  page.wait_for_function("document.querySelector('#receipt').textContent.includes('QA-canonical')")
  check(page.evaluate('localStorage.length')==0, 'validated 200 clears matching marker')
  check(page.locator('#ownerOpen').is_visible() and page.locator('#simulate').is_disabled(), 'canonical reference can open detail')
  check(page.locator('#summary').inner_text()=='', 'recovered request does not display unrelated draft')
  for language in ('en','pt','es'):
   page.locator('[data-lang="'+language+'"]').click()
   check(page.locator('#summary').inner_text()=='' and 'QA-canonical' in page.locator('#receipt').inner_text(), 'recovered result survives language '+language)
  page.locator('#ownerOpen').click()
  page.wait_for_function("document.querySelector('#ownerView').textContent.includes('Condiciones QA')")
  check(page.evaluate("calls.some(c=>c.path==='/api/requests/QA-canonical' && c.method==='GET')"), 'owner detail uses canonical ID')
  for state in ('requested','quoted','accepted','confirmed','cancelled'):
   page.evaluate("""state=>{
    localStorage.setItem('via-mobility-qa-pending-v1',JSON.stringify({owner,requestId:crypto.randomUUID()}));
    window.replyStatus=state;window.replyId='<b>'+state+'</b>';renderRecovery();
   }""", state)
   page.locator('#recoverIntent').click()
   page.wait_for_function("(state)=>document.querySelector('#receipt').textContent.includes('<b>'+state+'</b>')",arg=state)
   check(page.evaluate('localStorage.length')==0 and page.locator('#receipt b').count()==0 and page.locator('#ownerView').inner_text()=='', 'validated '+state+' rendered as text and clears old detail')
  check(page.evaluate('document.documentElement.scrollWidth<=innerWidth+1'), 'mobile layout')
  context.close()
 browser.close()
print(json.dumps({'checks':checks,'widths':[320,390,430],'transport':'synthetic','network':'blocked'}))
