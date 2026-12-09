"""Patch the exact audited active API only. No deployment in this script."""
import pathlib,sys,re,hashlib,json
src=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);s=src.read_text()
assert hashlib.sha256(s.encode()).hexdigest()=='fa2e333beae4f751a1ccd7597cfc64333ff7a7d744017387ce5bde841f36bad2'
# Restrict changes to the audited final active implementations, not historical wrapper copies.
lines=s.splitlines(keepends=True)
assert 'const rows = await env.DB.prepare("SELECT id,origin,destination' in lines[124440]
prefix=''.join(lines[:121000]);tail=''.join(lines[121000:])
counts={}
def replace(name,old,new,n=1):
 global tail
 count=tail.count(old)
 assert count==n,(name,count,n)
 tail=tail.replace(old,new);counts[name]=count
def hide(alias):
 return "NOT EXISTS(SELECT 1 FROM service_settings sd WHERE sd.setting_key='reservation_soft_delete:'||"+alias+".id)"
b=hide('bookings');a=hide('b')
replace('passenger_history','FROM bookings WHERE email=? ORDER BY created_at DESC LIMIT 100','FROM bookings WHERE email=? AND '+b+' ORDER BY created_at DESC LIMIT 100')
replace('passenger_session','FROM bookings WHERE id=? AND email=?','FROM bookings WHERE id=? AND email=? AND '+b)
replace('passenger_token','access_token_hash FROM bookings WHERE id=?','access_token_hash FROM bookings WHERE id=? AND '+b)
replace('operator_admin_list','FROM bookings ORDER BY trip_date DESC,trip_time DESC LIMIT 200','FROM bookings WHERE '+b+' ORDER BY trip_date DESC,trip_time DESC LIMIT 200')
replace('operator_driver_list',"WHERE a.driver_id=? OR (b.status='requested' AND a.driver_id IS NULL\n        AND (?=1 OR ?=1 OR r.booking_id IS NOT NULL))","WHERE "+a+" AND (a.driver_id=? OR (b.status='requested' AND a.driver_id IS NULL\n        AND (?=1 OR ?=1 OR r.booking_id IS NOT NULL)))")
# All active operator details and transition reads: exact audited template.
replace('operator_row','SELECT \${OP_FIELDS} FROM bookings WHERE id=?\x60'.replace('\\$','$'),'SELECT \${OP_FIELDS} FROM bookings WHERE id=? AND '.replace('\\$','$')+b+'\x60',2)
replace('operator_quote_row','       FROM bookings WHERE id=?\x60','       FROM bookings WHERE id=? AND '+b+'\x60')
replace('timeline','WHERE b.id=? AND a.driver_id=?)";','WHERE b.id=? AND a.driver_id=? AND '+a+')";')
replace('center_counts','const active="NOT EXISTS(SELECT 1 FROM service_settings s WHERE s.setting_key=\'reservation_archive:\'||b.id)";','const active="NOT EXISTS(SELECT 1 FROM service_settings s WHERE s.setting_key=\'reservation_archive:\'||b.id) AND '+a+'";')
replace('center_archive',"search+(group==='archived'?'':' AND '+active);","search+(group==='archived'?\" AND "+a+"\":' AND '+active);")
replace('center_detail','WHERE b.id=?";\nfunction permissions(row){','WHERE b.id=? AND '+a+'";\nfunction permissions(row){')
replace('permission','archive:terminal&&!row.archived,restore:','softDelete:terminal&&!row.financial,archive:terminal&&!row.archived,restore:')
replace('soft_delete',"}else if(p.action==='archive'){", """}else if(p.action==='soft-delete'){
  if(!allowed.softDelete||p.testReservation!==true)return err('Solo se dan de baja reservas de prueba cerradas sin movimientos económicos',409);
  const hideKey='reservation_soft_delete:'+id;
  detail=JSON.stringify({from:row.status,to:row.status,reason:p.reason.trim(),testReservation:true});
  const marker=JSON.stringify({reason:p.reason.trim(),testReservation:true,previousStatus:row.status});
  const write=db.prepare("INSERT INTO service_settings(setting_key,setting_value,updated_at,updated_by) SELECT ?,?,unixepoch(),? FROM bookings WHERE "+guard+" AND status IN ('cancelled','completed') AND NOT EXISTS(SELECT 1 FROM booking_commission_ledger WHERE booking_id=bookings.id) ON CONFLICT(setting_key) DO NOTHING").bind(hideKey,marker,actor.id,...args);
  statements=[write,audit('reservation-soft-delete')];
 }else if(p.action==='archive'){""")
replace('response',"return send({ok:true,id,action:p.action,status:p.action==='status'?p.status:row.status});","return send({ok:true,id,action:p.action,status:p.action==='status'?p.status:row.status,...(p.action==='soft-delete'?{softDeleted:true}:{})});")
# Explicitly prevent direct guide, release and assignment reads of hidden reservations.
# These active reads are verified separately against the audited source before any publication.
replace('guide_assignment_reads','FROM bookings b LEFT JOIN booking_routes r ON r.booking_id=b.id WHERE b.id=?','FROM bookings b LEFT JOIN booking_routes r ON r.booking_id=b.id WHERE b.id=? AND '+a,2)
# Patch only the exact two queries with dispatch joins, independently of old bundle layers.
replace('release_read','LEFT JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=?','LEFT JOIN driver_assignments a ON a.booking_id=b.id WHERE b.id=? AND '+a,1)
replace('driver_visibility','LEFT JOIN booking_dispatch_releases r ON r.booking_id=b.id WHERE b.id=?','LEFT JOIN booking_dispatch_releases r ON r.booking_id=b.id WHERE b.id=? AND '+a,1)
out.write_text(prefix+tail)
assert out.read_text().startswith(prefix)
# Extract the actual reservation functions for isolated SQL/authorization test execution.
start=tail.index('const key=\'trip_preparation_global_v1\';')
end=tail.index('return operationalRoutes;\n})();',start)
module=tail[start:end]
pathlib.Path(out.parent/'operational-under-test.mjs').write_text(module+'\nexport {operationalRoutes};\n')
print('EXACT_API_PATCH',json.dumps(counts,sort_keys=True),'source',hashlib.sha256(out.read_bytes()).hexdigest())
