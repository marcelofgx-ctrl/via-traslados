"""WEB 1.2.7: compact booking design only; preserve the approved navigation patch and every unrelated asset."""
from pathlib import Path
def build(candidate):
    root=Path(__file__).resolve().parents[1]
    changed=[]
    def write(n,data):
        (candidate/n).write_text(data)
        changed.append(n)
    def once(s,a,b):
        assert s.count(a)==1,a
        return s.replace(a,b)
    for name in ['index.html','reserva.html','mis-reservas.html']:
        s=(candidate/name).read_text()
        assert '1.2.6' in s
        if name=='index.html':assert 'via125-home-fit-script' in s
        if name=='mis-reservas.html':
            s=once(s,'Seguí tus viajes de forma rápida y sencilla.','Seguí tus viajes')
        write(name,s.replace('1.2.6','1.2.7'))
    n='via-language-v124.js'
    s=(candidate/n).read_text()
    key='"Seguí tus viajes de forma rápida y sencilla.":'
    s=once(s,key,'"Seguí tus viajes":["Track your rides","Acompanhe suas viagens"],'+key)
    write(n,s)
    n='via125-cards.css'
    assert (candidate/n).read_text()==(root/'web/mine125/cards.css').read_text()
    write(n,(candidate/n).read_text()+(root/'web/mine127/compact.css').read_text())
    sw=once((candidate/'sw.js').read_text(),'via-traslados-v1.2.6-navigation','via-traslados-v1.2.7-compact-reservas')
    write('sw.js',sw)
    return changed
