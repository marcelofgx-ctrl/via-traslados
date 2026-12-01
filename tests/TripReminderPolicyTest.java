package uy.viatraslados.conductor;
public class TripReminderPolicyTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){long at=TripReminderPolicy.departure("2026-12-02","01:30");check(at==java.time.Instant.parse("2026-12-02T04:30:00Z").getEpochSecond());check(TripReminderPolicy.eligible("confirmed","a","a","2026-12-02","01:30",at-7200));check(!TripReminderPolicy.eligible("confirmed","a","a","2026-12-02","01:30",at-7201));check(!TripReminderPolicy.eligible("cancelled","a","a","2026-12-02","01:30",at-3600));check(!TripReminderPolicy.eligible("confirmed","b","a","2026-12-02","01:30",at-3600));check(!TripReminderPolicy.eligible("confirmed","a","a","2026-12-02","01:30",at));check(!TripReminderPolicy.eligible("confirmed","a","a","bad","01:30",at-3600));System.out.println("Trip reminder policy OK");}
}
