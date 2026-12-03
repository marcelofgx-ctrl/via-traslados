import test from 'node:test';
import assert from 'node:assert/strict';
import {protectWebSwitch} from '../backend/founder-web-switch.js';
const req=(method='PATCH',path='/api/admin/settings',auth=true)=>new Request('https://example.test'+path,{method,headers:auth?{Authorization:'Bearer '+'a'.repeat(64)}:{}});
const base={id:'founder-test',role:'admin',status:'approved',email:'founder@example.test'};
function env(actor=base,contact={phone:'+59899123456',email_verified_at:1}){
 return {VIA_FOUNDER_EMAIL:'founder@example.test',VIA_FOUNDER_PHONE:'+59899123456',DB:{prepare(sql){return {bind(){return this},async first(){if(sql.includes('staff_sessions'))return actor;if(sql.includes('staff_contacts'))return contact;throw Error('Unexpected query')}}}}}
}
const delegate=()=>new Response('delegated',{status:200});
test('only verified founder may switch public web',async()=>{
 assert.equal((await protectWebSwitch(req(),env(),delegate)).status,200);
 assert.equal((await protectWebSwitch(req(),env({...base,email:'other@example.test'}),delegate)).status,403);
 assert.equal((await protectWebSwitch(req(),env({...base,role:'driver'}),delegate)).status,403);
 assert.equal((await protectWebSwitch(req(),env({...base,status:'suspended'}),delegate)).status,403);
 assert.equal((await protectWebSwitch(req(),env(base,{phone:'+59899123456',email_verified_at:0}),delegate)).status,403);
 assert.equal((await protectWebSwitch(req('PATCH','/api/admin/settings',false),env(),delegate)).status,403);
 assert.equal((await protectWebSwitch(req(),env(base,{phone:'+59899999999',email_verified_at:1}),delegate)).status,403);
});
test('other operational routes and settings reads unchanged',async()=>{
 assert.equal((await protectWebSwitch(req('GET'),env(null),delegate)).status,200);
 assert.equal((await protectWebSwitch(req('PATCH','/api/admin/requests/123'),env(null),delegate)).status,200);
});
