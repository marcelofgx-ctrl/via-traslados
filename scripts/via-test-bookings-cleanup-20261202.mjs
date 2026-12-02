import assert from 'node:assert/strict';
const account=process.env.CLOUDFLARE_ACCOUNT_ID,token=process.env.CLOUDFLARE_API_TOKEN;
assert(/^[a-f0-9]{32}$/i.test(account||'')&&token,'Cloudflare credentials missing');
const base='https://api.cloudflare.com/client/v4/accounts/'+account+'/d1/database';
const headers={Authorization:'Bearer '+token,'Content-Type':'application/json'};
async function cf(url,body){const r=await fetch(url,{headers,...(body?{method:'POST',body:JSON.stringify(body)}:{}),signal:AbortSignal.timeout(30000)});const j=await r.json();assert(r.ok&&j.success===true,'Cloudflare operation failed: HTTP '+r.status);return j.result;}
const dbs=await cf(base+'?name=via-traslados-db');
const prod=dbs.filter(d=>d.name==='via-traslados-db');
assert(prod.length===1&&prod[0].uuid==='dfc6a732-4817-4c49-8f2b-16ecaff3ecc0','Unexpected production database');
const url=base+'/'+prod[0].uuid;
async function query(sql,params=[]){const result=await cf(url+'/query',{sql,params});assert(result.length===1&&result[0].success===true,'D1 query failed');return result[0].results||[]}
const cutoff='2026-12-02 19:44:41';
const tables=(await query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")).map(x=>x.name);
assert(tables.includes('bookings')&&tables.includes('staff_users')&&tables.includes('customers'));
const safeName=n=>{assert(/^[a-zA-Z_][a-zA-Z0-9_]*$/.test(n));return '"'+n+'"'};
const dependencies=[];
for(const table of tables){
 const name=safeName(table);
 const columns=await query('PRAGMA table_info('+name+')');
 const refs=await query('PRAGMA foreign_key_list('+name+')');
 const bookingRefs=refs.filter(x=>x.table==='bookings');
 if(bookingRefs.length||columns.some(x=>x.name==='booking_id')){
  assert(bookingRefs.every(x=>x.from==='booking_id'&&x.to==='id'),'Unexpected booking foreign key');
  assert(/^(booking_[a-z_]+|driver_assignments|qa_booking_scope|via_trip_notice_outbox)$/.test(table),'Unknown booking-dependent table; cleanup stopped');
  dependencies.push({table,cascade:bookingRefs.length>0&&bookingRefs.every(x=>x.on_delete==='CASCADE')});
 }
}
const snapshot=await query("SELECT id,status FROM bookings WHERE datetime(created_at)<=datetime(?) ORDER BY id",[cutoff]);
const ids=snapshot.map(x=>x.id);
assert(new Set(ids).size===ids.length&&ids.every(x=>typeof x==='string'&&x.length>0),'Invalid booking identifiers');
const before={};for(const x of snapshot)before[x.status]=(before[x.status]||0)+1;
console.log(JSON.stringify({database:'via-traslados-db',cutoffUTC:cutoff,bookingsToRemove:ids.length,statusCounts:before,bookingDependencies:dependencies}));
if(!ids.length){console.log('TEST_BOOKINGS_CLEANUP_OK removed=0 remainingEligible=0');process.exit(0)}
const bookmark=await cf(url+'/time_travel/bookmark');
assert(/^[a-f0-9-]{30,100}$/i.test(bookmark.bookmark||''),'No verified Time Travel recovery point');
console.log('D1_TIME_TRAVEL_VERIFIED pre-cleanup '+new Date().toISOString());
const groups=[];for(let i=0;i<ids.length;i+=50)groups.push(ids.slice(i,i+50));
for(const group of groups){const marks=group.map(()=>'?').join(',');
 if(tables.includes('via_trip_notice_outbox')){const sending=await query("SELECT COUNT(*) AS n FROM via_trip_notice_outbox WHERE state='sending' AND booking_id IN ("+marks+")",group);assert(Number(sending[0].n)===0,'A test booking has an in-flight notification; no cleanup performed');}
}
let removed=0;
for(const group of groups){
 const marks=group.map(()=>'?').join(',');
 for(const d of dependencies.filter(x=>!x.cascade)){
  await query('DELETE FROM '+safeName(d.table)+' WHERE booking_id IN ('+marks+') AND booking_id IN (SELECT id FROM bookings WHERE datetime(created_at)<=datetime(?))',[...group,cutoff]);
 }
 const deleted=await query('DELETE FROM bookings WHERE id IN ('+marks+') AND datetime(created_at)<=datetime(?) RETURNING id',[...group,cutoff]);removed+=deleted.length;
 for(const d of dependencies){const left=await query('SELECT COUNT(*) AS n FROM '+safeName(d.table)+' WHERE booking_id IN ('+marks+')',group);assert(Number(left[0].n)===0,'Dependent rows remain in '+d.table);}
}
const remaining=await query('SELECT COUNT(*) AS n FROM bookings WHERE datetime(created_at)<=datetime(?)',[cutoff]);
const total=await query('SELECT COUNT(*) AS n FROM bookings');
assert(Number(remaining[0].n)===0,'Eligible bookings remain');
console.log('TEST_BOOKINGS_CLEANUP_OK removed='+removed+' remainingEligible='+remaining[0].n+' remainingTotal='+total[0].n);
