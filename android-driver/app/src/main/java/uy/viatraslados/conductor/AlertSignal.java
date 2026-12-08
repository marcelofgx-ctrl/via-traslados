package uy.viatraslados.conductor;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;

/** Local alert output; respect Android preferences, report each output independently. */
final class AlertSignal {
    static final String CHANNEL="via_new_requests_premium_v2";
    private static final String SIGNALS="via_alert_signal_v2",POSTED="via_alert_posted_v1";
    private static final long[] PULSE={0,1200,200,1200,200,1200,200,1400};
    static final long REPEAT_MS=6200;
    private static Ringtone tone;
    private static MediaPlayer player;
    private static Vibrator motor;
    static final class Result {
        final boolean sound,vibration;
        final String soundDetail,vibrationDetail;
        Result(boolean s,boolean v,String sd,String vd){sound=s;vibration=v;soundDetail=sd;vibrationDetail=vd;}
        boolean any(){return sound||vibration;}
        String summary(){return "Sonido: "+soundDetail+"\nVibración: "+vibrationDetail;}
    }
    private static Uri sound(Context c){return Uri.parse("android.resource://"+c.getPackageName()+"/raw/via_alert");}
    private static AudioAttributes attrs(){return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();}
    static void ensureChannel(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm==null)return;
        if(nm.getNotificationChannel(CHANNEL)!=null)return;
        NotificationChannel ch=new NotificationChannel(CHANNEL,"Nuevas solicitudes · alerta premium",NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Aviso sonoro y vibración para solicitudes de traslado");ch.setSound(sound(c),attrs());ch.enableVibration(true);ch.setVibrationPattern(PULSE);nm.createNotificationChannel(ch);
    }
    // POSTED records Android notification submission, not confirmed local playback.
    static boolean wasSounded(Context c,String key){return c.getSharedPreferences(SIGNALS,Context.MODE_PRIVATE).getBoolean(key,false);}
    static void markSounded(Context c,String key){c.getSharedPreferences(SIGNALS,Context.MODE_PRIVATE).edit().putBoolean(key,true).apply();}
    static void playInside(Context c,String key){
        if(key.isEmpty())return;
        if(replayExternal(c))markSounded(c,key);
    }
    private static Vibrator vibrator(Context c){
        try{if(Build.VERSION.SDK_INT>=31){VibratorManager vm=c.getSystemService(VibratorManager.class);return vm==null?null:vm.getDefaultVibrator();}return c.getSystemService(Vibrator.class);}catch(RuntimeException e){return null;}
    }
    private static String blocked(Context c,NotificationManager nm,NotificationChannel ch,AudioManager audio){
        if(nm==null||!nm.areNotificationsEnabled())return "notificaciones desactivadas en Android";
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return "permiso de notificaciones denegado";
        if(ch==null||ch.getImportance()<NotificationManager.IMPORTANCE_DEFAULT)return "canal silencioso o desactivado";
        int filter=nm.getCurrentInterruptionFilter();
        if(filter!=NotificationManager.INTERRUPTION_FILTER_ALL&&!(filter==NotificationManager.INTERRUPTION_FILTER_PRIORITY&&ch.canBypassDnd()))return "No molestar activo";
        if(audio==null)return "servicio de audio no disponible";
        if(audio.getRingerMode()==AudioManager.RINGER_MODE_SILENT)return "teléfono en silencio";
        return "";
    }
    private static String soundBlocked(AudioManager a,NotificationChannel ch){
        if(a.getRingerMode()!=AudioManager.RINGER_MODE_NORMAL)return "modo vibración del teléfono";
        if(ch.getSound()==null)return "sonido desactivado en el canal";
        if(a.getStreamVolume(AudioManager.STREAM_NOTIFICATION)<=0)return "volumen de notificaciones en cero";
        return "";
    }
    private static String vibrationBlocked(NotificationChannel ch,Vibrator v){
        if(!ch.shouldVibrate())return "desactivada en el canal";
        if(v==null||!v.hasVibrator())return "motor no disponible";
        return "";
    }
    static String diagnostic(Context c){
        ensureChannel(c);NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=nm==null?null:nm.getNotificationChannel(CHANNEL);
        AudioManager a=c.getSystemService(AudioManager.class);
        String b=blocked(c,nm,ch,a);
        if(!b.isEmpty())return new Result(false,false,b,b).summary();
        String s=soundBlocked(a,ch),v=vibrationBlocked(ch,vibrator(c));
        return new Result(false,false,s.isEmpty()?"habilitado · volumen "+a.getStreamVolume(AudioManager.STREAM_NOTIFICATION)+"/"+a.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION):s,v.isEmpty()?"habilitada":v).summary();
    }
    static boolean replayExternal(Context c){return play(c,true,true).any();}
    static Result play(Context c,boolean requestSound,boolean requestVibration){
        ensureChannel(c);NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=nm==null?null:nm.getNotificationChannel(CHANNEL);
        AudioManager a=c.getSystemService(AudioManager.class);
        String b=blocked(c,nm,ch,a);
        if(!b.isEmpty())return new Result(false,false,requestSound?b:"no probada",requestVibration?b:"no probada");
        stop(c);
        boolean s=false,v=false;String sd=requestSound?soundBlocked(a,ch):"no probado";
        Vibrator device=vibrator(c);String vd=requestVibration?vibrationBlocked(ch,device):"no probada";
        if(requestSound&&sd.isEmpty()){
            Uri selected=ch.getSound();
            try{
                // Stable packaged resource first for our default URI; custom tones retain user choice.
                if(sound(c).equals(selected)){
                    player=MediaPlayer.create(c,R.raw.via_alert,attrs(),0);
                    if(player!=null){player.setLooping(false);player.start();s=true;}
                }else{
                    player=new MediaPlayer();player.setAudioAttributes(attrs());player.setDataSource(c,selected);player.setLooping(false);player.prepare();player.start();s=true;
                }
            }catch(Exception e){releasePlayer();}
            if(!s){
                releasePlayer();
                try{tone=RingtoneManager.getRingtone(c,selected);if(tone!=null){tone.setAudioAttributes(attrs());tone.play();s=tone.isPlaying();}}catch(RuntimeException ignored){}
            }
            if(!s&&sound(c).equals(selected)){
                try{player=MediaPlayer.create(c,R.raw.via_alert,attrs(),0);if(player!=null){player.start();s=true;}}catch(RuntimeException ignored){releasePlayer();}
            }
            sd=s?"reproducción iniciada":"Android no pudo reproducir el tono";
        }
        if(requestVibration&&vd.isEmpty()){
            try{
                motor=device;VibrationEffect effect=VibrationEffect.createWaveform(PULSE,-1);
                if(Build.VERSION.SDK_INT>=33)motor.vibrate(effect,new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_NOTIFICATION).build());
                else motor.vibrate(effect,attrs());
                v=true;
            }catch(RuntimeException ignored){}
            vd=v?"secuencia solicitada al motor":"Android rechazó la vibración";
        }
        return new Result(s,v,sd,vd);
    }
    private static void releasePlayer(){if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}}
    static void stop(Context c){releasePlayer();if(tone!=null){try{tone.stop();}catch(RuntimeException ignored){}tone=null;}if(motor!=null){try{motor.cancel();}catch(RuntimeException ignored){}motor=null;}}
}
