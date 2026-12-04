from pathlib import Path
import re
CSS="""
body[data-page="booking"] .via-trip-facts .via-schedule-editable{grid-template-columns:minmax(0,1fr) auto;column-gap:4px;row-gap:3px;align-content:start!important;padding-right:8px!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable>small{font-size:10px!important;letter-spacing:.02em!important;line-height:1.2!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit{box-sizing:border-box!important;opacity:1!important;min-height:30px!important;padding:4px 7px!important;gap:4px!important;border:1px solid #abc9dc!important;background:#e7f1f8!important;color:#244f6a!important;border-radius:9px!important;font:650 12px/1.2 system-ui!important;white-space:nowrap!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit svg{width:15px!important;height:15px!important;stroke:currentColor!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit:active{background:#d6e7f3!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit:focus-visible{outline:2px solid #28649a!important;outline-offset:2px}
.via-editor-history .via-editor-history-label{font-weight:600}
@media(prefers-color-scheme:dark){body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit{background:#293f4d!important;border-color:#53768b!important;color:#c2e0f3!important}body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit:active{background:#365367!important}}
@media(max-width:380px){body[data-page="booking"] .via-trip-facts .via-schedule-editable>small{font-size:9px!important;letter-spacing:0!important}body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit{font-size:11px!important;padding-inline:5px!important}}
"""
def apply(assets):
    assets=Path(assets);changed=set()
    js=(assets/'via-schedule-v31424.js').read_text()
    old='<path d="m15 5 4 4M4 20l4.5-1 12-12a2.8 2.8 0 0 0-4-4l-12 12L4 20Z"/>'
    new='<path d="M8 2v4M16 2v4M3 10h18M11 22H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v5"/><circle cx="17" cy="17" r="5"/><path d="M17 14v3l2 1"/>'
    assert js.count(old)==1
    js=js.replace(old,new)
    (assets/'via-schedule-v100.js').write_text(js);changed.add('via-schedule-v100.js')
    (assets/'via-schedule-v100.css').write_text((assets/'via-schedule-v31424.css').read_text()+'\n'+CSS);changed.add('via-schedule-v100.css')
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;s=p.read_text();h=s.replace('V31.4.24','V1.0.0').replace('Versión 31.4.24','Versión 1.0.0')
        h=re.sub(r'(href=["\'](?:\./)?mis-reservas\.html)(?:\?v=\d+)?(["\'])',r'\g<1>?v=100\2',h)
        if name=='reserva.html':
            for ext in ('js','css'):
                h,n=re.subn(r'via-schedule-v31424\.'+ext+r'(?:\?v=[^"\s<>]+)?','via-schedule-v100.'+ext+'?v=100',h);assert n==1
        if h!=s:p.write_text(h);changed.add(name)
    return changed
