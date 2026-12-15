import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {createHash} from 'node:crypto';
import {pathToFileURL} from 'node:url';
const path='/api/admin/commercial-contacts';
const db=new DatabaseSync(':memory:');
db.exec(`
 CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT,updated_at INTEGER,updated_by TEXT);
 CREATE TABLE staff_users(id TEXT PRIMARY KEY,email TEXT,display_name TEXT,role TEXT,status TEXT);
 CREATE TABLE staff_contacts(staff_id TEXT PRIMARY KEY,phone TEXT,email_verified_at INTEGER);
 CREATE TABLE staff_sessions(staff_id TEXT,token_hash TEXT,revoked_at INTEGER,expires_at INTEGER);
 CREATE TABLE admin_audit(actor_id TEXT,action TEXT,target TEXT,detail TEXT);
`);
const env={VIA_FOUNDER_EMAIL:'owner@example.invalid',VIA_FOUNDER_PHONE:'+59891000000',DB:{
 prepare(sql){let args=[];return {bind(...a){args=a;return this},first:async()=>db.prepare(sql).get(...args),
   run:async()=>db.prepare(sql).run(...args),all:async()=>({results:db.prepare(sql).all(...args)})}},
 async batch(qs){db.exec('BEGIN');try{for(const q of qs)await q.run();db.exec('COMMIT')}catch(e){db.exec('ROLLBACK');throw e}}
}};
const hash=x=>createHash('sha256').update(x).digest('hex');
const ids={};
for(const role of ['owner','admin','driver','blocked','expired','revoked']){
 const id=ids[role]=crypto.randomUUID();
 db.prepare("INSERT INTO staff_users VALUES(?,?,?,?,?)").run(id,role+'@example.invalid','QA',role==='driver'?'driver':'admin',role==='blocked'?'blocked':'approved');
 db.prepare("INSERT INTO staff_sessions VALUES(?,?,?,unixepoch()+?)").run(id,hash(hash(role)),role==='revoked'?1:null,role==='expired'?-1:900);
 db.prepare("INSERT INTO staff_contacts VALUES(?,?,1)").run(id,role==='owner'?env.VIA_FOUNDER_PHONE:'+59892000000');
}
const svc=process.argv[2]?(await import(pathToFileURL(process.argv[2]))).default:null;
const local=svc?null:(await import('../backend/staff.js')).staffRoutes;
let checks=0;
async function check(who,method,status,phones,expected){
 const req=new Request('https://example.invalid'+path,{headers:{'Content-Type':'application/json',...(who?{Authorization:'Bearer '+hash(who)}:{})},method,body:method==='PATCH'?JSON.stringify({phones}):undefined});
 const r=svc?await svc.fetch(req,env,{waitUntil(){}}):await local(req,env,path,x=>Response.json(x),(error,s)=>Response.json({error},{status:s}));
 assert.equal(r.status,status,who+' '+method+' actual '+r.status+' expected '+status);
 const result=await r.json();
 if(expected)assert.deepEqual(result,{phones:expected});
 if(status!==200)assert(!('phones' in result));
 checks++;
}
const pair=['+59893000000','+59894000000'];
for(const role of ['', 'expired','revoked','blocked','driver']){
 await check(role,'GET',403);
 await check(role,'PATCH',403,pair);
}
await check('admin','GET',200,null,[]);
await check('admin','PATCH',403,pair);
await check('owner','POST',405);
for(const bad of [[],null,['093000000'],['093000000','+59893000000'],['+34612345678',pair[1]],['094****',pair[0]],[[pair[0]],pair[1]]])await check('owner','PATCH',400,bad);
db.exec('UPDATE staff_contacts SET email_verified_at=NULL');
await check('owner','PATCH',403,pair);
db.exec('UPDATE staff_contacts SET email_verified_at=1');
assert.equal(db.prepare('SELECT count(*) n FROM service_settings').get().n,0);
await check('owner','PATCH',200,['093 000 000','59894000000'],pair);
await check('admin','GET',200,null,pair);
await check('owner','PATCH',200,[...pair].reverse(),[...pair].reverse());
await check('owner','GET',200,null,[...pair].reverse());
const log=db.prepare('SELECT * FROM admin_audit').all();
assert.equal(log.length,2);
assert(log.every(x=>x.actor_id===ids.owner&&!JSON.stringify(x).includes('+598')));
db.exec("UPDATE service_settings SET setting_value='broken'");
await check('admin','GET',200,null,[]);
console.log('CONTACTS_OK',checks,'synthetic requests, isolated SQLite');
