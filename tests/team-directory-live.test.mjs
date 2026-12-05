import test from 'node:test';
import assert from 'node:assert/strict';
import {wrapTeamDirectory} from '../backend/team-directory-live-adapter.mjs';
const url='https://qa.invalid/api/admin/team-directory',token='a'.repeat(64);
test('directory adapter denies unapproved roles, anonymous calls and mutations; preserves unrelated routes',async()=>{
 let reads=0;let role='admin',status='approved';
 const base={async fetch(req){if(new URL(req.url).pathname==='/api/staff/me')return Response.json({user:{id:'qa-actor',role,status}});return new Response('unchanged');}};
 const env={DB:{prepare(sql){reads++;return {bind(){return this},async first(){return {role,status}},async all(){return {results:[{display_name:'QA 1',phone:'+59899123456'},{display_name:'QA 2',phone:'+59899123457'}]}}};}}};
 const worker=wrapTeamDirectory(base);const req=(method='GET',auth=true)=>new Request(url,{method,headers:auth?{Authorization:'Bearer '+token}:{}});
 assert.equal((await worker.fetch(req('GET',false),env)).status,403);assert.equal(reads,0);
 assert.equal((await worker.fetch(req('PATCH'),env)).status,405);assert.equal(reads,0);
 role='driver';assert.equal((await worker.fetch(req(),env)).status,403);assert.equal(reads,0);
 role='admin';status='blocked';assert.equal((await worker.fetch(req(),env)).status,403);assert.equal(reads,0);
 status='approved';const result=await worker.fetch(req(),env);assert.equal(result.status,200);assert.deepEqual(await result.json(),{admins:[{name:'QA 1',phone:'+5989912****',role:'admin'},{name:'QA 2',phone:'+5989912****',role:'admin'}]});
 assert.equal(await (await worker.fetch(new Request('https://qa.invalid/api/health'),env)).text(),'unchanged');
});
