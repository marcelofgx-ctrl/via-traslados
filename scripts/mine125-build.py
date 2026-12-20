from pathlib import Path
def build(candidate):
    src=Path(__file__).resolve().parents[1]/'web/mine125'
    changed=[]
    def write(n,data):
        (candidate/n).write_text(data)
        changed.append(n)
    def once(s,a,b):
        assert s.count(a)==1,a
        return s.replace(a,b)
    app=(candidate/'via123-app.js').read_text()
    app=once(app,' const displayRows=()=>{',' const groups125=window.ViaMineGroups(tabs,container,()=>displayRows());\n const displayRows=()=>{')
    app=once(app,"const selected=mineTab==='active'?active:history;","const selected=groups125.order(mineTab==='active'?active:history,mineTab);")
    app=once(app,'const page=selected.slice(0,mineLimit);','const page=groups125.flat()?selected.slice(0,mineLimit):selected;')
    app=once(app,"page.length?page.map(item).join(''):","page.length?groups125.render(page):")
    app=once(app,"'hidden',selected.length<=mineLimit","'hidden',!groups125.flat()||selected.length<=mineLimit")
    for n in ['via125-mine-app.js','via125-cards.js','via125-cards.css']:assert not (candidate/n).exists()
    write('via125-mine-app.js',app)
    write('via125-cards.js',(src/'cards.js').read_text())
    write('via125-cards.css',(src/'cards.css').read_text())
    for name in ['index.html','reserva.html','mis-reservas.html']:
        s=(candidate/name).read_text()
        assert '1.2.4' in s
        if name=='mis-reservas.html':
            s=once(s,'</head>','<link rel="stylesheet" href="./via125-cards.css"></head>')
            s=once(s,'<script src="./via123-app.js"></script>','<script src="./via125-cards.js"></script><script src="./via125-mine-app.js"></script>')
        if name=='index.html':
            s=once(s,'</head>','<style id="via125-home-fit">body.premium-page:not(.in-booking) .reference-home{zoom:var(--home-fit,1)!important}</style></head>')
            s=once(s,'</body>','''<script id="via125-home-fit-script">
(()=>{'use strict';let frame=0;function fit(){frame=0;const main=document.querySelector('.premium-main'),home=document.querySelector('.reference-home'),nav=document.querySelector('.reference-tabs');if(!main||!home||!nav||!document.body.matches('.premium-page:not(.in-booking)'))return;const zoom=parseFloat(getComputedStyle(home).zoom)||1,natural=home.getBoundingClientRect().height/zoom,navHeight=nav.getBoundingClientRect().height;const overflow=natural+navHeight>main.clientHeight+1;document.body.style.setProperty('--home-fit',String(overflow?Math.max(.5,Math.min(1,(main.clientHeight-navHeight-4)/natural)):1))}function schedule(){if(!frame)frame=requestAnimationFrame(fit)}schedule();addEventListener('pageshow',schedule);addEventListener('popstate',schedule);addEventListener('resize',schedule,{passive:true});window.visualViewport?.addEventListener('resize',schedule,{passive:true});new MutationObserver(schedule).observe(document.body,{attributes:true,attributeFilter:['class']});document.fonts?.ready.then(schedule)})();
</script></body>''')
        write(name,s.replace('1.2.4','1.2.5'))
    sw=once((candidate/'sw.js').read_text(),'via-traslados-v1.2.4-language-selector','via-traslados-v1.2.5-reservas')
    write('sw.js',once(sw,'const ASSETS=[',"const ASSETS=['./via125-cards.css','./via125-cards.js','./via125-mine-app.js',"))
    return changed
