package uy.viatraslados.conductor;
import java.time.*;
public final class AlertHoursTest {
  static void yes(boolean b){if(!b)throw new AssertionError("expected true");}
  static void no(boolean b){yes(!b);}
  static void invalid(int start,int end,int days){try{new AlertHours(true,start,end,days);throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expected){}}
  public static void main(String[] args){
    AlertHours defaults=AlertHours.defaults();yes(defaults.allows(0,0));yes(defaults.allows(6,1439));
    AlertHours weekdays=new AlertHours(true,420,1320,31);
    no(weekdays.allows(0,419));yes(weekdays.allows(0,420));yes(weekdays.allows(4,1319));no(weekdays.allows(4,1320));no(weekdays.allows(5,800));
    AlertHours overnight=new AlertHours(true,1320,420,1<<4);
    no(overnight.allows(4,1319));yes(overnight.allows(4,1320));yes(overnight.allows(5,419));no(overnight.allows(5,420));no(overnight.allows(5,1320));
    AlertHours sunday=new AlertHours(true,1380,120,64);yes(sunday.allows(0,119));no(sunday.allows(0,120));no(sunday.allows(6,1379));
    yes(weekdays.allows(ZonedDateTime.parse("2026-12-07T10:00:00Z")));no(weekdays.allows(ZonedDateTime.parse("2026-12-07T09:59:00Z")));
    invalid(420,420,127);invalid(420,1320,0);invalid(-1,1320,127);invalid(420,1440,127);invalid(420,1320,128);
    yes("07:00".equals(AlertHours.time(420)));yes("22:00 – 07:00 (+1 día)".equals(overnight.summary()));
    System.out.println("ALERT_HOURS_BOUNDARIES_OVERNIGHT_DAYS_UYT_OK");
  }
}