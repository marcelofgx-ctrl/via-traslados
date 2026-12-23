from playwright.sync_api import sync_playwright
from pathlib import Path
import json, os
p=Path(__file__).resolve().parent
count=0
def check(v,msg):
 global count
 assert v,msg
 count+=1
with sync_playwright() as pw:
 engine=os.environ.get('VIA_BROWSER_ENGINE','chromium')
 executable=os.environ.get('VIA_BROWSER_EXECUTABLE')
 b=getattr(pw,engine).launch(headless=True,**({'executable_path':executable} if executable else {}))
 for width in (320,360,390,412,430,800):
  c=b.new_context(viewport={'width':width,'height':850},offline=True,reduced_motion='reduce')
  page=c.new_page();errors=[];requests=[]
  page.on('pageerror',lambda err:errors.append(str(err)))
  page.on('request',lambda req:requests.append(req.url) if req.url.startswith(('http://','https://')) else None)
  # Load the exact self-contained artifact without WebKit's offline file:// navigation issue.
  # All browser assertions and the offline/no-real-request guard remain unchanged.
  page.set_content((p/'index.html').read_text(encoding='utf-8'),wait_until='load')
  page.locator('#home').wait_for()
  for language in ('es','en','pt'):
   page.locator('[data-lang='+language+']').click()
   check(page.evaluate('document.documentElement.scrollWidth<=innerWidth+1'),f'{width} {language} horizontal overflow')
   check(page.locator('.experience').count()==4,'Four experiences')
   for element in page.locator('.experience').all():
    check(element.is_visible(),'Button visible')
  page.locator('[data-lang=es]').click()
  if width==390: page.screenshot(path='/tmp/via-home-390.png',full_page=True,animations='disabled')
  for x in ('airport','events','delivery'):
   page.locator('[data-soon='+x+']').click()
   check(page.locator('#soonDialog').is_visible(),'Coming soon dialog')
   check('Próximamente' in page.locator('#soonDialog').inner_text(),'Coming soon text')
   page.locator('#closeDialog').click()
  page.locator('#openMobility').click()
  check(page.locator('#step1').is_visible(),'Step 1')
  check(page.locator('#next1').is_enabled(),'valid default')
  page.locator('#pills button').nth(1).click()
  check(page.locator('#durationResult').inner_text()=='4 h','Four hour package')
  page.locator('[data-mode=day]').click()
  page.locator('#pills button').nth(1).click()
  check(page.locator('#durationResult').inner_text()=='8 h','Full day')
  page.locator('[data-mode=custom]').click()
  check(page.locator('#endField').is_visible() and page.locator('#endDateField').is_visible(),'Custom start/end')
  page.locator('#endDate').fill(page.locator('#date').input_value())
  page.locator('#end').select_option(page.locator('#start').input_value())
  check(page.locator('#next1').is_disabled(),'Zero duration rejected')
  page.locator('[data-mode=hours]').click()
  check(page.locator('#next1').is_enabled(),'Valid package restored')
  if width==390: page.screenshot(path='/tmp/via-time-390.png',full_page=True,animations='disabled')
  page.locator('#date').fill('2020-01-01')
  # Native date guard normalizes invalid date back to earliest permitted.
  check(page.locator('#date').input_value()>=page.locator('#date').get_attribute('min'),'Past date rejected/normalized')
  page.locator('#next1').click()
  check(page.locator('#step2').is_visible(),'Step 2')
  page.locator('#next2').click()
  check(page.locator('#step2').is_visible(),'Missing pickup blocked')
  page.locator('#origin').fill('Hotel sintético QA')
  page.locator('#notes').fill('Reuniones de prueba; regreso')
  page.locator('#next2').click()
  check(page.locator('#step3').is_visible(),'Step 3')
  check('Hotel sintético QA' in page.locator('#summary').inner_text(),'Review includes pickup')
  check('Sujeta a cotización' in page.locator('#step3').inner_text(),'No confirmed promise')
  page.locator('#simulate').click()
  check('bloqueado' in page.locator('#result').inner_text(),'Missing QA configuration blocks sending')
  check(page.locator('#simulate').is_enabled(),'Blocked request can be retried after configuration')
  page.locator('[data-lang=en]').click()
  check('blocked' in page.locator('#result').inner_text(),'Language change preserves blocked state')
  check(not requests,'No real network request')
  check(not errors,repr(errors))
  check(page.evaluate('document.documentElement.scrollWidth<=innerWidth+1'),'No horizontal overflow final')
  c.close()
 b.close()
print(json.dumps({'checks':count,'widths':[320,360,390,412,430,800],'languages':['es','en','pt'],'network':'offline','real_requests':0}))
