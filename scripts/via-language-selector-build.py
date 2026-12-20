"""Isolated language-selector refresh of the reviewed 1.2.3 web inventory."""
import json
from pathlib import Path

def build(candidate):
    source=Path(__file__).resolve().parents[1]/'web/languages'
    catalog=json.loads((source/'catalog.json').read_text())
    changed=[]
    def write(name,data):
        (candidate/name).write_text(data)
        changed.append(name)
    def replace(text,old,new):
        assert old in text,old
        return text.replace(old,new)
    js=replace((source/'passenger.js').read_text(),'/*CATALOG*/{}',json.dumps(catalog,ensure_ascii=False,separators=(',',':')))
    write('via-language-v124.js',js)
    write('via-language-v124.css',(source/'passenger.css').read_text())
    for n in ('index.html','reserva.html','mis-reservas.html','privacidad-seguridad.html'):
        html=(candidate/n).read_text()
        html=replace(replace(html,'via-language-v123.js','via-language-v124.js'),'via-language-v123.css','via-language-v124.css')
        html=html.replace('1.2.3','1.2.4')
        if n=='index.html': assert '1.2.4' in html
        write(n,html)
    sw=(candidate/'sw.js').read_text()
    sw=replace(sw,'via-traslados-v1.2.3-languages','via-traslados-v1.2.4-language-selector')
    sw=replace(replace(sw,'via-language-v123.js','via-language-v124.js'),'via-language-v123.css','via-language-v124.css')
    write('sw.js',sw)
    return changed
