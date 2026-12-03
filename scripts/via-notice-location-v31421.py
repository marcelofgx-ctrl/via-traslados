from pathlib import Path
import re
def apply(assets):
    assets=Path(assets); changed=set()
    def write(p,s):
        if p.read_text()!=s:
            p.write_text(s);changed.add(p.name)
    p=assets/'via-gps-premium.css';s=p.read_text().replace(r'\n'+'\n#via-home-location-hint-v31411','\n#via-home-location-hint-v31411')
    s+='''
#via-home-location-hint-v31411 {background:#417fa9!important;border-color:#b6d7ea!important;color:#fff!important;box-shadow:0 5px 16px #274b6950!important}
#via-home-location-hint-v31411 .via-hint-pointer {background:#417fa9!important;border-color:#b6d7ea!important}
#via-home-location-hint-v31411 .via-hint-text {color:#fff!important;animation:via-location-blue-pulse 1.2s ease-in-out 2}
@keyframes via-location-blue-pulse {50%{opacity:.66}}
@media(prefers-reduced-motion:reduce){#via-home-location-hint-v31411 .via-hint-text{animation:none!important}}
'''
    write(p,s)
    p=assets/'via-passenger-notifications-v31417.css';s=p.read_text().replace(r'\n'+'\n[data-pn-state="quoted"]','\n[data-pn-state="quoted"]')
    write(p,s)
    p=assets/'via-passenger-notifications-v31417.js';s=p.read_text()
    def replace(old,new):
        nonlocal s
        assert s.count(old)==1,old
        s=s.replace(old,new)
    # Acknowledge obsolete states without deleting history or other accounts.
    replace('function unread(){return model.events.filter(e=>!e.read)}',
        'function reconcile(now){const seen=new Set();for(const e of model.events){const current=model.snap[e.id]?.signature;if(seen.has(e.id)||current!==e.signature||e.ackAt||(!active(e.status)&&now-e.at>reminderMaxAge))e.read=true;seen.add(e.id)}}\nfunction unread(){reconcile(Date.now());return model.events.filter(e=>!e.read)}')
    replace('match.ackAt=Date.now();save();render()','match.ackAt=Date.now();match.read=true;reconcile(Date.now());save();render()')
    replace('eligibleReminders(now);const repeat=','reconcile(now);eligibleReminders(now);const repeat=')
    # Terminal changes can notify once, but are not reminders.
    replace('completed:[120000,1]','completed:[120000,0]')
    write(p,s)
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;s=p.read_text()
        s=re.sub(r'(via-gps-premium\.(?:js|css)|via-passenger-notifications-v31417\.(?:js|css))\?v=[^"\s<>]+',r'\g<1>?v=31421',s)
        write(p,s)
    return changed
