import test from 'node:test';import assert from 'node:assert/strict';
import {preservePublicPages} from '../backend/traffic-page-preserve.mjs';
import {classifyTraffic} from '../backend/traffic-capture.js';
test('canonical public pages preserve static asset response and do not invoke legacy transformations',async()=>{
 let legacy=0;const base={async fetch(){legacy++;return new Response('legacy')}};
 const app=preservePublicPages(base), env={ASSETS:{fetch:async req=>new Response('original:'+new URL(req.url).pathname,{headers:{'Content-Type':'text/html'}})},VIA_TRAFFIC_CAPTURE:'false'};
 for(const path of ['/','/index.html','/mis-reservas','/mis-reservas.html','/reserva','/reserva.html']){
  const req=new Request('https://viatraslados.com'+path,{headers:{'CF-Connecting-IP':'192.0.2.15'}});
  const res=await app.fetch(req,env,{});assert.equal(await res.text(),'original:'+path);
  const e=classifyTraffic(req,res,'web');assert.equal(e.kind,'page');assert.equal(e.route,path.includes('mis-reservas')?'mis_reservas':path.includes('reserva')?'reserva':'inicio');
 }
 assert.equal(legacy,0);assert.equal(await (await app.fetch(new Request('https://viatraslados.com/api/health'),env,{})).text(),'legacy');assert.equal(legacy,1);
});
test('preserves redirect and does not record disabled capture',async()=>{
 let calls=0;
 const app=preservePublicPages({fetch:()=>{throw Error('unexpected legacy')}});
 const res=await app.fetch(new Request('https://viatraslados.com/reserva.html'),{VIA_TRAFFIC_CAPTURE:'false',ASSETS:{fetch:async()=>new Response(null,{status:307,headers:{Location:'/reserva'}})}},{waitUntil(){calls++}});
 assert.equal(res.status,307);assert.equal(res.headers.get('Location'),'/reserva');assert.equal(calls,0);
});
