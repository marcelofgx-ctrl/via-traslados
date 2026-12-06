import test from 'node:test';
import assert from 'node:assert/strict';
import {geoRoutes,geoExpression} from '../backend/traffic-geo.js';
import {trafficRoutes} from '../backend/traffic.js';
const zone='a'.repeat(32),setId='b'.repeat(32),actor={id:'qa-founder'},range={from:'2026-12-05T00:00:00Z',to:'2026-12-06T00:00:00Z'};
const send=x=>new Response(JSON.stringify(x),{status:200}),err=(message,status)=>new Response(JSON.stringify({message}),{status});
const url='https://example.invalid/api/admin/traffic/geo';
function fake(){
 let version=1,patches=[],audits=[],locked=false;
 const rules=[{id:'c'.repeat(32),ref:'via_geo_block_v1',action:'block',enabled:false,expression:geoExpression([])},{id:'d'.repeat(32),ref:'via_geo_challenge_v1',action:'managed_challenge',enabled:false,expression:geoExpression([])},{id:'e'.repeat(32),ref:'unrelated',action:'block',enabled:true,expression:'true'}];
 const db={prepare(sql){return {bind(...args){return {async run(){if(sql.startsWith('INSERT INTO service_settings')){if(locked)return {meta:{changes:0}};locked=true;}if(sql.startsWith('UPDATE service_settings'))locked=false;if(sql.startsWith('INSERT INTO admin_audit'))audits.push(args);return {meta:{changes:1}};}}}}}};
 const env={VIA_GEO_ZONE_ID:zone,VIA_GEO_WAF_TOKEN:'synthetic',VIA_TRAFFIC_ENABLED:'true',DB:db};
 const fetcher=async(u,o)=>{assert.equal(new URL(u).hostname,'api.cloudflare.com');if(o.method==='PATCH'){let id=u.split('/').at(-1);assert.notEqual(id,rules[2].id);let rule=rules.find(x=>x.id===id);Object.assign(rule,JSON.parse(o.body));patches.push(id);version++;}return send({success:true,result:{id:setId,version:String(version),rules}})};
 const call=(method,p)=>geoRoutes(new Request(url,{method,...(p?{body:JSON.stringify(p)}:{})}),env,'/api/admin/traffic/geo',range,send,err,actor,fetcher);
 return {env,fetcher,call,rules,patches,audits};
}
test('unconfigured controls never claim a policy',async()=>{const r=await geoRoutes(new Request(url),{},'/api/admin/traffic/geo',range,send,err,actor);assert.equal((await r.json()).controls.state,'not_configured');});
test('non-founder denied before WAF access',async()=>{const f=fake();const r=await trafficRoutes(new Request(url),f.env,'/api/admin/traffic/geo',send,err,false,{actor,fetcher:()=>{throw Error('must not fetch')}});assert.equal(r.status,403);});
test('country changes are scoped, read back, audited and preserve unrelated rules',async()=>{const f=fake();let result=await f.call('GET');assert.deepEqual((await result.json()).controls.blocked,[]);const change=(action,revision,country='RU')=>f.call('PATCH',{country,action,revision,confirm:true});
 assert.equal((await change('block','1','UY')).status,400);assert.equal((await change('block','1','RU"')).status,400);
 result=await change('block','1');assert.equal(result.status,200);let c=(await result.json()).controls;assert.deepEqual(c.blocked,['RU']);assert.equal(f.audits.length,1);
 assert.equal((await change('allow','1')).status,409);
 result=await change('challenge',c.revision);assert.equal(result.status,200);c=(await result.json()).controls;assert.deepEqual(c.challenged,['RU']);assert.deepEqual(c.blocked,[]);assert.deepEqual(f.patches.slice(-2),[f.rules[1].id,f.rules[0].id]);
 result=await change('allow',c.revision);assert.equal(result.status,200);assert.deepEqual((await result.json()).controls.challenged,[]);assert.equal(f.rules[2].expression,'true');
});
test('unexpected rule shape prevents write',async()=>{const f=fake();f.rules[0].expression='true';const r=await f.call('PATCH',{country:'RU',action:'block',revision:'1',confirm:true});assert.equal(r.status,503);assert.equal(f.patches.length,0);});
