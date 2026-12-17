import test from 'node:test';
import assert from 'node:assert/strict';
import {REGISTERED,GUEST_UY,effectiveMode,guestEligible,readAccess,adminAccess,publicAccess} from '../backend/passenger-access.js';
const send=(data,status=200)=>({data,status}),err=(error,status)=>({error,status});
const founder={id:'founder-test',role:'admin'};
function fixture(initial){
 let stored=initial;const writes=[];
 return {writes,DB:{prepare(sql){return {bind(...args){return {args,sql,async first(){return stored===undefined?null:{setting_value:stored};}};}}},async batch(qs){writes.push(...qs);stored=qs[0].args[1];}}};
}
const request=(mode)=>new Request('https://example.test/api/admin/passenger-access',{method:'PATCH',body:JSON.stringify({mode})});
test('default and corrupt configuration fail closed',async()=>{
 for(const value of [undefined,'bad','"unknown"','null','{}'])assert.deepEqual(await readAccess(fixture(value),true),{mode:REGISTERED,guestReady:value==='bad'?false:true});
 assert.deepEqual(await readAccess({DB:{prepare(){throw Error('offline');}}},true),{mode:REGISTERED,guestReady:false});
 assert.equal(effectiveMode(GUEST_UY),REGISTERED);
});
test('only explicit ready and trusted UY connection allows guest',()=>{
 assert.equal(guestEligible({cf:{country:'UY'}},GUEST_UY,true),true);
 for(const req of [{cf:{country:'AR'}},{},{headers:new Headers({'CF-IPCountry':'UY'})},{cf:{country:'XX'}}])assert.equal(guestEligible(req,GUEST_UY,true),false);
 assert.equal(guestEligible({cf:{country:'UY'}},REGISTERED,true),false);
 assert.equal(guestEligible({cf:{country:'UY'}},GUEST_UY),false);
});
test('only authenticated founder can write; not ready rejects guest',async()=>{
 const e=fixture();for(const a of [null,{id:'x',role:'driver'},{id:'x',role:'admin',master:true}])assert.equal((await adminAccess(request(GUEST_UY),e,send,err,a,true,true)).status,403);
 assert.equal((await adminAccess(request(GUEST_UY),e,send,err,founder,false,true)).status,403);
 assert.equal((await adminAccess(request(GUEST_UY),e,send,err,founder,true)).status,409);
 assert.equal((await adminAccess(request('guest_global'),e,send,err,founder,true,true)).status,400);
 assert.equal(e.writes.length,0);
});
test('ready founder can activate and immediately restore secure mode with audit',async()=>{
 const e=fixture();assert.equal((await adminAccess(request(GUEST_UY),e,send,err,founder,true,true)).data.mode,GUEST_UY);
 assert.equal(e.writes.length,2);
 assert.equal((await publicAccess({cf:{country:'UY'}},e,send,true)).data.guestAllowed,true);
 assert.equal((await publicAccess({cf:{country:'BR'}},e,send,true)).data.guestAllowed,false);
 assert.equal((await adminAccess(request(REGISTERED),e,send,err,founder,true,true)).data.mode,REGISTERED);
 assert.equal((await publicAccess({cf:{country:'UY'}},e,send,true)).data.guestAllowed,false);
 assert.equal(e.writes.length,4);
});
