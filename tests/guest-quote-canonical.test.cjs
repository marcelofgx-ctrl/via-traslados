const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm');
const {patchCanonicalStore}=require('../scripts/via-guest-quote-canonical-patch.cjs');
const {patchStore}=require('../scripts/via-guest-quote-store-patch.cjs');
const original=[
 "function getToken(id){return access()[id]||''}",
 "return request('/api/requests/'+encodeURIComponent(id),{headers:{...customerHeader(),...(token?{'X-Booking-Token':token}:{})}});",
 "async function reschedule(id,payload){\n if(isDemo())",
 ...['accept','cancel'].map(verb=>"return request('/api/requests/'+encodeURIComponent(id)+'/"+verb+"',{method:'POST',headers:{...customerHeader(),...(getToken(id)?{'X-Booking-Token':getToken(id)}:{})}});")
].join('\n');
const prior=patchStore(original),fixed=patchCanonicalStore(prior);
const id='VIA-QUOTE-QA',token='gq1.1893456000.'+'a'.repeat(64);
function open(store,path,{hash='#gq='+token,query='?id='+id,session=new Map()}={}){
 const calls=[]; const context={URL,location:{href:'https://viatraslados.com'+path+query+hash},sessionStorage:{setItem:(k,v)=>session.set(k,v),getItem:k=>session.get(k)},history:{state:null,replaceState:(...args)=>calls.push(args)}};
 const result=vm.runInNewContext(store.split('function shareFor')[0]+'\nguestShare',context);
 return {result:result&&{id:result.id,token:result.token},calls,session};
}
test('reproduces original regression on redirected canonical pathname',()=>assert.equal(open(prior,'/reserva').result,null));
for(const path of ['/reserva','/reserva.html']){
 test('consumes capability and clears fragment on '+path,()=>{
  const a=open(fixed,path);assert.deepEqual(a.result,{id,token});
  assert.equal(a.calls[0][2],path+'?id='+id);
  assert.deepEqual(open(fixed,path,{hash:'',session:a.session}).result,{id,token});
 });
}
test('unrelated paths and malformed credentials stay rejected',()=>{
 for(const path of ['/otra/reserva','/reserva.html/','/misviajes'])assert.equal(open(fixed,path).result,null);
 assert.equal(open(fixed,'/reserva',{hash:'#gq=invalid'}).result,null);
 assert.equal(open(fixed,'/reserva',{query:'?id=invalid'}).result,null);
});
