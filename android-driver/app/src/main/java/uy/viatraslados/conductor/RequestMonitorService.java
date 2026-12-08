package uy.viatraslados.conductor;

import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.provider.Settings;
import org.json.*;
import java.util.concurrent.*;
import java.util.*;
import okhttp3.*;

/** Temporary production pilot, opt-in, session bearer only in RAM. No FCM or reservation writes. */
public final class RequestMonitorService extends Service {
    private static final String API=(BuildConfig.VIA_DRIVER_PROFILE_QA?"https://via-traslados-api-v36-qa.marcelof-gx.workers.dev":"https://via-traslados-api.marcelof-gx.workers.dev")+"/api/operator/requests";
    private static final String PREF="via_driver_monitor_v1",SEEN="via_new_request_alerts_v351",ONGOING="via_monitor_v1",ALERTS=AlertSignal.CHANNEL;
    private static final String STOP="uy.viatraslados.STOP_MONITOR";
    private static final int MONITOR_ID=3540,ALERT_ID=3541;
    private static volatile boolean foreground=false;
    private static volatile String activeActor="";
    private static volatile boolean running=false;
    private static volatile String state="reactivar externo";
    private static volatile RequestMonitorService instance;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private View overlay;
    private TextView overlayTitle,tabTitle,arrow,peekHint;
    private View peekBell,normalBell,peekDivider;
    private static volatile String[] driverDisplay={"",""};
    static void setDriverName(String account,String name){driverDisplay=new String[]{account,PremiumAlertCard.firstName(name)};}
    private String driverName(){String[] value=driverDisplay;return actor.equals(value[0])?value[1]:"";}
    private boolean signalActive=false;
    private int navBottom=0;
        private boolean replaying=false;
    private final Runnable repeatSignal=()->repeatExternalSignal();
    private LinearLayout overlayBody;
    private WindowManager.LayoutParams overlayParams;
    private int latestPending=0;
    private boolean acceptanceBatch=false;
    private String acceptanceSignature="";
    private int stage=OverlayStages.PEEK;
    private JSONObject selected;
    private String selectedKey="",dismissedKey="";
    private ScrollView detailScroll;
    private LinearLayout summaryBody,fullBody,overlayActions;
    private TextView openButton;
    private List<JSONObject> pendingRows=Collections.emptyList();
    private int selectedIndex=0;
    private String eventKey(JSONObject r,boolean accepted){return accepted?"accepted:"+r.optString("id"):"request:"+ScheduleAlert.eventId(r);}
    private void refreshOverlayData(String a,boolean accepted,List<JSONObject> rows,boolean fresh){
        if(!valid(a)||foreground)return;
        if(!accepted&&!AlertHours.allowsNow(this,a)){quietRequests(a);return;}
        if(BuildConfig.VIA_PRODUCTION){List<JSONObject> current=new ArrayList<>();for(JSONObject row:rows)if(ReservationClock.offerActive(row,System.currentTimeMillis()/1000))current.add(row);rows=current;}
        if(acceptanceBatch!=accepted){removeOverlay();dismissedKey="";}
        acceptanceBatch=accepted;
        List<JSONObject> unseen=new ArrayList<>();for(JSONObject r:rows){String id=r.optString("id");if(accepted?!AcceptanceNotice.seen(this,a,id):!getSharedPreferences(SEEN,MODE_PRIVATE).getBoolean(RequestAlertQueue.key(a,ScheduleAlert.eventId(r)),false))unseen.add(r);}rows=unseen;
        pendingRows=rows;latestPending=rows.size();
        if(rows.isEmpty()||!canPresent(a)){removeOverlay();return;}
        int index=0;
        for(int i=0;i<rows.size();i++)if(eventKey(rows.get(i),accepted).equals(selectedKey)){index=i;break;}
        JSONObject next=rows.get(index);String key=eventKey(next,accepted);
        if(key.equals(dismissedKey)&&rows.size()>1){
            for(int i=0;i<rows.size();i++)if(!eventKey(rows.get(i),accepted).equals(dismissedKey)){index=i;next=rows.get(i);key=eventKey(next,accepted);break;}
        }
        selectedIndex=index;
        if(key.equals(dismissedKey)){removeOverlay();return;}
        boolean changed=!key.equals(selectedKey);
        boolean contentChanged=selected==null||!selected.toString().equals(next.toString());
        selected=next;selectedKey=key;
        if(overlay==null){if(fresh)presentBatch(a,rows.size());else showOverlay(a,rows.size());}
        else {updateOverlay(rows.size());if(contentChanged||changed){populateDetails();if(stage>0)setStage(stage);}if(fresh&&(changed||!signalActive))startExternalRepeat();}
    }
    private static final String REVIEW="uy.viatraslados.REVIEW_REQUESTS";
    static boolean reviewIntent(Intent i){return i!=null&&REVIEW.equals(i.getAction());}
    private String batchTag(String a){return "via_batch_"+a;}
    private void quietRequests(String a){
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm!=null){nm.cancel(batchTag(a),ALERT_ID);for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())if(n.getId()==ALERT_ID&&n.getTag()!=null&&n.getTag().startsWith("via_req_"+a+"_"))nm.cancel(n.getTag(),ALERT_ID);}
        ui.post(()->{if(valid(a)&&!acceptanceBatch&&!AlertHours.allowsNow(this,a)){latestPending=0;removeOverlay();selected=null;selectedKey="";pendingRows=Collections.emptyList();}});
    }

    static String status(){return state;}
    static boolean validBearer(String value){return value!=null&&!value.isEmpty()&&value.length()<=8192&&value.chars().noneMatch(ch->ch<=32||ch==127);}
    static void updateToken(String id,String value){RequestMonitorService service=instance;if(service!=null&&runningFor(id)&&validBearer(value))service.token=value;}
    private static volatile String nextActor="",nextToken="";
    private ScheduledExecutorService executor;
    private volatile boolean stopped=false;
    private String actor="";private volatile String token="";private long preparationSyncAt=0;
    private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS).callTimeout(20,TimeUnit.SECONDS).build();
    static void setForeground(boolean on){foreground=on;RequestMonitorService service=instance;if(on&&service!=null)service.ui.post(()->{service.latestPending=0;service.removeOverlay();service.selected=null;service.selectedKey="";service.pendingRows=Collections.emptyList();clearAlerts(service);});}
    static boolean runningFor(String id){return running&&!id.isEmpty()&&id.equals(activeActor);}
    static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,MODE_PRIVATE);}
    static boolean desired(Context c,String id){return id!=null&&!id.isEmpty()&&prefs(c).getBoolean("available_"+id,false);}
    static boolean autoOpen(Context c,String id){return id!=null&&!id.isEmpty()&&prefs(c).getBoolean("auto_open_"+id,false);}
    static void setAutoOpen(Context c,String id,boolean on){if(id!=null&&!id.isEmpty())prefs(c).edit().putBoolean("auto_open_"+id,on).apply();}
    static void setDesired(Context c,String id,boolean on){if(id!=null&&!id.isEmpty())prefs(c).edit().putBoolean("available_"+id,on).apply();}
    static void start(Context c,String id,String bearer){
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||id==null||id.isEmpty()||!validBearer(bearer)){state="sesión no válida";return;}
        state="iniciando monitoreo";
        // Keep credentials out of Intent extras, saved state, logs and SharedPreferences.
        nextActor=id;nextToken=bearer;
        try{c.startForegroundService(new Intent(c,RequestMonitorService.class));}
        catch(RuntimeException e){state="inicio restringido por Android";nextActor="";nextToken="";throw e;}
    }
    static void stop(Context c){driverDisplay=new String[]{"",""};state="reactivar externo";nextActor="";nextToken="";c.stopService(new Intent(c,RequestMonitorService.class));}
    static void stopIfOther(Context c,String id){if(running&&!activeActor.equals(id)){stop(c);clearAlerts(c);}}
    static String tag(String actor,String id){return "via_req_"+actor+"_"+id;}
    static void cancelAlert(Context c,String actor,String id){NotificationManager n=c.getSystemService(NotificationManager.class);if(n!=null)n.cancel(tag(actor,id),ALERT_ID);}
    static void cancelAcceptance(Context c,String actor){NotificationManager n=c.getSystemService(NotificationManager.class);if(n!=null)n.cancel("via_accepted_"+actor,ALERT_ID);}
    static void clearAlerts(Context c){NotificationManager n=c.getSystemService(NotificationManager.class);if(n!=null)for(android.service.notification.StatusBarNotification a:n.getActiveNotifications())if(a.getId()==ALERT_ID)n.cancel(a.getTag(),ALERT_ID);}
    @Override public void onCreate(){super.onCreate();instance=this;}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&STOP.equals(intent.getAction())){setDesired(this,actor,false);clearAlerts(this);shutdown();return START_NOT_STICKY;}
        final String a=nextActor,t=nextToken;nextActor="";nextToken="";
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||a.isEmpty()||!validBearer(t)||!desired(this,a)){state="sesión no disponible";shutdown();return START_NOT_STICKY;}
        if(executor!=null)executor.shutdownNow();
        if(!a.equals(actor)){removeOverlay();selected=null;selectedKey="";dismissedKey="";pendingRows=Collections.emptyList();acceptanceSignature="";}
        actor=a;token=t;stopped=false;activeActor=a;preparationSyncAt=0;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(ONGOING,"Disponibilidad de Vía Traslados",NotificationManager.IMPORTANCE_LOW));
        AlertSignal.ensureChannel(this);
        NotificationChannel quiet=new NotificationChannel("via_requests_quiet_v2","Solicitudes ya avisadas",NotificationManager.IMPORTANCE_LOW);quiet.setSound(null,null);quiet.enableVibration(false);nm.createNotificationChannel(quiet);
        PendingIntent stop=PendingIntent.getService(this,3540,new Intent(this,RequestMonitorService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification ongoing=new Notification.Builder(this,ONGOING).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Vía Traslados · Disponible")
          .setContentText("Monitoreo de solicitudes activo").setContentIntent(open()).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
          .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"No disponible",stop).build()).build();
        try{startForeground(MONITOR_ID,ongoing);running=true;state="activo";}
        catch(RuntimeException e){state="servicio restringido por Android";shutdown();return START_NOT_STICKY;}
        executor=Executors.newSingleThreadScheduledExecutor();
        executor.scheduleWithFixedDelay(()->poll(a),2,25,TimeUnit.SECONDS);
        return START_NOT_STICKY;
    }
    private PendingIntent open(){return PendingIntent.getActivity(this,3541,new Intent(this,MainActivity.class).setAction(REVIEW).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private boolean valid(String a){return !stopped&&running&&a.equals(activeActor)&&desired(this,a);}
    private void poll(String a){
        if(!valid(a)||foreground)return;
        if(!AlertHours.allowsNow(this,a))quietRequests(a);
        String t=token;
        try(Response r=client.newCall(new Request.Builder().url(API).header("Authorization","Bearer "+t).header("Accept","application/json").header("Cache-Control","no-cache").build()).execute()){
            if(!valid(a)||foreground)return;
            if(r.code()==401||r.code()==403){
                if(!t.equals(token))return;
                if(BuildConfig.VIA_PRODUCTION){
                    StaffSession.Saved saved=StaffSession.read(this);
                    if(saved!=null&&a.equals(saved.actor)){
                        StaffSession.Result renewed=StaffSession.renew(getApplicationContext(),saved,t);
                        if(!valid(a)||!t.equals(token))return;
                        if(renewed.ok()){token=renewed.token;state="activo";return;}
                        if(!renewed.denied()){state="reconectando sesión";return;}
                    }
                }
                ui.post(()->{if(valid(a)&&t.equals(token)){state="sesión expirada · volver a ingresar";shutdown();}});return;
            }
            if(!r.isSuccessful()||r.body()==null||r.body().contentLength()>2000000)return;
            String raw=r.body().string();if(raw.length()>2000000)return;
            JSONArray rows=new JSONArray(raw);
            long tick=android.os.SystemClock.elapsedRealtime();
            if(preparationSyncAt==0||tick-preparationSyncAt>=60000){
                preparationSyncAt=tick;
                String settings=API.replace("/api/operator/requests","/api/staff/trip-preparation");
                try(Response settingsResponse=client.newCall(new Request.Builder().url(settings).header("Authorization","Bearer "+t).header("Cache-Control","no-cache").build()).execute()){
                    if(valid(a)&&t.equals(token)&&settingsResponse.isSuccessful()&&settingsResponse.body()!=null){
                        String config=settingsResponse.body().string();if(config.length()<=4096)TripReminderNotice.applyGlobal(this,new JSONObject(config).optJSONObject("config"));
                    }
                }catch(Exception ignored){}
            }
            if(!valid(a)||foreground)return;
            android.content.SharedPreferences seen=getSharedPreferences(SEEN,MODE_PRIVATE),posted=getSharedPreferences("via_alert_posted_v1",MODE_PRIVATE);
            NotificationManager nm=getSystemService(NotificationManager.class);if(nm==null||!nm.areNotificationsEnabled())return;
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
            // Each due stage has its own notification. Remove stale notifications after
            // cancellation, reassignment, departure, acknowledgement or rescheduling.
            String reminderPrefix="via_reminder_"+a+"_";
            Set<String> activeReminders=new HashSet<>();
            for(JSONObject reminder:TripReminderNotice.due(this,rows,a)){
                String reminderTag=reminderPrefix+TripReminderNotice.key(reminder);
                activeReminders.add(reminderTag);
                if(TripReminderNotice.posted(this,a,reminder)||!valid(a)||foreground)continue;
                Notification notice=new Notification.Builder(this,ALERTS).setSmallIcon(R.drawable.driver_icon)
                    .setContentTitle("Vía Traslados · "+TripReminderNotice.label(this,a,reminder))
                    .setContentText(PremiumAlertCard.date(reminder)+" · "+PremiumAlertCard.time(reminder)+" · Revisá tu traslado.")
                    .setCategory(Notification.CATEGORY_REMINDER).setContentIntent(open()).setAutoCancel(true)
                    .setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
                if(valid(a)&&!foreground){nm.notify(reminderTag,ALERT_ID,notice);TripReminderNotice.markPosted(this,a,reminder);}
            }
            for(android.service.notification.StatusBarNotification notice:nm.getActiveNotifications()){
                String tag=notice.getTag();
                if(notice.getId()==ALERT_ID&&tag!=null&&tag.startsWith(reminderPrefix)&&!activeReminders.contains(tag))nm.cancel(tag,ALERT_ID);
            }
            // An accepted quote is a different event from a new request.
            List<String> accepted=new ArrayList<>();List<JSONObject> acceptedRows=new ArrayList<>();
            for(int i=0;i<rows.length();i++){
                JSONObject x=rows.optJSONObject(i);
                if(AcceptanceNotice.eligible(x,a)&&!AcceptanceNotice.seen(this,a,x.optString("id"))){accepted.add(x.optString("id"));acceptedRows.add(x);}
            }
            if(!valid(a)||foreground)return;
            if(!accepted.isEmpty()){
                Collections.sort(accepted);String signature=String.join("|",accepted);
                String tag="via_accepted_"+a;
                boolean active=false;
                for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())if(n.getId()==ALERT_ID&&tag.equals(n.getTag()))active=true;
                boolean fresh=!signature.equals(acceptanceSignature);
                if(fresh||!active){
                    NotificationChannel channel=nm.getNotificationChannel(ALERTS);
                    if(channel!=null&&channel.getImportance()!=NotificationManager.IMPORTANCE_NONE){
                        Notification note=new Notification.Builder(this,fresh?ALERTS:"via_requests_quiet_v2").setSmallIcon(R.drawable.driver_icon)
                            .setContentTitle("Vía Traslados · Cotización aceptada").setContentText(accepted.size()==1?"El pasajero aceptó tu cotización. Abrí la reserva.":accepted.size()+" cotizaciones aceptadas pendientes.")
                            .setCategory(Notification.CATEGORY_EVENT).setContentIntent(open()).setAutoCancel(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
                        if(fresh)nm.cancel(tag,ALERT_ID);
                        nm.notify(tag,ALERT_ID,note);
                    }
                }
                acceptanceSignature=signature;nm.cancel(batchTag(a),ALERT_ID);
                ui.post(()->refreshOverlayData(a,true,acceptedRows,fresh));
                return;
            }
            cancelAcceptance(this,a);acceptanceSignature="";
            ui.post(()->{if(acceptanceBatch){removeOverlay();acceptanceBatch=false;}});
            if(!AlertHours.allowsNow(this,a)){quietRequests(a);return;}
            List<RequestAlertQueue.Entry> entries=new ArrayList<>();List<JSONObject> requestRows=new ArrayList<>();
            for(int i=0;i<rows.length();i++){
                JSONObject x=rows.optJSONObject(i);
                if(x==null||(BuildConfig.VIA_PRODUCTION&&!ReservationClock.offerActive(x,System.currentTimeMillis()/1000))||!RequestAlertQueue.eligible(x.optString("status"),x.optString("id",""),x.optBoolean("canQuote",false),x.optBoolean("canRelease",false)))continue;
                String id=ScheduleAlert.eventId(x);
                if(!x.optBoolean("newRequestAlertAllowed",true)){
                    String key=RequestAlertQueue.key(a,id);if(!key.isEmpty())seen.edit().putBoolean(key,true).apply();
                    continue;
                }
                if(id.matches("[A-Za-z0-9_-]{12,100}")){entries.add(new RequestAlertQueue.Entry(id,ScheduleAlert.order(x)));if(!seen.getBoolean(RequestAlertQueue.key(a,id),false))requestRows.add(x);}
            }
            RequestAlertQueue.Batch batch=RequestAlertQueue.batch(entries,id->seen.getBoolean(RequestAlertQueue.key(a,id),false),id->posted.getBoolean(RequestAlertQueue.key(a,id),false));
            if(!valid(a)||foreground)return;
            // Retire individual notifications left by earlier versions. Only one summary per account.
            for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())
                if(n.getId()==ALERT_ID&&n.getTag()!=null&&n.getTag().startsWith("via_req_"+a+"_"))nm.cancel(n.getTag(),ALERT_ID);
            if(batch.pending==0){nm.cancel(batchTag(a),ALERT_ID);ui.post(()->{if(valid(a)){latestPending=0;removeOverlay();selected=null;selectedKey="";pendingRows=Collections.emptyList();}});return;}
            boolean alreadyActive=false;
            for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())
                if(n.getId()==ALERT_ID&&batchTag(a).equals(n.getTag()))alreadyActive=true;
            NotificationChannel channel=nm.getNotificationChannel(ALERTS);
            if(channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return;
            boolean audible=false;
            for(String id:batch.unannounced)if(!AlertSignal.wasSounded(this,RequestAlertQueue.key(a,id)))audible=true;
            boolean modified=requestRows.stream().anyMatch(ScheduleAlert::changed);
            String heading=modified?(batch.pending==1?"Solicitud modificada":"Solicitudes nuevas o modificadas"):(batch.pending==1?"Nueva solicitud de traslado":batch.pending+" solicitudes pendientes");
            // A new batch replaces the previous summary, allowing one sound per batch.
            // Ordinary refreshes preserve the active notification and do not sound again.
            if(!batch.unannounced.isEmpty()||alreadyActive){
                if(audible)nm.cancel(batchTag(a),ALERT_ID);
                String notificationChannel=audible?ALERTS:"via_requests_quiet_v2";
                if(!audible&&alreadyActive&&batch.unannounced.isEmpty()){
                    for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())
                        if(n.getId()==ALERT_ID&&batchTag(a).equals(n.getTag()))notificationChannel=n.getNotification().getChannelId();
                }
                Notification note=new Notification.Builder(this,notificationChannel).setSmallIcon(R.drawable.driver_icon)
                    .setContentTitle("Vía Traslados · "+heading).setContentText("Abrí la aplicación para revisar los traslados.")
                    .setCategory(Notification.CATEGORY_EVENT).setContentIntent(open()).setAutoCancel(true)
                    .setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
                if(!valid(a)||foreground)return;
                if(!AlertHours.allowsNow(this,a)){quietRequests(a);return;}
                nm.notify(batchTag(a),ALERT_ID,note);
                android.content.SharedPreferences.Editor edit=posted.edit();
                for(String id:batch.unannounced){String key=RequestAlertQueue.key(a,id);edit.putBoolean(key,true);/* Android delivery is not evidence of actual audible playback. */}
                edit.apply();
            }
            ui.post(()->refreshOverlayData(a,false,requestRows,!batch.unannounced.isEmpty()));
        }catch(Exception ignored){/* reconnect on next bounded poll; no secrets or request data in logs */}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int corner){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(corner));return d;}
    private TextView label(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,android.graphics.Typeface.BOLD);return t;}
    private void updateOverlay(int count){
        if(overlay==null)return;
        if(count<=0){removeOverlay();return;}
        boolean modified=!acceptanceBatch&&selected!=null&&ScheduleAlert.changed(selected);
        overlayTitle.setText(acceptanceBatch?(count==1?"Cotización aceptada":"Cotizaciones aceptadas"):modified?"Solicitud modificada":(count==1?"Nuevo traslado":"Nuevos traslados"));
        tabTitle.setText(acceptanceBatch?(count==1?"1 reserva por confirmar":count+" reservas por confirmar"):(count==1?"1 solicitud pendiente":count+" solicitudes pendientes"));
        boolean peek=stage==OverlayStages.PEEK;
        PremiumAlertCard card=new PremiumAlertCard(this);
        if(peekHint!=null){peekHint.setVisibility(peek?View.VISIBLE:View.GONE);peekBell.setVisibility(peek?View.VISIBLE:View.GONE);normalBell.setVisibility(peek?View.GONE:View.VISIBLE);peekDivider.setVisibility(peek?View.VISIBLE:View.GONE);overlay.setBackground(peek?card.peekSheet():card.sheet());}
        if(modified)tabTitle.setText("El pasajero cambió fecha u hora");else if(peek)tabTitle.setText(card.peekSubtitle(driverName(),acceptanceBatch,count));
        arrow.setText(stage==OverlayStages.FULL?"⌄":"⌃");
        arrow.setContentDescription(stage==OverlayStages.FULL?"Minimizar aviso":"Expandir aviso");
    }
    private void startExternalRepeat(){
        stopExternalRepeat();
        signalActive=true;
        ui.post(repeatSignal);
    }
    private void repeatExternalSignal(){
        if(!signalActive||overlay==null||!valid(actor)||foreground){stopExternalRepeat();return;}
        if(!canPresent(actor)){removeOverlay();return;}
        replaying=AlertSignal.replayExternal(this);
        if(signalActive)ui.postDelayed(repeatSignal,AlertSignal.REPEAT_MS);
    }
    private void stopExternalRepeat(){
        signalActive=false;ui.removeCallbacks(repeatSignal);
        if(replaying){AlertSignal.stop(this);replaying=false;}
    }
    private boolean canPresent(String a){
        if(!valid(a)||foreground||!Settings.canDrawOverlays(this)||(!acceptanceBatch&&!AlertHours.allowsNow(this,a)))return false;
        KeyguardManager kg=getSystemService(KeyguardManager.class);PowerManager pm=getSystemService(PowerManager.class);
        NotificationManager nm=getSystemService(NotificationManager.class);
        return kg!=null&&!kg.isKeyguardLocked()&&pm!=null&&pm.isInteractive()&&nm!=null;
    }
    private void presentBatch(String a,int count){
        if(!canPresent(a)||count<=0)return;
        if(!autoOpen(this,a)){showOverlay(a,count);return;}
        try{startActivity(new Intent(this,MainActivity.class).setAction(REVIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
        catch(RuntimeException e){showOverlay(a,count);return;}
        // Android can silently deny a background start. Keep the approved sheet as fallback.
        ui.postDelayed(()->{if(valid(a)&&!foreground&&latestPending>0)showOverlay(a,latestPending);},900);
    }
    private int usableHeight(WindowManager wm){
        if(Build.VERSION.SDK_INT>=30){WindowMetrics m=wm.getCurrentWindowMetrics();android.graphics.Insets in=m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());return Math.max(dp(100),m.getBounds().height()-in.top-in.bottom);}
        return getResources().getDisplayMetrics().heightPixels;
    }
    private int measureOverlayHeight(View view,WindowManager wm){
        int width=view.getWidth();
        if(width<=0){
            if(Build.VERSION.SDK_INT>=30){WindowMetrics metrics=wm.getCurrentWindowMetrics();android.graphics.Insets in=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());width=metrics.getBounds().width()-in.left-in.right;}
            else width=getResources().getDisplayMetrics().widthPixels;
        }
        int cap=OverlayStages.maxHeight(usableHeight(wm),stage)+navBottom;
        view.measure(View.MeasureSpec.makeMeasureSpec(Math.max(dp(120),width),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(cap,View.MeasureSpec.AT_MOST));
        return Math.min(cap,Math.max(dp(56),view.getMeasuredHeight()));
    }
    private void setStage(int value){
        if(overlay==null||overlayBody==null||overlayParams==null)return;
        stage=Math.max(0,Math.min(2,value));
        overlayBody.setVisibility(stage==0?View.GONE:View.VISIBLE);
        fullBody.setVisibility(stage==2?View.VISIBLE:View.GONE);
        if(overlayActions!=null)overlayActions.setVisibility(stage==2?View.VISIBLE:View.GONE);
        updateOverlay(latestPending);
        try{
            WindowManager wm=getSystemService(WindowManager.class);if(wm==null){removeOverlay();return;}
            int cap=OverlayStages.maxHeight(usableHeight(wm),stage);
            if(detailScroll!=null){View content=detailScroll.getChildAt(0);int width=Math.max(dp(120),overlay.getWidth()-dp(28));content.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));ViewGroup.LayoutParams scrollParams=detailScroll.getLayoutParams();scrollParams.height=Math.min(content.getMeasuredHeight(),Math.max(dp(60),cap-dp(stage==2?140:80)));detailScroll.setLayoutParams(scrollParams);detailScroll.scrollTo(0,0);detailScroll.post(()->{if(detailScroll!=null)detailScroll.scrollTo(0,0);});}
            overlay.requestLayout();overlayParams.height=measureOverlayHeight(overlay,wm);wm.updateViewLayout(overlay,overlayParams);
        }catch(RuntimeException e){removeOverlay();}
    }
    private void attachTabGesture(View... targets){
        final View.OnTouchListener touch=new View.OnTouchListener(){
            float downY,downX;
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:downY=e.getRawY();downX=e.getRawX();return true;
                    case MotionEvent.ACTION_MOVE:return true;
                    case MotionEvent.ACTION_UP:
                        int action=OverlayGesture.resolve(e.getRawY()-downY,e.getRawX()-downX,dp(14),true);
                        if(action==OverlayGesture.TOGGLE)v.performClick();else setStage(OverlayStages.next(stage,action));
                        return true;
                    case MotionEvent.ACTION_CANCEL:return true;
                    default:return true;
                }
            }
        };
        for(View v:targets){v.setOnClickListener(view->setStage(OverlayStages.next(stage,OverlayGesture.TOGGLE)));v.setOnTouchListener(touch);}
    }
    private TextView medium(String value,int size,int color){TextView t=label(value,size,color,false);t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));return t;}
    private String shortDate(JSONObject r){String date=value(r,"date","");try{return java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM",new java.util.Locale("es","UY"))).replace(".","");}catch(Exception ignored){return date.isEmpty()?"Fecha pendiente":date;}}
    private String neatAddress(String address){String s=address.trim();String[] parts=s.split(",\\s*");List<String> out=new ArrayList<>();for(String part:parts){String v=part.trim();if(v.isEmpty())continue;if(!out.isEmpty()&&out.get(out.size()-1).equalsIgnoreCase(v))continue;out.add(v);}return String.join(", ",out);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void gap(LinearLayout l,int h){l.addView(new View(this),new LinearLayout.LayoutParams(-1,dp(h)));}
    private String value(JSONObject r,String key,String fallback){String s=r.isNull(key)?"":r.optString(key,"").trim();return s.isEmpty()?fallback:s;}
    private android.graphics.Bitmap photo(JSONObject r){
        if(!r.optBoolean("passengerPhotoAuthorized",false))return null;
        String s=r.optString("passengerPhotoJpegBase64","");
        if(s.isEmpty()||s.length()>350000)return null;
        try{byte[] b=android.util.Base64.decode(s,android.util.Base64.DEFAULT);
            if(b.length<4||b.length>260000||(b[0]&255)!=255||(b[1]&255)!=216)return null;
            android.graphics.BitmapFactory.Options o=new android.graphics.BitmapFactory.Options();o.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(b,0,b.length,o);
            if(o.outWidth<1||o.outHeight<1||o.outWidth>4096||o.outHeight>4096)return null;
            o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>256)o.inSampleSize*=2;
            o.inJustDecodeBounds=false;return android.graphics.BitmapFactory.decodeByteArray(b,0,b.length,o);
        }catch(RuntimeException e){return null;}
    }
    private void populateDetails(){
        if(selected==null||summaryBody==null||fullBody==null)return;
        JSONObject r=selected;summaryBody.removeAllViews();fullBody.removeAllViews();
        PremiumAlertCard card=new PremiumAlertCard(this);
        card.summary(summaryBody,r,acceptanceBatch,photo(r));
        gap(fullBody,7);card.metrics(fullBody,r,r.optJSONObject("route"));gap(fullBody,7);
        String notes=value(r,"notes","");if(!notes.isEmpty())metric(fullBody,"Observaciones",notes);

        if(pendingRows.size()>1){
            TextView next=label("Siguiente aviso  ›",13,0xff08745d,true);next.setGravity(Gravity.CENTER);next.setMinHeight(dp(44));next.setOnClickListener(v->{if(pendingRows.isEmpty())return;selectedIndex=(selectedIndex+1)%pendingRows.size();selected=pendingRows.get(selectedIndex);selectedKey=eventKey(selected,acceptanceBatch);populateDetails();updateOverlay(latestPending);setStage(stage);});fullBody.addView(next);
        }
    }
    private void routePoint(LinearLayout parent,String title,String address){TextView tag=medium(title,10,0xff52746a);tag.setLetterSpacing(.07f);parent.addView(tag);gap(parent,2);TextView line=medium(address,14,0xff18382f);line.setLineSpacing(dp(1),1f);parent.addView(line);}
    private void metricTile(LinearLayout row,String glyph,String title,String value,int left){
        LinearLayout tile=column();tile.setPadding(dp(8),dp(7),dp(6),dp(7));GradientDrawable fill=shape(0xfff3f9f6,11);fill.setStroke(dp(1),0xffd6e6df);tile.setBackground(fill);
        AlertGlyph icon=new AlertGlyph(this,glyph,0xff16876f);tile.addView(icon,new LinearLayout.LayoutParams(dp(17),dp(17)));gap(tile,3);
        TextView tag=label(title,10,0xff55766d,false);tag.setMaxLines(2);tile.addView(tag);tile.addView(medium(value,15,0xff174c3d));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.leftMargin=dp(left);row.addView(tile,lp);
    }
    private void metric(LinearLayout parent,String title,String body){parent.addView(label(title,11,0xff59776e,false));parent.addView(label(body,13,0xff193d35,false));gap(parent,7);}
    private void acknowledgeSelected(String a){
        if(!valid(a)||selected==null)return;
        String id=selected.optString("id");String key=selectedKey;
        if(acceptanceBatch){AcceptanceNotice.acknowledge(this,a,id);cancelAcceptance(this,a);}else getSharedPreferences(SEEN,MODE_PRIVATE).edit().putBoolean(RequestAlertQueue.key(a,ScheduleAlert.eventId(selected)),true).apply();
        List<JSONObject> remaining=new ArrayList<>();for(JSONObject r:pendingRows)if(!eventKey(r,acceptanceBatch).equals(key))remaining.add(r);
        dismissedKey=key;removeOverlay();selected=null;selectedKey="";
        refreshOverlayData(a,acceptanceBatch,remaining,false);
    }
    private void showOverlay(String a,int count){
        if(!canPresent(a)||count<=0||selected==null)return;
        latestPending=count;if(overlay!=null)return;
        stage=OverlayStages.PEEK;
        LinearLayout box=column();box.setPadding(dp(14),dp(5),dp(14),dp(10));
        PremiumAlertCard card=new PremiumAlertCard(this);
        GradientDrawable satin=card.sheet();
        box.setBackground(satin);box.setElevation(dp(7));
        LinearLayout gripZone=new LinearLayout(this);gripZone.setGravity(Gravity.CENTER);
        View grip=new View(this);grip.setBackground(shape(0xff8eafa3,3));gripZone.addView(grip,new LinearLayout.LayoutParams(dp(32),dp(3)));
        box.addView(gripZone,new LinearLayout.LayoutParams(-1,dp(12)));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout bellBox=new FrameLayout(this);normalBell=card.bell();peekBell=card.peekBell();bellBox.addView(normalBell,new FrameLayout.LayoutParams(-1,-1));bellBox.addView(peekBell,new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER));header.addView(bellBox,new LinearLayout.LayoutParams(dp(44),dp(44)));
        peekDivider=new View(this);peekDivider.setBackgroundColor(0xff9dd5c3);LinearLayout.LayoutParams sep=new LinearLayout.LayoutParams(dp(1),dp(30));sep.leftMargin=dp(7);header.addView(peekDivider,sep);
        LinearLayout words=column();LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(9);header.addView(words,wp);
        overlayTitle=medium("",18,PremiumAlertCard.INK);words.addView(overlayTitle);tabTitle=label("",12,PremiumAlertCard.MUTED,false);words.addView(tabTitle);
        arrow=label("⌃",20,0xff08745d,false);arrow.setGravity(Gravity.CENTER);arrow.setBackground(card.gradient(0xffe8f6f0,0xffd3eee3,22,0));header.addView(arrow,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView close=label("×",21,0xff55766d,false);close.setGravity(Gravity.CENTER);close.setContentDescription("Cerrar aviso");header.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));
        close.setOnClickListener(v->acknowledgeSelected(a));box.addView(header,new LinearLayout.LayoutParams(-1,-2));
        peekHint=card.peekHint(acceptanceBatch);box.addView(peekHint,new LinearLayout.LayoutParams(-1,-2));
        attachTabGesture(gripZone,header,bellBox,words,overlayTitle,tabTitle,arrow,peekHint);
        LinearLayout body=column();overlayBody=body;detailScroll=new ScrollView(this);detailScroll.setFillViewport(false);detailScroll.setVerticalScrollBarEnabled(false);
        LinearLayout contents=column();summaryBody=column();fullBody=column();contents.addView(summaryBody,new LinearLayout.LayoutParams(-1,-2));contents.addView(fullBody,new LinearLayout.LayoutParams(-1,-2));detailScroll.addView(contents,new ScrollView.LayoutParams(-1,-2));body.addView(detailScroll,new LinearLayout.LayoutParams(-1,dp(160)));
        TextView later=card.action("Visto",false);
        openButton=card.action(acceptanceBatch?"Ver reserva  ›":"Ver solicitud  ›",true);
        LinearLayout actions=card.actions(later,openButton);overlayActions=actions;actions.setVisibility(View.GONE);actions.setPadding(0,dp(8),0,0);body.addView(actions);box.addView(body,new LinearLayout.LayoutParams(-1,-2));
        later.setOnClickListener(v->acknowledgeSelected(a));
        openButton.setOnClickListener(v->{stopExternalRepeat();if(!valid(a)){removeOverlay();return;}try{startActivity(new Intent(this,MainActivity.class).setAction(REVIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));}catch(RuntimeException e){try{open().send();}catch(PendingIntent.CanceledException ignored){}}});
        WindowManager wm=getSystemService(WindowManager.class);if(wm==null)return;
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;lp.y=0;
        if(Build.VERSION.SDK_INT>=30){
            WindowMetrics metrics=wm.getCurrentWindowMetrics();navBottom=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
            lp.flags|=WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            lp.setFitInsetsTypes(WindowInsets.Type.statusBars()|WindowInsets.Type.displayCutout());lp.setFitInsetsSides(WindowInsets.Side.all());lp.setFitInsetsIgnoringVisibility(true);
            box.setPadding(dp(14),dp(5),dp(14),dp(10)+navBottom);
        }else navBottom=0;
        overlay=box;overlayParams=lp;populateDetails();body.setVisibility(View.GONE);fullBody.setVisibility(View.GONE);updateOverlay(count);
        try{lp.height=measureOverlayHeight(box,wm);wm.addView(box,lp);startExternalRepeat();}catch(RuntimeException e){removeOverlay();}
    }
    private void removeOverlay(){
        stopExternalRepeat();View old=overlay;overlay=null;overlayTitle=null;tabTitle=null;arrow=null;peekHint=null;peekBell=null;normalBell=null;peekDivider=null;overlayBody=null;overlayParams=null;summaryBody=null;fullBody=null;detailScroll=null;overlayActions=null;openButton=null;navBottom=0;stage=0;
        if(old!=null){try{WindowManager wm=getSystemService(WindowManager.class);if(wm!=null)wm.removeViewImmediate(old);}catch(RuntimeException ignored){}}
    }
    @Override public void onTaskRemoved(Intent rootIntent){removeOverlay();latestPending=0;super.onTaskRemoved(rootIntent);}
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);if(overlay!=null)setStage(stage);
    }
    private void shutdown(){stopped=true;running=false;activeActor="";token="";nextToken="";nextActor="";removeOverlay();if(executor!=null)executor.shutdownNow();client.dispatcher().cancelAll();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public void onTimeout(int startId,int fgsType){state="límite Android · reactivar externo";shutdown();}
    @Override public void onDestroy(){stopped=true;running=false;activeActor="";token="";removeOverlay();if(instance==this)instance=null;if(executor!=null)executor.shutdownNow();client.dispatcher().cancelAll();super.onDestroy();}
}
