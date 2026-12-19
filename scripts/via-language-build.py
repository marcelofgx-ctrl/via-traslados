"""Build passenger-only assets from the verified WEB 1.2.2 inventory."""
import json, re
from pathlib import Path

def build(candidate):
    source=Path(__file__).resolve().parents[1]/'web/languages'
    catalog=json.loads((source/'catalog.json').read_text())
    assert len(catalog)>450 and all(len(pair)==2 and all(t.strip() for t in pair) for pair in catalog.values())
    changed=[]
    def write(name,data):
        (candidate/name).write_text(data)
        changed.append(name)
    def replace(text,old,new):
        assert old in text,old
        return text.replace(old,new)
    write('via-language-v123.js',replace((source/'passenger.js').read_text(),'/*CATALOG*/{}',json.dumps(catalog,ensure_ascii=False,separators=(',',':'))))
    write('via-language-v123.css',(source/'passenger.css').read_text())
    pages={n:(candidate/n).read_text() for n in ('index.html','reserva.html','mis-reservas.html','privacidad-seguridad.html')}
    for name in ('via-home-v121','via-install-v122','app','store','via-hour-v3144','via-schedule-v100','via-passenger-notifications-v31423','via-gps-premium','via-mine-v31418','address-autocomplete'):
        src=(candidate/(name+'.js')).read_text()
        out=re.sub(r"(toLocaleDateString|toLocaleString|Intl.DateTimeFormat)\('es-UY'",r'\1(ViaLanguage.locale',src)
        if name=='via-home-v121':
            out=src[:src.index(' const control=document.createElement')]+"""
 const ver=q('#via-visible-web-version');if(ver)ident.append(ver);
 const labels=['Servicio<br>privado','Reserva<br>anticipada','Viajes<br>seguros','Equipaje<br>incluido'];
 all('.highlight span',home).forEach((el,i)=>{if(i<labels.length)el.innerHTML=labels[i]});
})();"""
        if name=='via-install-v122':
            out=replace(out,"const en = home.lang === 'en';",'')
            out=replace(out,"const t = (es, english) => en ? english : es;","const t = es => ViaLanguage.tr(es);")
            out=replace(out,"bubble.lang = en ? 'en' : 'es-UY';","bubble.lang = ViaLanguage.locale;")
            out=replace(out,"home.lang === 'en' ? 'Install' : 'Instalar'","ViaLanguage.tr('Instalar')")
        if name=='app':
            out=re.sub(r"confirm\(('¿Querés [^']+\?')\)",r'confirm(ViaLanguage.tr(\1))',out)
            assert out.count('confirm(ViaLanguage.tr(')==2
            out=replace(out,"heading.textContent='Hola, '","heading.dataset.greeting='1';heading.textContent='Hola, '")
            out=replace(out,'el.textContent.trim().startsWith','ViaLanguage.source(el).trim().startsWith')
            out=replace(out,"localeCompare(b.label,'es')","localeCompare(b.label,ViaLanguage.locale)")
            out=replace(out,'alert(err.message)' ,'alert(ViaLanguage.translate(err.message))')
            out=replace(out,"new Intl.DisplayNames(['es']","new Intl.DisplayNames([ViaLanguage.locale]")
            out=re.sub(r"(window.turnstile.render\('[^']+',\{)",r"\1language:ViaLanguage.code,",out)
            out=replace(out,'const signature=JSON.stringify(b);','const signature=ViaLanguage.code+JSON.stringify(b);')
            out=replace(out,'let rendering=false;async function render()',"""let rendering=false;
 document.addEventListener('via-language',()=>{if(lastRender&&!lastRender.startsWith(ViaLanguage.code))render()});
 async function render()""")
        if name=='store':
            out=replace(out,"'Content-Type':'application/json',...(opts.headers","'Content-Type':'application/json','Accept-Language':ViaLanguage.locale,...(opts.headers")
            out=replace(out,"new Error(data.error||'No se pudo completar la operación')","new Error(ViaLanguage.error(data.error||'No se pudo completar la operación',r.status))")
        if name=='via-hour-v3144':
            out=replace(out,"['L','M','M','J','V','S','D']","({es:'LMMJVSD',en:'MTWTFSS',pt:'STQQSSD'})[ViaLanguage.code]")
        if name=='via-schedule-v100':
            out=replace(out,'label.textContent.trim()','ViaLanguage.source(label).trim()')
            out=replace(out,"window.alert(e.message||'No se pudo consultar la reserva.')","window.alert(ViaLanguage.translate(e.message||'No se pudo consultar la reserva.'))")
        if name=='via-gps-premium':
            out=replace(out,"panel.querySelector('strong')?.textContent?.trim()","ViaLanguage.source(panel.querySelector('strong'))?.trim()")
            out=replace(out,'if(p&&p.textContent!==copy[title])','if(p&&ViaLanguage.source(p)!==copy[title])')
        if name=='via-mine-v31418':
            out=replace(out,'chip.textContent.trim()','ViaLanguage.source(chip).trim()')
        assert out!=src,name
        target='via123-'+name+'.js'
        write(target,out)
        used=False
        for n,html in pages.items():
            pages[n]=re.sub(r'src="(?:\./|/)'+re.escape(name)+r'\.js(?:\?[^"]+)?"','src="./'+target+'"',html)
            used|=pages[n]!=html
        assert used,target
    assets=changed.copy()
    for name,html in pages.items():
        html=html.replace('1.2.2','1.2.3').replace('V1.1.0','V1.2.3').replace('Versión 1.1.0','Versión 1.2.3')
        write(name,replace(html,'</head>','<link rel="stylesheet" href="./via-language-v123.css"><script src="./via-language-v123.js"></script></head>'))
    sw=replace((candidate/'sw.js').read_text(),'via-traslados-v1.2.2-passenger-install','via-traslados-v1.2.3-languages')
    write('sw.js',replace(sw,'const ASSETS=[','const ASSETS=['+','.join(repr('./'+n) for n in assets)+','))
    return changed
