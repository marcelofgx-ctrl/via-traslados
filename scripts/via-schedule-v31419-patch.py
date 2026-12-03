import pathlib,re
def apply(assets,root):
 store=assets/'store.js';s=store.read_text()
 assert s.count('async function accept(id){')==1 and s.count('accept,cancel,resume,customer')==1
 s=s.replace('async function accept(id){',"""async function reschedule(id,payload){
 if(isDemo())throw Error('La edición está disponible en producción.');
 const token=getToken(id),user=customer();
 if(!token&&!user)throw Error('Esta reserva no está disponible en este dispositivo');
 return request('/api/requests/'+encodeURIComponent(id)+'/schedule',{method:'PATCH',headers:{...customerHeader(),...(token?{'X-Booking-Token':token}:{})},body:JSON.stringify(payload)});
}
async function accept(id){""").replace('accept,cancel,resume,customer','accept,cancel,reschedule,resume,customer')
 store.write_text(s)
 p=assets/'reserva.html';h=p.read_text()
 h,n=re.subn(r'(<script\\s+src="(?:\\./)?store\\.js)(?:\\?[^"]*)?(")',r'\\1?v=31419\\2',h,count=1);assert n==1
 h,n=re.subn(r'(<script\\s+src="(?:\\./)?app\\.js(?:\\?[^"]*)?">)',r'<script src="./via-schedule-v31419.js?v=31419"></script>\\1',h,count=1);assert n==1
 assert h.count('</head>')==1
 h=h.replace('</head>','<link rel="stylesheet" href="./via-schedule-v31419.css?v=31419"></head>')
 p.write_text(h)
 for n in ('via-schedule-v31419.js','via-schedule-v31419.css'):(assets/n).write_bytes((root/'scripts'/n).read_bytes())
