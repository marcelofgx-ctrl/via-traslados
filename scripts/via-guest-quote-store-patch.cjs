const fs=require('fs'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const hash=x=>crypto.createHash('sha256').update(x).digest('hex');
function one(s,from,to){assert.equal(s.split(from).length,2,'unexpected anchor '+from.slice(0,80));return s.replace(from,()=>to);}
function patchStore(source){
 let s=source;
 s=one(s,"function getToken(id){return access()[id]||''}",`// Separate ephemeral share capability; never replace an existing booking token or account session.
const guestShare=(()=>{try{
 const u=new URL(location.href),id=u.searchParams.get('id');
 if(!/\\/reserva\\.html$/.test(u.pathname)||!/^VIA-[A-Z0-9-]{3,80}$/.test(id||''))return null;
 const fragment=u.hash.match(/^#gq=(gq1\\.\\d{10}\\.[a-f0-9]{64})$/);
 const key='via-guest-quote-share:'+id;
 if(fragment){
  const token=fragment[1];try{sessionStorage.setItem(key,token);}catch{}
  u.hash='';history.replaceState(history.state,'',u.pathname+u.search);
  return {id,token};
 }
 const saved=sessionStorage.getItem(key);
 if(/^gq1\\.\\d{10}\\.[a-f0-9]{64}$/.test(saved||''))return {id,token:saved};
 }catch{}return null;})();
function shareFor(id){return guestShare?.id===id?guestShare.token:''}
function getToken(id){return shareFor(id)||access()[id]||''}
function bookingHeader(id){return shareFor(id)?{}:customerHeader()}`);
 s=one(s,"return request('/api/requests/'+encodeURIComponent(id),{headers:{...customerHeader(),...(token?{'X-Booking-Token':token}:{})}});","return request('/api/requests/'+encodeURIComponent(id),{headers:{...bookingHeader(id),...(token?{'X-Booking-Token':token}:{})}});");
 s=one(s,"async function reschedule(id,payload){\n if(isDemo())","async function reschedule(id,payload){\n if(shareFor(id))throw Error('Para cambiar el horario desde un enlace de invitado, contactá a Vía Traslados.');\n if(isDemo())");
 for(const verb of ['accept','cancel'])s=one(s,"return request('/api/requests/'+encodeURIComponent(id)+'/"+verb+"',{method:'POST',headers:{...customerHeader(),...(getToken(id)?{'X-Booking-Token':getToken(id)}:{})}});","return request('/api/requests/'+encodeURIComponent(id)+'/"+verb+"',{method:'POST',headers:{...bookingHeader(id),...(getToken(id)?{'X-Booking-Token':getToken(id)}:{})}});");
 return s;
}
module.exports={patchStore,hash,one};
if(require.main===module){const [input,output]=process.argv.slice(2);const s=fs.readFileSync(input,'utf8');assert.equal(hash(s),'3ddfb5b868989ff67180353b86f4dd489ead69bfd975a887c2a61fd728e639c0','unexpected active STORE');const a=patchStore(s);fs.writeFileSync(output,a);console.log(hash(a));}
