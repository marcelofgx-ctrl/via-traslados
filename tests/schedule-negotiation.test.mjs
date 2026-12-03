import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {negotiationRoute} from '../backend/schedule-negotiation.js';
const db=new DatabaseSync(':memory:');
db.exec(`
CREATE TABLE bookings(id TEXT PRIMARY KEY,email TEXT,access_token_hash TEXT,trip_date TEXT,trip_time TEXT,status TEXT,price_uyu INTEGER,updated_at TEXT);
CREATE TABLE staff_users(id TEXT PRIMARY KEY,email TEXT,display_name TEXT,role TEXT,status TEXT);
CREATE TABLE staff_sessions(token_hash TEXT PRIMARY KEY,staff_id TEXT,revoked_at INTEGER,expires_at INTEGER);
CREATE TABLE driver_assignments(booking_id TEXT PRIMARY KEY,driver_id TEXT);
CREATE TABLE booking_quotes(booking_id TEXT PRIMARY KEY,driver_id TEXT,price_uyu INTEGER,expected_schedule_revision INTEGER DEFAULT 0);
CREATE TABLE booking_routes(booking_id TEXT PRIMARY KEY,duration_s INTEGER);
CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY,setting_value TEXT);
CREATE TABLE customers(email TEXT PRIMARY KEY,name TEXT,phone TEXT);
CREATE TABLE customer_sessions(token_hash TEXT PRIMARY KEY,email TEXT,revoked_at INTEGER,expires_at INTEGER);
INSERT INTO staff_users VALUES('driver1','d@synthetic.test','Driver','driver','approved'),('driver2','other@synthetic.test','Other','driver','approved');
INSERT INTO customers VALUES('p@synthetic.test','P','000'),('other@synthetic.test','Other','001');
`);
db.exec(readFileSync('backend/migrations/014_booking_schedule_changes.sql','utf8'));
db.exec(readFileSync('backend/migrations/015_schedule_negotiations.sql','utf8'));
const hash=x=>createHash('sha256').update(x).digest('hex'), passenger='a'.repeat(64), other='b'.repeat(64), driver='c'.repeat(64), wrong='d'.repeat(64);
const end=Math.floor(Date.now()/1000)+86400;
for(const [t,e] of [[passenger,'p@synthetic.test'],[other,'other@synthetic.test']])db.prepare('INSERT INTO customer_sessions VALUES(?,?,NULL,?)').run(hash(t),e,end);
for(const [t,e] of [[driver,'driver1'],[wrong,'driver2']])db.prepare('INSERT INTO staff_sessions VALUES(?,?,NULL,?)').run(hash(t),e,end);
const future=n=>new Date(Date.now()+n*86400000).toISOString().slice(0,10);
const id='VIA-TEST-NEG-001', conflict='VIA-TEST-NEG-002', start=future(3),next=future(4),alt=future(5);
function seed(id,date,time,status){
 db.prepare('INSERT INTO bookings VALUES(?,?,?,?,?,?,?,?)').run(id,'p@synthetic.test',hash('book-token'),date,time,status,1500,'');
 db.prepare('INSERT INTO driver_assignments VALUES(?,?)').run(id,'driver1');
 db.prepare('INSERT INTO booking_quotes(booking_id,driver_id,price_uyu) VALUES(?,?,?)').run(id,'driver1',1500);
}
seed(id,start,'10:00','accepted');seed(conflict,next,'12:00','confirmed');
const env={PUBLIC_ORIGIN:'https://synthetic.test',DB:{prepare(sql){const st=db.prepare(sql);return {bind(...args){return {first:async()=>st.get(...args)||null,all:async()=>({results:st.all(...args)}),run:async()=>st.run(...args)}}}}}};
async function call(token,p,asDriver=false,booking=id){
 const path='/api/'+(asDriver?'operator/':'')+'requests/'+booking+'/schedule-change';
 const res=await negotiationRoute(new Request('https://synthetic.test'+path,{method:p?'POST':'GET',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},...(p?{body:JSON.stringify(p)}:{})}),env,path,booking,asDriver);
 return [res.status,await res.json()];
}
const row=()=>db.prepare('SELECT trip_date,trip_time,price_uyu,status FROM bookings WHERE id=?').get(id);
assert.equal((await call(other,{action:'request',date:next,time:'12:00'}))[0],404);
let [code,body]=await call(passenger,{action:'request',date:next,time:'12:00'});assert.equal(code,201);let n=body.negotiation;
assert.equal(row().trip_date,start);assert.equal((await call(passenger,{action:'request',date:alt,time:'15:00'}))[0],409);
assert.equal((await call(wrong,{action:'accept',id:n.id,revision:0},true))[0],404);
assert.equal((await call(driver,{action:'accept',id:n.id,revision:0},true))[0],409);assert.equal(row().trip_time,'10:00');
[code,body]=await call(driver,{action:'counter',id:n.id,revision:0,date:alt,time:'14:30',price:1700,note:'Synthetic'},true);assert.equal(code,200);n=body.negotiation;
assert.equal(n.state,'pending_passenger');assert.equal(row().price_uyu,1500);
assert.equal((await call(passenger,{action:'accept',id:n.id,revision:0}))[0],409);
[code,body]=await call(passenger,{action:'accept',id:n.id,revision:1});assert.equal(code,200);assert.equal(body.negotiation.state,'approved');
assert.equal(row().trip_date,alt);assert.equal(row().trip_time,'14:30');assert.equal(row().price_uyu,1700);assert.equal(row().status,'accepted');
assert.equal(db.prepare('SELECT price_uyu FROM booking_quotes WHERE booking_id=?').get(id).price_uyu,1700);
assert.equal(db.prepare('SELECT count(*) AS n FROM booking_schedule_negotiation_events').get().n,3);
[code,body]=await call(passenger,{action:'request',date:future(6),time:'09:00'});assert.equal(code,201);n=body.negotiation;
[code,body]=await call(driver,{action:'accept',id:n.id,revision:0},true);assert.equal(code,200);assert.equal(row().trip_time,'09:00');assert.equal(row().price_uyu,1700);
[code,body]=await call(passenger,{action:'request',date:future(7),time:'11:00'});assert.equal(code,201);n=body.negotiation;
db.prepare("UPDATE bookings SET status='en_route' WHERE id=?").run(id);
assert.equal((await call(passenger,null))[1].negotiation.state,'expired');
assert.equal((await call(driver,{action:'accept',id:n.id,revision:0},true))[0],409);
console.log('NEGOTIATION_QA_OK: ownership, assignment, single pending, overlap, revision, counter, consent, price, status, expiry, audit');
