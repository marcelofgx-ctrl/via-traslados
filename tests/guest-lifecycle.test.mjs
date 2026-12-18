import test from 'node:test';
import assert from 'node:assert/strict';
import {quoteShareFor,verifyGuestQuoteToken} from '../backend/guest-quote-share.js';
const id='VIA-GUEST-QA',date=new Date(Date.now()+7*864e5).toISOString().slice(0,10);
const admin={id:'admin-qa',role:'admin'},driver={id:'driver-qa',role:'driver'},other={id:'other-qa',role:'driver'};
const row={id,customer_name:'Pasajero QA',phone:'+59899000000',email:'',origin:'Origen QA',destination:'Destino QA',trip_date:date,trip_time:'14:30',passengers:1,bags:1,status:'quoted',price_uyu:850,access_token_hash:'a'.repeat(64),quote_driver_id:driver.id,quote_price:850,quote_created:1234,assigned_driver_id:driver.id,schedule_revision:0,distance_m:2900,duration_s:750};
function fixture(initial){let b={...initial};const env={OTP_PEPPER:'synthetic-test-only-guest-pepper-123456789',DB:{prepare(sql){assert.match(sql,/b\.email=''/);return{bind(x){assert.equal(x,id);return{first:async()=>b}}}}}};return {env,set:v=>Object.assign(b,v)};}
const tokenOf=x=>new URLSearchParams(new URL(x.link).hash.slice(1)).get('gq');
const request=(method='GET',suffix='')=>new Request('https://qa.example/api/requests/'+id+suffix,{method});
test('quoted link remains secure and valid through subsequent stages',async()=>{
 const {env,set}=fixture(row);const q=await quoteShareFor(env,admin,id),token=tokenOf(q);
 assert.equal(q.booking.price,850);
 assert.deepEqual(q.booking.route,{distanceKm:2.9,durationMinutes:13,estimate:true});
 for(const status of ['quoted','accepted','confirmed','en_route','arrived','in_progress','completed','cancelled']){
  set({status});const x=await quoteShareFor(env,driver,id);
  assert(x,status);assert.equal(x.booking.status,status);assert.equal(tokenOf(x),token);
  assert(await verifyGuestQuoteToken(request(),env,id,token));
 }
 set({quote_price:900,price_uyu:900});assert.equal(await verifyGuestQuoteToken(request(),env,id,token),false);
});
test('requested receipt and unquoted cancellation never invent price or capability',async()=>{
 const {env,set}=fixture({...row,status:'requested',price_uyu:null,quote_driver_id:null,quote_price:null,quote_created:null,assigned_driver_id:null,distance_m:null,duration_s:null});
 assert.equal(await quoteShareFor(env,driver,id),null);
 for(const status of ['requested','cancelled']){set({status});const x=await quoteShareFor(env,admin,id);assert(x,status);assert.equal(x.booking.status,status);assert.equal(x.booking.price,null);assert.equal(x.link,null);assert.equal(x.booking.route,null);}
});
test('unauthorized issuance remains blocked',async()=>{
 const {env}=fixture(row);for(const a of [null,other,{role:'master',master:true},{role:'customer',id:admin.id}])assert.equal(await quoteShareFor(env,a,id),null);
});
test('expired terminal status renders receipt but never issues an expired link',async()=>{
 const {env}=fixture({...row,status:'completed',trip_date:'2020-01-01'});const x=await quoteShareFor(env,driver,id);assert(x);assert.equal(x.link,null);assert.equal(x.booking.price,850);
});
