package uy.viatraslados.conductor;
import android.content.Context;
import org.json.JSONObject;
final class AcceptanceNotice {
 static final String PREF="via_acceptance_alerts_v372";
 static boolean eligible(JSONObject r,String actor){
  return r!=null&&(!BuildConfig.VIA_PRODUCTION||ReservationClock.offerActive(r,System.currentTimeMillis()/1000))&&AcceptanceAlertPolicy.eligible(actor,r.optString("assignedDriverId"),r.optString("status"),r.optString("id"));
 }
 static String key(String actor,String id){return AcceptanceAlertPolicy.key(actor,id);}
 static boolean seen(Context c,String actor,String id){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE).getBoolean(key(actor,id),false);}
 static void acknowledge(Context c,String actor,String id){c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().putBoolean(key(actor,id),true).apply();}
}
