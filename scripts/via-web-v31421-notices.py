from pathlib import Path
import re

HINT="""
#via-home-location-hint-v31411{background:#417fa9!important;border-color:#b6d7ea!important;box-shadow:0 5px 16px #274b6950!important}
#via-home-location-hint-v31411 .via-hint-text{display:inline!important;color:#fff!important;font:inherit;animation:via-hint-text-pulse 1.2s ease-in-out 2}
@media(prefers-reduced-motion:reduce){#via-home-location-hint-v31411 .via-hint-text{animation:none!important}}
"""
NOTICE="""
.alert-link .alert-dot{display:none!important}
[data-pn-state="quoted"]{--pn-state-ink:#285d80;--pn-state-bg:#e6f0f8;--pn-state-edge:#edf5fb;--pn-state-border:#a8c7dd;--pn-state-button:#285d80}
@media(prefers-color-scheme:dark){[data-pn-state="quoted"]{--pn-state-ink:#a8d2ee;--pn-state-bg:#244254;--pn-state-edge:#203d50;--pn-state-border:#527b98;--pn-state-button:#285d80}}
"""
def apply(assets):
    assets=Path(assets);changed=set()
    # Use fresh filenames rather than relying on a query-string cache bust.
    renames={}
    for old,new,css in [
        ('via-gps-premium.css','via-gps-premium-v31421.css',HINT),
        ('via-passenger-notifications-v31417.css','via-passenger-notifications-v31421.css',NOTICE)
    ]:
        text=(assets/old).read_text()
        text=text.replace(r'\n'+'#via-home-location-hint-v31411', '\n#via-home-location-hint-v31411').replace(r'\n'+'[data-pn-state="quoted"]','\n[data-pn-state="quoted"]')
        # Previous overlay begins with a literal slash-n on its own line.
        text=re.sub(r'(?m)^\\n(?=\s*[#\[])','\n',text)
        (assets/new).write_text(text+'\n'+css+'\n');changed.add(new);renames[old]=new
    old='via-gps-premium.js';new='via-gps-premium-v31421.js'
    js=(assets/old).read_text()
    assert 'via-hint-text' in js and 'idleTimer' in js
    # Remove the old pending timer when the page becomes inactive.
    js=js.replace("window.addEventListener('pagehide',hide,{once:true})","window.addEventListener('pagehide',hide,{once:true})")
    (assets/new).write_text(js);changed.add(new);renames[old]=new
    old='via-passenger-notifications-v31417.js';new='via-passenger-notifications-v31421.js'
    js=(assets/old).read_text()
    def replace(a,b):
        nonlocal js
        assert js.count(a)==1, a
        js=js.replace(a,b)
    # Migrate stored history without deleting it. Count only the current event
    # of each booking, even before an authenticated refresh completes.
    replace('function unread(){return model.events.filter(e=>!e.read)}',
'''function reconcileUnread(){
 const seen=new Set();
 for(const e of model.events){
  const duplicate=seen.has(e.id);seen.add(e.id);
  if(duplicate||!model.snap[e.id]||model.snap[e.id].signature!==e.signature)e.read=true;
 }
}
function unread(){reconcileUnread();return model.events.filter(e=>!e.read)}''')
    replace('eligibleReminders(now);const repeat=added.length?null:repeatDue(now);save();render();',
            'reconcileUnread();eligibleReminders(now);const repeat=added.length?null:repeatDue(now);save();render();')
    # A reservation detail visit consumes the current and historical notices.
    # The status element is populated by app.js after render; use an explicit matching marker.
    replace("const viewed=currentId===b.id&&$('.status-card')?.getAttribute('data-current-status')===b.status;",
            "const viewed=currentId===b.id&&$('.status-card')?.getAttribute('data-current-status')===b.status;")
    # Keep existing dismissal semantics (close stops reminders; view marks read).
    (assets/new).write_text(js);changed.add(new);renames[old]=new
    count={k:0 for k in renames}
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;h=p.read_text();before=h
        h=h.replace('V31.4.20','V31.4.21').replace('Versión 31.4.20','Versión 31.4.21')
        for old,new in renames.items():
            h,n=re.subn(re.escape(old)+r'(?:\?v=[^"\'\s<>]+)?',new+'?v=31421',h)
            count[old]+=n
        if h!=before:p.write_text(h);changed.add(name)
    assert all(count.values()),count
    return changed
