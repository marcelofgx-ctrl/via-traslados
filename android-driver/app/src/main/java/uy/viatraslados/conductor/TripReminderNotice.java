package uy.viatraslados.conductor;
import android.content.Context;
import org.json.*;
final class TripReminderNotice {
 static boolean eligible(JSONObject b,String account,long now){return b!=null&&!b.optString("id").isEmpty()&&TripReminderPolicy.eligible(b.optString("status"),b.optString("assignedDriverId"),account,b.optString("date"),b.optString("time"),now);}
 static String key(JSONObject b){return TripReminderPolicy.key(b.optString("id"),b.optString("date"),b.optString("time"));}
 static boolean seen(Context c,String account,JSONObject b){return c.getSharedPreferences("via_trip_reminders_v384",0).getBoolean(account+"|"+key(b),false);}
 static void acknowledge(Context c,String account,JSONObject b){c.getSharedPreferences("via_trip_reminders_v384",0).edit().putBoolean(account+"|"+key(b),true).apply();}
 static JSONObject next(Context c,JSONArray rows,String account){long now=System.currentTimeMillis()/1000;JSONObject best=null;long at=Long.MAX_VALUE;for(int i=0;i<rows.length();i++){JSONObject b=rows.optJSONObject(i);if(!eligible(b,account,now)||seen(c,account,b))continue;long t=TripReminderPolicy.departure(b.optString("date"),b.optString("time"));if(t<at){at=t;best=b;}}return best;}
}
