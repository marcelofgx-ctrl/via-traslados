"""WEB 1.2.8: card-only CSS and localized luggage label; no changes to passenger navigation or data."""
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
        assert '1.2.7' in s
        if name=='index.html':assert 'via125-home-fit-script' in s
        write(name,s.replace('1.2.7','1.2.8'))
    n='via125-cards.css'
    s=(candidate/n).read_text()
    assert s==(root/'web/mine125/cards.css').read_text()+(root/'web/mine127/compact.css').read_text()
    write(n,s+(root/'web/mine128/card-reference.css').read_text())
    n='via125-cards.js'
    s=(candidate/n).read_text()
    assert s==(root/'web/mine125/cards.js').read_text()
    write(n,once(s,"icon('bag')+Number(r.bags):''","icon('bag')+Number(r.bags)+' '+tr('val.',Number(r.bags)===1?'bag':'bags','mal.'):''"))
    sw=once((candidate/'sw.js').read_text(),'via-traslados-v1.2.7-compact-reservas','via-traslados-v1.2.8-card-reference')
    write('sw.js',sw)
    return changed
