"""Read-only, exact V1.2.0 production snapshot and isolated high-definition home candidate."""
import concurrent.futures, hashlib, json, pathlib, runpy, shutil, sys, urllib.parse
from PIL import Image, ImageEnhance, ImageFilter, ImageOps
m=runpy.run_path('scripts/via-resilience-api-build.py')
P=m['P']; R=m['M']; version=R['version']; WEB=m['WEB']; API=m['API']
active='dd807593-3884-4907-8f0a-8da19fa52afe'
api=version(API)
assert version(WEB)==active,'Production web changed; stop'
inv=json.loads(pathlib.Path(sys.argv[1]).read_text())['after']
assert len(inv)==79
base=pathlib.Path(sys.argv[2]); candidate=pathlib.Path(sys.argv[3])
base.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def get(n):
 b,_=P['get']('https://viatraslados.com/'+urllib.parse.quote(n,safe='/'))
 if n.endswith('.html'):
  b=R['O']['sanitize_html'](b)
  if sha(b)!=inv[n]:
   # The original release gate compared public HTML tokens with the exact immutable candidate.
   # Recover only the hash-matching candidate HTML, and independently prove live token equality.
   preview='https://'+active[:8]+'-via-traslados-web-prod.marcelof-gx.workers.dev'
   ref,_=P['get'](preview+'/'+urllib.parse.quote(n,safe='/'))
   ref=R['O']['sanitize_html'](ref)
   assert sha(ref)==inv[n],f'Immutable candidate HTML hash mismatch {n}'
   assert m['H']['html_tokens'](b)==m['H']['html_tokens'](ref),f'Public HTML content mismatch {n}'
   print('PUBLIC_HTML_TOKENS_VERIFIED',n,flush=True)
   b=ref
 assert sha(b)==inv[n],f'Production source mismatch {n}'
 p=base/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(get,inv))
assert version(WEB)==active and version(API)==api
shutil.copytree(base,candidate)
original=candidate/'via-home-pocitos-v120.jpg'
assert hashlib.sha1(original.read_bytes()).hexdigest()=='a5000e542e3c95e31b8ca328cb76c8763bec6c97'
im=ImageOps.exif_transpose(Image.open(original)).convert('RGB')
assert im.size==(3000,2000),im.size
# Preserve the original capture, full pixel grid, colors and geometry.
# Gentle luminance-only shadow recovery and detail sharpening, no upscaling or generated pixels.
y,cb,cr=im.convert('YCbCr').split()
curve=[round(x+10*(1-x/255)*(x/255)**0.45) for x in range(256)]
y=y.point(curve).filter(ImageFilter.UnsharpMask(radius=1.1,percent=70,threshold=4))
enhanced=Image.merge('YCbCr',(y,cb,cr)).convert('RGB')
out=candidate/'via-home-pocitos-hd-v121.webp'
enhanced.save(out,'WEBP',quality=96,method=6)
assert Image.open(out).size==im.size and out.stat().st_size<2500000
# Preserve the existing exact crop and layout; only change the photograph rendering layer.
css=candidate/'via-home-v120.css'
css.write_text(css.read_text()+"""
/* V1.2.1 visual QA: preserve actual photographic detail. No layout or functional changes. */
body[data-page="passenger"].premium-page:not(.in-booking) .premium-shell{
 background-image:linear-gradient(180deg,rgba(9,35,55,.46) 0%,rgba(12,37,55,.26) 19%,rgba(15,43,54,.07) 36%,rgba(16,48,57,0) 53%,#e7f3f2 76%),url('./via-home-pocitos-hd-v121.webp')!important;
 background-size:100% 100%,auto clamp(390px,64dvh,570px)!important;
 background-position:center,center top!important;
 background-repeat:no-repeat!important;
 image-rendering:auto!important;
}
body[data-page="passenger"].premium-page:not(.in-booking) .reference-home .home-intro h1,
body[data-page="passenger"].premium-page:not(.in-booking) .reference-home .home-intro p{
 text-shadow:0 1px 3px #071d2c,0 2px 7px #071d2c!important;
}
.via120-coverage{ text-shadow:0 1px 3px #061d2c,0 2px 8px #061d2c!important; }
@media(prefers-color-scheme:dark){
 body[data-page="passenger"].premium-page:not(.in-booking) .premium-shell{
  background-image:linear-gradient(180deg,rgba(9,35,55,.52) 0%,rgba(12,37,55,.3) 19%,rgba(15,43,54,.1) 36%,rgba(16,48,57,.06) 53%,#e7f3f2 76%),url('./via-home-pocitos-hd-v121.webp')!important;
 }
}
""")
# Update credit text only in new isolated variant, preserving attribution and license links.
js=candidate/'via-home-v120.js'
s=js.read_text();anchor='Foto: <a href='
assert s.count(anchor)==1
js.write_text(s.replace(anchor,'Foto ajustada: <a href=',1))
after={str(p.relative_to(candidate)):sha(p.read_bytes()) for p in candidate.rglob('*') if p.is_file()}
assert set(after)-set(inv)=={'via-home-pocitos-hd-v121.webp'}
assert {n for n in inv if inv[n]!=after[n]}=={'via-home-v120.css','via-home-v120.js'}
assert version(WEB)==active and version(API)==api
report={'active_web':active,'api':api,'source_pixels':list(im.size),'enhanced_pixels':list(enhanced.size),'source_bytes':original.stat().st_size,'enhanced_bytes':out.stat().st_size,'changed':['via-home-v120.css','via-home-v120.js'],'added':['via-home-pocitos-hd-v121.webp'],'before':inv,'after':after}
pathlib.Path(sys.argv[4]).write_text(json.dumps(report,indent=2))
print('HD_QA_READY',json.dumps({k:v for k,v in report.items() if k not in ('before','after')}),flush=True)
