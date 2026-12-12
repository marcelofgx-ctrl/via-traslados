package uy.viatraslados.conductor;

import org.json.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Recorded history only: a fare is not a payment, a schedule is not a closure. */
final class HistoryPresentation {
 static final Locale ES=new Locale("es","UY");
 static final ZoneId UY=ZoneId.of("America/Montevideo");
 static boolean closed(JSONObject r){return r!=null&&("completed".equals(r.optString("status"))||"cancelled".equals(r.optString("status")));}
 static List<JSONObject> rows(JSONArray data,String filter){
  List<JSONObject> result=new ArrayList<>();
  for(int i=0;i<data.length();i++){JSONObject r=data.optJSONObject(i);if(closed(r)&&("all".equals(filter)||filter.equals(r.optString("status"))))result.add(r);}
  result.sort((a,b)->(b.optString("date")+" "+b.optString("time")+" "+b.optString("id")).compareTo(a.optString("date")+" "+a.optString("time")+" "+a.optString("id")));
  return result;
 }
 static String month(JSONObject r){try{return YearMonth.from(LocalDate.parse(r.optString("date"))).toString();}catch(Exception e){return "Sin fecha";}}
 static String monthTitle(String key){try{return YearMonth.parse(key).format(DateTimeFormatter.ofPattern("MMMM yyyy",ES)).toUpperCase(ES);}catch(Exception e){return key;}}
 static String fare(JSONObject r){double price=r.optDouble("price",Double.NaN);return Double.isFinite(price)&&price>0?"$ "+String.format(ES,"%,.0f",price):"Sin importe";}
 static Instant instant(String raw){try{String iso=raw.trim().replace(' ','T');if(!iso.endsWith("Z")&&!iso.matches(".*[+-]\\d{2}:\\d{2}$"))iso+="Z";return OffsetDateTime.parse(iso).toInstant();}catch(Exception e){return null;}}
 static String date(Instant t){return t==null?"Sin registro":t.atZone(UY).format(DateTimeFormatter.ofPattern("d MMM · HH:mm",ES));}
 static Instant closure(JSONObject r){return "completed".equals(r.optString("status"))?instant(r.optString("completedAt","")):null;}
 static Instant fromEvents(JSONObject r,JSONArray events){
  if(events==null||!closed(r))return null;
  for(int i=0;i<events.length();i++){JSONObject e=events.optJSONObject(i);if(e!=null&&r.optString("status").equals(e.optString("status",e.optString("newStatus")))){return instant(e.optString("createdAt"));}}
  return null;
 }
 static boolean early(JSONObject r,Instant at){try{return "completed".equals(r.optString("status"))&&at!=null&&at.isBefore(LocalDateTime.of(LocalDate.parse(r.optString("date")),LocalTime.parse(r.optString("time"))).atZone(UY).toInstant());}catch(Exception e){return false;}}
 static String identity(JSONObject r){return r.optString("id")+"|"+r.optString("status")+"|"+r.optString("updated_at")+"|"+r.optString("date")+"|"+r.optString("time")+"|"+r.optString("assignedDriverId");}
}
