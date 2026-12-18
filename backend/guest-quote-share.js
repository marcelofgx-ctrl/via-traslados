// Guest quote links are a second, scoped capability. Never rotate the original access token.
const encoder=new TextEncoder();
const STATUS=new Set(['quoted','accepted','confirmed','en_route','arrived','in_progress','completed','cancelled']);
const ISSUE=new Set(['quoted','accepted','confirmed']);
const validId=id=>typeof id==='string'&&/^VIA-[A-Z0-9-]{3,80}$/.test(id);
const validSecret=env=>typeof env.OTP_PEPPER==='string'&&env.OTP_PEPPER.length>=32;
const hex=bytes=>Array.from(new Uint8Array(bytes),b=>b.toString(16).padStart(2,'0')).join('');
const key=env=>crypto.subtle.importKey('raw',encoder.encode(env.OTP_PEPPER),{name:'HMAC',hash:'SHA-256'},false,['sign','verify']);
const bytes=s=>Uint8Array.from(s.match(/.{2}/g)||[],x=>parseInt(x,16));
const QUOTE="SELECT b.id,b.customer_name,b.phone,b.email,b.origin,b.destination,b.trip_date,b.trip_time,b.passengers,b.bags,b.status,b.price_uyu,b.access_token_hash,q.driver_id AS quote_driver_id,q.price_uyu AS quote_price,q.created_at AS quote_created,a.driver_id AS assigned_driver_id,COALESCE((SELECT MAX(sc.id) FROM booking_schedule_changes sc WHERE sc.booking_id=b.id),0) AS schedule_revision,(SELECT r.distance_m FROM booking_routes r WHERE r.booking_id=b.id AND r.provider='geoapify-traffic-v2') AS distance_m,(SELECT r.duration_s FROM booking_routes r WHERE r.booking_id=b.id AND r.provider='geoapify-traffic-v2') AS duration_s FROM bookings b JOIN booking_quotes q ON q.booking_id=b.id LEFT JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=? AND b.email='' AND NOT EXISTS(SELECT 1 FROM service_settings sd WHERE sd.setting_key='reservation_soft_delete:'||b.id)";
const load=async(env,id)=>env.DB.prepare(QUOTE).bind(id).first();
const expiry=b=>Math.floor(Date.parse(b.trip_date+'T'+b.trip_time+':00-03:00')/1000)+86400;
const validRow=b=>b&&STATUS.has(b.status)&&Number.isSafeInteger(b.price_uyu)&&b.price_uyu>0&&b.price_uyu===b.quote_price&&/^[a-f0-9]{64}$/.test(b.access_token_hash||'')&&/^\+[1-9]\d{7,14}$/.test(b.phone||'')&&Number.isSafeInteger(b.quote_created)&&Number.isSafeInteger(expiry(b));
const payload=(b,exp)=>encoder.encode(JSON.stringify(['via-guest-quote-link-v1',b.id,b.access_token_hash,b.quote_driver_id,b.quote_created,b.quote_price,b.schedule_revision,b.trip_date,b.trip_time,b.phone,b.customer_name,b.origin,b.destination,b.passengers,b.bags,exp]));
export async function quoteShareFor(env,actor,id){
 if(!validId(id)||!validSecret(env)||!actor||actor.master||!['admin','driver'].includes(actor.role))return null;
 const b=await load(env,id);
 if(!validRow(b)||!ISSUE.has(b.status)||!b.assigned_driver_id|| (actor.role!=='admin'&&actor.id!==b.assigned_driver_id))return null;
 const exp=expiry(b);if(exp<=Math.floor(Date.now()/1000))return null;
 const sig=hex(await crypto.subtle.sign('HMAC',await key(env),payload(b,exp)));
 const token='gq1.'+exp+'.'+sig;
 const distance=Number(b.distance_m),duration=Number(b.duration_s);
 const booking={id:b.id,guest:true,name:b.customer_name,phone:b.phone,origin:b.origin,destination:b.destination,date:b.trip_date,time:b.trip_time,passengers:b.passengers,bags:b.bags,status:b.status,price:b.price_uyu,route:distance>0&&duration>0?{distanceKm:Math.round(distance/100)/10,durationMinutes:Math.ceil(duration/60),estimate:true}:null};
 return {booking,link:'https://viatraslados.com/reserva.html?id='+encodeURIComponent(id)+'#gq='+token,linkExpiresAt:exp};
}
export async function verifyGuestQuoteToken(req,env,id,token){
 try{
  if(!validSecret(env)||!validId(id)||typeof token!=='string'||req.headers.has('Authorization'))return false;
  const path=new URL(req.url).pathname;
  if(!((req.method==='GET'&&path==='/api/requests/'+id)||(req.method==='POST'&&['/api/requests/'+id+'/accept','/api/requests/'+id+'/cancel'].includes(path))))return false;
  const match=/^gq1\.(\d{10})\.([a-f0-9]{64})$/.exec(token);
  if(!match)return false;
  const exp=Number(match[1]);if(exp<=Math.floor(Date.now()/1000))return false;
  const b=await load(env,id);
  if(!validRow(b)||expiry(b)!==exp)return false;
  return await crypto.subtle.verify('HMAC',await key(env),bytes(match[2]),payload(b,exp));
 }catch{return false;}
}
