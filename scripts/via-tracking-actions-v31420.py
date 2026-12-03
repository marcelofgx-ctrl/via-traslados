"""Additive passenger tracking controls, preserving existing IDs and handlers."""
from pathlib import Path
import re
VERSION='31.4.20'
CSS="""body[data-page="booking"] #status-container #cancel-btn,
body[data-page="booking"] #status-container #refresh-status,
body .topbar a.via-home-nav-v31420 {
  box-sizing:border-box!important; display:inline-flex!important; align-items:center!important; justify-content:center!important;
  gap:7px!important; min-height:48px!important; height:auto!important; border-radius:13px!important; font-weight:650!important; line-height:1.2!important;
  text-decoration:none; box-shadow:none!important; padding:10px 12px!important; text-align:center!important;
}
body[data-page="booking"] #status-container #cancel-btn {
  background:#fff1f1!important; color:#a62335!important; border:1px solid #cb8f99!important;
}
body[data-page="booking"] #status-container #refresh-status {
  background:#08664f!important; color:#fff!important; border:1px solid #08664f!important;
}
body[data-page="booking"] #status-container #refresh-status span {order:-1;font-size:1.25em;line-height:1}
body[data-page="booking"] #status-container #cancel-btn::before {
  content:""; display:inline-block; flex:0 0 16px; width:16px; height:16px;
  background:currentColor;
  mask:url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='black' stroke-width='2' stroke-linecap='round'%3E%3Ccircle cx='12' cy='12' r='9'/%3E%3Cpath d='m9 9 6 6m0-6-6 6'/%3E%3C/svg%3E") center/contain no-repeat;
}
body .topbar a.via-home-nav-v31420 {
  min-height:44px!important; flex-shrink:0; color:#075c47!important; background:#e1f0e9!important;
  border:1px solid #aacbbc!important; padding:8px 12px!important;
}
body .topbar a.via-home-nav-v31420 svg {width:19px;height:19px;flex:0 0 19px}
body[data-page="booking"] #status-container #cancel-btn:focus-visible,
body[data-page="booking"] #status-container #refresh-status:focus-visible,
body .topbar a.via-home-nav-v31420:focus-visible {
  outline:3px solid #27846d; outline-offset:3px;
}
body[data-page="booking"] #status-container #cancel-btn:disabled,
body[data-page="booking"] #status-container #refresh-status:disabled {opacity:.5;cursor:not-allowed}
@media (max-width:360px) {
  body[data-page="booking"] #status-container #cancel-btn,
  body[data-page="booking"] #status-container #refresh-status {padding-inline:7px!important;font-size:13px!important;gap:5px!important}
  body .topbar a.via-home-nav-v31420 {padding-inline:9px!important}
}
body[data-page="booking"] .via-trip-facts .via-schedule-editable {padding-right:0!important}
body[data-page="booking"] .via-trip-facts .via-schedule-edit {
 position:static; transform:none; width:auto; height:auto; min-height:36px!important;
 display:inline-flex; gap:4px; align-items:center; justify-content:center; margin:4px 0 3px;
 border:1px solid #a8c8d8; border-radius:9px; padding:5px 8px!important;
 color:#285d80; background:#e9f2f8; font:650 11px/1.2 system-ui;
}
body[data-page="booking"] .via-schedule-edit svg{width:15px;height:15px;flex:none}
@media(prefers-color-scheme:dark){
 body[data-page="booking"] #status-container #cancel-btn{background:#40282d!important;color:#ffb5bd!important;border-color:#99545e!important}
 body .topbar a.via-home-nav-v31420{background:#24463a!important;color:#bce5d2!important;border-color:#547d6b!important}
 body[data-page="booking"] .via-trip-facts .via-schedule-edit{background:#243d50;color:#b9dff8;border-color:#547e9b}
}
"""
ICON='<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z"/><path d="M9 21v-7h6v7"/></svg>'
HINT_CSS="""
#via-home-location-hint-v31411{background:#417fa9;border-color:#b6d7ea;box-shadow:0 5px 16px #274b6950}
#via-home-location-hint-v31411 .via-hint-text{display:inline!important;color:#fff;font:inherit;animation:via-hint-text-pulse 1.2s ease-in-out 2}
@keyframes via-hint-text-pulse{0%,100%{opacity:1}50%{opacity:.66}}
@media(prefers-reduced-motion:reduce){#via-home-location-hint-v31411 .via-hint-text{animation:none}}
"""
NOTICE_CSS="""
[data-pn-state="quoted"]{--pn-state-ink:#285d80;--pn-state-bg:#e6f0f8;--pn-state-edge:#edf5fb;--pn-state-border:#a8c7dd;--pn-state-button:#285d80}
@media(prefers-color-scheme:dark){[data-pn-state="quoted"]{--pn-state-ink:#a8d2ee;--pn-state-bg:#244254;--pn-state-edge:#203d50;--pn-state-border:#527b98;--pn-state-button:#285d80}}
.via-pn-toast[data-pn-state="quoted"] .via-pn-copy strong{animation:via-quote-text-pulse 1.2s ease-in-out 2}
@keyframes via-quote-text-pulse{50%{opacity:.68}}
@media(prefers-reduced-motion:reduce){.via-pn-toast[data-pn-state="quoted"] .via-pn-copy strong{animation:none}}
"""
def apply(assets):
    assets=Path(assets)
    # Change only known home navigation links. Do not alter other "Nuevo viaje" CTAs.
    app=(assets/'app.js').read_text()
    assert 'id="cancel-btn"' in app and 'id="refresh-status"' in app
    changed=set()
    for name in ('reserva.html','mis-reservas.html'):
        p=assets/name; h=p.read_text()
        pattern=r'(<a\b[^>]*\bclass=")([^"]*\btop-link\b[^"]*)("[^>]*\bhref="(?:\./)?index\.html"[^>]*>)(\s*(?:←\s*)?(?:Nuevo viaje|Inicio|Volver al inicio)\s*)(</a>)'
        h,n=re.subn(pattern,lambda m:m[1]+m[2]+' via-home-nav-v31420'+m[3]+ICON+'<span>Inicio</span>'+m[5],h)
        if name=='reserva.html': assert n==1, 'Tracking home link not recognized'
        if n:
            assert h.count('</head>')==1
            h=h.replace('</head>','<link rel="stylesheet" href="./via-tracking-actions-v31420.css?v=31420"></head>')
            p.write_text(h);changed.add(name)
    (assets/'via-tracking-actions-v31420.css').write_text(CSS)
    changed.add('via-tracking-actions-v31420.css')
    p=assets/'via-schedule-v31419.js'; js=p.read_text()
    needle="button.addEventListener('click',open);label.insertAdjacentElement('afterend',button);"
    assert js.count(needle)==1
    js=js.replace(needle,"button.append(make('span','','Modificar'));"+needle)
    p.write_text(js);changed.add(p.name)
    # Cache-bust the existing schedule script without touching its authorization.
    p=assets/'reserva.html';h=p.read_text()
    h=h.replace('via-schedule-v31419.js?v=31419','via-schedule-v31419.js?v=31420')
    p.write_text(h)
    p=assets/'via-gps-premium.js';js=p.read_text()
    marker='/* V31.4.12: noninteractive home-only location hint. No location or storage access. */'
    assert js.count(marker)==1
    js=js[:js.index(marker)]+(Path(__file__).parent/'via-location-hint-v31420.js').read_text()
    p.write_text(js);changed.add(p.name)
    p=assets/'via-gps-premium.css';p.write_text(p.read_text()+'\\n'+HINT_CSS);changed.add(p.name)
    p=assets/'via-passenger-notifications-v31417.css';p.write_text(p.read_text()+'\\n'+NOTICE_CSS);changed.add(p.name)
    p=assets/'via-passenger-notifications-v31417.js';js=p.read_text()
    assert 'quoted:[120000,4]' in js and 'live.textContent=states[e.status][0];signal();' in js
    js=js.replace('quoted:[120000,4]','quoted:[5000,4]').replace('live.textContent=states[e.status][0];signal();','live.textContent=states[e.status][0];if(!repeat||e.status!==\'quoted\')signal();')
    js=js.replace('let key=null,model=',"let lastActivity=Date.now();for(const type of ['pointerdown','keydown','touchstart','wheel','input'])document.addEventListener(type,()=>{lastActivity=Date.now()},{passive:true,capture:true});let key=null,model=")
    js=js.replace('.filter(e=>e.nextReminderAt<=now)',".filter(e=>e.nextReminderAt<=now&&(e.status!=='quoted'||now-lastActivity>=5000))")
    js=js.replace('now+(due.reminders===1?30000:reminderRules[due.status][0])',"now+(due.status==='quoted'?5000:due.reminders===1?30000:reminderRules[due.status][0])")
    js=js.replace('reminders:0,nextReminderAt:now+30000',"reminders:0,nextReminderAt:now+(b.status==='quoted'?5000:30000)")
    p.write_text(js);changed.add(p.name)
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;h=p.read_text();old=h
        h=re.sub(r'(via-gps-premium\\.(?:js|css)|via-passenger-notifications-v31417\\.(?:js|css))\\?v=[^"\\s<>]+',r'\\g<1>?v=31420',h)
        if h!=old:p.write_text(h);changed.add(name)
    return changed
