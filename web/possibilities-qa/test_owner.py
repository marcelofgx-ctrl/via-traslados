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
  page.route('**/*', lambda route: route.abort())
  page.set_content('<section id="owner"></section>')
  page.evaluate("""async source => {
   const mod=await import(URL.createObjectURL(new Blob([source],{type:'text/javascript'})));
   window.key=crypto.randomUUID ? crypto.randomUUID() : '11111111-1111-4111-8111-111111111111';
   window.calls=[]; window.current='quoted'; window.action='ok';window.badRead=false;window.noQuote=false;window.holdRead=false;
   window.qa={getSessionKey:()=>key,subscribeSessionChanges:fn=>{window.notify=fn},isAuthenticated:async()=>true,
    request:async(path,options,expected)=>{
     if(expected!==key)throw Error('wrong session');
     calls.push({path,method:options.method,body:options.body});
     if(path==='/api/customer/bookings')return new Response(JSON.stringify([{id:'TRIP',serviceType:'point_to_point',status:'requested'},{id:'QA 1',serviceType:'hourly',status:current}]),{status:200});
     if(options.method==='POST'){
      if(action==='conflict')return new Response('{}',{status:409});
      if(action==='network')throw Error('timeout');
      current=path.endsWith('/accept')?'accepted':'cancelled';
      return new Response(JSON.stringify({id:'QA 1',serviceType:'hourly',status:current}),{status:200});
     }
     if(badRead)throw Error('offline');
     if(holdRead)await new Promise(resolve=>window.releaseRead=resolve);
     return new Response(JSON.stringify({id:'QA 1',status:current,serviceType:'hourly',origin:'<img src=x>',destination:null,date:'2027-01-02',time:'10:00',passengers:1,bags:0,mobilityMode:'hours',requestedDurationMinutes:120,itineraryNotes:'QA',price:500,assigned:null,quote:noQuote?null:{price_uyu:500,included_duration_minutes:120,included_km:30,extra_time_terms:'QA extra',extra_km_terms:'QA km',quote_notes:'QA condiciones'}}),{status:200});
    }};
   window.view=mod.createOwnerComponent(document.querySelector('#owner'),qa,'es');
   await view.load('QA 1');
  }""", (p / 'owner-component.js').read_text(encoding='utf-8'))
  buttons = page.locator('#owner button')
  check('Cotizada' in page.locator('#owner').inner_text() and 'QA condiciones' in page.locator('#owner').inner_text(), 'quote detail rendered')
  check(page.locator('#owner img').count() == 0 and '<img src=x>' in page.locator('#owner').inner_text(), 'text rendering')
  check(buttons.nth(0).is_enabled() and buttons.nth(1).is_enabled(), 'quoted allows accept and cancel')
  check(page.evaluate("calls[0].path") == '/api/requests/QA%201', 'encoded owner detail route')
  for language, text in (('en','Accept quote'),('pt','Aceitar cotação'),('es','Aceptar cotización')):
   page.evaluate('(language)=>view.setLanguage(language)', language)
   check(buttons.nth(0).inner_text() == text, 'translated action')
  buttons.nth(3).click()
  page.wait_for_function("document.querySelector('#owner div').textContent.includes('QA 1')")
  check('TRIP' not in page.locator('#owner div').inner_text(), 'ordinary booking filtered')
  page.locator('#owner div button').click()
  page.wait_for_function("!document.querySelector('#owner button').disabled")
  page.evaluate("action='conflict';badRead=true")
  buttons.nth(0).click()
  page.wait_for_function("document.querySelector('#owner p').textContent.includes('verificar')")
  check(buttons.nth(0).is_disabled() and buttons.nth(1).is_disabled(), 'conflict with failed reread blocks actions')
  check(page.evaluate("calls.slice(-2).map(x=>x.method).join(',')") == 'POST,GET', 'conflict triggers reread')
  page.evaluate("badRead=false;action='ok'")
  buttons.nth(2).click()
  page.wait_for_function("!document.querySelector('#owner button').disabled")
  buttons.nth(0).click()
  page.wait_for_function("document.querySelector('#owner dl').textContent.includes('Aceptada')")
  check(buttons.nth(0).is_disabled() and buttons.nth(1).is_enabled(), 'accepted allows cancellation only')
  check(page.evaluate("calls.some(x=>x.path==='/api/requests/QA%201/accept'&&x.body==='{}')"), 'accept contract')
  buttons.nth(1).click()
  page.wait_for_function("document.querySelector('#owner dl').textContent.includes('Cancelada')")
  check(buttons.nth(0).is_disabled() and buttons.nth(1).is_disabled(), 'cancelled terminal')
  check(page.evaluate("calls.some(x=>x.path==='/api/requests/QA%201/cancel'&&x.body==='{}')"), 'cancel contract')
  for state, can_accept, can_cancel in (('requested',False,True),('quoted',True,True),('accepted',False,True),('confirmed',False,False),('cancelled',False,False)):
   page.evaluate('(state)=>{current=state;return view.load("QA 1")}',state)
   check(buttons.nth(0).is_enabled() == can_accept and buttons.nth(1).is_enabled() == can_cancel, 'state permissions '+state)
  page.evaluate("current='quoted';noQuote=true;view.load('QA 1')")
  page.wait_for_function("document.querySelector('#owner dl').textContent.includes('Cotizada')")
  check(buttons.nth(0).is_disabled(), 'cannot accept without quote details')
  page.evaluate("noQuote=false")
  page.evaluate("current='quoted';action='network';badRead=false;view.load('QA 1')")
  page.wait_for_function("!document.querySelector('#owner button').disabled")
  buttons.nth(0).click()
  page.wait_for_function("document.querySelector('#owner p').textContent.includes('actualizado')")
  check(page.evaluate("calls.slice(-2).map(x=>x.method).join(',')") == 'POST,GET' and buttons.nth(0).is_enabled(), 'network error rereads before retry')
  page.evaluate("notify()")
  check(page.locator('#owner dl').inner_text() == '' and buttons.nth(0).is_disabled(), 'session change clears details')
  page.evaluate("holdRead=true;void view.load('QA 1')")
  page.wait_for_function("typeof window.releaseRead==='function'")
  page.evaluate("notify();releaseRead()")
  page.wait_for_timeout(50)
  check(page.locator('#owner dl').inner_text() == '' and buttons.nth(0).is_disabled(), 'late owner detail cannot leak after session change')
  check(page.evaluate('document.documentElement.scrollWidth<=innerWidth+1'), 'mobile width')
  context.close()
 browser.close()
print(json.dumps({'checks':checks,'widths':[320,390,430],'transport':'synthetic','network':'blocked'}))
