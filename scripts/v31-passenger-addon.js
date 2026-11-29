export default {...__viaV31Existing,async fetch(request,env,ctx){
 const response=await __viaV31Existing.fetch.call(__viaV31Existing,request,env,ctx);
 const path=new URL(request.url).pathname;
 if(request.method!=='GET'||!/^\/api\/requests\/VIA-[A-Z0-9-]+$/i.test(path)||response.status!==200)return response;
 try{
 const b=await response.clone().json();
 if(!b.id||b.id!==path.split('/').pop()||!['confirmed','en_route','arrived','in_progress'].includes(b.status))return response;
 // The existing handler has already authenticated the booking owner/token.
 const p=await env.DB.prepare("SELECT u.display_name AS name,p.plate,p.make,p.model,p.color,p.driver_jpeg,p.front_jpeg,p.rear_jpeg FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id JOIN staff_users u ON u.id=a.driver_id JOIN driver_identity_profiles p ON p.staff_id=u.id JOIN driver_vehicle_profiles v ON v.staff_id=u.id WHERE b.id=? AND b.status IN ('confirmed','en_route','arrived','in_progress') AND u.status='approved' AND p.review_state='approved' AND REPLACE(REPLACE(UPPER(v.license_plate),' ',''),'-','')=p.plate AND v.make=p.make AND v.model=p.model").bind(b.id).first();
 b.driverProfile=p?{name:p.name,plate:p.plate,make:p.make,model:p.model,color:p.color,reviewed:true,photos:{driver:p.driver_jpeg,front:p.front_jpeg,rear:p.rear_jpeg}}:null;
 const h=new Headers(response.headers);h.set('Cache-Control','private, no-store');h.delete('Content-Length');h.delete('ETag');return new Response(JSON.stringify(b),{status:200,headers:h});
 }catch{return response}
}};