"""Apply minimal passenger completion-date presentation to verified live app.js."""
import pathlib,re


def read(path):
 return path.read_bytes().decode("utf-8")
def apply(assets):
 root=pathlib.Path(assets)
 p=root/'app.js';s=read(p)
 anchor='function statusHTML(b){'
 assert s.count(anchor)==1
 helper=r'''// A recorded completion is not the scheduled pickup time.
function viaCompletionLabel(b){
 if(b.status!=='completed'||typeof b.completedAt!=='string')return null;
 if(!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(b.completedAt))return null;
 const d=new Date(b.completedAt);if(!Number.isFinite(d.getTime())||d.toISOString()!==b.completedAt.replace(/Z$/,'.000Z'))return null;
 const opts={timeZone:'America/Montevideo'};
 return d.toLocaleDateString('es-UY',{...opts,day:'2-digit',month:'short',year:'numeric'})+' · '+d.toLocaleTimeString('es-UY',{...opts,hour:'2-digit',minute:'2-digit',hour12:false});
}
function viaCompletionFacts(b){
 if(b.status!=='completed')return '';
 const effective=viaCompletionLabel(b);
 return '<div class="via-trip-facts via-completion-facts"><div><small>FINALIZACIÓN REGISTRADA</small><strong>'+esc(effective||'Fecha no disponible')+'</strong></div></div>';
}
'''
 s=s.replace(anchor,helper+anchor,1)
 anchor='<div class="via-trip-facts"><div><small>FECHA Y HORA</small>'
 assert s.count(anchor)==1
 s=s.replace(anchor,"""<div class="via-trip-facts"><div><small>'+(b.status==='completed'?'FECHA PROGRAMADA':'FECHA Y HORA')+'</small>""",1)
 anchor="'<div class=\"status-actions\">'+actions+'</div>'+"
 assert s.count(anchor)==1
 s=s.replace(anchor,"viaCompletionFacts(b)+"+anchor,1)
 anchor="""'<div class="via-booking-card__bottom"><span>'+esc(fmtDate(b.date))+' · '+esc(b.time)+"""
 assert s.count(anchor)==1
 s=s.replace(anchor,"""'<div class="via-booking-card__bottom"><span>'+(b.status==='completed'?'Programado: ':'')+esc(fmtDate(b.date))+' · '+esc(b.time)+""",1)
 anchor="""+'</div></a>';"""
 # Insert only in the actual reservation card, not another card.
 start=s.index(' const item=b=>{',s.index('async function initMine()'))
 end=s.index(' const displayRows=',start)
 section=s[start:end]
 assert section.count(anchor)==1
 section=section.replace(anchor,"""+'</div>'+(b.status==='completed'?'<div class="via-booking-card__bottom"><span>Finalización: '+esc(viaCompletionLabel(b)||'Fecha no disponible')+'</span></div>':'')+'</a>';""",1)
 s=s[:start]+section+s[end:]
 changes={p:s}
 for name in ('reserva.html','mis-reservas.html'):
  p=root/name;h=read(p)
  h,n=re.subn(r'(src=["\']\./app\.js\?v=)[^"\']+',r'\g<1>131-completion',h);assert n==1,name
  changes[p]=h
 p=root/'sw.js';sw=read(p)
 assert len(re.findall(r"const VERSION='[^']+'",sw))==1
 sw,n=re.subn(r"const VERSION='(?!via-traslados-v1\.1\.0-prod-completion-131')[^']+'","const VERSION='via-traslados-v1.1.0-prod-completion-131'",sw,count=1);assert n==1
 changes[p]=sw
 # Validate every anchor before modifying any asset. Keep all other resources byte-for-byte.
 for path,content in changes.items():
  path.write_bytes(content.encode('utf-8'))
if __name__=='__main__':
 import sys
 apply(sys.argv[1])
