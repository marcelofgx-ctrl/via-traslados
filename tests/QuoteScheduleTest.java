package uy.viatraslados.conductor;
import org.json.JSONArray;
import org.json.JSONObject;

public final class QuoteScheduleTest {
    static JSONObject row(String id,String state,String time)throws Exception {
        return new JSONObject().put("id",id).put("date","2030-06-03").put("time",time)
            .put("assignedDriverId","driver").put("status",state);
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        JSONObject target=row("new","requested","10:00");
        JSONObject prior=row("prior","quoted","08:30");
        JSONObject next=row("next","confirmed","11:30");
        JSONArray trips=new JSONArray().put(target).put(prior).put(next)
            .put(row("foreign","quoted","10:00").put("assignedDriverId","other"))
            .put(row("closed","completed","10:00")).put(row("cancel","cancelled","10:00"))
            .put(row("wrong","confirmed","bad time"));
        check(QuoteSchedule.conflicts(target,trips,"driver").isEmpty());
        check(QuoteSchedule.pending(trips,"driver",0)==1);
        prior.put("time","08:31");
        next.put("time","11:29");
        check(QuoteSchedule.conflicts(target,trips,"driver").size()==2);
        check(QuoteSchedule.conflicts(target,trips,"driver").get(0)==prior);
        check(QuoteSchedule.conflicts(target,trips,"").isEmpty());
        check(QuoteSchedule.conflicts(null,trips,"driver").isEmpty());
        prior.put("status","cancelled");
        next.put("assignedDriverId","other");
        check(QuoteSchedule.conflicts(target,trips,"driver").isEmpty());
        check(QuoteSchedule.pending(trips,"driver",0)==0);
        JSONObject night=row("night","in_progress","23:50").put("date","2030-06-02")
            .put("route",new JSONObject().put("durationMinutes",120));
        target.put("time","02:19");
        trips.put(night);
        check(QuoteSchedule.conflicts(target,trips,"driver").get(0)==night);
        target.put("time","02:20");
        check(QuoteSchedule.conflicts(target,trips,"driver").isEmpty());
        check(QuoteSchedule.rejected(409,"Tenés otro viaje en ese horario"));
        check(!QuoteSchedule.rejected(400,"Tenés otro viaje en ese horario"));
        check(!QuoteSchedule.rejected(409,"Ya recibió una propuesta"));
        System.out.println("QUOTE_SCHEDULE_OK");
    }
}
