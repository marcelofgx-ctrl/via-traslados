package uy.viatraslados.conductor;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import org.json.JSONObject;
import okhttp3.*;
import java.util.concurrent.TimeUnit;

/** Independent best-effort Android background checks. No foreground service, no UI authentication bypass. */
public final class UpdateCheckJob extends JobService {
    static final String OPEN="uy.viatraslados.OPEN_UPDATE", CHANNEL="via_app_updates_v1";
    static final int JOB=41260, NOTICE=41261;
    static volatile boolean foreground;
    private volatile long runGeneration;
    private Thread worker;
    private static final String BASE="https://via-traslados-api.marcelof-gx.workers.dev";
    private static final OkHttpClient HTTP=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
        .readTimeout(15,TimeUnit.SECONDS).callTimeout(20,TimeUnit.SECONDS).build();
    static boolean openIntent(Intent i){return i!=null&&OPEN.equals(i.getAction());}
    static void schedule(Context c){
        if(!BuildConfig.VIA_PRODUCTION)return;
        try{
            JobScheduler js=c.getSystemService(JobScheduler.class);
            if(js!=null&&js.getPendingJob(JOB)==null)js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,UpdateCheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build());
        }catch(RuntimeException ignored){}
    }
    static void cancelNotice(Context c){NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm!=null)nm.cancel(NOTICE);}
    static void cancel(Context c){
        try{JobScheduler js=c.getSystemService(JobScheduler.class);if(js!=null)js.cancel(JOB);}catch(RuntimeException ignored){}
        cancelNotice(c);
    }
    static void ensureChannel(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(nm!=null)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Actualizaciones de Vía Traslados",NotificationManager.IMPORTANCE_DEFAULT));
    }
    @Override public boolean onStartJob(JobParameters params){
        if(!BuildConfig.VIA_PRODUCTION)return false;
        final long run=++runGeneration;
        worker=new Thread(()->{boolean retry=false;try{retry=!check(run);}catch(Exception e){retry=true;}finally{if(run==runGeneration)jobFinished(params,retry);}},"via-update-check");
        worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){runGeneration++;if(worker!=null)worker.interrupt();return true;}
    private boolean current(StaffSession.Saved expected,long run,long epoch){
        StaffSession.Saved now=StaffSession.read(this);
        return run==runGeneration&&epoch==StaffSession.updateEpoch()&&now!=null&&expected.actor.equals(now.actor);
    }
    private JSONObject getRelease(String token)throws Exception{
        Request q=new Request.Builder().url(BASE+"/api/app/version").header("Authorization","Bearer "+token)
            .header("Cache-Control","no-cache").header("Accept","application/json").build();
        try(Response r=HTTP.newCall(q).execute()){
            if(r.code()==401||r.code()==403)throw new SecurityException("authorization");
            if(!r.isSuccessful()||r.body()==null)throw new java.io.IOException("version endpoint");
            return new JSONObject(r.body().string()).optJSONObject("release");
        }
    }
    private boolean report(StaffSession.Saved saved,long run,long epoch,String token,int installed,String version,int target,String stage,String detail)throws Exception{
        if(!current(saved,run,epoch))return false;
        JSONObject p=new JSONObject().put("code",installed).put("version",version);
        if(target>0)p.put("target",target).put("stage",stage).put("detail",detail);
        Request req=new Request.Builder().url(BASE+"/api/app/version/report").header("Authorization","Bearer "+token)
            .post(RequestBody.create(p.toString(),MediaType.get("application/json; charset=utf-8"))).build();
        try(Response r=HTTP.newCall(req).execute()){return r.isSuccessful();}
    }
    private boolean check(long run)throws Exception{
        long epoch=StaffSession.updateEpoch();
        StaffSession.Saved saved=StaffSession.read(this);
        if(saved==null){cancelNotice(this);return true;}
        StaffSession.Result auth=StaffSession.renew(this,saved,"");
        if(!auth.ok())return auth.denied();
        if(!current(saved,run,epoch))return true;
        JSONObject r;
        try{r=getRelease(auth.token);}catch(SecurityException e){
            StaffSession.Saved latest=StaffSession.read(this);if(!current(saved,run,epoch)||latest==null)return true;
            auth=StaffSession.renew(this,latest,auth.token);if(!auth.ok())return auth.denied();
            r=getRelease(auth.token);
        }
        if(!current(saved,run,epoch))return true;
        int installed=BuildConfig.VERSION_CODE;String version=BuildConfig.VERSION_NAME;
        if(!AppUpdateFlow.validRelease(r,installed)){
            cancelNotice(this);return report(saved,run,epoch,auth.token,installed,version,0,"","");
        }
        int target=r.optInt("code");
        if(!report(saved,run,epoch,auth.token,installed,version,target,"detected",""))return false;
        if(foreground||!current(saved,run,epoch))return true;
        ensureChannel(this);NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm==null||!nm.areNotificationsEnabled()||
            (Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)||
            (nm.getNotificationChannel(CHANNEL)!=null&&nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)){
            report(saved,run,epoch,auth.token,installed,version,target,"permission_blocked","notifications");return true;
        }
        android.content.SharedPreferences prefs=getSharedPreferences("via_updates_v38",MODE_PRIVATE);
        long now=System.currentTimeMillis(),delay="recommended".equals(r.optString("mode"))?3600000L:86400000L;
        if(now<prefs.getLong(AppUpdateFlow.preferenceKey(saved.actor,"remind",target),0)||now<prefs.getLong(AppUpdateFlow.preferenceKey(saved.actor,"notice",target),0)+delay)return true;
        PendingIntent open=PendingIntent.getActivity(this,NOTICE,new Intent(this,MainActivity.class).setAction(OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification note=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.driver_icon)
            .setContentTitle("Vía Traslados · ¡Actualizá tu app!")
            .setContentText("La versión "+AppUpdateFlow.displayVersion(r.optString("version"))+" está lista. Actualizá cuando puedas.")
            .setStyle(new Notification.BigTextStyle().bigText("Nueva versión "+AppUpdateFlow.displayVersion(r.optString("version"))+". Abrí Vía Traslados para descargar e instalar la actualización. Tus datos se mantienen."))
            .setContentIntent(open).addAction(new Notification.Action.Builder(android.R.drawable.stat_sys_download,"Actualizar",open).build())
            .setAutoCancel(true).setOnlyAlertOnce(false).setVisibility(Notification.VISIBILITY_PRIVATE).build();
        if(current(saved,run,epoch)&&!foreground){
            nm.notify(NOTICE,note);prefs.edit().putLong(AppUpdateFlow.preferenceKey(saved.actor,"notice",target),now).apply();
            report(saved,run,epoch,auth.token,installed,version,target,"notice_posted","");
        }
        return true;
    }
}
