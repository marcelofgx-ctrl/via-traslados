package uy.viatraslados.conductor;

import java.time.*;
import java.util.*;
import org.json.*;

/** Read-only projection of the existing authorized booking feed. */
final class TripAgendaPresentation {
 static boolean active(JSONObject j){return Arrays.asList("accepted","confirmed","en_route","arrived","in_progress").contains(j.optString("status"));}
 static String group(JSONObject j,long now){return ReservationClock.review(j,now)?"review":DriverAgenda.rank(j,now)==0?"running":RequestPresentation.day(j,false);}
 static List<JSONObject> scope(JSONArray source,String account,boolean admin,boolean personal,long now){
  if(!admin||personal)return DriverAgenda.rows(source,account,now);
  List<JSONObject> out=new ArrayList<>();if(account==null||account.isEmpty())return out;
  for(int i=0;i<source.length();i++){JSONObject j=source.optJSONObject(i);if(j!=null&&active(j))out.add(j);}
  return out;
 }
 static int bucket(JSONObject j,long now){return ReservationClock.review(j,now)?2:DriverAgenda.rank(j,now)==0?1:0;}
 static boolean matches(JSONObject j,String state,String date,String query,boolean unassigned,long now){
  if("scheduled".equals(state)&&bucket(j,now)!=0||"running".equals(state)&&bucket(j,now)!=1||"review".equals(state)&&bucket(j,now)!=2||"accepted".equals(state)&&!"accepted".equals(j.optString("status")))return false;
  if(unassigned&&!j.isNull("assignedDriverId")&&!j.optString("assignedDriverId").isEmpty())return false;
  LocalDate today=Instant.ofEpochSecond(now).atZone(RequestPresentation.UY).toLocalDate();
  if(!"all".equals(date)){try{LocalDate d=LocalDate.parse(j.optString("date"));if("today".equals(date)&&!d.equals(today)||"tomorrow".equals(date)&&!d.equals(today.plusDays(1))||"week".equals(date)&&(d.isBefore(today)||d.isAfter(today.plusDays(6))))return false;}catch(Exception e){return false;}}
  String needle=normalize(query);if(needle.isEmpty())return true;
  return normalize(j.optString("id")+" "+j.optString("origin")+" "+j.optString("destination")+" "+j.optString("name")+" "+j.optString("assignedDriverName")).contains(needle);
 }
 static String normalize(String s){return java.text.Normalizer.normalize(s==null?"":s.trim(),java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
 static List<JSONObject> sorted(List<JSONObject> rows,long now,boolean descending){
  List<JSONObject> result=RequestPresentation.sorted(rows,false,descending);
  result.sort(Comparator.comparingInt(j->bucket(j,now)==1?0:bucket(j,now)==2?1:2));
  return result;
 }
}
