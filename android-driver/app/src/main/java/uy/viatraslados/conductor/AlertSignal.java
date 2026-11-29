package uy.viatraslados.conductor;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;

/** Repeated local sound and vibration, honoring notification settings. */
final class AlertSignal {
    static final String CHANNEL="via_new_requests_premium_v2";
    private static final String SIGNALS="via_alert_signal_v2",POSTED="via_alert_posted_v1";
    private static final long[] PULSE={0,1200,200,1200,200,1200,200,1400};
    static final long REPEAT_MS=6200;
    private static Ringtone tone;
    private static MediaPlayer player;
    private static Vibrator motor;
    private static Uri sound(Context c){return Uri.parse("android.resource://"+c.getPackageName()+"/raw/via_alert");}
    private static AudioAttributes attrs(){return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();}
    static void ensureChannel(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm==null)return;
        if(nm.getNotificationChannel(CHANNEL)!=null)return;
        NotificationChannel ch=new NotificationChannel(CHANNEL,"Nuevas solicitudes · alerta premium",NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Aviso sonoro y vibración para solicitudes de traslado");ch.setSound(sound(c),attrs());ch.enableVibration(true);ch.setVibrationPattern(PULSE);nm.createNotificationChannel(ch);
    }
    static boolean wasSounded(Context c,String key){return c.getSharedPreferences(SIGNALS,Context.MODE_PRIVATE).getBoolean(key,false)||c.getSharedPreferences(POSTED,Context.MODE_PRIVATE).getBoolean(key,false);}
    static void markSounded(Context c,String key){c.getSharedPreferences(SIGNALS,Context.MODE_PRIVATE).edit().putBoolean(key,true).apply();}
    static void playInside(Context c,String key){
        if(key.isEmpty())return;
        if(replayExternal(c))markSounded(c,key);
    }
    static String diagnostic(Context c){
        ensureChannel(c);NotificationManager nm=c.getSystemService(NotificationManager.class);
        AudioManager audio=c.getSystemService(AudioManager.class);
        if(nm==null||!nm.areNotificationsEnabled())return "Notificaciones desactivadas en Android.";
        NotificationChannel ch=nm.getNotificationChannel(CHANNEL);
        if(ch==null||ch.getImportance()<NotificationManager.IMPORTANCE_DEFAULT)return "El canal de avisos está en silencio o desactivado.";
        if(nm.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL)return "No molestar está activo.";
        if(audio==null)return "Audio no disponible.";
        if(audio.getRingerMode()==AudioManager.RINGER_MODE_SILENT)return "El teléfono está en silencio.";
        boolean sound=audio.getRingerMode()==AudioManager.RINGER_MODE_NORMAL&&ch.getSound()!=null&&audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION)>0;
        Vibrator device=null;try{if(Build.VERSION.SDK_INT>=31){VibratorManager vm=c.getSystemService(VibratorManager.class);device=vm==null?null:vm.getDefaultVibrator();}else device=c.getSystemService(Vibrator.class);}catch(RuntimeException ignored){}
        boolean vibration=ch.shouldVibrate()&&device!=null&&device.hasVibrator();
        return "Sonido: "+(sound?"habilitado":"desactivado por ajustes de Android")+" · Vibración: "+(vibration?"habilitada":"desactivada en el canal o motor no disponible")+".";
    }
    static boolean replayExternal(Context c){
        ensureChannel(c);NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(nm==null||!nm.areNotificationsEnabled()||nm.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL)return false;
        NotificationChannel ch=nm.getNotificationChannel(CHANNEL);
        AudioManager audio=c.getSystemService(AudioManager.class);
        if(ch==null||ch.getImportance()<NotificationManager.IMPORTANCE_DEFAULT||audio==null||audio.getRingerMode()==AudioManager.RINGER_MODE_SILENT)return false;
        stop(c);
        boolean played=false;
        if(audio.getRingerMode()==AudioManager.RINGER_MODE_NORMAL&&ch.getSound()!=null&&audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION)>0){
            try {
                player=new MediaPlayer();player.setAudioAttributes(attrs());
                player.setDataSource(c,ch.getSound());player.setLooping(false);player.prepare();player.start();played=true;
            }catch(Exception e){
                releasePlayer();
                try{tone=RingtoneManager.getRingtone(c,ch.getSound());if(tone!=null){tone.setAudioAttributes(attrs());tone.play();played=true;}}catch(RuntimeException ignored){}
            }
            if(!played){
                try{player=MediaPlayer.create(c,R.raw.via_alert,attrs(),0);if(player!=null){player.start();played=true;}}catch(RuntimeException ignored){releasePlayer();}
            }
        }
        if(ch.shouldVibrate()){
            try{
                if(Build.VERSION.SDK_INT>=31){VibratorManager vm=c.getSystemService(VibratorManager.class);motor=vm==null?null:vm.getDefaultVibrator();}else motor=c.getSystemService(Vibrator.class);
                if(motor!=null&&motor.hasVibrator()){
                    VibrationEffect effect=VibrationEffect.createWaveform(PULSE,-1);
                    if(Build.VERSION.SDK_INT>=33)motor.vibrate(effect,new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_NOTIFICATION).build());
                    else motor.vibrate(effect,attrs());
                    played=true;
                }
            }catch(RuntimeException ignored){}
        }
        return played;
    }
    private static void releasePlayer(){if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}}
    static void stop(Context c){releasePlayer();if(tone!=null){try{tone.stop();}catch(RuntimeException ignored){}tone=null;}if(motor!=null){try{motor.cancel();}catch(RuntimeException ignored){}motor=null;}}
}
