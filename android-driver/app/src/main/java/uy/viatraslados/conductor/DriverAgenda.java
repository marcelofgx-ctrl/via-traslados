package uy.viatraslados.conductor;
import org.json.*;
import java.util.*;
/** Personal agenda: only explicitly assigned active services, never the administrator's whole fleet. */
final class DriverAgenda {
 private DriverAgenda(){}
 static List<JSONObject> rows(JSONArray source,String account,long now){
  List<JSONObject> out=new ArrayList<>();
  if(source==null||account==null||account.isEmpty())return out;
  for(int i=0;i<source.length();i++){
   JSONObject r=source.optJSONObject(i);if(r==null||!account.equals(r.optString("assignedDriverId")))continue;
   String state=r.optString("status");
   if(Arrays.asList("accepted","confirmed","en_route","arrived","in_progress").contains(state))out.add(r);
  }
  out.sort(Comparator.comparingInt((JSONObject r)->rank(r,now)).thenComparingLong(r->{long t=TripReminderPolicy.departure(r.optString("date"),r.optString("time"));return t==Long.MIN_VALUE?Long.MAX_VALUE:t;}).thenComparing(r->r.optString("id")));
  return out;
 }
 static int rank(JSONObject r,long now){
  String state=r.optString("status");
  if("en_route".equals(state)||"arrived".equals(state)||"in_progress".equals(state))return 0;
  long t=TripReminderPolicy.departure(r.optString("date"),r.optString("time"));
  if(t==Long.MIN_VALUE)return 3;
  return t<=now?1:2;
 }
 static String suggested(JSONObject r,int lead){
  long t=TripReminderPolicy.departure(r.optString("date"),r.optString("time"));
  if(t==Long.MIN_VALUE)return "—";
  return java.time.Instant.ofEpochSecond(t-Math.max(0,lead)*60L).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM · HH:mm"));
 }
}
