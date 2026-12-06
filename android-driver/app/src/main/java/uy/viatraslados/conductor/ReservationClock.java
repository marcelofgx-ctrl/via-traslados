package uy.viatraslados.conductor;
import org.json.JSONObject;
/** Read-only projection: never silently marks a confirmed ride cancelled or completed. */
final class ReservationClock {
 private ReservationClock(){}
 static boolean openOffer(String state){return "requested".equals(state)||"quoted".equals(state)||"accepted".equals(state);}
 static long scheduled(JSONObject r){return r==null?Long.MIN_VALUE:TripReminderPolicy.departure(r.optString("date"),r.optString("time"));}
 static boolean overdue(JSONObject r,long now){long t=scheduled(r);return t!=Long.MIN_VALUE&&t<=now;}
 static boolean review(JSONObject r,long now){if(r==null)return false;String s=r.optString("status");return (openOffer(s)||"confirmed".equals(s))&&(overdue(r,now)||scheduled(r)==Long.MIN_VALUE);}
 static boolean offerActive(JSONObject r,long now){return r!=null&&openOffer(r.optString("status"))&&!review(r,now);}
 static String reviewLabel(JSONObject r,long now){if(!review(r,now))return "";if(scheduled(r)==Long.MIN_VALUE)return "Horario a revisar";switch(r.optString("status")){case "requested":return "Vencida · Sin cotizar";case "quoted":return "Vencida · Sin aceptar";case "accepted":return "Vencida · Sin confirmar";default:return "Vencida · Por revisar";}}
}
