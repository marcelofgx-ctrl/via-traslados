import pathlib,re
def apply(assets,root):
 home=(assets/'index.html').read_text()
 f=assets/'mis-reservas.html';mine=f.read_text()
 def one(pattern,txt):
  m=re.search(pattern,txt,re.S|re.I);assert m,pattern
  return m.group(0)
 header=one(r'<header\b[^>]*class="[^"]*premium-header[^"]*"[^>]*>.*?</header>',home)
 header=header.replace('premium-header','vt-mine-header premium-header',1)
 menu=one(r'<nav\b[^>]*id="header-menu"[^>]*>.*?</nav>',home)
 nav=one(r'<nav\b[^>]*class="[^"]*reference-tabs[^"]*"[^>]*>.*?</nav>',home)
 nav=re.sub(r'\sclass="selected"','',nav)
 nav,n=re.subn(r'<a\b([^>]*href="[^"]*mis-reservas\.html"[^>]*)>',r'<a class="selected" aria-current="page"\1>',nav,count=1);assert n==1
 old=one(r'<header\b[^>]*>.*?</header>',mine)
 mine=mine.replace(old,header+menu,1)
 intro=one(r'<span\b[^>]*class="[^"]*section-eyebrow[^"]*"[^>]*>.*?</span>\s*<h1\b[^>]*>.*?</h1>\s*<p\b[^>]*>.*?</p>',mine)
 mine=mine.replace(intro,'<div class="vt-mine-intro"><span class="vt-mine-version">V31.4.18</span><h1>Mis reservas</h1><p>Seguí tus viajes de forma rápida y sencilla.</p></div>',1)
 mine=mine.replace('</main>','</main>'+nav,1)
 mine=mine.replace('Marca provisoria','Vía Traslados',1)
 mine=mine.replace('</head>','<link rel="stylesheet" href="./via-mine-v31418.css"></head>',1)
 # Load before notices so the navigation is present and correctly bound.
 mine=mine.replace('</body>','<script src="./via-mine-v31418.js"></script></body>',1)
 f.write_text(mine)
 for ext in ['js','css']:
  (assets/('via-mine-v31418.'+ext)).write_bytes((root/'scripts'/('via-mine-v31418.'+ext)).read_bytes())
 # Reuse existing city image if the asset inventory contains the original home photo.
 candidates=[x for x in assets.rglob('*') if x.is_file() and x.suffix.lower() in ('.jpg','.jpeg','.webp','.png') and re.search(r'rambla|montevideo|skyline|city|waterfront',x.name,re.I)]
 if candidates:
  rel=candidates[0].relative_to(assets).as_posix()
  css=assets/'via-mine-v31418.css'
  css.write_text(css.read_text()+'\nbody[data-page="mine"]{--vt-city:url("./'+rel+'")}\n')
 assert 'Marca provisoria' not in mine and 'aria-current="page"' in mine
