from pathlib import Path
import re
CSS_NAV="""
.reference-tabs a{position:relative!important}
.reference-tabs a>.via-pn-badge{top:3px!important;right:auto!important;left:calc(50% + 7px)!important;transform:none!important}
.via-pn-layer .via-pn-panel{width:min(340px,calc(100vw - 32px))!important;max-height:min(46dvh,380px)!important;padding:8px 10px!important;border-radius:15px!important}
.via-pn-layer .via-pn-panel .via-pn-item{padding:6px 8px!important;margin-bottom:4px!important}
.via-pn-layer .via-pn-panel .via-pn-action{min-height:32px!important}
"""
CSS_EDIT="""
body[data-page="booking"] .via-trip-facts .via-schedule-editable{position:relative!important;padding-right:39px!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable>small{min-height:0!important;height:auto!important;padding:0!important;margin-bottom:4px!important}
body[data-page="booking"] .via-trip-facts .via-schedule-editable>strong{display:block!important;margin:0!important}
body[data-page="booking"] .via-trip-facts .via-schedule-edit{top:50%!important;right:3px!important;transform:translateY(-50%)!important;width:36px!important;height:36px!important;min-width:36px!important;min-height:36px!important;background:transparent!important;border:0!important;box-shadow:none!important;border-radius:8px!important}
body[data-page="booking"] .via-trip-facts .via-schedule-edit svg{width:16px!important;height:16px!important}
body[data-page="booking"] .via-trip-facts .via-editor-changed.via-schedule-editable .via-schedule-edit{top:5px!important;transform:none!important}
body[data-page="booking"] .via-trip-facts .via-editor-changed.via-schedule-editable{padding-right:39px!important}
"""
def apply(assets):
    assets=Path(assets);changed=set()
    renames={}
    for old,new,extra in [
        ('via-passenger-notifications-v31422.css','via-passenger-notifications-v31423.css',CSS_NAV),
        ('via-schedule-v31422.css','via-schedule-v31423.css',CSS_EDIT),
        ('via-passenger-notifications-v31422.js','via-passenger-notifications-v31423.js',''),
        ('via-schedule-v31422.js','via-schedule-v31423.js','')]:
        s=(assets/old).read_text()
        (assets/new).write_text(s+'\n'+extra);changed.add(new);renames[old]=new
    for name in ('index.html','mis-reservas.html','reserva.html'):
        p=assets/name;s=p.read_text();h=s
        for old,new in renames.items():
            h=re.sub(re.escape(old)+r'(?:\?v=[^"\s<>]+)?',new+'?v=31423',h)
        # Versioned links avoid navigating from the new home to old cached list HTML.
        h=re.sub(r'(href=["\'](?:\./)?mis-reservas\.html)(?:\?v=\d+)?(["\'])',r'\g<1>?v=31423\2',h)
        if name=='reserva.html' and 'via-tracking-visible-version' not in h:
            assert h.count('</body>')==1
            h=h.replace('</body>','<div id="via-tracking-visible-version" style="text-align:center;font:500 10px/1.4 system-ui;opacity:.65;padding:6px">V31.4.23</div></body>')
        if h!=s:p.write_text(h);changed.add(name)
        assert 'via-passenger-notifications-v31423.js' in h or name=='reserva.html',name
        if name=='reserva.html':assert 'via-schedule-v31423.js' in h
    return changed
