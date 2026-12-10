// Add only real list metadata to the existing founder-authorized read endpoint.
// No permission changes, no changes to reservations, no new public endpoint.
export function withReservationPremium(base){
 return {...base,async fetch(req,env,ctx){
  const res=await base.fetch.call(base,req,env,ctx);
  const url=new URL(req.url);
  if(req.method!=='GET'||url.pathname!=='/api/admin/reservation-center'||res.status!==200)return res;
  try{
   const data=await res.clone().json();
   if(!Array.isArray(data.rows)||!data.counts||data.rows.length>40)return res;
   const ids=data.rows.map(r=>r.id);
   if(ids.some(id=>typeof id!=='string'||!/^[A-Z0-9-]{1,100}$/i.test(id)))return res;
   const raw=url.searchParams.get('q')||'';if(raw.length>100)return res;
   const like='%'+raw.toLowerCase().replace(/[!%_]/g,x=>'!'+x)+'%';
   const hidden="NOT EXISTS(SELECT 1 FROM service_settings sd WHERE sd.setting_key='reservation_soft_delete:'||b.id)";
   const archived="EXISTS(SELECT 1 FROM service_settings sa WHERE sa.setting_key='reservation_archive:'||b.id)";
   const search="(?='' OR lower(b.id||' '||b.customer_name||' '||b.origin||' '||b.destination||' '||COALESCE(u.display_name,'')) LIKE ? ESCAPE '!')";
   const stats=env.DB.prepare("SELECT SUM(CASE WHEN "+archived+" THEN 1 ELSE 0 END) AS archivedCount,SUM(CASE WHEN "+archived+" THEN 0 ELSE 1 END) AS allCount FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id WHERE "+hidden+" AND "+search).bind(raw,like);
   const queries=[stats];
   if(ids.length)queries.push(env.DB.prepare("SELECT b.id,b.passengers,b.bags AS luggage FROM bookings b WHERE b.id IN ("+ids.map(()=>'?').join(',')+") AND "+hidden).bind(...ids));
   const result=await env.DB.batch(queries),counts=result[0].results[0];
   if(!counts||result.some(x=>x.success===false))return res;
   const map=new Map((result[1]?.results||[]).map(r=>[r.id,r]));
   data.rows=data.rows.map(row=>{const r=map.get(row.id);return r?{...row,passengers:r.passengers,luggage:r.luggage}:row;});
   data.archivedCount=Number(counts.archivedCount)||0;data.allCount=Number(counts.allCount)||0;
   const headers=new Headers(res.headers);headers.set('Content-Type','application/json; charset=utf-8');headers.set('Cache-Control','private, no-store');headers.delete('Content-Length');headers.delete('Content-Encoding');headers.delete('ETag');
   return new Response(JSON.stringify(data),{status:200,headers});
  }catch{return res;}
 }};
}
