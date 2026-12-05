package uy.viatraslados.conductor;
import java.time.*;
final class TripReminderPolicy {
 static final ZoneId ZONE=ZoneId.of("America/Montevideo");
 static final long WINDOW_SECONDS=7200;
 static long departure(String date,String time){try{return LocalDateTime.of(LocalDate.parse(date),LocalTime.parse(time)).atZone(ZONE).toEpochSecond();}catch(RuntimeException e){return Long.MIN_VALUE;}}
 static boolean eligible(String status,String assigned,String account,String date,String time,long now){long at=departure(date,time);return "confirmed".equals(status)&&account!=null&&!account.isEmpty()&&account.equals(assigned)&&at>now&&at-now<=WINDOW_SECONDS;}
 static int stage(long seconds,int firstMinutes,int secondMinutes){if(seconds<=0)return 0;if(seconds<=secondMinutes*60L)return 2;if(seconds<=firstMinutes*60L)return 1;return 0;}
 static long secondsUntil(String date,String time,long now){long at=departure(date,time);return at==Long.MIN_VALUE?Long.MIN_VALUE:at-now;}
 static boolean ready(long seconds,int leadMinutes){return seconds!=Long.MIN_VALUE&&seconds<=leadMinutes*60L;}
 static String key(String id,String date,String time){return id+"|"+date+"|"+time;}
}
