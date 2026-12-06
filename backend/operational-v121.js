// Global preparation settings and paginated administrative reservation inventory.
const key='trip_preparation_global_v1';
function validFuture(date,time){
 if(typeof date!=='string'||typeof time!=='string'||!/^\d{4}-\d{2}-\d{2}$/.test(date)||!/^([01]\d|2[0-3]):[0-5]\d$/.test(time))return false;
 const day=new Date(date+'T12:00:00Z');if(!Number.isFinite(day.getTime())||day.toISOString().slice(0,10)!==date)return false;
 const t=Date.parse(date+'T'+time+':00-03:00'),now=Date.now();
 return Number.isFinite(t)&&t>now&&t<=now+366*86400000;
}
export const defaults=Object.freeze({first:120,second:60,travel:15,margin:15,revision:0});
export function validPreparation(p){return !!p&&['first','second','travel','margin'].every(k=>Number.isSafeInteger(p[k]))&&p.first>p.second&&p.second>=1&&p.first<=1440&&p.travel>=0&&p.travel<=720&&p.margin>=0&&p.margin<=120}
// A server-computed operational bucket, not a destructive booking state migration.
export const reviewSQL="b.status IN ('requested','quoted','accepted','confirmed') AND (b.trip_date IS NULL OR b.trip_time IS NULL OR length(b.trip_date)<>10 OR length(b.trip_time)<>5 OR date(b.trip_date,'+0 days') IS NOT b.trip_date OR b.trip_time NOT GLOB '[0-2][0-9]:[0-5][0-9]' OR substr(b.trip_time,1,2)>'23' OR datetime(b.trip_date||' '||b.trip_time) IS NULL OR datetime(b.trip_date||' '||b.trip_time)<=datetime('now','-3 hours'))";
const bucketSQL="CASE WHEN ("+reviewSQL+") THEN 'review' WHEN b.status IN ('requested','quoted','accepted','confirmed') THEN 'current' WHEN b.status IN ('en_route','arrived','in_progress') THEN 'running' WHEN b.status='completed' THEN 'history' WHEN b.status='cancelled' THEN 'cancelled' ELSE 'unknown' END";
export function reservationGroup(status){return ['requested','quoted','accepted','confirmed'].includes(status)?'current':['en_route','arrived','in_progress'].includes(status)?'running':status==='completed'?'history':status==='cancelled'?'cancelled':null}
const groups={archived:"EXISTS(SELECT 1 FROM service_settings s WHERE s.setting_key='reservation_archive:'||b.id)",all:"1=1",current:"b.status IN ('requested','quoted','accepted','confirmed') AND NOT ("+reviewSQL+")",review:"("+reviewSQL+")",running:"b.status IN ('en_route','arrived','in_progress')",history:"b.status='completed'",cancelled:"b.status='cancelled'"};
const approved=a=>a&&!a.master&&a.status==='approved'&&['admin','driver'].includes(a.role);
export async function operationalRoutes(req,env,path,send,err,actor,founder=false){
 if(path==='/api/staff/trip-preparation'){
  if(!approved(actor))return err('No autorizado',401);
  if(req.method==='GET'){
   const row=await env.DB.prepare("SELECT setting_value FROM service_settings WHERE setting_key=?").bind(key).first();
   let config=defaults;if(row){try{config=JSON.parse(row.setting_value)}catch{return err('Configuración no disponible',503)}if(!validPreparation(config)||!Number.isSafeInteger(config.revision)||config.revision<1)return err('Configuración no disponible',503)}
   return send({config});
  }
  if(req.method!=='PATCH')return err('Método inválido',405);
  if(!founder||actor.role!=='admin')return err('Solo administración fundadora',403);
  let p;try{const raw=await req.text();if(raw.length>1200)throw Error();p=JSON.parse(raw)}catch{return err('Datos inválidos',400)}
  if(!validPreparation(p)||!Number.isSafeInteger(p.revision)||p.revision<0||p.revision>=Number.MAX_SAFE_INTEGER)return err('Revisá los minutos',400);
  const config={first:p.first,second:p.second,travel:p.travel,margin:p.margin,revision:p.revision+1};
  // Compare revision inside the statement; audit and update are one D1 batch.
  const op=crypto.randomUUID(),value=JSON.stringify({...config,operation:op});
  const change=env.DB.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) SELECT ?,?,unixepoch(),? WHERE ?=0 OR EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=unixepoch(),updated_by=excluded.updated_by WHERE json_extract(service_settings.setting_value,'$.revision')=?").bind(key,value,actor.id,p.revision,key,p.revision);
  const audit=env.DB.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) SELECT ?,'trip-preparation-update',?,? WHERE EXISTS(SELECT 1 FROM service_settings WHERE setting_key=? AND setting_value=?)").bind(actor.id,key,JSON.stringify(config),key,value);
  const res=await env.DB.batch([change,audit]);if(res[0].meta.changes!==1)return err('La configuración cambió; volvé a consultarla',409);
  return send({config});
 }
 // Explicit operational roster: administrator is an access role, not a prohibition on driving.
 if(path==='/api/admin/operational-roster'){
  if(!approved(actor)||actor.role!=='admin'||!founder)return err('Solo administración fundadora',403);
  if(req.method!=='GET')return err('Método inválido',405);
  const rows=await env.DB.prepare("SELECT u.id,u.display_name AS name,u.role,u.status,c.email_verified_at AS verified,v.license_plate AS plate,v.make,v.model,v.passenger_capacity AS passengerCapacity,v.luggage_capacity AS luggageCapacity,p.mode,p.can_quote_all AS canQuoteAll,p.can_release AS canRelease,p.commission_bps AS commissionBps FROM staff_users u LEFT JOIN staff_contacts c ON c.staff_id=u.id LEFT JOIN driver_vehicle_profiles v ON v.staff_id=u.id LEFT JOIN driver_commercial_profiles p ON p.staff_id=u.id WHERE u.role IN ('admin','driver') AND u.email NOT LIKE '%@deleted.invalid' ORDER BY u.display_name COLLATE NOCASE LIMIT 250").all();
  return send({drivers:rows.results.map(x=>({id:x.id,name:x.name,role:x.role,status:x.status,emailVerified:!!x.verified,eligible:x.status==='approved'&&!!x.verified,vehicle:{plate:x.plate,make:x.make,model:x.model,passengerCapacity:x.passengerCapacity,luggageCapacity:x.luggageCapacity},mode:x.role==='admin'?'partner':x.mode||'contractor',canQuoteAll:x.role==='admin'||!!x.canQuoteAll,canRelease:x.role==='admin'||!!x.canRelease,commissionBps:x.role==='admin'?0:x.commissionBps??2500,commercialEditable:x.role==='driver'}))});
 }
 const timeline=path.match(/^\/api\/staff\/reservation-timeline\/([A-Z0-9-]{1,100})$/i);
 if(timeline){
  if(!approved(actor))return err('No autorizado',401);
  if(req.method!=='GET')return err('Método inválido',405);
  // Authorize against current assignment in the same query that returns events.
  // Do not expose private administrative notes, identifiers or other customers.
  const id=timeline[1];
  const access="EXISTS(SELECT 1 FROM bookings b JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=? AND a.driver_id=?)";
  const [permission,events,changes]=await env.DB.batch([
   env.DB.prepare("SELECT "+access+" AS allowed").bind(id,actor.id),
   env.DB.prepare("SELECT e.id,e.new_status AS status,e.created_at AS createdAt FROM booking_events e WHERE e.booking_id=? AND "+access+" ORDER BY e.id DESC LIMIT 100").bind(id,id,actor.id),
   env.DB.prepare("SELECT c.id,c.old_date AS oldDate,c.old_time AS oldTime,c.new_date AS newDate,c.new_time AS newTime,c.changed_at AS createdAt FROM booking_schedule_changes c WHERE c.booking_id=? AND "+access+" ORDER BY c.id DESC LIMIT 50").bind(id,id,actor.id)
  ]);
  if(!permission.results[0]?.allowed)return err('Traslado no disponible',404);
  return send({events:events.results,changes:changes.results});
 }
 const match=path.match(/^\/api\/admin\/reservation-center\/([A-Z0-9-]{1,100})$/i);
 if(path!=='/api/admin/reservation-center'&&!match)return null;
 if(!approved(actor)||actor.role!=='admin'||!founder)return err('Solo administración fundadora',403);
 if(path==='/api/admin/reservation-center/bulk-delete'&&req.method==='POST')return bulkDeleteEligible(req,env,send,err,actor);
 if(match)return reservationRecord(req,env,match[1],send,err,actor);
 if(req.method!=='GET')return err('Método inválido',405);
 const q=new URL(req.url).searchParams,group=q.get('group')||'all',raw=q.get('q')||'',page=Number(q.get('page')||0);
 if(!Object.hasOwn(groups,group)||!Number.isSafeInteger(page)||page<0||page>100000||raw.length>100)return err('Filtros inválidos',400);
 const like='%'+raw.toLowerCase().replace(/[!%_]/g,x=>'!'+x)+'%';
 const search="(?='' OR lower(b.id||' '||b.customer_name||' '||b.origin||' '||b.destination||' '||COALESCE(u.display_name,'')) LIKE ? ESCAPE '!')";
 const join=" FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id ";
 const active="NOT EXISTS(SELECT 1 FROM service_settings s WHERE s.setting_key='reservation_archive:'||b.id)";
 const args=[raw,like],where=" WHERE "+groups[group]+" AND "+search+(group==='archived'?'':' AND '+active);
 const results=await env.DB.batch([
  env.DB.prepare("SELECT "+bucketSQL+" AS bucket,COUNT(*) AS n"+join+" WHERE "+search+" AND "+active+" GROUP BY bucket").bind(...args),
  env.DB.prepare("SELECT b.id,b.customer_name AS name,b.origin,b.destination,b.trip_date AS date,b.trip_time AS time,b.status,b.price_uyu AS priceUyu,b.updated_at AS updatedAt,a.driver_id AS assignedDriverId,u.display_name AS driverName,"+bucketSQL+" AS operationalBucket"+join+where+" ORDER BY CASE WHEN b.status IN ('en_route','arrived','in_progress') THEN 0 WHEN ("+reviewSQL+") THEN 2 WHEN b.status IN ('completed','cancelled') THEN 3 ELSE 1 END,CASE WHEN b.status NOT IN ('completed','cancelled') AND NOT ("+reviewSQL+") THEN b.trip_date||' '||b.trip_time END ASC,CASE WHEN b.status IN ('completed','cancelled') OR ("+reviewSQL+") THEN b.trip_date||' '||b.trip_time END DESC,b.id LIMIT 41 OFFSET ?").bind(...args,page*40)
 ]);
 const counts={current:0,running:0,history:0,cancelled:0,review:0};for(const row of results[0].results){if(Object.hasOwn(counts,row.bucket))counts[row.bucket]+=Number(row.n)}
 const rows=results[1].results;return send({counts,rows:rows.slice(0,40),hasMore:rows.length>40,page});
}

