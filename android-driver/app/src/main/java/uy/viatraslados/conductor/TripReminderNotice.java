package uy.viatraslados.conductor;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
final class TripReminderNotice {
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("via_trip_reminders_v115",0);}
 static int first(Context c,String a){return prefs(c).getInt("global|first",120);}
 static int second(Context c,String a){return prefs(c).getInt("global|second",60);}
 static int travel(Context c,String a){return prefs(c).getInt("global|travel",15);}
 static int margin(Context c,String a){return prefs(c).getInt("global|margin",15);}
 static synchronized boolean applyGlobal(Context c,JSONObject config){
  if(config==null)return false;
  int first=config.optInt("first",-1),second=config.optInt("second",-1),travel=config.optInt("travel",-1),margin=config.optInt("margin",-1);
  long rev=config.optLong("revision",-1);
  if(first<=second||second<1||first>1440||travel<0||travel>720||margin<0||margin>120||rev<0)return false;
  SharedPreferences p=prefs(c);if(rev<p.getLong("global|revision",0))return false;
  p.edit().putInt("global|first",first).putInt("global|second",second).putInt("global|travel",travel).putInt("global|margin",margin).putLong("global|revision",rev).apply();return true;
 }
 // Legacy offline tests may seed defaults; production uses the server-sourced global revision only.
 static void configure(Context c,String a,int first,int second,int travel,int margin){
  if(BuildConfig.VIA_PRODUCTION)return;
  try{applyGlobal(c,new JSONObject().put("first",first).put("second",second).put("travel",travel).put("margin",margin).put("revision",prefs(c).getLong("global|revision",0)));}catch(JSONException ignored){}
 }
 static long remaining(JSONObject b,long now){return b==null?Long.MIN_VALUE:TripReminderPolicy.secondsUntil(b.optString("date"),b.optString("time"),now);}
 static boolean assigned(JSONObject b,String account){return b!=null&&!b.optString("id").isEmpty()&&"confirmed".equals(b.optString("status"))&&account!=null&&!account.isEmpty()&&account.equals(b.optString("assignedDriverId"));}
 static boolean eligible(JSONObject b,String account,long now){return assigned(b,account)&&remaining(b,now)>0;}
 static int stage(Context c,String account,JSONObject b,long now){return eligible(b,account,now)?TripReminderPolicy.stage(remaining(b,now),first(c,account),second(c,account)):0;}
 static String key(JSONObject b,int stage){return TripReminderPolicy.key(b.optString("id"),b.optString("date"),b.optString("time"))+"|"+b.optLong("scheduleRevision",0)+"|"+stage;}
 static String key(JSONObject b){return key(b,b.optInt("_reminderStage",0));}
 static boolean seen(Context c,String account,JSONObject b){return prefs(c).getBoolean(account+"|seen|"+key(b),false);}
 static boolean posted(Context c,String account,JSONObject b){return prefs(c).getBoolean(account+"|posted|"+key(b),false);}
 static void markPosted(Context c,String account,JSONObject b){prefs(c).edit().putBoolean(account+"|posted|"+key(b),true).apply();}
 static void acknowledge(Context c,String account,JSONObject b){prefs(c).edit().putBoolean(account+"|seen|"+key(b),true).apply();}
 static String label(Context c,String account,JSONObject b){return b.optInt("_reminderStage")==1?"Recordatorio · "+first(c,account)+" min antes":"Prepará tu traslado · "+second(c,account)+" min antes";}
 static java.util.List<JSONObject> due(Context c,JSONArray rows,String account){long now=System.currentTimeMillis()/1000;java.util.List<JSONObject> list=new java.util.ArrayList<>();if(rows==null)return list;for(int i=0;i<rows.length();i++){JSONObject b=rows.optJSONObject(i);int stage=stage(c,account,b,now);if(stage==0)continue;try{JSONObject event=new JSONObject(b.toString()).put("_reminderStage",stage);if(!seen(c,account,event))list.add(event);}catch(JSONException ignored){}}list.sort(java.util.Comparator.comparingLong(b->remaining(b,now)));return list;}
 static JSONObject next(Context c,JSONArray rows,String account){java.util.List<JSONObject> events=due(c,rows,account);return events.isEmpty()?null:events.get(0);}
}
