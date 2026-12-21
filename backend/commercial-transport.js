const enc=new TextEncoder();
const EMAIL='via.traslados.uy@gmail.com';
const TOKEN='https://oauth2.googleapis.com/token';
const USERINFO='https://openidconnect.googleapis.com/v1/userinfo';
const SEND='https://gmail.googleapis.com/gmail/v1/users/me/messages/send';
const DRAFT='https://gmail.googleapis.com/gmail/v1/users/me/drafts';
const EOL='\r\n';
function base64(bytes){
 let s='';for(let i=0;i<bytes.length;i+=16384)s+=String.fromCharCode(...bytes.subarray(i,i+16384));
 return btoa(s);
}
const b64text=s=>base64(enc.encode(s));
const fold=s=>s.match(/.{1,76}/g)?.join(EOL)||'';
const encodedWord=s=>{
 const chunks=[];let c='';
 for(const char of s){if(enc.encode(c+char).length>42){chunks.push(c);c='';}c+=char;}
 if(c)chunks.push(c);
 return chunks.map(x=>'=?UTF-8?B?'+b64text(x)+'?=').join(EOL+' ');
};
function boundary(){return 'via_'+crypto.randomUUID().replaceAll('-','');}
function validAddress(s){return typeof s==='string'&&s.length<=254&&/^[a-z0-9.!#$%&'*+/=?^_{|}~-]+@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+$/i.test(s)&&!s.includes('..')&&!s.startsWith('.')&&!s.includes('.@');}
function validateAsset(a){
 if(!a||!['image/jpeg','image/png','application/pdf'].includes(a.mime)||typeof a.filename!=='string'||!/^[A-Za-z0-9_.-]{1,80}$/.test(a.filename)||typeof a.data!=='string'||a.data.length<4||a.data.length>(a.mime==='application/pdf'?5200000:3000000)||a.data.length%4!==0||!/^[A-Za-z0-9+/]+={0,2}$/.test(a.data))throw Error('Invalid commercial asset');
 if(a.cid!==undefined&&(!/^[A-Za-z0-9_.-]{1,60}$/.test(a.cid)||!a.mime.startsWith('image/')))throw Error('Invalid CID');
}
const part=(mime,value)=>['Content-Type: '+mime+'; charset=UTF-8','Content-Transfer-Encoding: base64','',fold(b64text(value))].join(EOL);
const assetPart=a=>['Content-Type: '+a.mime+'; name="'+a.filename+'"','Content-Transfer-Encoding: base64','Content-Disposition: '+(a.cid?'inline':'attachment')+'; filename="'+a.filename+'"',...(a.cid?['Content-ID: <'+a.cid+'>']:[]),'',fold(a.data)].join(EOL);
export function buildCommercialMime({email,subject,text,html,assets=[]}){
 if(!validAddress(email)||typeof subject!=='string'||!subject||subject.length>240||/[\x00-\x1f\x7f]/.test(subject)||typeof text!=='string'||text.length>20000||typeof html!=='string'||html.length>500000||!Array.isArray(assets)||assets.length>10)throw Error('Invalid commercial message');
 assets.forEach(validateAsset);
 if(assets.reduce((n,a)=>n+a.data.length,0)>8000000)throw Error('Commercial assets too large');
 const inline=assets.filter(a=>a.cid),attached=assets.filter(a=>!a.cid);
 const ids=new Set(inline.map(a=>a.cid));
 if(ids.size!==inline.length)throw Error('Duplicate CID');
 for(const id of html.matchAll(/cid:([A-Za-z0-9_.-]+)/g))if(!ids.has(id[1]))throw Error('Missing inline asset');
 if(/<img\b[^>]*\bsrc\s*=\s*["'](?:https?:|data:)/i.test(html))throw Error('Use verified inline CID images');
 const mix=boundary(),rel=boundary(),alt=boundary();
 const raw=[
   'From: '+encodedWord('Equipo de Vía Traslados')+' <'+EMAIL+'>','To: '+email,
   'Subject: '+encodedWord(subject),'Date: '+new Date().toUTCString().replace('GMT','+0000'),'Message-ID: <'+crypto.randomUUID()+'@gmail.com>','Reply-To: '+EMAIL,'MIME-Version: 1.0',
   'Content-Type: multipart/mixed; boundary="'+mix+'"','',
   '--'+mix,'Content-Type: multipart/related; type="multipart/alternative"; boundary="'+rel+'"','',
   '--'+rel,'Content-Type: multipart/alternative; boundary="'+alt+'"','',
   '--'+alt,part('text/plain',text),'--'+alt,part('text/html',html),'--'+alt+'--',
   ...inline.flatMap(a=>['--'+rel,assetPart(a)]),'--'+rel+'--',
   ...attached.flatMap(a=>['--'+mix,assetPart(a)]),'--'+mix+'--',''
 ].join(EOL);
 return base64(enc.encode(raw)).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');
}
export class CommercialAuthorizationRequired extends Error {}
async function commercialIdentity(env,refreshToken,fetcher){
 if(env.GMAIL_SENDER_EMAIL!==EMAIL||!refreshToken)throw Error('Gmail not configured');
 const tok=await fetcher(TOKEN,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({client_id:env.GMAIL_CLIENT_ID,client_secret:env.GMAIL_CLIENT_SECRET,refresh_token:refreshToken,grant_type:'refresh_token'}).toString(),redirect:'manual'});
 if(!tok.ok){
   const reason=await tok.json().catch(()=>({}));
   if((tok.status===400||tok.status===401)&&reason?.error==='invalid_grant')throw new CommercialAuthorizationRequired('Gmail reauthorization required');
   throw Error('Gmail token unavailable');
 }
 const token=await tok.json();if(typeof token.access_token!=='string'||!token.access_token)throw Error('Gmail token unavailable');
 if(typeof token.scope==='string'&&!token.scope.split(/\s+/).some(s=>['https://www.googleapis.com/auth/gmail.send','https://www.googleapis.com/auth/gmail.compose','https://www.googleapis.com/auth/gmail.modify','https://mail.google.com/'].includes(s)))throw new CommercialAuthorizationRequired('Gmail reauthorization required');
 const user=await fetcher(USERINFO,{headers:{Authorization:'Bearer '+token.access_token},redirect:'manual'});
 if(!user.ok)throw Error('Could not validate sender');
 const u=await user.json();if(u.email!==EMAIL||u.email_verified!==true)throw Error('Sender mismatch');
 return token;
}
// A founder may check identity and reported scope without preparing or submitting a message.
export async function checkCommercialPermission(env,refreshToken,fetcher=fetch){
 try{
   const token=await commercialIdentity(env,refreshToken,fetcher);
   return token.scope?'verified':'identity_only';
 }catch(e){return e instanceof CommercialAuthorizationRequired?'reconnect':'unavailable';}
}
async function commercialTransport(env,refreshToken,raw,fetcher,asDraft){
 // The caller must authorize one explicit reviewed proposal. No retry after an
 // ambiguous submission; reconciliation must be manual, avoiding duplicates.
 if(env.GMAIL_SENDER_EMAIL!==EMAIL||typeof refreshToken!=='string'||!refreshToken||typeof raw!=='string'||!raw||!/^[A-Za-z0-9_-]+$/.test(raw))throw Error('Gmail not configured');
 const token=await commercialIdentity(env,refreshToken,fetcher);
 const sent=await fetcher(asDraft?DRAFT:SEND,{method:'POST',headers:{Authorization:'Bearer '+token.access_token,'Content-Type':'application/json'},body:JSON.stringify(asDraft?{message:{raw}}:{raw}),redirect:'manual'});
 if(!sent.ok)throw Error(asDraft?'Gmail did not confirm draft creation; do not retry automatically':'Gmail did not confirm submission; do not retry automatically');
 const result=await sent.json();if(typeof result?.id!=='string'||!result.id.trim())throw Error('Gmail result unconfirmed');
 return {id:result.id};
}

export async function sendCommercialViaGmail(env,refreshToken,raw,fetcher=fetch){return commercialTransport(env,refreshToken,raw,fetcher,false);}
export async function createCommercialDraft(env,refreshToken,raw,fetcher=fetch){return commercialTransport(env,refreshToken,raw,fetcher,true);}
