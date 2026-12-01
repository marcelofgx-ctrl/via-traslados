package uy.viatraslados.conductor;
import java.time.*;
final class TripReminderPolicy {
 static final ZoneId ZONE=ZoneId.of("America/Montevideo");
 static final long WINDOW_SECONDS=7200;
 static long departure(String date,String time){try{return LocalDateTime.of(LocalDate.parse(date),LocalTime.parse(time)).atZone(ZONE).toEpochSecond();}catch(RuntimeException e){return Long.MIN_VALUE;}}
 static boolean eligible(String status,String assigned,String account,String date,String time,long now){long at=departure(date,time);return "confirmed".equals(status)&&account!=null&&!account.isEmpty()&&account.equals(assigned)&&at>now&&at-now<=WINDOW_SECONDS;}
 static String key(String id,String date,String time){return id+"|"+date+"|"+time;}
}
