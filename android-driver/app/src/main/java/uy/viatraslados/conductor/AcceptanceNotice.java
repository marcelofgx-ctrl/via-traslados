package uy.viatraslados.conductor;
import android.content.Context;
import org.json.JSONObject;
final class AcceptanceNotice {
 static final String PREF="via_acceptance_alerts_v372";
 static boolean eligible(JSONObject r,String actor){
  return r!=null&&actor!=null&&!actor.isEmpty()&&"accepted".equals(r.optString("status"))&&actor.equals(r.optString("assignedDriverId"))&&!r.optString("id").isEmpty();
 }
 static String key(String actor,String id){return RequestAlertQueue.key(actor,"accepted_"+id);}
 static boolean seen(Context c,String actor,String id){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE).getBoolean(key(actor,id),false);}
 static void acknowledge(Context c,String actor,String id){c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().putBoolean(key(actor,id),true).apply();}
}
