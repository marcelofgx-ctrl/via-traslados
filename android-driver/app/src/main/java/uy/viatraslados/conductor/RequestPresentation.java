package uy.viatraslados.conductor;

import org.json.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Presentation only: no booking or authorization mutations. SQLite timestamps are UTC. */
final class RequestPresentation {
 static final ZoneId UY=ZoneId.of("America/Montevideo");
 static final Locale ES=new Locale("es","UY");
 static long epoch(Object raw){
  try{
   if(raw==null||raw==JSONObject.NULL)return -1;
   String s=raw.toString().trim();
   if(s.matches("[0-9]{1,16}")){long n=Long.parseLong(s);return n>100000000000L?n/1000:n;}
   s=s.replace(' ','T');if(!s.endsWith("Z")&&!s.matches(".*[+-][0-9]{2}:[0-9]{2}$"))s+="Z";
   return OffsetDateTime.parse(s).toEpochSecond();
  }catch(Exception e){return -1;}
 }
 static long received(JSONObject j){return epoch(j.opt("created_at"));}
 static String receipt(JSONObject j){long n=received(j);return n<0?"Recepción no informada":Instant.ofEpochSecond(n).atZone(UY).format(DateTimeFormatter.ofPattern("d MMM · HH:mm",ES));}
 static String age(JSONObject j,long now){long n=received(j);if(n<0||n>now)return "—";long m=(now-n)/60;return m==0?"Ahora":m<60?"Hace "+m+" min":m<1440?"Hace "+m/60+" h":"Hace "+m/1440+" d";}
 static int urgency(JSONObject j,long now){long n=received(j);if(n<0||n>now)return -1;long m=(now-n)/60;return m<15?0:m<60?1:2;}
 static String day(JSONObject j,boolean reception){if(reception){long n=received(j);return n<0?"Sin fecha":Instant.ofEpochSecond(n).atZone(UY).toLocalDate().toString();}try{return LocalDate.parse(j.optString("date")).toString();}catch(Exception e){return "Sin fecha";}}
 static String month(String day){return day.length()==10?day.substring(0,7):"Sin fecha";}
 static String monthLabel(String m){try{String s=YearMonth.parse(m).format(DateTimeFormatter.ofPattern("MMMM yyyy",ES));return s.substring(0,1).toUpperCase(ES)+s.substring(1);}catch(Exception e){return m;}}
 static String dayLabel(String d){try{return LocalDate.parse(d).format(DateTimeFormatter.ofPattern("d MMM",ES));}catch(Exception e){return d;}}
 static String relativeDay(String d,long now){try{LocalDate date=LocalDate.parse(d),today=Instant.ofEpochSecond(now).atZone(UY).toLocalDate();return date.equals(today)?"Hoy":date.equals(today.plusDays(1))?"Mañana":date.format(DateTimeFormatter.ofPattern("EEE",ES));}catch(Exception e){return "";}}
 static List<JSONObject> sorted(List<JSONObject> rows,boolean reception,boolean descending){
  ArrayList<JSONObject> copy=new ArrayList<>(rows);
  copy.sort((a,b)->{boolean missingA=day(a,reception).equals("Sin fecha"),missingB=day(b,reception).equals("Sin fecha");if(missingA!=missingB)return missingA?1:-1;int n=reception?Long.compare(received(a),received(b)):(a.optString("date")+" "+a.optString("time")).compareTo(b.optString("date")+" "+b.optString("time"));return n==0?a.optString("id").compareTo(b.optString("id")):descending?-n:n;});return copy;
 }
 static final class Fold {
  final Map<String,Boolean> values=new HashMap<>();
  Boolean all;
  boolean open(String key,boolean fallback){Boolean b=values.get(key);return b!=null?b:all!=null?all:fallback;}
  void set(String key,boolean open){values.put(key,open);}
  void everything(boolean open){values.clear();all=open;}
  void clear(){values.clear();all=null;}
 }
 /** Account-scoped feed derived from records actually received by this device.
     A disappearing record is not a cancellation; only explicit status changes are events. */
 static final class Feed {
  static final class Notice {final String key,id,label;final long at;Notice(String key,String id,String label,long at){this.key=key;this.id=id;this.label=label;this.at=at;}}
  final LinkedHashMap<String,Notice> notices=new LinkedHashMap<>();
  final HashMap<String,String> previous=new HashMap<>();
  final HashSet<String> read=new HashSet<>();
  String account="";
  void account(String next){if(!Objects.equals(account,next)){account=next;notices.clear();previous.clear();read.clear();}}
  void update(JSONArray rows,long now){
   if(account.isEmpty())return;
   for(int i=0;i<rows.length();i++){JSONObject j=rows.optJSONObject(i);if(j==null)continue;String id=j.optString("id"),status=j.optString("status");if(id.isEmpty())continue;
    String fingerprint=status+"|"+j.optString("date")+"|"+j.optString("time")+"|"+j.optString("price");
    String old=previous.put(id,fingerprint);if(old!=null&&old.equals(fingerprint))continue;
    String label=null;long at=epoch(j.opt("updated_at"));if(at<0)at=now;
    if("requested".equals(status)&&(old==null||!old.startsWith("requested|"))){label="Nueva solicitud";long received=received(j);if(received>=0)at=received;}
    else if("accepted".equals(status)&&(old==null||!old.startsWith("accepted|")))label="Oferta aceptada";
    else if(old!=null){if("cancelled".equals(status)&&!old.startsWith("cancelled|"))label="Reserva cancelada";else if(!old.equals(fingerprint)&&old.startsWith(status+"|"))label="Datos del traslado modificados";}
    if(label!=null){String key=id+"|"+fingerprint+"|"+at;if(!notices.containsKey(key))notices.put(key,new Notice(key,id,label,at));}
   }
   while(notices.size()>100){String k=notices.keySet().iterator().next();notices.remove(k);read.remove(k);}
  }
  int unread(){int n=0;for(String k:notices.keySet())if(!read.contains(k))n++;return n;}
  List<Notice> rows(){ArrayList<Notice> list=new ArrayList<>(notices.values());list.sort((a,b)->Long.compare(b.at,a.at));return list;}
  void mark(String k){read.add(k);}
  void markAll(){read.addAll(notices.keySet());}
 }
}
