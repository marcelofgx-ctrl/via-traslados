package uy.viatraslados.conductor;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

/** Personal new-request quiet hours, scoped to an authenticated account on this device.
 * Operational notices and the availability switch are deliberately independent. */
final class AlertHours {
    static final ZoneId ZONE=ZoneId.of("America/Montevideo");
    final boolean enabled;
    final int start,end,days;
    AlertHours(boolean enabled,int start,int end,int days){
        if(start<0||start>=1440||end<0||end>=1440||(days&~127)!=0||enabled&&(start==end||days==0))
            throw new IllegalArgumentException("Horario inválido");
        this.enabled=enabled;this.start=start;this.end=end;this.days=days;
    }
    static AlertHours defaults(){return new AlertHours(false,420,1320,127);}
    static boolean account(String id){return id!=null&&!id.trim().isEmpty();}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("via_personal_alert_hours_v1",Context.MODE_PRIVATE);}
    static AlertHours load(Context c,String id){
        if(!account(id))return defaults();
        try{
            SharedPreferences p=prefs(c);String k=id+":";
            return new AlertHours(p.getBoolean(k+"enabled",false),p.getInt(k+"start",420),p.getInt(k+"end",1320),p.getInt(k+"days",127));
        }catch(RuntimeException e){return defaults();}
    }
    boolean save(Context c,String id){
        if(!account(id))return false;String k=id+":";
        return prefs(c).edit().putBoolean(k+"enabled",enabled).putInt(k+"start",start).putInt(k+"end",end).putInt(k+"days",days).commit();
    }
    static boolean allowsNow(Context c,String id){return load(c,id).allows(ZonedDateTime.now(ZONE));}
    boolean allows(ZonedDateTime instant){
        if(!enabled)return true;
        ZonedDateTime local=instant.withZoneSameInstant(ZONE);
        return allows(local.getDayOfWeek().getValue()-1,local.getHour()*60+local.getMinute());
    }
    boolean allows(int mondayZero,int minute){
        if(!enabled)return true;
        if(mondayZero<0||mondayZero>6||minute<0||minute>=1440)return false;
        if(start<end)return selected(mondayZero)&&minute>=start&&minute<end;
        return minute>=start&&selected(mondayZero)||minute<end&&selected((mondayZero+6)%7);
    }
    private boolean selected(int d){return (days&(1<<d))!=0;}
    static String time(int minute){return String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60);}
    String currentStatus(){return statusAt(ZonedDateTime.now(ZONE));}
    String statusAt(ZonedDateTime instant){
        if(!enabled)return "Sin restricción horaria";
        ZonedDateTime local=instant.withZoneSameInstant(ZONE);
        int d=local.getDayOfWeek().getValue()-1,m=local.getHour()*60+local.getMinute();
        if(allows(d,m))return "Dentro del horario";
        int selectedDay=start>end&&m<end?(d+6)%7:d;
        if(!selected(selectedDay)){String[] names={"Lunes","Martes","Miércoles","Jueves","Viernes","Sábado","Domingo"};return names[selectedDay]+" no habilitado";}
        return "Fuera de la franja horaria";
    }
    String summary(){return enabled?time(start)+" – "+time(end)+(end<start?" (+1 día)":""):"Sin restricción horaria";}
}
