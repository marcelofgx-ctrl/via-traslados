// Global preparation settings and paginated administrative reservation inventory.
const key='trip_preparation_global_v1';
export const defaults=Object.freeze({first:120,second:60,travel:15,margin:15,revision:0});
export function validPreparation(p){return !!p&&['first','second','travel','margin'].every(k=>Number.isSafeInteger(p[k]))&&p.first>p.second&&p.second>=1&&p.first<=1440&&p.travel>=0&&p.travel<=720&&p.margin>=0&&p.margin<=120}
export function reservationGroup(status){return ['requested','quoted','accepted','confirmed'].includes(status)?'current':['en_route','arrived','in_progress'].includes(status)?'running':status==='completed'?'history':status==='cancelled'?'cancelled':null}
const groups={all:"1=1",current:"b.status IN ('requested','quoted','accepted','confirmed')",running:"b.status IN ('en_route','arrived','in_progress')",history:"b.status='completed'",cancelled:"b.status='cancelled'"};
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
 if(path!=='/api/admin/reservation-center')return null;
 if(!approved(actor)||actor.role!=='admin'||!founder)return err('Solo administración fundadora',403);
 if(req.method!=='GET')return err('Método inválido',405);
 const q=new URL(req.url).searchParams,group=q.get('group')||'all',raw=q.get('q')||'',page=Number(q.get('page')||0);
 if(!Object.hasOwn(groups,group)||!Number.isSafeInteger(page)||page<0||page>100000||raw.length>100)return err('Filtros inválidos',400);
 const like='%'+raw.toLowerCase().replace(/[!%_]/g,x=>'!'+x)+'%';
 const search="(?='' OR lower(b.id||' '||b.customer_name||' '||b.origin||' '||b.destination||' '||COALESCE(u.display_name,'')) LIKE ? ESCAPE '!')";
 const join=" FROM bookings b LEFT JOIN driver_assignments a ON a.booking_id=b.id LEFT JOIN staff_users u ON u.id=a.driver_id ";
 const args=[raw,like],where=" WHERE "+groups[group]+" AND "+search;
 const results=await env.DB.batch([
  env.DB.prepare("SELECT b.status,COUNT(*) AS n"+join+" WHERE "+search+" GROUP BY b.status").bind(...args),
  env.DB.prepare("SELECT b.id,b.customer_name AS name,b.origin,b.destination,b.trip_date AS date,b.trip_time AS time,b.status,b.price_uyu AS priceUyu,b.updated_at AS updatedAt,a.driver_id AS assignedDriverId,u.display_name AS driverName"+join+where+" ORDER BY CASE WHEN b.status IN ('completed','cancelled') THEN 1 ELSE 0 END,CASE WHEN b.status NOT IN ('completed','cancelled') THEN b.trip_date||' '||b.trip_time END ASC,CASE WHEN b.status IN ('completed','cancelled') THEN b.trip_date||' '||b.trip_time END DESC,b.id LIMIT 41 OFFSET ?").bind(...args,page*40)
 ]);
 const counts={current:0,running:0,history:0,cancelled:0};for(const row of results[0].results){const g=reservationGroup(row.status);if(g)counts[g]+=Number(row.n)}
 const rows=results[1].results;return send({counts,rows:rows.slice(0,40),hasMore:rows.length>40,page});
}
