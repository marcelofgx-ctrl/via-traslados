package uy.viatraslados.conductor;
import org.json.JSONObject;
final class ScheduleAlert {
    static long revision(JSONObject row){return row==null?0:Math.max(0,row.optLong("scheduleRevision",0));}
    static String eventId(JSONObject row){String id=row.optString("id","");long r=revision(row);return r>0?id+"-schedule-"+r:id;}
    static boolean changed(JSONObject row){return revision(row)>0&&row.optJSONObject("scheduleChange")!=null;}
    static String previous(JSONObject row){JSONObject c=row.optJSONObject("scheduleChange");return c==null?"":c.optString("oldDate")+" · "+c.optString("oldTime");}
    static String updated(JSONObject row){return row.optString("date")+" · "+row.optString("time");}
    static String order(JSONObject row){JSONObject c=row.optJSONObject("scheduleChange");return c==null?row.optString("created_at"):c.optString("changedAt",row.optString("created_at"));}
}
