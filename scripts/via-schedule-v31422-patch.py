from pathlib import Path
import re
def apply(assets):
    assets=Path(assets);root=Path(__file__).parent;changed=set()
    for name in ('via-schedule-v31422.js','via-schedule-v31422.css'):
        (assets/name).write_text((root/name).read_text());changed.add(name)
    p=assets/'reserva.html';s=p.read_text()
    s,n=re.subn(r'via-schedule-v31419\.js(?:\?v=[^"\s<>]+)?','via-schedule-v31422.js?v=31422',s);assert n==1
    assert s.count('</head>')==1
    s=s.replace('</head>','<link rel="stylesheet" href="./via-schedule-v31422.css?v=31422"></head>')
    p.write_text(s);changed.add(p.name)
    return changed|notices(assets)


NOTICE_CSS="""
.via-pn-layer .via-pn-panel{width:min(360px,calc(100vw - 28px))!important;max-height:min(58dvh,460px)!important;padding:10px 12px!important;border-radius:17px!important;background:var(--pn-bg)!important}
.via-pn-layer .via-pn-panel .via-pn-head{position:sticky;top:-10px;z-index:3;padding:4px 0 6px;background:var(--pn-bg);gap:5px}
.via-pn-layer .via-pn-panel .via-pn-head h2{font:700 17px/1.2 system-ui!important;margin:0!important}
.via-pn-layer .via-pn-panel .via-pn-close{font-size:22px!important;width:36px!important;min-height:36px!important;padding:0!important}
.via-pn-layer .via-pn-panel .via-pn-all{width:100%;text-align:right;margin:0 0 6px!important;min-height:32px!important;padding:4px 2px!important;font:600 12px/1.3 system-ui!important}
.via-pn-layer .via-pn-panel .via-pn-item{display:grid!important;grid-template-columns:minmax(0,1fr) auto;column-gap:6px;row-gap:3px;padding:8px!important;border-radius:10px!important;margin:0 0 5px!important}
.via-pn-layer .via-pn-panel .via-pn-row{grid-column:1/-1;gap:8px!important}
.via-pn-layer .via-pn-panel .via-pn-symbol{width:29px!important;height:29px!important;border-radius:8px!important}
.via-pn-layer .via-pn-panel .via-pn-symbol svg{width:17px;height:17px}
.via-pn-layer .via-pn-panel .via-pn-copy strong{display:block;font:650 13px/1.3 system-ui!important}
.via-pn-layer .via-pn-panel .via-pn-copy span{display:block;font:400 11px/1.35 system-ui!important}
.via-pn-layer .via-pn-panel .via-pn-item small{align-self:center;grid-column:1;margin:0 0 0 37px!important;font:400 10px/1.35 system-ui!important;overflow-wrap:anywhere}
.via-pn-layer .via-pn-panel .via-pn-action{grid-column:2;align-self:center;width:auto!important;min-height:36px!important;margin:0!important;padding:4px 6px!important;background:transparent!important;color:var(--pn-accent)!important;font:650 11px/1.25 system-ui!important;border:0!important;box-shadow:none!important}
.via-pn-layer .via-pn-panel .via-pn-history summary{font:600 12px/1.4 system-ui;padding:8px 0;cursor:pointer;color:var(--pn-muted)}
.via-pn-layer .via-pn-panel .via-pn-read{opacity:1;background:transparent}
.via-pn-layer .via-pn-panel .via-pn-empty{font:400 12px/1.4 system-ui;margin:8px 0}
.via-pn-layer .via-pn-toast{padding:10px 12px!important;max-width:340px!important;border-radius:15px!important}
.via-pn-layer .via-pn-toast .via-pn-copy strong{font-size:14px!important}
.via-pn-layer .via-pn-toast .via-pn-copy span{font-size:12px!important}
.via-pn-layer .via-pn-toast .via-pn-action{min-height:38px!important;padding:6px 10px!important}
"""
def notices(assets):
    changed=set()
    home=(assets/'index.html').read_text()
    old='via-passenger-notifications-v31421' if 'via-passenger-notifications-v31421.js' in home else 'via-passenger-notifications-v31417'
    p=assets/(old+'.js');s=p.read_text()
    def replace(a,b):
        nonlocal s
        assert s.count(a)==1,a
        s=s.replace(a,b)
    replace("badge(bell,n,status);badge(nav,n,status);","badge(bell,n,status);const relevant=pending.find(e=>active(e.status));badge(nav,activeCount,relevant?.status);if(nav){nav.classList.toggle('via-pn-unread',!!relevant);nav.setAttribute('aria-label',activeCount?'Reservas: '+activeCount+' activas':'Reservas')}")
    replace("for(const a of [nav,bell])if(a)","for(const a of [active(e.status)?nav:null,bell])if(a)")
    # X on toast marks read, preserving event in history.
    if "match.ackAt=Date.now();save();render()" in s:
        replace("match.ackAt=Date.now();save();render()","match.ackAt=Date.now();match.read=true;save();render()")
    # Mark duplicate or obsolete stored events; do not clear legitimate unread final notices.
    if 'function reconcileUnread()' in s:
        replace("if(duplicate||!model.snap[e.id]||model.snap[e.id].signature!==e.signature)e.read=true;","if(duplicate||!model.snap[e.id]||model.snap[e.id].signature!==e.signature||e.ackAt)e.read=true;")
    replace("wrap.append(el('small','',time.toLocaleString('es-UY',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})))","wrap.append(el('small','',time.toLocaleString('es-UY',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'})+' · '+e.id))")
    start=s.index('function drawPanel(){');end=s.index('function render(){',start)
    s=s[:start]+"""function drawPanel(){panel.replaceChildren();const head=el('div','via-pn-head'),title=el('h2','','Notificaciones'),close=el('button','via-pn-close','×');close.type='button';close.setAttribute('aria-label','Cerrar notificaciones');close.onclick=()=>panel.close();head.append(title,close);panel.append(head);const pending=unread(),history=model.events.filter(e=>e.read);if(pending.length){const all=el('button','via-pn-all','Marcar todas como leídas');all.type='button';all.onclick=()=>{model=read(key);model.events.forEach(e=>e.read=true);save();hideToast();render()};panel.append(all);for(const e of pending)panel.append(card(e,false))}else panel.append(el('p','via-pn-empty','Estás al día. No tenés notificaciones pendientes.'));if(history.length){const details=el('details','via-pn-history');details.append(el('summary','','Historial de avisos ('+history.length+')'));for(const e of history)details.append(card(e,false));panel.append(details)}}
"""+s[end:]
    new='via-passenger-notifications-v31422'
    (assets/(new+'.js')).write_text(s);changed.add(new+'.js')
    (assets/(new+'.css')).write_text((assets/(old+'.css')).read_text()+'\n'+NOTICE_CSS);changed.add(new+'.css')
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;s=p.read_text();h=re.sub(re.escape(old)+r'(\.(?:css|js))(?:\?v=[^"\s<>]+)?',lambda m:new+m[1]+'?v=31422',s)
        if h!=s:p.write_text(h);changed.add(name)
    assert 'index.html' in changed and 'mis-reservas.html' in changed
    return changed