const transitions={requested:['cancelled'],quoted:['cancelled'],accepted:['confirmed','cancelled'],confirmed:['en_route','cancelled'],en_route:['confirmed','arrived','cancelled'],arrived:['en_route','in_progress','cancelled'],in_progress:['arrived','completed'],completed:[],cancelled:[]};
const rowSQL="SELECT b.id,b.status,b.updated_at AS updatedAt,b.price_uyu AS priceUyu,b.trip_date AS date,b.trip_time AS time,b.customer_name AS name,b.origin,b.destination,a.driver_id AS assignedDriverId,u.display_name AS driverName,("+reviewSQL+") AS needsReview,EXISTS(SELECT 1 FROM booking_quotes q WHERE q.booking_id=b.id) AS quoted,(SELECT q.price_uyu FROM booking_quotes q WHERE q.booking_id=b.id) AS quotePrice,(SELECT q.driver_id FROM booking_quotes q WHERE q.booking_id=b.id) AS quoteDriver,EXISTS(SELECT 1 FROM booking_commission_ledger l WHERE l.booking_id=b.id) AS financial,EXISTS(SELECT 1 FROM service_settings s WHERE s.setting_key='reservation_archive:'||b.id) AS archived,COALESCE((SELECT MAX(e.id) FROM booking_events e WHERE e.booking_id=b.id),0) AS eventRevision,COALESCE((SELECT MAX(t.id) FROM admin_audit t WHERE t.target=b.id),0) AS auditRevision FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id WHERE b.id=?";
function permissions(row){
 const terminal=['completed','cancelled'].includes(row.status);
 const choices=row.archived||row.financial?[]:(transitions[row.status]||[]).filter(t=>t==='cancelled'||(!(row.needsReview&&row.status==='accepted')&&row.assignedDriverId&&row.priceUyu>0));
 return {statuses:choices,reschedule:!row.archived&&!row.financial&&row.status==='requested'&&!row.quoted&&!row.assignedDriverId&&row.priceUyu==null,rectifyPrice:!row.archived&&!row.financial&&row.status==='confirmed'&&!!row.assignedDriverId&&row.quoteDriver===row.assignedDriverId&&row.quotePrice===row.priceUyu&&row.priceUyu>0,archive:terminal&&!row.archived,restore:!!row.archived,delete:row.status==='cancelled'&&!row.quoted&&!row.financial&&!row.assignedDriverId&&row.priceUyu==null};
}
async function reservationRecord(req,env,id,send,err,actor){
 const row=await env.DB.prepare(rowSQL).bind(id).first();
 if(!row)return err('Reserva no encontrada',404);
 const allowed=permissions(row);
 if(req.method==='GET'){
  const [events,audit]=await env.DB.batch([
   env.DB.prepare("SELECT id,old_status AS oldStatus,new_status AS newStatus,actor,created_at AS createdAt FROM booking_events WHERE booking_id=? ORDER BY id DESC LIMIT 100").bind(id),
   env.DB.prepare("SELECT id,action,actor_id AS actorId,detail,created_at AS createdAt FROM admin_audit WHERE target=? ORDER BY id DESC LIMIT 100").bind(id)
  ]);return send({reservation:row,allowed:{...allowed,bulkDelete:allowed.delete},events:events.results,audit:audit.results});
 }
 if(req.method!=='PATCH')return err('Método inválido',405);
 let p;try{const raw=await req.text();if(raw.length>3000)throw Error();p=JSON.parse(raw)}catch{return err('Datos inválidos',400)}
 if(!p||typeof p.reason!=='string'||p.reason.trim().length<5||p.reason.trim().length>240)return err('Indicá un motivo de 5 a 240 caracteres',400);
 if(p.expectedStatus!==row.status||p.updatedAt!==row.updatedAt||p.eventRevision!==row.eventRevision||p.auditRevision!==row.auditRevision)return err('La reserva cambió; actualizá el detalle',409);
 const db=env.DB,archiveKey='reservation_archive:'+id;
 // State, assignment, financial and audit revisions are compared inside the write.
 const guard="id=? AND status=? AND updated_at=? AND COALESCE((SELECT MAX(e.id) FROM booking_events e WHERE e.booking_id=bookings.id),0)=? AND COALESCE((SELECT MAX(t.id) FROM admin_audit t WHERE t.target=bookings.id),0)=? AND (SELECT driver_id FROM driver_assignments WHERE booking_id=bookings.id) IS ? AND price_uyu IS ? AND trip_date=? AND trip_time=?";
 const args=[id,row.status,row.updatedAt,row.eventRevision,row.auditRevision,row.assignedDriverId,row.priceUyu,row.date,row.time];
 let detail=JSON.stringify({from:row.status,to:p.status||row.status,reason:p.reason.trim()});
 const audit=action=>db.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) SELECT ?,?,?,? WHERE changes()=1").bind(actor.id,action,id,detail);
 let statements;
 if(p.action==='status'){
  if(!allowed.statuses.includes(p.status))return err('Cambio no permitido por el estado o los registros económicos',409);
  const write=db.prepare("UPDATE bookings SET status=?,updated_at=datetime('now') WHERE "+guard+" AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?) AND (?<>'confirmed' OR status<>'accepted' OR datetime(trip_date||' '||trip_time)>datetime('now','-3 hours'))").bind(p.status,...args,archiveKey,p.status);
  // changes() excludes trigger effects. Record event only for the successful update.
  const event=db.prepare("INSERT INTO booking_events(booking_id,old_status,new_status,actor) SELECT ?,?,?,'operator' WHERE changes()=1").bind(id,row.status,p.status);
  statements=[write,event,audit('reservation-status')];
 }else if(p.action==='reschedule'){
  if(!allowed.reschedule)return err('Solo se modifica directamente una solicitud nueva sin cotización ni asignación',409);
  if(!validFuture(p.date,p.time))return err('Elegí una fecha y hora futura válida',400);
  if(p.date===row.date&&p.time===row.time)return err('El horario no cambió',400);
  detail=JSON.stringify({oldDate:row.date,oldTime:row.time,newDate:p.date,newTime:p.time,reason:p.reason.trim()});
  // Existing production schedule trigger keeps the same revision and prevents stale quotes.
  const write=db.prepare("UPDATE bookings SET trip_date=?,trip_time=?,updated_at=datetime('now') WHERE "+guard+" AND NOT EXISTS(SELECT 1 FROM booking_quotes WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)").bind(p.date,p.time,...args,archiveKey);
  statements=[write,audit('reservation-reschedule')];
 }else if(p.action==='rectify-price'){
  if(!allowed.rectifyPrice)return err('Solo se rectifica una reserva confirmada, coherente y sin liquidación',409);
  if(p.passengerConsent!==true)return err('Confirmá que el pasajero aceptó expresamente el nuevo importe',400);
  if(!Number.isSafeInteger(p.priceUyu)||p.priceUyu<1||p.priceUyu>10000000||p.priceUyu===row.priceUyu)return err('Ingresá un nuevo importe válido en UYU',400);
  detail=JSON.stringify({oldPrice:row.priceUyu,newPrice:p.priceUyu,passengerConsent:true,reason:p.reason.trim()});
  const write=db.prepare("UPDATE bookings SET price_uyu=?,updated_at=datetime('now') WHERE "+guard+" AND EXISTS(SELECT 1 FROM booking_quotes WHERE booking_id=bookings.id AND driver_id=? AND price_uyu=?) AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM service_settings WHERE setting_key=?)").bind(p.priceUyu,...args,row.quoteDriver,row.quotePrice,archiveKey);
  const quote=db.prepare("UPDATE booking_quotes SET price_uyu=? WHERE booking_id=? AND driver_id=? AND price_uyu=? AND changes()=1").bind(p.priceUyu,id,row.quoteDriver,row.quotePrice);
  statements=[write,quote,audit('reservation-price-correction')];
 }else if(p.action==='archive'){
  if(!allowed.archive)return err('Solo se archivan reservas cerradas',409);
  const write=db.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) SELECT ?,'1',unixepoch(),? FROM bookings WHERE "+guard+" ON CONFLICT(setting_key) DO NOTHING").bind(archiveKey,actor.id,...args);
  statements=[write,audit('reservation-archive')];
 }else if(p.action==='restore'){
  if(!allowed.restore)return err('La reserva no está archivada',409);
  const write=db.prepare("DELETE FROM service_settings WHERE setting_key=? AND EXISTS(SELECT 1 FROM bookings WHERE "+guard+")").bind(archiveKey,...args);
  statements=[write,audit('reservation-restore')];
 }else if(p.action==='delete'){
  if(p.confirmation!=='ELIMINAR'||p.confirmationId!==id)return err('Confirmación de eliminación inválida',400);
  if(!allowed.delete)return err('No se elimina una reserva con asignación, cotización o movimientos económicos. Archivala.',409);
  // Audit survives cascade; insert audit after deletion, inside the same transaction.
  const write=db.prepare("DELETE FROM bookings WHERE "+guard+" AND price_uyu IS NULL AND NOT EXISTS(SELECT 1 FROM booking_quotes WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM driver_assignments WHERE booking_id=bookings.id) AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger WHERE booking_id=bookings.id)").bind(...args);
  const auditDelete=audit('reservation-delete');
  const cleanup=db.prepare("DELETE FROM service_settings WHERE setting_key=? AND changes()=1").bind(archiveKey);
  statements=[write,auditDelete,cleanup];
 }else return err('Acción inválida',400);
 const result=await db.batch(statements);
 // The audit result is reliable even when D1 counts triggered/cascaded rows.
 const auditIndex=p.action==='status'||p.action==='rectify-price'?2:1;
 if(result[auditIndex].meta.changes!==1)return err('La reserva cambió; actualizá el detalle',409);
 return send({ok:true,id,action:p.action,status:p.action==='status'?p.status:row.status});
}

