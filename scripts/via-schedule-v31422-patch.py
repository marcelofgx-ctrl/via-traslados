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
    return changed
