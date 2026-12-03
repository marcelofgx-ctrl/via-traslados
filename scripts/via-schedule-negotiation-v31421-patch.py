from pathlib import Path
import re
def apply(assets,root):
    assets=Path(assets);root=Path(root)
    p=assets/'store.js';js=p.read_text()
    assert js.count('async function reschedule(id,payload){')==1 and js.count('accept,cancel,reschedule,resume,customer')==1
    js=js.replace('async function reschedule(id,payload){',"""async function scheduleChange(id,payload){
 if(isDemo())throw Error('No disponible en la demostración.');
 const token=getToken(id),user=customer();
 if(!token&&!user)throw Error('Esta reserva no está disponible en este dispositivo');
 const options={method:payload?'POST':'GET',headers:{...customerHeader(),...(token?{'X-Booking-Token':token}:{})}};
 if(payload)options.body=JSON.stringify(payload);
 return request('/api/requests/'+encodeURIComponent(id)+'/schedule-change',options);
}
async function reschedule(id,payload){""").replace('accept,cancel,reschedule,resume,customer','accept,cancel,reschedule,scheduleChange,resume,customer')
    p.write_text(js)
    p=assets/'reserva.html';h=p.read_text()
    h,n=re.subn(r'(store\.js)\?v=[^"\s<>]+',r'\1?v=31421',h,count=1);assert n==1
    h,n=re.subn(r'(<script\s+src="(?:\./)?app\.js(?:\?[^"]*)?">)',r'<script src="./via-schedule-negotiation-v31421.js?v=31421"></script>\1',h,count=1);assert n==1
    assert h.count('</head>')==1
    p.write_text(h.replace('</head>','<link rel="stylesheet" href="./via-schedule-negotiation-v31421.css?v=31421"></head>'))
    for name in ('via-schedule-negotiation-v31421.js','via-schedule-negotiation-v31421.css'):
        (assets/name).write_bytes((root/'scripts'/name).read_bytes())
