"""Apply the exact Copilot navigation patch verified in run 50687338044 to production 1.2.5 assets; bump only HTML metadata and cache."""
def build(candidate):
    changed=[]
    def write(n,data):
        (candidate/n).write_text(data)
        changed.append(n)
    def once(s,a,b):
        assert s.count(a)==1,a
        return s.replace(a,b)
    for name in ['index.html','reserva.html','mis-reservas.html']:
        s=(candidate/name).read_text()
        assert '1.2.5' in s
        if name=='index.html':
            s=once(s,'</head>','<style id="via125-home-fit">body.premium-page:not(.in-booking) .reference-home{zoom:var(--home-fit,1)!important}</style></head>')
            s=once(s,'</body>','''<script id="via125-home-fit-script">
(()=>{'use strict';let frame=0;function fit(){frame=0;const main=document.querySelector('.premium-main'),home=document.querySelector('.reference-home'),nav=document.querySelector('.reference-tabs');if(!main||!home||!nav||!document.body.matches('.premium-page:not(.in-booking)'))return;const zoom=parseFloat(getComputedStyle(home).zoom)||1,natural=home.getBoundingClientRect().height/zoom,navHeight=nav.getBoundingClientRect().height;const overflow=natural+navHeight>main.clientHeight+1;document.body.style.setProperty('--home-fit',String(overflow?Math.max(.5,Math.min(1,(main.clientHeight-navHeight-4)/natural)):1))}function schedule(){if(!frame)frame=requestAnimationFrame(fit)}schedule();addEventListener('pageshow',schedule);addEventListener('popstate',schedule);addEventListener('resize',schedule,{passive:true});window.visualViewport?.addEventListener('resize',schedule,{passive:true});new MutationObserver(schedule).observe(document.body,{attributes:true,attributeFilter:['class']});document.fonts?.ready.then(schedule)})();
</script></body>''')
        write(name,s.replace('1.2.5','1.2.6'))
    sw=once((candidate/'sw.js').read_text(),'via-traslados-v1.2.5-reservas','via-traslados-v1.2.6-navigation')
    write('sw.js',sw)
    return changed
