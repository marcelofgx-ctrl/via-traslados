from pathlib import Path
import re
CSS="""
body[data-page="booking"] .via-trip-facts .via-schedule-editable{display:grid!important;grid-template-columns:minmax(0,1fr) auto;align-items:center;column-gap:4px;row-gap:2px;padding-right:8px!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable>small{grid-column:1;grid-row:1;margin:0!important;padding:0!important;min-height:0!important;letter-spacing:.04em;line-height:1.25}
body[data-page="booking"] .via-trip-facts .via-schedule-editable>strong{grid-column:1/-1;grid-row:2;margin:0!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit{grid-column:2;grid-row:1;position:static!important;inset:auto!important;transform:none!important;width:auto!important;min-width:0!important;height:auto!important;min-height:32px!important;display:inline-flex!important;gap:3px!important;justify-content:flex-end!important;align-items:center!important;padding:0 2px!important;margin:0!important;background:transparent!important;border:0!important;box-shadow:none!important;white-space:nowrap!important;font:650 11px/1.2 system-ui!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit svg{width:13px!important;height:13px!important;flex:none!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable .via-schedule-edit span{font:inherit!important;color:inherit!important}
.via-trip-facts .via-editor-history{grid-column:1/-1;grid-row:3;display:grid;gap:2px}
.via-editor-history .via-editor-history-label{font:500 10px/1.2 system-ui}
.via-editor-history .via-editor-history-values{font:650 11px/1.4 system-ui}
"""
def apply(assets):
    assets=Path(assets);changed=set()
    js=(assets/'via-schedule-v31423.js').read_text()
    old="button.addEventListener('click',open);"
    assert js.count(old)==1
    js=js.replace(old,"button.append(make('span','via-editor-edit-label','Modificar'));"+old)
    old="if(old?.textContent===text)return;old?.remove();const tag=make('div','via-editor-history',text);"
    assert js.count(old)==1
    js=js.replace(old,"if(old?.dataset.change===text)return;old?.remove();const tag=make('div','via-editor-history');tag.dataset.change=text;tag.append(make('span','via-editor-history-label','Horario modificado'),make('span','via-editor-history-values',text));")
    (assets/'via-schedule-v31424.js').write_text(js);changed.add('via-schedule-v31424.js')
    (assets/'via-schedule-v31424.css').write_text((assets/'via-schedule-v31423.css').read_text()+'\n'+CSS);changed.add('via-schedule-v31424.css')
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;s=p.read_text();h=s
        h=re.sub(r'(href=["\'](?:\./)?mis-reservas\.html)(?:\?v=\d+)?(["\'])',r'\g<1>?v=31424\2',h)
        if name=='reserva.html':
            for ext in ('js','css'):
                h,n=re.subn(r'via-schedule-v31423\.'+ext+r'(?:\?v=[^"\s<>]+)?','via-schedule-v31424.'+ext+'?v=31424',h);assert n==1
            h=h.replace('V31.4.23','V31.4.24')
        if h!=s:p.write_text(h);changed.add(name)
    return changed
