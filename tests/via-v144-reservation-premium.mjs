import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {withReservationPremium} from '../backend/reservation-premium-v144.js';
const db=new DatabaseSync(':memory:');
db.exec("CREATE TABLE bookings(id TEXT PRIMARY KEY,customer_name TEXT,origin TEXT,destination TEXT,passengers INTEGER,bags INTEGER); CREATE TABLE service_settings(setting_key TEXT PRIMARY KEY); CREATE TABLE staff_users(id TEXT PRIMARY KEY,display_name TEXT); CREATE TABLE driver_assignments(booking_id TEXT PRIMARY KEY,driver_id TEXT);");
db.exec("INSERT INTO bookings VALUES('QA-A','Ana','Montevideo','Aeropuerto',2,3),('QA-B','Bruno','Montevideo','Punta',1,0),('QA-C','Carla','Montevideo','Centro',4,1); INSERT INTO service_settings VALUES('reservation_archive:QA-B'),('reservation_soft_delete:QA-C');");
let queries=0;
const env={DB:{prepare(sql){assert.match(sql,/^SELECT /);return{bind(...args){return{sql,args}}}},async batch(items){queries+=items.length;return items.map(q=>({success:true,results:db.prepare(q.sql).all(...q.args)}));}}};
const base={async fetch(req){const u=new URL(req.url);if(req.headers.get('Authorization')!=='synthetic-founder')return Response.json({error:'No autorizado'},{status:403});if(req.method!=='GET'||u.pathname!=='/api/admin/reservation-center')return Response.json({passthrough:true});return Response.json({counts:{current:1},rows:u.searchParams.get('group')==='archived'?[{id:'QA-B'}]:[{id:'QA-A'}],hasMore:false});}};
const wrapped=withReservationPremium(base);
async function call(path,method='GET',auth='synthetic-founder'){return wrapped.fetch(new Request('https://qa.example'+path,{method,headers:{Authorization:auth}}),env,{});}
assert.equal((await call('/api/admin/reservation-center','GET','other')).status,403);assert.equal(queries,0);
let data=await (await call('/api/admin/reservation-center')).json();assert.deepEqual(data.rows,[{id:'QA-A',passengers:2,luggage:3}]);assert.equal(data.allCount,1);assert.equal(data.archivedCount,1);
data=await(await call('/api/admin/reservation-center?group=archived')).json();assert.equal(data.rows[0].luggage,0);assert.equal(data.rows[0].passengers,1);
data=await(await call('/api/admin/reservation-center?q=Ana')).json();assert.equal(data.allCount,1);assert.equal(data.archivedCount,0);
data=await(await call('/api/admin/reservation-center?q=Carla')).json();assert.equal(data.allCount,0);assert.equal(data.archivedCount,0);
let before=queries;assert.deepEqual(await(await call('/api/admin/reservation-center/QA-A')).json(),{passthrough:true});assert.deepEqual(await(await call('/api/admin/reservation-center','PATCH')).json(),{passthrough:true});assert.equal(queries,before);
console.log('RESERVATION_PREMIUM_SQL_QA_OK authentic metadata, archive count, search, hidden exclusion and permission passthrough; no writes');