// Explicit founder operation, limited to exactly the existing deletion eligibility.
// No cancellation, ledger removal, or eligibility override is performed here.
async function bulkDeleteEligible(req,env,send,err,actor){
 let p;try{const raw=await req.text();if(raw.length>24000)throw Error();p=JSON.parse(raw)}catch{return err('Datos inválidos',400)}
 if(!p||p.confirmation!=='ELIMINAR'||!Array.isArray(p.rows)||p.rows.length<1||p.rows.length>40||p.confirmedCount!==p.rows.length)return err('Confirmación inválida',400);
 const ids=new Set(),selected=[];
 for(const item of p.rows){
  if(!item||typeof item.id!=='string'||!(/^[A-Z0-9-]{1,100}$/i.test(item.id))||ids.has(item.id)||item.expectedStatus!=='cancelled'||typeof item.updatedAt!=='string'||item.updatedAt.length>40||!Number.isSafeInteger(item.eventRevision)||item.eventRevision<0||!Number.isSafeInteger(item.auditRevision)||item.auditRevision<0)return err('Selección inválida',400);
  ids.add(item.id);selected.push({id:item.id,status:item.expectedStatus,updatedAt:item.updatedAt,eventRevision:item.eventRevision,auditRevision:item.auditRevision});
 }
 const db=env.DB,json=JSON.stringify(selected),n=selected.length;
 // Single guarded statement: if even one row changed or is protected, delete zero rows.
 const fresh="b.status='cancelled' AND b.updated_at=json_extract(j.value,'$.updatedAt') AND b.price_uyu IS NULL AND NOT EXISTS(SELECT 1 FROM booking_quotes q WHERE q.booking_id=b.id) AND NOT EXISTS(SELECT 1 FROM driver_assignments a WHERE a.booking_id=b.id) AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger l WHERE l.booking_id=b.id) AND COALESCE((SELECT MAX(e.id) FROM booking_events e WHERE e.booking_id=b.id),0)=json_extract(j.value,'$.eventRevision') AND COALESCE((SELECT MAX(t.id) FROM admin_audit t WHERE t.target=b.id),0)=json_extract(j.value,'$.auditRevision')";
 const write=db.prepare("WITH eligible AS MATERIALIZED (SELECT b.id FROM json_each(?) j JOIN bookings b ON b.id=json_extract(j.value,'$.id') WHERE "+fresh+") DELETE FROM bookings WHERE id IN (SELECT id FROM eligible) AND (SELECT COUNT(*) FROM eligible)=?").bind(json,n);
 const detail=JSON.stringify({from:'cancelled',to:'cancelled',reason:'Eliminación múltiple confirmada por el fundador',count:n});
 const audit=db.prepare("INSERT INTO admin_audit(actor_id,action,target,detail) SELECT ?,'reservation-delete',json_extract(value,'$.id'),? FROM json_each(?) WHERE changes()=?").bind(actor.id,detail,json,n);
 const cleanup=db.prepare("DELETE FROM service_settings WHERE setting_key IN (SELECT 'reservation_archive:'||json_extract(value,'$.id') FROM json_each(?)) AND changes()=?").bind(json,n);
 const result=await db.batch([write,audit,cleanup]);
 if(result[0].meta.changes!==n||result[1].meta.changes!==n)return err('La selección cambió o contiene reservas protegidas; actualizá la lista',409);
 return send({ok:true,deleted:n});
}
