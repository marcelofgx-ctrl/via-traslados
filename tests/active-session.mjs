import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import assert from 'node:assert/strict';
import {issueActiveAccess} from '../backend/active-session.mjs';
const worker=(await import(pathToFileURL(process.argv[2]))).default;
globalThis.fetch=async()=>{throw Error('No real network in session QA')};
const db=new DatabaseSync(':memory:');
db.exec(readFileSync(new URL('../backend/schema.sql',import.meta.url),'utf8'));
const hash=v=>createHash('sha256').update(v).digest('hex');
function prepare(sql,args=[]){
 return {bind(...a){return prepare(sql,a)},async first(){return db.prepare(sql).get(...args)},async run(){return {meta:db.prepare(sql).run(...args),success:true}},async all(){return {results:db.prepare(sql).all(...args)}}};
}
const DB={prepare,async batch(q){db.exec('BEGIN');try{const r=[];for(const s of q)r.push(await s.run());db.exec('COMMIT');return r;}catch(e){db.exec('ROLLBACK');throw e}}};
const env={DB,PUBLIC_ORIGIN:'https://viatraslados.com',OPERATOR_ORIGIN:'https://viatraslados.com',VIA_FOUNDER_PHONE:'+59899123456',VIA_FOUNDER_EMAIL:'founder@example.invalid',OTP_PEPPER:'isolated-fake-qa-only-1234567890',OPERATOR_KEY_HASH:hash('test')};
db.exec("INSERT INTO staff_users(id,email,display_name,password_salt,password_hash,iterations,role,status) VALUES('test','test@example.invalid','Test','fake','fake',100000,'driver','approved'); INSERT INTO staff_contacts(staff_id,phone,email_verified_at) VALUES('test','+59899222333',unixepoch());");
const key=hash('synthetic');
db.prepare("INSERT INTO staff_refresh_tokens(token_hash,staff_id,expires_at) VALUES(?,'test',unixepoch()+120)").run(hash(key));
const check=async keepSession=>{
 const req=new Request('https://via-traslados-api.marcelof-gx.workers.dev/api/staff/refresh',{method:'POST',headers:{'Content-Type':'application/json','CF-Connecting-IP':'192.0.2.75'},body:JSON.stringify({refreshToken:key,keepSession})});
 Object.defineProperty(req,'cf',{value:{country:'UY',colo:'MVD'}});
 const pending=[];const res=await worker.fetch(req,env,{waitUntil(p){pending.push(p)}});
 await Promise.all(pending);return {status:res.status,data:await res.json()};
};
const ttl=()=>db.prepare('SELECT expires_at-unixepoch() AS ttl FROM staff_refresh_tokens').get().ttl;
const n=()=>db.prepare('SELECT count(*) AS n FROM staff_sessions').get().n;
for(const old of [undefined,false,'true']){assert.equal((await check(old)).status,200);assert(ttl()<=120)}
const r=await check(true);assert.equal(r.status,200);assert.equal(r.data.user.id,'test');assert.equal(r.data.expiresIn,43200);assert(ttl()>2591900&&ttl()<=2592000);
assert.equal(n(),4);
const closed=async()=>{assert.equal((await check(true)).status,401);assert.equal(await issueActiveAccess(DB,hash(key),'test',hash('blocked'),9999999999),false);assert.equal(n(),4)};
db.exec("UPDATE staff_users SET status='blocked'");await closed();
db.exec("UPDATE staff_users SET status='approved';UPDATE staff_contacts SET email_verified_at=NULL");await closed();
db.exec("UPDATE staff_contacts SET email_verified_at=unixepoch();UPDATE staff_refresh_tokens SET expires_at=unixepoch()-1");await closed();
db.exec("UPDATE staff_refresh_tokens SET expires_at=unixepoch()+60,revoked_at=unixepoch()");await closed();
console.log('STAFF_ROLLING_VALID_GRANT_ONLY_OK'); db.close();
