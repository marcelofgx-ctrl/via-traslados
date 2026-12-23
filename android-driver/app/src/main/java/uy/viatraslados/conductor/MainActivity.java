package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.view.Window;
import android.view.WindowManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.widget.ImageView;
import android.provider.MediaStore;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String API = "https://via-traslados-api.marcelof-gx.workers.dev";
    private static final String API_QA = "https://via-traslados-api-qa.marcelof-gx.workers.dev";
    private static final String PROFILE_QA_API = "https://via-traslados-api-v36-qa.marcelof-gx.workers.dev";
    private static final int TEAL = Color.rgb(3, 116, 109);
    private static final int TEAL_DARK = Color.rgb(0, 96, 91);
    private static final int BORDER = Color.rgb(223, 234, 230);
    private static final int SOFT = Color.rgb(234, 246, 242);
    private static final int INK = Color.rgb(24, 44, 48);
    private static final int MUTED = Color.rgb(105, 123, 125);
    private static final int LIGHT = Color.rgb(247, 250, 248);
    private static final int ORANGE = Color.rgb(211, 110, 43);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    // Background snapshots and route estimates must never queue in front of a deliberate write.
    private final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor();
    private final okhttp3.OkHttpClient apiClient = new okhttp3.OkHttpClient.Builder()
        .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(16, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private DriverProfileFlow driverProfile;
    private AppUpdateFlow appUpdates;
    private boolean openUpdateAfterAuth;
    private final Runnable profileCheck=()->checkDriverProfile();
    private static final int QA_IMAGE_CAMERA=9303;
    private static final int QA_IMAGE_GALLERY=9304;
    private String qaPhotoData="";
    private ImageView qaPhotoPreview;
    private boolean qaPhotoRequired=true;
    private int qaPendingCount=0;

    private String operatorKey;
    private String staffToken;
    private long sessionGeneration=0;
    private String staffRefreshToken;
    private boolean renewingSession=false, restoredSession=false;
    private long lastSessionRenewal=0;
    private String staffRole = "driver";
    private String staffName = "";
    private String commercialPhone = "", commercialActor = "";
    private void rememberCommercialContact(JSONObject user){commercialActor=user.optString("id","");commercialPhone=user.optString("phone","");}
    private boolean commercialAvailable(){return staffToken!=null&&!staffToken.trim().isEmpty()&&!staffUserId.isEmpty()&&!"master".equals(staffUserId)&&!staffName.trim().isEmpty();}
    boolean commercialPhoneCanEdit(){return commercialOwner()&&staffUserId.equals(commercialActor);}
    private String savedCommercialPhone(){
        if(!commercialPhoneCanEdit())return "";
        String key=AppUpdateFlow.preferenceKey(staffUserId,"commercial_phone",0);
        return CommercialShareFlow.recipient(getSharedPreferences("commercial_contact_v1",MODE_PRIVATE).getString(key,""));
    }
    boolean commercialPhoneNeedsConfirmation(){return commercialPhoneCanEdit()&&savedCommercialPhone().isEmpty();}
    boolean saveCommercialPhone(String phone){
        if(!commercialPhoneCanEdit()||!CommercialShareFlow.validContact(staffName,phone))return false;
        String key=AppUpdateFlow.preferenceKey(staffUserId,"commercial_phone",0);
        return getSharedPreferences("commercial_contact_v1",MODE_PRIVATE).edit().putString(key,phone).commit();
    }
    private CommercialShareFlow commercialFlow(){
        final String actor=staffUserId;final long generation=sessionGeneration;
        final String session=staffToken, role=staffRole, displayName=staffName;
        final boolean owner=commercialOwner();
        String confirmed=savedCommercialPhone();
        return new CommercialShareFlow(this,staffName,!confirmed.isEmpty()?confirmed:actor.equals(commercialActor)?commercialPhone:"",()->commercialAvailable()&&actor.equals(staffUserId)&&generation==sessionGeneration
                &&session.equals(staffToken)&&role.equals(staffRole)&&owner==commercialOwner()
                &&displayName.equals(staffName)&&!isFinishing()&&!isDestroyed());
    }
    private boolean commercialAdmin(){return commercialAvailable()&&"admin".equals(staffRole);}
    private MobilityQa.Actor mobilityQaActor(){
        return new MobilityQa.Actor(staffUserId,staffToken!=null&&!staffToken.trim().isEmpty(),
            "admin".equals(staffRole),sessionGeneration);
    }
    private boolean commercialOwner(){return commercialAdmin()&&canManageRoles;}
    private OperationalCenter.Api commercialApi=(method,path,payload,reply)->api(method,path,payload,reply::call);
    void requestPassengerAccess(String mode,java.util.function.Consumer<JSONObject> completed){
        if(!commercialOwner()){completed.accept(null);return;}
        final String account=staffUserId;final long generation=sessionGeneration;
        JSONObject payload=null;
        if(mode!=null)try{payload=new JSONObject().put("mode",mode);}catch(Exception e){completed.accept(null);return;}
        commercialApi.call(mode==null?"GET":"PATCH","/api/admin/passenger-access",payload,(code,body,error)->{
            if(!commercialOwner()||generation!=sessionGeneration||!account.equals(staffUserId))return;
            if(code!=200){completed.accept(null);return;}
            try{JSONObject result=new JSONObject(body);String actual=result.getString("mode");
                if(!("registered".equals(actual)||"guest_uy".equals(actual))||(mode!=null&&!mode.equals(actual))){completed.accept(null);return;}
                completed.accept(result);
            }catch(Exception e){completed.accept(null);}
        });
    }
    void requestCommercialContacts(String[] numbers,java.util.function.Consumer<String[]> completed){
        if(!commercialAdmin()||(numbers!=null&&!commercialOwner())){completed.accept(null);return;}
        final String account=staffUserId;final long generation=sessionGeneration;
        JSONObject payload=null;
        if(numbers!=null)try{payload=new JSONObject().put("phones",new JSONArray(java.util.Arrays.asList(numbers)));}catch(Exception e){completed.accept(null);return;}
        commercialApi.call(numbers==null?"GET":"PATCH","/api/admin/commercial-contacts",payload,(code,body,error)->{
            if(!commercialAdmin()||generation!=sessionGeneration||!account.equals(staffUserId)||(numbers!=null&&!commercialOwner()))return;
            if(code!=200){completed.accept(null);return;}
            try{
                JSONArray list=new JSONObject(body).getJSONArray("phones");
                if(list.length()==0){completed.accept(new String[0]);return;}
                if(list.length()!=2){completed.accept(null);return;}
                String first=CommercialShareFlow.teamPhone(list.getString(0)),second=CommercialShareFlow.teamPhone(list.getString(1));
                boolean mismatch=numbers!=null&&(!first.equals(numbers[0])||!second.equals(numbers[1]));
                completed.accept(first.isEmpty()||second.isEmpty()||first.equals(second)||mismatch?null:new String[]{first,second});
            }catch(Exception e){completed.accept(null);}
        });
    }
    String[] commercialNavigationRoutes(){
        return "admin".equals(staffRole)?(canManageRoles?new String[]{"administrar","solicitudes","viajes","historial","ajustes"}:new String[]{"solicitudes","viajes","administrar","historial","ajustes"}):new String[]{"viajes","solicitudes","historial","ajustes"};
    }
    String commercialNavigationLabel(String route){
        return "administrar".equals(route)?"Gestión":"solicitudes".equals(route)?"Solicitudes":"viajes".equals(route)?("admin".equals(staffRole)?"Viajes":"Mis viajes"):"historial".equals(route)?"Historial":"Ajustes";
    }
    boolean commercialNavigationSelected(String route){return route.equals(tab);}
    void navigateFromCommercial(String route){if(commercialAvailable()&&java.util.Arrays.asList(commercialNavigationRoutes()).contains(route)){tab=route;dashboard();}}
    private CommercialCenter activeCommercial;
    private Dialog commercialPrompt;
    void watchCommercialPrompt(Dialog d,java.util.function.BooleanSupplier authorized){
        if(commercialPrompt!=null&&commercialPrompt!=d)commercialPrompt.dismiss();
        commercialPrompt=d;
        handler.postDelayed(new Runnable(){public void run(){
            if(commercialPrompt!=d)return;
            if(!d.isShowing()){commercialPrompt=null;return;}
            if(!authorized.getAsBoolean()){
                d.dismiss();commercialPrompt=null;
                Toast.makeText(MainActivity.this,"La sesión o los permisos cambiaron.",Toast.LENGTH_LONG).show();
                return;
            }
            handler.postDelayed(this,250);
        }},250);
    }
    private void closeCommercial(){
        if(commercialPrompt!=null){commercialPrompt.dismiss();commercialPrompt=null;}
        if(activeCommercial!=null){activeCommercial.closeAll();activeCommercial=null;}
    }
    private CommercialCenter commercialCenter(){
        closeCommercial();
        return activeCommercial=new CommercialCenter(this,commercialFlow(),this::commercialAdmin,this::commercialOwner,()->new String[0]);
    }
    void openCommercialShare(boolean contact){
        if(contact){if(commercialOwner())commercialCenter().card(CommercialCards.PERSONAL);}
        else if(commercialAvailable())commercialCenter().card(commercialAdmin()?CommercialCards.TEAM:CommercialCards.GENERIC);
    }
    String commercialHistoryKey(){return commercialAvailable()?AppUpdateFlow.preferenceKey(staffUserId,"commercial",0):"";}
    void openCommercialSettings(){if(commercialAvailable()){tab="ajustes";dashboard();}}
    void syncCommercialData(){if(!commercialAvailable())return;if(appUpdates!=null)appUpdates.refreshRelease();routeProviderMissing=false;routeFailures.clear();routeLastFailureAt=0;fetchBookings(false);}
    void bindCommercialUpdate(TextView pill,Runnable close){if(appUpdates!=null&&commercialAvailable())appUpdates.bindCommercialIndicator(pill,close);}
    void clearCommercialUpdate(TextView pill){if(appUpdates!=null)appUpdates.clearCommercialIndicator(pill);}
    private void openCommercialMenu(View anchor){
        if(commercialAvailable())commercialCenter().open(anchor);
        else Toast.makeText(this,"Iniciá sesión para usar el menú comercial.",Toast.LENGTH_LONG).show();
    }
    private JSONArray approvedDrivers = new JSONArray();
    private boolean siteEnabled = true;
    private boolean adminLoaded = false;
    private JSONArray managedDrivers = new JSONArray();
    private JSONArray managedOperationalRoster=null;
    private JSONArray bookings = new JSONArray();
    private String lastPayload = "";
    private String tab = "solicitudes";
    private String subtab = "nuevas";
    private String requestOrder = "trip";
    private boolean requestDescending=false;
    private final RequestPresentation.Fold requestFold=new RequestPresentation.Fold();
    private final RequestPresentation.Feed requestFeed=new RequestPresentation.Feed();
    private String requestViewAccount="";
    private LinearLayout premiumRequestResults;
    private TextView[] premiumRequestTabCounts;
    private TextView requestBellBadge;
    private Dialog requestOptionsDialog;
    private final java.util.Map<TextView,JSONObject> requestAgeViews=new java.util.LinkedHashMap<>();
    private boolean requestsPremium(){return "solicitudes".equals(tab)&&!BuildConfig.VIA_DRIVER_PROFILE_QA&&(BuildConfig.VIA_PRODUCTION||staffToken!=null);}
    private void ensureRequestAccount(){String account=staffToken==null?"":staffUserId;if(!account.equals(requestViewAccount)){requestViewAccount=account;requestFold.clear();requestFeed.account(account);requestAgeViews.clear();}}
    private void refreshRequestAges(){long now=System.currentTimeMillis()/1000;for(java.util.Map.Entry<TextView,JSONObject> e:requestAgeViews.entrySet()){if(!e.getKey().isAttachedToWindow())continue;styleRequestAge(e.getKey(),e.getValue(),now);}}
    private void styleRequestAge(TextView t,JSONObject j,long now){int urgency=RequestPresentation.urgency(j,now);int fg=urgency==2?0xffa52338:urgency==1?0xff99500a:0xff076b48;int bgc=urgency==2?0xffffe0e5:urgency==1?0xffffedd2:0xffd8f8e4;t.setText(RequestPresentation.age(j,now));t.setTextColor(fg);t.setBackground(dashboardGradient(bgc,bgc,12,0));}
    private void updateRequestBell(){if(requestBellBadge!=null){int n=requestFeed.unread();requestBellBadge.setText(n>99?"99+":""+n);requestBellBadge.setVisibility(n==0?View.GONE:View.VISIBLE);}}
    private void refreshRequestsInPlace(){if(!requestsPremium()||premiumRequestResults==null||!premiumRequestResults.isAttachedToWindow()){dashboard();return;}if(premiumRequestTabCounts!=null){premiumRequestTabCounts[0].setText("Nuevas ("+count("requested")+")");premiumRequestTabCounts[1].setText(("admin".equals(staffRole)?"Con ofertas (":"Mis ofertas (")+count("quoted")+")");}updateRequestBell();showBookings(premiumRequestResults,"solicitudes");}

    private String requestFilter = "all";
    private String requestSearch = "";
    private boolean requestSearchVisible = false;
    private boolean loading = false;
    private long reservationMutationGeneration=0;
    private long bookingSyncAt=0;
    private String bookingSyncState="initial";
    private TextView bookingSyncLabel;
    private boolean personalAgenda=true;
    private final RequestPresentation.Fold tripFold=new RequestPresentation.Fold();
    private String tripAgendaAccount="",tripState="all",tripDate="all",tripSearch="";
    private boolean tripDescending=false,tripUnassigned=false,tripSearchVisible=false;
    private LinearLayout tripAgendaResults;
    private TextView[] tripAgendaCounts;
    private boolean tripsPremium(){return "viajes".equals(tab)&&!BuildConfig.VIA_DRIVER_PROFILE_QA&&staffToken!=null&&!staffUserId.isEmpty();}
    private boolean historyPremium(){return "historial".equals(tab)&&!BuildConfig.VIA_DRIVER_PROFILE_QA&&staffToken!=null&&!staffUserId.isEmpty();}
    private boolean waveDashboard(){return requestsPremium()||tripsPremium()||historyPremium();}
    private void ensureTripAgendaAccount(){String account=staffToken==null?"":staffUserId;if(!account.equals(tripAgendaAccount)){tripAgendaAccount=account;resetTripAgendaFilters();}}
    private void resetTripAgendaFilters(){tripFold.clear();tripState="all";tripDate="all";tripSearch="";tripDescending=false;tripUnassigned=false;tripSearchVisible=false;}

    private boolean visible = false;
    private final java.util.ArrayList<Dialog> versionWindows=new java.util.ArrayList<>();
    private long versionRequestGeneration;
    private Dialog liveTripNotice;
    private TripWatch tripWatch;
    private OperationWait guestCardWait;
    private static final class TripWatch {
        final Dialog panel;final String id,state,assignment,account;final long scheduleRevision;final String scheduleDate,scheduleTime;final boolean quoting,canQuote,canRelease;
        Dialog confirmation;Button submit;TextView info;boolean sending=false;OperationWait wait;
        TripWatch(Dialog p,JSONObject item,String account,boolean quoting){
            panel=p;id=item.optString("id","");state=item.optString("status","");assignment=item.optString("assignedDriverId","");
            this.account=account;this.quoting=quoting;scheduleRevision=ScheduleAlert.revision(item);scheduleDate=item.optString("date");scheduleTime=item.optString("time");canQuote=item.optBoolean("canQuote",false);canRelease=item.optBoolean("canRelease",false);
        }
    }
    private Dialog newRequestDialog;
    private String newRequestDialogId="";
    private boolean reviewRequestsOnRefresh=false;
    private int alertSequenceReviewed=0;
    private String alertSequenceAccount="";
    private boolean alertServiceAttempted=false;
    private long lastMonitorAttempt=0;
    private TextView monitorStatusLabel,externalPermissionLabel;
    private static final int GUIDE_NOTIFICATION=3591, GUIDE_OVERLAY=3592;
    private static final String GUIDE_PREF="via_alert_permissions_setup_v359";
    private boolean permissionsGuideActive=false;
    private final Runnable initialPermissionsGuide=()->maybeGuideAlertPermissions();
    private final Runnable monitorStatusTick=new Runnable(){ public void run(){ if(!visible)return; refreshMonitorLabels();renderBookingSync(); refreshRequestAges(); updateRequestBell(); handler.postDelayed(this,1500); }};
    private final Runnable advanceRequestAlerts=()->{notifyAcceptedProposals(bookings);notifyTripReminder(bookings);notifyNewRequests(bookings);};
    private void scheduleRequestAlerts(){
        handler.removeCallbacks(advanceRequestAlerts);
        if(visible&&!isFinishing()&&!isDestroyed())handler.postDelayed(advanceRequestAlerts,220);
    }
    private Dialog tripReminderDialog;
    private Dialog acceptanceDialog;
    private String acceptanceDialogId = "";
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (visible && (operatorKey != null || staffToken != null)) fetchBookings(false);
            if (visible) handler.postDelayed(this, tripWatch==null?20000:5000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        openUpdateAfterAuth=UpdateCheckJob.openIntent(getIntent());
        if(BuildConfig.VIA_PRODUCTION)UpdateCheckJob.ensureChannel(this);
        reviewRequestsOnRefresh=(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)&&RequestMonitorService.reviewIntent(getIntent());
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(LIGHT);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(LIGHT);
        setContentView(root);
        if(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)appUpdates=new AppUpdateFlow(this,(method,path,payload,done)->api(method,path,payload,done::call),this::updateBusy,()->staffToken);
        if(BuildConfig.VIA_DRIVER_PROFILE_QA||BuildConfig.VIA_PRODUCTION)driverProfile=new DriverProfileFlow(this,(method,path,payload,done)->api(method,path,payload,done::call));
        // La variante productiva nunca puede iniciar una sesión QA pública.
        if(BuildConfig.VIA_PRODUCTION && (BuildConfig.VIA_ONLINE_QA || BuildConfig.VIA_PREVIEW))
            throw new IllegalStateException("Compilación productiva con indicadores QA");
        if(BuildConfig.VIA_ONBOARD_QA){
            qaWelcome();
        }else if(BuildConfig.VIA_ONLINE_QA){
            startQaSession(BuildConfig.VIA_DRIVER_PROFILE_QA?"driver":"admin");
        }else if (BuildConfig.VIA_PREVIEW) {
            // APK independiente, solo datos ficticios; no accede al Worker ni a D1.
            staffRole = "admin";
            staffName = "Administrador de demostración";
            operatorKey = "PREVIEW_LOCAL_NO_NETWORK";
            if(BuildConfig.VIA_BUSINESS_PREVIEW){
                staffToken = "PREVIEW_LOCAL_TOKEN_NO_NETWORK";
                canManageRoles = true;
            }
            adminLoaded = true;
            managedDrivers = ViaPreviewData.drivers();
            bookings = ViaPreviewData.requests();
            tab = "solicitudes";
            dashboard();
        } else {
            if(!resumeVerifiedAccount()){
                loginScreen();
                autoBiometricPending=BuildConfig.VIA_PRODUCTION&&BiometricVault.hasBinding(this);
            }
        }
    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);
        MobilityQaUi.openIntent(this,BuildConfig.VIA_PRODUCTION,this::mobilityQaActor,intent);
        if(UpdateCheckJob.openIntent(intent)){openUpdateAfterAuth=true;maybeOpenUpdate();}
        if((BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)&&RequestMonitorService.reviewIntent(intent)){
            reviewRequestsOnRefresh=true;
            if(visible&&staffToken!=null)fetchBookings(false);
        }
    }
    @Override protected void onResume() {
        super.onResume();
        visible = true;
        UpdateCheckJob.foreground=true;
        maybeAutoBiometric();maybeLaunchBiometricEnrollment();
        if(commercialStatusRefresh!=null)commercialStatusRefresh.run();
        if(appUpdates!=null)appUpdates.resume();
        maybeOpenUpdate();
        RequestMonitorService.setForeground(true);
        handler.removeCallbacks(monitorStatusTick);handler.post(monitorStatusTick);
        if(staffToken!=null&&!staffUserId.isEmpty()&&RequestMonitorService.desired(this,staffUserId))startRequestMonitor();
        handler.removeCallbacks(poll);
        handler.postDelayed(poll, tripWatch==null?20000:5000);
        if (operatorKey != null || staffToken != null) fetchBookings(false);
        if(driverProfile!=null){driverProfile.onResume();scheduleProfileCheck(800);}
    }

    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(liveManagement()&&root!=null)ManagementExperience.restoreTree(root);
        if(focused){maybeAutoBiometric();maybeLaunchBiometricEnrollment();scheduleRequestAlerts();schedulePermissionsGuide();if(driverProfile!=null)scheduleProfileCheck(800);}
    }
    @Override protected void onPause() {
        MobilityQaUi.close(this);
        closeCommercial();
        if(liveManagement()&&root!=null)ManagementExperience.restoreTree(root);
        hidePasswordControls();
        visible = false;
        UpdateCheckJob.foreground=false;
        if(appUpdates!=null)appUpdates.pause();
        handler.removeCallbacks(profileCheck);
        RequestMonitorService.setForeground(false);
        handler.removeCallbacks(monitorStatusTick);
        handler.removeCallbacks(initialPermissionsGuide);
        handler.removeCallbacks(advanceRequestAlerts);
        handler.removeCallbacks(poll);
        if(tripReminderDialog!=null)tripReminderDialog.dismiss();
        if (acceptanceDialog != null) acceptanceDialog.dismiss();
        if(newRequestDialog!=null)newRequestDialog.dismiss();
        super.onPause();
    }

    @Override protected void onStop() {
        closeVersionWindows();
        super.onStop();
    }

    @Override protected void onDestroy() {
        closeCommercial();
        clearManagementWaits();closeVersionWindows();
        if(appUpdates!=null)appUpdates.close();
        handler.removeCallbacks(profileCheck);if(driverProfile!=null)driverProfile.destroy();
        clearTripWatch();
        if(liveTripNotice!=null)liveTripNotice.dismiss();
        operatorKey = null;
        staffToken = null;
        staffRefreshToken = null;
        handler.removeCallbacks(advanceRequestAlerts);
        handler.removeCallbacks(monitorStatusTick);
        handler.removeCallbacks(initialPermissionsGuide);
        if(guestCardWait!=null){guestCardWait.close();guestCardWait=null;}
        backgroundExecutor.shutdownNow();
        executor.shutdownNow();
        super.onDestroy();
    }

    // V32: sesiones temporales emitidas por el Worker QA real. Sin credenciales
    // dentro de la APK. Únicamente personas y viajes sintéticos en D1 QA.
    // V33 — formulario real dentro de QA: no reutilizar datos personales
    // ni cargar fotos auténticas mientras el administrador demo sea público.
    private void qaWelcome(){
        if(!BuildConfig.VIA_ONBOARD_QA)return;
        authFlow=true;
        staffToken=null;
        staffRefreshToken=null;
        operatorKey=null;
        root.removeAllViews();
        root.setBackgroundColor(LIGHT);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout page=column();
        page.setPadding(dp(26),dp(35),dp(26),dp(26));
        scroll.addView(page);
        addLine(page,"VÍA / TRASLADOS",12,TEAL_DARK,true,24);
        addLine(page,"Centro de conductores",27,INK,true,9);
        addLine(page,"Accedé con tu cuenta o solicitá incorporarte "+
            "a nuestro equipo de traslados.",14,MUTED,false,20);
        LinearLayout info=card();
        addLine(info,BuildConfig.VERSION_CODE == 34 ? "V34 · CATÁLOGO DE VEHÍCULOS · QA" : "V33 · ENTORNO DE PRUEBAS",11,TEAL_DARK,true,8);
        addLine(info,"Usá únicamente un nombre inventado, teléfono 099000xxx, "+
            "correo @qa.invalid, matrícula QA y una fotografía de prueba. "+
            "Todavía no cargues documentos ni fotografías personales reales.",
            12,MUTED,false,0);
        appendCard(page,info,20);
        page.addView(button("Ingresar",true,v->qaLogin()),
            new LinearLayout.LayoutParams(-1,dp(48)));
        spacer(page,10);
        page.addView(button("Solicitar inscripción",false,v->qaRegister()),
            new LinearLayout.LayoutParams(-1,dp(46)));
        spacer(page,20);
        TextView demo=actionText("Acceder como administrador de demostración  ›",
            TEAL_DARK,v->startQaSession(BuildConfig.VIA_DRIVER_PROFILE_QA?"driver":"admin"));
        demo.setTextSize(12);
        page.addView(demo,new LinearLayout.LayoutParams(-1,dp(45)));
        addLine(page,"El acceso del administrador de prueba es público. "+
            "No constituye un mecanismo de autenticación para producción.",
            11,MUTED,false,0);
    }

    private void qaLogin(){
        LinearLayout page=authPage("CONDUCTORES · QA","Ingresar",
            "Entrá con tu correo de ensayo y la contraseña que elegiste. "+
            "Solo podrás acceder después de que se apruebe tu inscripción.");
        EditText email=authField(page,"CORREO DE PRUEBA","conductor01@qa.invalid",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,false);
        EditText password=authField(page,"CONTRASEÑA","Tu contraseña",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,true);
        Button submit=button("Ingresar  →",true,null);
        page.addView(submit,new LinearLayout.LayoutParams(-1,dp(46)));
        LinearLayout wait=authWaiting(page);
        TextView error=authError(page);
        submit.setOnClickListener(v->{
            String em=email.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            String pw=password.getText().toString();
            if(!em.endsWith("@qa.invalid")||pw.isEmpty()){
                authErrorText(error,"Ingresá un correo @qa.invalid y tu contraseña.");
                return;
            }
            authBusy(wait,submit,true,"Validando cuenta y autorización…");
            JSONObject p=new JSONObject();
            try{p.put("email",em).put("password",pw);}catch(Exception ignored){}
            api("POST","/api/qa/driver-login",p,(status,result,problem)->{
                authBusy(wait,submit,false,"");
                password.setText("");
                if(status!=200){
                    authErrorText(error,problem.isEmpty()?
                        "No se pudo ingresar. Revisá tu inscripción.":problem);
                    return;
                }
                try{
                    JSONObject json=new JSONObject(result),user=json.getJSONObject("user");
                    staffToken=json.getString("token");
                    staffRole="driver";
                    staffName=user.optString("name","Conductor QA");
                    staffUserId=user.getString("id");
                    canManageRoles=false;adminLoaded=false;
                    tab="solicitudes";subtab="nuevas";
                    authFlow=false;
                    lastPayload="";loading=false;
                    fetchBookings(true);
                }catch(Exception e){
                    authErrorText(error,"No se pudo procesar la sesión de prueba.");
                }
            });
        });
    }

    private void qaRegister(){
        qaPhotoData="";
        qaPhotoPreview=null;
        LinearLayout page=authPage("INSCRIPCIÓN · PASO 1 DE 2",
            "Unite como conductor",
            "Completá tus datos y los del vehículo. El administrador "+
            "revisará la solicitud antes de habilitarte.");
        addLine(page,"DATOS DEL CONDUCTOR",11,TEAL_DARK,true,12);
        EditText name=authField(page,"NOMBRE Y APELLIDO FICTICIO",
            "Conductor QA 01",InputType.TYPE_CLASS_TEXT|
            InputType.TYPE_TEXT_FLAG_CAP_WORDS,false);
        EditText phone=authField(page,"CELULAR DE PRUEBA",
            "099000123",InputType.TYPE_CLASS_PHONE,false);
        EditText email=authField(page,"CORREO QA",
            "conductor01@qa.invalid",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,false);
        EditText password=authField(page,"CREAR CONTRASEÑA",
            "12 caracteres o más",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,true);
        spacer(page,8);
        addLine(page,"DATOS DEL VEHÍCULO",11,TEAL_DARK,true,13);
        // Selecciones buscables: la marca filtra modelos, pero ninguna lista
        // impide escribir vehículos nuevos que todavía no figuren en QA.
        android.widget.AutoCompleteTextView make=qaChoiceField(page,"MARCA",
            "Elegí o escribí una marca",ViaVehicleCatalog.brands(),
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        android.widget.AutoCompleteTextView model=qaChoiceField(page,"MODELO",
            "Elegí primero la marca",ViaVehicleCatalog.modelsFor(""),
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        model.setEnabled(false);
        final String[] previousMake={""};
        make.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence text,int start,int before,int count){
                String selected=text.toString().trim();
                if(selected.equalsIgnoreCase(previousMake[0]))return;
                previousMake[0]=selected;
                model.setText("",false);
                model.setEnabled(!selected.isEmpty());
                model.setHint(selected.isEmpty()?"Elegí primero la marca":
                    "Elegí o escribí un modelo");
                qaChoiceOptions(model,ViaVehicleCatalog.modelsFor(selected));
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        qaAllowOther(make,"Escribí la marca que falta");
        qaAllowOther(model,"Escribí el modelo que falta");
        android.widget.AutoCompleteTextView year=qaChoiceField(page,
            "AÑO DEL VEHÍCULO","Elegí el año",ViaVehicleCatalog.years(),
            InputType.TYPE_CLASS_NUMBER);
        EditText plate=authField(page,"MATRÍCULA FICTICIA","QA1234",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,false);
        android.widget.AutoCompleteTextView color=qaChoiceField(page,"COLOR",
            "Elegí o escribí un color",ViaVehicleCatalog.colors(),
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        qaAllowOther(color,"Escribí el color que falta");
        LinearLayout capacity=row();
        EditText passengers=authFieldColumn("PASAJEROS","4",capacity);
        EditText bags=authFieldColumn("VALIJAS","2",capacity);
        page.addView(capacity,new LinearLayout.LayoutParams(-1,-2));
        passengers.setInputType(InputType.TYPE_CLASS_NUMBER);
        bags.setInputType(InputType.TYPE_CLASS_NUMBER);
        spacer(page,14);
        addLine(page,"FOTOGRAFÍA DEL VEHÍCULO",11,TEAL_DARK,true,9);
        addLine(page,"Sacá una foto de ensayo o elegí una imagen "+
            "de prueba de tu galería. Se reduce antes de enviarla.",
            12,MUTED,false,9);
        ImageView preview=new ImageView(this);
        qaPhotoPreview=preview;
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setContentDescription("Vista previa de la fotografía de prueba");
        preview.setBackground(bg(SOFT,13,BORDER));
        page.addView(preview,new LinearLayout.LayoutParams(-1,dp(158)));
        spacer(page,10);
        page.addView(button("Tomar foto o elegir de galería",false,
            v->qaChooseVehiclePhoto()),new LinearLayout.LayoutParams(-1,dp(46)));
        spacer(page,18);
        TextView photoNotice=text("La foto será obligatoria en esta prueba.",12,MUTED,false);
        page.addView(photoNotice);
        spacer(page,14);
        Button submit=button("Enviar solicitud para aprobación  →",true,null);
        page.addView(submit,new LinearLayout.LayoutParams(-1,dp(50)));
        LinearLayout wait=authWaiting(page);
        TextView error=authError(page);
        api("GET","/api/qa/driver-form",null,(status,result,problem)->{
            if(status==200)try{
                JSONObject config=new JSONObject(result).getJSONObject("config");
                qaPhotoRequired=config.optBoolean("photoRequired",true);
                photoNotice.setText(qaPhotoRequired?
                    "La foto de prueba es obligatoria.":
                    "La foto de prueba es opcional.");
                if(!config.optBoolean("open",true)){
                    submit.setEnabled(false);
                    authErrorText(error,"Las inscripciones están temporalmente cerradas.");
                }
            }catch(Exception ignored){}
        });
        submit.setOnClickListener(v->{
            String em=email.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            String ph=phone.getText().toString().trim();
            String yr=year.getText().toString().trim();
            String pax=passengers.getText().toString().trim();
            String luggage=bags.getText().toString().trim();
            if(name.getText().length()<3||!ph.matches("099000[0-9]{3}")||
                !em.matches("[a-z0-9._+-]+@qa\\.invalid")||
                password.getText().length()<12){
                authErrorText(error,"Solo datos ficticios: 099000xxx, "+
                    "correo @qa.invalid y clave de 12 caracteres.");
                return;
            }
            if(qaPhotoRequired&&qaPhotoData.isEmpty()){
                authErrorText(error,"Agregá una fotografía de prueba del vehículo.");
                return;
            }
            int y,n,b;
            try{y=Integer.parseInt(yr);n=Integer.parseInt(pax);
                b=Integer.parseInt(luggage);}catch(Exception e){
                authErrorText(error,"Revisá el año y las capacidades.");
                return;
            }
            JSONObject obj=new JSONObject(),car=new JSONObject();
            try{
                car.put("plate",plate.getText().toString().trim().toUpperCase(java.util.Locale.ROOT))
                    .put("make",make.getText().toString().trim())
                    .put("model",model.getText().toString().trim())
                    .put("year",y)
                    .put("color",color.getText().toString().trim())
                    .put("passengers",n).put("bags",b);
                obj.put("name",name.getText().toString().trim())
                    .put("email",em).put("phone",ph)
                    .put("password",password.getText().toString())
                    .put("vehicle",car).put("photoJpegBase64",qaPhotoData);
            }catch(Exception ignored){}
            authErrorText(error,"");
            authBusy(wait,submit,true,"Enviando solicitud y ficha del vehículo…");
            api("POST","/api/qa/driver-applications",obj,(status,result,problem)->{
                authBusy(wait,submit,false,"");
                if(status==201){
                    qaPhotoData="";password.setText("");
                    qaAwaitApproval(em);
                }else authErrorText(error,problem.isEmpty()?
                    "No se pudo registrar la solicitud.":problem);
            });
        });
    }

    private EditText authFieldColumn(String label,String value,LinearLayout row){
        LinearLayout box=column();
        addLine(box,label,10,MUTED,true,5);
        EditText input=new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(15);input.setText(value);
        input.setPadding(dp(13),dp(8),dp(13),dp(8));
        input.setBackground(bg(Color.WHITE,10,BORDER));
        box.addView(input,new LinearLayout.LayoutParams(-1,dp(46)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        lp.rightMargin=dp(8);
        row.addView(box,lp);
        return input;
    }

    private void qaAwaitApproval(String email){
        LinearLayout page=authPage("SOLICITUD RECIBIDA · QA",
            "Inscripción pendiente",
            "Tus datos y la fotografía de prueba se registraron. "+
            "El administrador podrá revisarlos en la bandeja de conductores.");
        LinearLayout card=card();
        addLine(card,"◷ Esperando autorización",17,TEAL_DARK,true,9);
        addLine(card,"Cuenta: "+email,12,MUTED,false,7);
        addLine(card,"Todavía no podés ver solicitudes ni cotizar viajes.",
            13,INK,false,0);
        appendCard(page,card,18);
        page.addView(button("Ir a ingresar",true,v->qaLogin()),
            new LinearLayout.LayoutParams(-1,dp(47)));
    }

    private void qaChooseVehiclePhoto(){
        new AlertDialog.Builder(this)
            .setTitle("Fotografía de prueba")
            .setItems(new String[]{"Tomar con cámara","Elegir de galería"},
                (dialog,index)->{
                    try{
                        Intent intent=index==0?
                            new Intent(MediaStore.ACTION_IMAGE_CAPTURE):
                            new Intent(Intent.ACTION_GET_CONTENT);
                        if(index!=0)intent.setType("image/*");
                        startActivityForResult(intent,index==0?
                            QA_IMAGE_CAMERA:QA_IMAGE_GALLERY);
                    }catch(Exception e){message("No se pudo abrir la cámara o la galería.");}
                })
            .setNegativeButton("Volver",null).show();
    }

    private static final int COMMERCIAL_DOCUMENT=14961;
    private byte[] commercialPendingBytes;
    private java.util.function.BooleanSupplier commercialPendingOwner;
    private Runnable commercialPendingAfter;
    void saveCommercialDocument(byte[] bytes,String filename,String mime,java.util.function.BooleanSupplier owner,Runnable after){
        if(!owner.getAsBoolean()||commercialPendingBytes!=null){Toast.makeText(this,"No se pudo iniciar el guardado. Revisá la sesión e intentá nuevamente.",Toast.LENGTH_LONG).show();return;}
        commercialPendingBytes=bytes;commercialPendingOwner=owner;commercialPendingAfter=after;
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,filename),COMMERCIAL_DOCUMENT);}
        catch(Exception e){commercialPendingBytes=null;commercialPendingOwner=null;commercialPendingAfter=null;Toast.makeText(this,"No se pudo abrir el selector de archivos.",Toast.LENGTH_LONG).show();}
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==COMMERCIAL_DOCUMENT){
            byte[] bytes=commercialPendingBytes;java.util.function.BooleanSupplier owner=commercialPendingOwner;Runnable after=commercialPendingAfter;
            commercialPendingBytes=null;commercialPendingOwner=null;commercialPendingAfter=null;
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&"content".equals(data.getData().getScheme())&&bytes!=null&&owner!=null&&owner.getAsBoolean()){
                try{try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new java.io.IOException("Archivo no disponible");out.write(bytes);}Toast.makeText(this,"Archivo guardado.",Toast.LENGTH_SHORT).show();if(after!=null&&owner.getAsBoolean())after.run();}
                catch(Exception e){Toast.makeText(this,"No se pudo guardar el archivo.",Toast.LENGTH_LONG).show();}
            }else Toast.makeText(this,resultCode==RESULT_CANCELED?"Guardado cancelado.":"No se pudo guardar. Revisá la sesión y el destino.",Toast.LENGTH_LONG).show();
            return;
        }
        if(driverProfile!=null&&driverProfile.onResult(requestCode,resultCode,data))return;
        if(requestCode==GUIDE_OVERLAY&&(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)){
            finishPermissionsGuide();
            return;
        }
        if(!BuildConfig.VIA_ONBOARD_QA||resultCode!=RESULT_OK||data==null||
            (requestCode!=QA_IMAGE_CAMERA&&requestCode!=QA_IMAGE_GALLERY))return;
        try{
            Bitmap photo=null;
            if(requestCode==QA_IMAGE_CAMERA){
                Object small=data.getExtras()==null?null:data.getExtras().get("data");
                if(small instanceof Bitmap)photo=(Bitmap)small;
            }else if(data.getData()!=null){
                try(InputStream stream=getContentResolver().openInputStream(data.getData())){
                    BitmapFactory.Options opt=new BitmapFactory.Options();
                    opt.inSampleSize=3;photo=BitmapFactory.decodeStream(stream,null,opt);
                }
            }
            if(photo==null){message("No se pudo leer la fotografía.");return;}
            int w=photo.getWidth(),h=photo.getHeight();
            float ratio=Math.min(1.0f,600.0f/Math.max(w,h));
            Bitmap reduced=Bitmap.createScaledBitmap(photo,
                Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)),true);
            ByteArrayOutputStream stream=new ByteArrayOutputStream();
            reduced.compress(Bitmap.CompressFormat.JPEG,62,stream);
            int quality=50;
            while(stream.size()>118000&&quality>=20){
                stream.reset();reduced.compress(Bitmap.CompressFormat.JPEG,quality,stream);
                quality-=10;
            }
            if(stream.size()>118000){message("La imagen es muy grande.");return;}
            qaPhotoData=Base64.encodeToString(stream.toByteArray(),Base64.NO_WRAP);
            if(qaPhotoPreview!=null)qaPhotoPreview.setImageBitmap(reduced);
            message("Fotografía de prueba incorporada.");
        }catch(Exception e){message("No pudimos procesar la fotografía.");}
    }

    private void startQaSession(String persona){
        if(!BuildConfig.VIA_ONLINE_QA)return;
        if(tripReminderDialog!=null)tripReminderDialog.dismiss();
        if(driverProfile!=null)driverProfile.clearAccount();
        if(BuildConfig.VIA_DRIVER_PROFILE_QA)stopService(new Intent(this,RequestMonitorService.class));
        staffToken=null;
        staffRefreshToken=null;
        operatorKey=null;
        staffRole="driver";
        staffName="";commercialPhone="";commercialActor="";
        staffUserId="";
        canManageRoles=false;
        loading=false;
        lastPayload="";
        routeResults.clear();
        root.removeAllViews();
        root.setBackgroundColor(LIGHT);
        LinearLayout loading=column();
        loading.setPadding(dp(22),dp(28),dp(22),dp(20));
        addLine(loading,"VÍA TRASLADOS · QA ONLINE",12,TEAL_DARK,true,10);
        addLine(loading,"Iniciando sesión",25,INK,true,10);
        addLine(loading,"Datos sintéticos en Cloudflare D1 QA. "+
            "No se utiliza la base de producción.",13,MUTED,false,20);
        Button retry=button("Conectar nuevamente",false,v->startQaSession(persona));
        retry.setVisibility(View.GONE);
        loading.addView(retry,new LinearLayout.LayoutParams(-1,dp(46)));
        root.addView(loading,new LinearLayout.LayoutParams(-1,-2));
        JSONObject request=new JSONObject();
        try{request.put("role",persona);
            if(BuildConfig.VIA_DRIVER_PROFILE_QA){
                android.content.SharedPreferences pref=getSharedPreferences("via_private_profile_qa",MODE_PRIVATE);
                String key=pref.getString("session_key","");
                if(!key.matches("[a-f0-9]{64}")){byte[] bytes=new byte[32];new java.security.SecureRandom().nextBytes(bytes);StringBuilder hex=new StringBuilder();for(byte b:bytes)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));key=hex.toString();pref.edit().putString("session_key",key).commit();}
                request.put("installKey",key);
            }
        }catch(Exception ignored){}
        api("POST","/api/qa/session",request,(status,result,error)->{
            if(status!=200){
                addLine(loading,"No se pudo acceder al servidor QA: "+
                    (error.isEmpty()?"revisá el entorno de pruebas.":error),
                    13,ORANGE,false,12);
                retry.setVisibility(View.VISIBLE);
                return;
            }
            try{
                JSONObject response=new JSONObject(result);
                JSONObject user=response.getJSONObject("user");
                staffToken=response.getString("token");
                staffRole=user.getString("role");
                staffName=user.getString("name");rememberCommercialContact(user);
                staffUserId=user.getString("id");
                canManageRoles=user.optJSONObject("capabilities")!=null&&
                    user.optJSONObject("capabilities").optBoolean("canManageRoles",false);
                operatorKey=null;
                adminLoaded=false;
                tab="solicitudes";
                subtab="nuevas";
                fetchBookings(true);
            }catch(Exception exc){
                addLine(loading,"No se pudo interpretar la sesión QA.",13,ORANGE,false,10);
                retry.setVisibility(View.VISIBLE);
            }
        });
    }
    private void chooseQaRole(){
        if(!BuildConfig.VIA_ONLINE_QA)return;
        String[] choices=BuildConfig.VIA_DRIVER_PROFILE_QA?new String[]{"Administración","Conductor"}:new String[]{"Administrador QA","Socio QA","Contratado QA"};
        String[] roles=BuildConfig.VIA_DRIVER_PROFILE_QA?new String[]{"admin","driver"}:new String[]{"admin","partner","contractor"};
        new AlertDialog.Builder(this)
            .setTitle("Perfil de prueba")
            .setMessage("Cada perfil consulta permisos reales del backend QA. "+
                "Todos los usuarios y viajes son ficticios.")
            .setItems(choices,(dialog,index)->startQaSession(roles[index]))
            .setNegativeButton("Cancelar",null).show();
    }
    private void resetQaData(){
        if(!BuildConfig.VIA_ONLINE_QA)return;
        if(!"admin".equals(staffRole)){message("Elegí primero el perfil administrador QA.");return;}
        new AlertDialog.Builder(this)
            .setTitle("Reiniciar solicitudes de prueba")
            .setMessage("Se eliminarán las cotizaciones y asignaciones únicamente de "+
                "la base de datos QA. Producción no cambia.")
            .setNegativeButton("Volver",null)
            .setPositiveButton("Reiniciar QA",(dialog,which)->{
                JSONObject p=new JSONObject();
                try{p.put("confirm","REINICIAR_QA");}catch(Exception ignored){}
                api("POST","/api/qa/reset",p,(status,result,error)->{
                    if(status==200){message("Solicitudes QA reiniciadas.");fetchBookings(true);}
                    else message(error.isEmpty()?"No se pudo reiniciar QA.":error);
                });
            }).show();
    }

    private int dp(float n) { return (int)(n * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable bg(int fill, int radius, int border) {
        GradientDrawable b = new GradientDrawable();
        b.setColor(fill);
        b.setCornerRadius(dp(radius));
        if (border != 0) b.setStroke(dp(1), border);
        return b;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private void addLine(LinearLayout container, String s, float size, int color,
                         boolean bold, int bottom) {
        TextView t = text(s, size, color, bold);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(bottom);
        container.addView(t, p);
    }

    private android.graphics.drawable.Drawable ripple(int color, int border, int radius) {
        return new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.argb(31, 0, 102, 95)),
            bg(color, radius, border), null);
    }

    private Button button(String label, boolean primary, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setLetterSpacing(0);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primary ? Color.WHITE : TEAL_DARK);
        b.setBackground(ripple(primary ? TEAL : Color.WHITE, primary ? 0 : BORDER, 13));
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        b.setMinHeight(dp(48));
        b.setMinWidth(0);
        b.setOnClickListener(click);
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = column();
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setBackground(bg(Color.WHITE, 16, BORDER));
        c.setElevation(0);
        return c;
    }

    private void appendCard(LinearLayout parent, LinearLayout c, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(margin);
        parent.addView(c, p);
    }

    private void spacer(LinearLayout l, int height) {
        View v = new View(this);
        l.addView(v, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private TextView actionText(String label, int color, View.OnClickListener action) {
        TextView v = text(label, 13, color, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(46));
        v.setPadding(dp(9), dp(9), dp(9), dp(9));
        v.setBackground(ripple(Color.TRANSPARENT, 0, 10));
        v.setOnClickListener(action);
        v.setClickable(true);
        v.setFocusable(true);
        return v;
    }

    private LinearLayout inputShell(String icon, EditText input, boolean isPassword) {
        LinearLayout shell = row();
        shell.setPadding(dp(13), 0, dp(12), 0);
        shell.setBackground(bg(Color.WHITE, 12, BORDER));
        TextView leading = text(icon, 19, MUTED, false);
        leading.setGravity(Gravity.CENTER);
        shell.addView(leading, new LinearLayout.LayoutParams(dp(24), dp(48)));
        LinearLayout.LayoutParams inputLayout = new LinearLayout.LayoutParams(0, dp(52), 1);
        inputLayout.leftMargin = dp(10);
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setTextSize(16);
        input.setSingleLine(true);
        input.setTextColor(INK);
        input.setHintTextColor(Color.rgb(153, 168, 165));
        input.setPadding(0, dp(6), 0, dp(6));
        shell.addView(input, inputLayout);
        if (isPassword) {
            // setSingleLine() above can replace the password transformation.
            // Keep the password input type for autofill/IME, and use only
            // the transformation to reveal explicitly.
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            input.setTypeface(Typeface.DEFAULT);
            input.setSaveEnabled(false);
            if(android.os.Build.VERSION.SDK_INT>=26)input.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
            TextView eye = actionText("Mostrar", TEAL_DARK, null);
            eye.setTextSize(12);
            setPasswordVisible(input,eye,false);
            eye.setOnClickListener(v->setPasswordVisible(input,eye,input.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod));
            passwordControls.put(input,new java.lang.ref.WeakReference<>(eye));
            input.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                public void onViewAttachedToWindow(View view){setPasswordVisible(input,eye,false);passwordControls.put(input,new java.lang.ref.WeakReference<>(eye));}
                public void onViewDetachedFromWindow(View view){setPasswordVisible(input,eye,false);passwordControls.remove(input);}
            });
            shell.addView(eye, new LinearLayout.LayoutParams(-2, dp(48)));
        }
        return shell;
    }

    private final java.util.WeakHashMap<EditText,java.lang.ref.WeakReference<TextView>> passwordControls=new java.util.WeakHashMap<>();
    private void setPasswordVisible(EditText input,TextView eye,boolean show){
        int start=input.getSelectionStart(),end=input.getSelectionEnd();
        input.setTransformationMethod(show?null:android.text.method.PasswordTransformationMethod.getInstance());
        int len=input.length();if(start>=0&&end>=0)input.setSelection(Math.min(start,len),Math.min(end,len));
        eye.setText(show?"Ocultar":"Mostrar");eye.setCompoundDrawables(AuthPremium.eye(this,show),null,null,null);eye.setCompoundDrawablePadding(dp(4));
        eye.setContentDescription(show?"Ocultar contraseña":"Mostrar contraseña");
    }
    private void hidePasswordControls(){
        for(java.util.Map.Entry<EditText,java.lang.ref.WeakReference<TextView>> entry:new java.util.ArrayList<>(passwordControls.entrySet())){
            EditText input=entry.getKey();TextView eye=entry.getValue().get();
            if(input!=null&&eye!=null)setPasswordVisible(input,eye,false);
        }
    }
    private boolean authFlow = false;
    private JSONArray managedAdmins = new JSONArray();
    private boolean canManageRoles = false; // Privilegio decidido por el servidor, nunca por el teléfono en la APK.
    private String staffUserId = "";

    @Override public void onBackPressed() {
        if(authFlow){
            if(BuildConfig.VIA_ONBOARD_QA)qaWelcome();
            else loginScreen();
            return;
        }
        super.onBackPressed();
    }

    private LinearLayout authPage(String eyebrow, String heading, String subtitle) {
        authFlow = true;
        root.removeAllViews();
        root.setBackgroundColor(LIGHT);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));

        LinearLayout page = column();
        page.setPadding(dp(25), dp(16), dp(25), dp(28));
        scroll.addView(page);
        LinearLayout top = row();
        TextView back = actionText("‹  Volver", TEAL_DARK,
            v->{if(BuildConfig.VIA_ONBOARD_QA)qaWelcome();else loginScreen();});
        back.setTextSize(14);
        top.addView(back, new LinearLayout.LayoutParams(0, dp(44), 1));
        TextView signature = text("VÍA  /  TRASLADOS", 11, MUTED, true);
        signature.setLetterSpacing(0.10f);
        top.addView(signature);
        page.addView(top);
        spacer(page, 27);

        TextView label = text(eyebrow, 11, TEAL_DARK, true);
        label.setLetterSpacing(0.15f);
        page.addView(label);
        spacer(page, 10);
        addLine(page, heading, 29, INK, true, 9);
        addLine(page, subtitle, 14, MUTED, false, 23);
        return page;
    }

    private EditText authField(LinearLayout page, String label, String hint, int inputType, boolean secret) {
        TextView caption = text(label, 11, MUTED, true);
        caption.setLetterSpacing(0.10f);
        page.addView(caption);
        spacer(page, 7);
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setInputType(inputType);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        page.addView(inputShell(secret ? "◈" : "·", input, secret),
            new LinearLayout.LayoutParams(-1, dp(52)));
        spacer(page, 15);
        return input;
    }

    // Menú de sugerencias con búsqueda y escritura manual. Reutiliza la
    // apariencia de los campos premium y no requiere acceso a internet.
    private android.widget.AutoCompleteTextView qaChoiceField(
            LinearLayout page,String label,String hint,String[] options,int type){
        TextView caption=text(label,11,MUTED,true);
        caption.setLetterSpacing(0.10f);
        page.addView(caption);
        spacer(page,7);
        android.widget.AutoCompleteTextView input=
            new android.widget.AutoCompleteTextView(this);
        input.setHint(hint);
        input.setInputType(type);
        input.setThreshold(1);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        input.setDropDownHeight(dp(288));
        input.setDropDownBackgroundDrawable(bg(Color.WHITE,12,BORDER));
        qaChoiceOptions(input,options);
        LinearLayout shell=inputShell("·",input,false);
        TextView arrow=actionText("▾",TEAL_DARK,v->{
            input.requestFocus();
            input.showDropDown();
        });
        arrow.setTextSize(23);
        arrow.setGravity(Gravity.CENTER);
        arrow.setContentDescription("Mostrar opciones de "+label.toLowerCase(
            java.util.Locale.ROOT));
        shell.addView(arrow,new LinearLayout.LayoutParams(dp(34),dp(48)));
        page.addView(shell,new LinearLayout.LayoutParams(-1,dp(52)));
        input.setOnClickListener(v->input.showDropDown());
        spacer(page,15);
        return input;
    }

    private void qaChoiceOptions(android.widget.AutoCompleteTextView field,
            String[] values){
        field.setAdapter(new android.widget.ArrayAdapter<String>(this,
            android.R.layout.simple_dropdown_item_1line,values));
    }

    private void qaAllowOther(android.widget.AutoCompleteTextView field,
            String placeholder){
        field.setOnItemClickListener((parent,view,position,id)->{
            if(!ViaVehicleCatalog.OTHER.equals(
                String.valueOf(parent.getItemAtPosition(position))))return;
            field.setText("",false);
            field.setHint(placeholder);
            field.requestFocus();
            android.view.inputmethod.InputMethodManager keyboard=
                (android.view.inputmethod.InputMethodManager)
                getSystemService(INPUT_METHOD_SERVICE);
            if(keyboard!=null)keyboard.showSoftInput(field,
                android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private LinearLayout authWaiting(LinearLayout page) {
        LinearLayout wait = column();
        wait.setVisibility(View.GONE);
        TextView status = text("", 13, MUTED, false);
        wait.addView(status);
        spacer(wait, 8);
        android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null,
            android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));
        wait.addView(bar, new LinearLayout.LayoutParams(-1, dp(3)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(15);
        page.addView(wait, p);
        return wait;
    }

    private void authBusy(LinearLayout wait, Button button, boolean busy, String description) {
        ((TextView) wait.getChildAt(0)).setText(description);
        wait.setVisibility(busy ? View.VISIBLE : View.GONE);
        button.setEnabled(!busy);
        button.setAlpha(busy ? 0.68f : 1f);
    }

    private TextView authError(LinearLayout page) {
        TextView error = text("", 13, ORANGE, false);
        error.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        page.addView(error, lp);
        return error;
    }

    private void authErrorText(TextView view, String message) {
        view.setText(message);
        view.setVisibility(message == null || message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void accountResult(boolean ready, String role) {
        LinearLayout page = authPage("CUENTA VERIFICADA",
            ready ? "Todo pronto." : "Correo confirmado.",
            ready ? "Tu cuenta está lista para comenzar." :
                    "Tu cuenta quedó registrada. Te avisaremos cuando el administrador la habilite.");
        spacer(page, 9);
        LinearLayout status = card();
        addLine(status, ready ? "✓ Acceso habilitado" : "◷ Esperando aprobación",
            17, ready ? TEAL_DARK : INK, true, 8);
        addLine(status, ready ?
            "Ya podés ingresar con tu celular y contraseña." :
            "La verificación del correo está completa. Falta autorizar tu cuenta.",
            13, MUTED, false, 0);
        appendCard(page, status, 21);
        Button enter = button("Ir a ingresar  →", true, v -> loginScreen());
        page.addView(enter, new LinearLayout.LayoutParams(-1, dp(52)));
    }

    private void loginPhone(String phone, String password) {
        if (phone.trim().isEmpty() || password.isEmpty()) {
            message("Ingresá tu celular y contraseña.");
            return;
        }
        JSONObject data = new JSONObject();
        try {
            data.put("phone", phone.trim());
            data.put("password", password);
        } catch (Exception ignored) {}
        signInPending();
        api("POST", "/api/staff/login-phone", data, (status, response, error) -> {
            if (status == 200) {
                try {
                    JSONObject parsed = new JSONObject(response);
                    JSONObject user = parsed.getJSONObject("user");
                    operatorKey = null;
                    staffToken = parsed.getString("token");
                    staffRefreshToken = parsed.getString("refreshToken");
                    staffRole = user.getString("role");
                    staffUserId = user.optString("id", "");
                    JSONObject capabilities = user.optJSONObject("capabilities");
                    canManageRoles = "admin".equals(staffRole) && capabilities != null &&
                        capabilities.optBoolean("manageTeam", false);
                    staffName = user.optString("name", "");rememberCommercialContact(user);
                    rememberActiveSession();
                    getSharedPreferences("via_preferences", MODE_PRIVATE)
                        .edit().putString("last_phone", phone.trim()).apply();
                    tab = "admin".equals(staffRole) ? "administrar" : "viajes";
                    adminLoaded = false;
                    fetchBookings(true);
                    offerBiometric();
                } catch (Exception e) {
                    loginScreen();
                    message("No se pudo completar el ingreso.");
                }
            } else {
                loginScreen();
                new AlertDialog.Builder(this)
                    .setTitle("No pudimos ingresar")
                    .setMessage(error == null || error.isEmpty() ?
                        "Verificá tu número y contraseña." : error)
                    .setPositiveButton("Entendido", null).show();
            }
        });
    }

    private void adminMasterDialog() {
        LinearLayout form = formContainer();
        addLine(form, "Esta clave es solo para crear o recuperar tu cuenta de administrador. El acceso habitual se hace con celular y contraseña.",
            14, MUTED, false, 12);
        EditText key = formInput(form, "Clave maestra de administrador",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
            .setTitle("Acceso de administración")
            .setView(form)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Continuar", (dialog, which) -> {
                String entered = key.getText().toString();
                key.setText("");
                if (entered.isEmpty()) {
                    message("Ingresá la clave maestra.");
                    return;
                }
                operatorKey = entered;
                staffToken = null;
                staffRefreshToken = null;
                staffRole = "admin";
                staffName = "Administrador principal";
                tab = "administrar";
                adminLoaded = false;
                signInPending();
                fetchBookings(true);
            }).show();
    }

    // Ordinary logout closes the active session, not the saved biometric authorization.
    private void closeStaffSession(boolean unlink){
        if(tripWatch!=null){message("Finalizá el traslado activo antes de cerrar sesión.");return;}
        final boolean keep=!unlink&&BiometricVault.belongsTo(this,staffUserId);
        RequestMonitorService.setDesired(this,staffUserId,false);
        RequestMonitorService.stop(this);RequestMonitorService.clearAlerts(this);
        if(staffToken!=null&&(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_ONLINE_QA)){
            JSONObject payload=new JSONObject();
            try{
                // Revoke only the access bearer when keeping the enrolled refresh token.
                if(!keep&&staffRefreshToken!=null)payload.put("refreshToken",staffRefreshToken);
            }catch(Exception ignored){}
            api("POST","/api/staff/logout-device",payload,(status,response,error)->{});
        }
        if(!keep)BiometricVault.clear(this,unlink?"Desvinculación explícita":"Cierre sin vinculación de esta cuenta");
        StaffSession.clear(this);
        openUpdateAfterAuth=false;
        operatorKey=null;staffToken=null;staffRefreshToken=null;
        bookings=new JSONArray();lastPayload="";
        loginScreen();
    }

    private void loginScreen(){loginScreen(false);}
    private void loginScreen(boolean preserveMonitor) {
        MobilityQaUi.close(this);
        if(managementReferenceShown)setManagementWindow(false);
        closeVersionWindows();
        if(requestOptionsDialog!=null){requestOptionsDialog.dismiss();requestOptionsDialog=null;}requestFold.clear();requestFeed.account("");requestViewAccount="";requestAgeViews.clear();premiumRequestResults=null;premiumRequestTabCounts=null;requestBellBadge=null;
        autoBiometricPending=false;biometricEnrollmentQueued=false;
        if(biometricOfferDialog!=null)biometricOfferDialog.dismiss();
        sessionGeneration++;
        renewingSession=false;restoredSession=false;lastSessionRenewal=0;
        adminLoaded=false;loading=false;lastPayload="";siteEnabled=false;bookingSyncAt=0;bookingSyncState="initial";bookingSyncLabel=null;personalAgenda=true;
        managedDrivers=new JSONArray();managedOperationalRoster=null;approvedDrivers=new JSONArray();bookings=new JSONArray();
        if(acceptanceDialog!=null)acceptanceDialog.dismiss();
        if(tripReminderDialog!=null)tripReminderDialog.dismiss();
        handler.removeCallbacks(advanceRequestAlerts);
        if(driverProfile!=null)driverProfile.clearAccount();
        clearTripWatch();if(liveTripNotice!=null)liveTripNotice.dismiss();
        if(newRequestDialog!=null)newRequestDialog.dismiss();
        if(!preserveMonitor&&!staffUserId.isEmpty())RequestMonitorService.stop(this);
        alertServiceAttempted=false;
        authFlow = false;
        root.removeAllViews();
        operatorKey = null;
        staffToken = null;
        staffRefreshToken = null;
        staffRole = "driver";
        staffName="";commercialPhone="";commercialActor="";
        staffUserId = "";
        if(appUpdates!=null)appUpdates.account("");
        routeResults.clear();
        routeStarted.clear();
        routeFailures.clear();
        routeCards.clear();
        routeCardBookings.clear();
        routeProviderMissing=false;
        routeLastFailureAt=0;
        canManageRoles = false;
        managedAdmins = new JSONArray();
        root.setBackgroundColor(LIGHT);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout page = column();
        page.setBackground(AuthPremium.surface(this,0));
        scroll.addView(page);
        android.widget.ImageView cover=authImage(AuthArt.hero(this),"Vía Traslados · Centro de operaciones · Montevideo");
        int heroHeight=Math.min(205,Math.max(130,(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density*.435f)));
        page.addView(cover,new LinearLayout.LayoutParams(-1,dp(heroHeight)));
        if(android.animation.ValueAnimator.areAnimatorsEnabled()){cover.setAlpha(.65f);cover.animate().alpha(1f).setDuration(320).start();}
        LinearLayout fields=column();fields.setPadding(dp(22),dp(7),dp(22),dp(12));page.addView(fields,new LinearLayout.LayoutParams(-1,-2));
        page=fields;
        TextView welcome=text("Bienvenido",26,AuthPremium.DEEP,true);welcome.setGravity(Gravity.CENTER);page.addView(welcome);
        TextView caption=text("Ingresá para gestionar tus traslados.",13,INK,false);caption.setGravity(Gravity.CENTER);page.addView(caption);
        spacer(page,5);View accent=new View(this);accent.setBackground(bg(AuthPremium.GOLD,3,0));LinearLayout.LayoutParams accentLp=new LinearLayout.LayoutParams(dp(46),dp(2));accentLp.gravity=Gravity.CENTER;page.addView(accent,accentLp);spacer(page,8);
        TextView phoneLabel = text("CELULAR", 11, MUTED, true);
        phoneLabel.setLetterSpacing(0.12f);
        page.addView(phoneLabel);
        spacer(page, 3);
        EditText phone = new EditText(this);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setHint("099 123 456");
        phone.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        phone.setText(getSharedPreferences("via_preferences", MODE_PRIVATE).getString("last_phone", ""));
        LinearLayout phoneShell=inputShell("☎",phone,false);styleAuthInput(phoneShell,"phone");page.addView(phoneShell,new LinearLayout.LayoutParams(-1,dp(52)));phone.setAutofillHints(View.AUTOFILL_HINT_USERNAME,View.AUTOFILL_HINT_PHONE);spacer(page,8);

        TextView passLabel = text("CONTRASEÑA", 11, MUTED, true);
        passLabel.setLetterSpacing(0.12f);
        page.addView(passLabel);
        spacer(page, 3);
        EditText password = new EditText(this);
        password.setHint("Tu contraseña");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        LinearLayout passwordShell=inputShell("◈",password,true);styleAuthInput(passwordShell,"lock");page.addView(passwordShell,new LinearLayout.LayoutParams(-1,dp(52)));
        password.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                loginPhone(phone.getText().toString(), password.getText().toString());
                return true;
            }
            return false;
        });
        TextView forgot = actionText("¿Olvidaste tu contraseña?", TEAL_DARK,
            v -> passwordResetStart(phone.getText().toString()));
        forgot.setTextSize(12);forgot.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);page.addView(forgot,new LinearLayout.LayoutParams(-1,dp(46)));
        if(BuildConfig.VIA_PRODUCTION||BiometricVault.supported(this)||BiometricVault.hasSaved(this)){
            page.addView(authFingerprintAction(),new LinearLayout.LayoutParams(-1,dp(62)));spacer(page,8);
        }
        LinearLayout enter=row();enter.setGravity(Gravity.CENTER);enter.setBackground(AuthPremium.surface(this,2));enter.setElevation(dp(3));
        TextView enterLabel=text("Ingresar",19,Color.WHITE,true);enter.addView(enterLabel);View separator=new View(this);separator.setBackgroundColor(AuthPremium.GOLD);LinearLayout.LayoutParams div=new LinearLayout.LayoutParams(dp(1),dp(25));div.leftMargin=dp(18);div.rightMargin=dp(12);enter.addView(separator,div);enter.addView(new AuthPremium.Door(this),new LinearLayout.LayoutParams(dp(36),dp(40)));
        enter.setContentDescription("Ingresar");enter.setFocusable(true);enter.setOnClickListener(v->{hidePasswordControls();loginPhone(phone.getText().toString(),password.getText().toString());});
        page.addView(enter,new LinearLayout.LayoutParams(-1,dp(52)));spacer(page,9);
        View line=new View(this);line.setBackgroundColor(BORDER);page.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout signup = row();signup.setGravity(Gravity.CENTER);
        TextView question = text("¿Sos nuevo?", 13, MUTED, false);
        signup.addView(question);
        TextView register = actionText("Solicitar registro  →", TEAL_DARK, v -> driverRegister());
        signup.addView(register);
        page.addView(signup);
        LinearLayout extras = row();extras.setGravity(Gravity.CENTER);
        TextView verify = actionText("Verificar correo", TEAL_DARK, v -> askEmailForVerification());verify.setTextSize(12);
        extras.addView(verify);
        View tiny = new View(this);
        tiny.setBackgroundColor(BORDER);
        LinearLayout.LayoutParams sep = new LinearLayout.LayoutParams(dp(1), dp(16));
        sep.leftMargin = dp(5);
        sep.rightMargin = dp(5);
        extras.addView(tiny, sep);
        TextView admin = actionText("Ayuda para ingresar", MUTED, v ->
            new AlertDialog.Builder(this)
                .setTitle("Acceso a Vía Traslados")
                .setMessage("Ingresá con tu celular y contraseña. Los permisos de tu cuenta se reconocerán automáticamente. La clave maestra anterior solo se usa para recuperación excepcional.")
                .setNegativeButton("Cerrar", null)
                .setPositiveButton("Recuperación avanzada", (d,w) -> adminMasterDialog())
                .show());
        admin.setTextSize(12);extras.addView(admin);
        page.addView(extras);
        spacer(page, 6);

        TextView foot = text(BuildConfig.VIA_PRODUCTION
            ? "V"+AppUpdateFlow.displayVersion(BuildConfig.VERSION_NAME)+" · PRODUCCIÓN · DATOS REALES" : "ACCESO SEGURO  ·  VÍA TRASLADOS",
            10, MUTED, true);
        foot.setGravity(Gravity.CENTER);
        foot.setLetterSpacing(0.10f);
        page.addView(foot);
    }

    private android.widget.ImageView authImage(android.graphics.Bitmap bitmap,String description){
        android.widget.ImageView view=new android.widget.ImageView(this);
        view.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);view.setImageBitmap(bitmap);view.setContentDescription(description);return view;
    }
    private void styleAuthInput(LinearLayout shell,String glyph){
        shell.setBackground(AuthPremium.field(this));shell.setElevation(dp(3));
        shell.removeViewAt(0);shell.addView(new AlertGlyph(this,glyph,AuthPremium.TEAL),0,new LinearLayout.LayoutParams(dp(24),dp(48)));
    }
    private LinearLayout authFingerprintAction(){
        LinearLayout tile=row();tile.setPadding(dp(16),dp(6),dp(12),dp(6));tile.setBackground(AuthPremium.surface(this,3));tile.setElevation(dp(2));
        android.widget.FrameLayout badge=new android.widget.FrameLayout(this);badge.setBackground(bg(AuthPremium.DEEP,24,AuthPremium.GOLD));
        badge.addView(new AlertGlyph(this,"fingerprint",0xffe9cb7d),new android.widget.FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER));tile.addView(badge,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout words=column();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(12);compactLine(words,"Ingresar con huella",16,AuthPremium.DEEP,true,2);compactLine(words,BiometricVault.hasBinding(this)?"Acceso rápido y seguro":"Configurá el acceso seguro",12,MUTED,false,0);tile.addView(words,lp);
        tile.setContentDescription("Ingresar con huella · Acceso rápido y seguro");tile.setFocusable(true);tile.setOnClickListener(v->{autoBiometricPending=false;biometricLogin();});return tile;
    }
    private void signInPending() {
        MobilityQaUi.close(this);
        sessionGeneration++;
        hidePasswordControls();
        root.removeAllViews();
        LinearLayout c=column();c.setGravity(Gravity.CENTER_HORIZONTAL);c.setBackground(AuthPremium.surface(this,4));
        root.addView(c,new LinearLayout.LayoutParams(-1,-1));
        View top=new View(this);c.addView(top,new LinearLayout.LayoutParams(1,0,1));
        android.widget.ImageView mark=new android.widget.ImageView(this);mark.setImageResource(R.drawable.driver_icon);c.addView(mark,new LinearLayout.LayoutParams(dp(70),dp(70)));
        TextView brand=text("Vía Traslados",25,Color.WHITE,true);brand.setGravity(Gravity.CENTER);c.addView(brand);
        TextView tagline=text("TRASLADOS PRIVADOS PROGRAMADOS",10,0xffe9d095,true);tagline.setLetterSpacing(.12f);tagline.setGravity(Gravity.CENTER);c.addView(tagline);spacer(c,18);
        android.widget.FrameLayout road=new android.widget.FrameLayout(this);road.setClipChildren(true);AuthPremium.MovingPhoto vehicle=new AuthPremium.MovingPhoto(this,AuthArt.car(this));vehicle.setContentDescription("Vehículo en la rambla");road.addView(vehicle,new android.widget.FrameLayout.LayoutParams(-1,-1));c.addView(road,new LinearLayout.LayoutParams(-1,dp(148)));
        spacer(c,24);
        android.widget.FrameLayout loadingMark=new android.widget.FrameLayout(this);loadingMark.setBackground(bg(0xff055052,26,AuthPremium.GOLD));loadingMark.addView(new AlertGlyph(this,"route",0xfff2d080),new android.widget.FrameLayout.LayoutParams(dp(30),dp(30),Gravity.CENTER));c.addView(loadingMark,new LinearLayout.LayoutParams(dp(52),dp(52)));spacer(c,12);
        TextView t=text("Preparando tu espacio…",20,Color.WHITE,true);t.setGravity(Gravity.CENTER);c.addView(t);
        TextView sub=text("Cargando tu centro de operaciones",13,0xffc9e3e5,false);sub.setGravity(Gravity.CENTER);c.addView(sub);spacer(c,12);
        AuthPremium.Progress progress=new AuthPremium.Progress(this);c.addView(progress,new LinearLayout.LayoutParams(dp(190),dp(14)));
        View bottom=new View(this);c.addView(bottom,new LinearLayout.LayoutParams(1,0,2));
    }

    private interface Done { void call(int status, String body, String error); }
    private void api(String method, String path, JSONObject payload, Done done) {
        apiOn(executor,method,path,payload,done,null);
    }
    private void apiBackground(String method,String path,JSONObject payload,Done done){
        apiOn(backgroundExecutor,method,path,payload,done,null);
    }
    private void apiOn(ExecutorService lane,String method,String path,JSONObject payload,Done done,Runnable stale){
        if (BuildConfig.VIA_PREVIEW) {
            handler.post(() -> {
                if (isFinishing()) return;
                ViaPreviewData.Reply reply = ViaPreviewData.request(method,path,payload);
                String error = "";
                if (reply.status >= 400) {
                    try { error = new JSONObject(reply.body).optString("error","Sin conexión en demo"); }
                    catch(Exception ignored) { error = "Modo demostración"; }
                }
                done.call(reply.status,reply.body,error);
            });
            return;
        }
        final String key = operatorKey;
        final String token = staffToken;
        final long generation=sessionGeneration;
        lane.execute(() -> {
            int status = 0;
            String result = "";
            String error = "";
            try {
                okhttp3.Request.Builder builder = new okhttp3.Request.Builder()
                    .url((BuildConfig.VIA_DRIVER_PROFILE_QA ? PROFILE_QA_API : BuildConfig.VIA_ONLINE_QA ? API_QA : API) + path)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache");
                if (token != null && !token.isEmpty()) builder.header("Authorization", "Bearer " + token);
                else if (key != null && !key.isEmpty()) builder.header("X-Operator-Key", key);
                if (payload != null) {
                    okhttp3.MediaType media = okhttp3.MediaType.get("application/json; charset=utf-8");
                    okhttp3.RequestBody body = okhttp3.RequestBody.create(payload.toString(), media);
                    builder.method(method, body);
                } else builder.get();
                okhttp3.Call call=apiClient.newCall(builder.build());
                if(stale!=null)call.timeout().timeout(20,java.util.concurrent.TimeUnit.SECONDS);
                try (okhttp3.Response response = call.execute()) {
                    status = response.code();
                    okhttp3.ResponseBody reply = response.body();
                    if (reply != null) {
                        if (reply.contentLength() > 2000000) throw new Exception("Respuesta demasiado grande");
                        result = reply.string();
                        if (result.length() > 2000000) throw new Exception("Respuesta demasiado grande");
                    }
                    if (status >= 400) {
                        JSONObject obj = new JSONObject(result);
                        error = obj.optString("error", "Error del servidor (" + status + ")");
                    }
                }
            } catch (Exception e) {
                error = "No se pudo conectar. Revisá la conexión a Internet.";
            }
            final int code = status;
            final String body = result;
            final String err = error;
            handler.post(() -> {
                if(isFinishing()||isDestroyed())return;
                if(generation==sessionGeneration&&java.util.Objects.equals(token,staffToken)&&java.util.Objects.equals(key,operatorKey))done.call(code,body,err);
                else if(stale!=null)stale.run(); // UI cleanup only; never deliver the old account's data.
            });
        });
    }

    private void rememberActiveSession(){
        if(BuildConfig.VIA_PRODUCTION&&staffRefreshToken!=null&&!staffUserId.isEmpty()&&StaffSession.rememberLogin(this,staffUserId,staffRefreshToken))
            UpdateCheckJob.schedule(this);
    }
    private void maybeOpenUpdate(){
        if(!openUpdateAfterAuth||!visible||appUpdates==null||staffToken==null||staffUserId.isEmpty()||authFlow||updateBusy())return;
        openUpdateAfterAuth=false;appUpdates.check(true);
    }

    private void sessionRetryScreen(String detail){
        LinearLayout page=authPage("SESIÓN · VÍA TRASLADOS","Volver a conectar",detail);
        page.addView(button("Reintentar",true,v->{if(staffToken!=null)fetchBookings(true);else if(!resumeVerifiedAccount())loginScreen();}),new LinearLayout.LayoutParams(-1,dp(48)));
        spacer(page,10);
        page.addView(button("Usar otra cuenta",false,v->{StaffSession.clear(this);BiometricVault.clear(this);RequestMonitorService.stop(this);loginScreen();}),new LinearLayout.LayoutParams(-1,dp(46)));
    }

    // Cold starts must validate the saved identity online before loading any private view.
    private boolean resumeVerifiedAccount(){
        if(!BuildConfig.VIA_PRODUCTION||staffToken!=null||renewingSession)return false;
        final StaffSession.Saved saved=StaffSession.foreground(this);
        if(saved==null)return false;
        autoBiometricPending=false;
        signInPending();
        renewingSession=true;
        final long generation=sessionGeneration;
        executor.execute(()->{
            StaffSession.Result result=StaffSession.renewForeground(getApplicationContext(),saved,null);
            handler.post(()->{
                if(isDestroyed()||isFinishing()||generation!=sessionGeneration||staffToken!=null)return;
                renewingSession=false;
                StaffSession.Saved current=StaffSession.foreground(this);
                if(result.denied()&&current==null){
                    if(BiometricVault.belongsTo(this,saved.actor))BiometricVault.clear(this,"Autorización vencida o revocada");
                    RequestMonitorService.stop(this);RequestMonitorService.clearAlerts(this);
                    loginScreen();message("Ingresá de nuevo para validar tu cuenta.");return;
                }
                if(current==null||!current.actor.equals(saved.actor)){loginScreen();return;}
                if(!result.ok()||!current.refresh.equals(result.refresh)){
                    sessionRetryScreen("No pudimos verificar la conexión. Tu sesión se conserva.");return;
                }
                applyVerifiedSession(current,result,true);
            });
        });
        return true;
    }
    private void applyVerifiedSession(StaffSession.Saved saved,StaffSession.Result result,boolean login){
        boolean initial=staffToken==null;
        staffToken=result.token;staffRefreshToken=result.refresh;
        staffUserId=saved.actor;operatorKey=null;
        staffRole=result.user.optString("role","driver");
        staffName=result.user.optString("name","");rememberCommercialContact(result.user);
        JSONObject caps=result.user.optJSONObject("capabilities");
        canManageRoles="admin".equals(staffRole)&&caps!=null&&caps.optBoolean("manageTeam",false);
        adminLoaded=false;loading=false;authFlow=false;
        if(initial){
            tab="admin".equals(staffRole)?"administrar":"viajes";restoredSession=true;
            UpdateCheckJob.schedule(this);
        }
        RequestMonitorService.updateToken(staffUserId,staffToken);
        fetchBookings(login||initial);
    }
    private void renewStaffSession(boolean login){
        if(!BuildConfig.VIA_PRODUCTION||renewingSession)return;
        // Renewal is permitted only within an already authenticated UI session.
        if(staffToken==null){loginScreen();return;}
        final StaffSession.Saved saved=StaffSession.read(this);
        if(saved==null||!saved.actor.equals(staffUserId)){loginScreen();return;}
        final String old=staffToken;
        final long generation=sessionGeneration;
        renewingSession=true;
        lastSessionRenewal=android.os.SystemClock.elapsedRealtime();
        executor.execute(()->{
            StaffSession.Result result=StaffSession.renewForeground(getApplicationContext(),saved,old);
            handler.post(()->{
                if(isDestroyed()||isFinishing()||sessionGeneration!=generation)return;
                renewingSession=false;
                if(result.ok()){
                    StaffSession.Saved current=StaffSession.foreground(this);
                    if(current==null||!saved.actor.equals(current.actor)||!current.refresh.equals(result.refresh)){loginScreen();return;}
                    applyVerifiedSession(current,result,login);
                }else if(result.denied()){
                    BiometricVault.clear(this,"Sesión operativa revocada por el servidor");
                    RequestMonitorService.stop(this);RequestMonitorService.clearAlerts(this);
                    loginScreen();message("Tu sesión venció o fue revocada. Ingresá nuevamente.");
                }else if(login||old==null){
                    sessionRetryScreen("No se pudo recuperar la conexión. Tu sesión se conserva.");
                }
            });
        });
    }

    // A successful reservation mutation is not a new login. Keep the current UI/session
    // through a transient read failure; a real server-side revocation is still enforced.
    private void refreshAfterReservationMutation(){
        reservationMutationGeneration++;
        fetchBookings(false);
    }

    private void fetchBookings(boolean login) {
        if ((operatorKey == null && staffToken == null) || loading || renewingSession) return;
        loading = true;bookingSyncState="loading";renderBookingSync();
        final long mutationGeneration=reservationMutationGeneration;
        Done reply=(status,result,error)->{
            // An old read in flight must not publish a stale state after a confirmed write.
            if(mutationGeneration!=reservationMutationGeneration){loading=false;fetchBookings(login);return;}
            handleBookingsReply(login,status,result,error);
        };
        if(login)api("GET","/api/operator/requests",null,reply);
        else apiBackground("GET","/api/operator/requests",null,reply);
    }

    private void handleBookingsReply(boolean login,int status,String result,String error){
            loading = false;
            endManagementWait(managementRefreshWait,status==200);managementRefreshWait=null;
            if (status == 200) {
                try {
                    JSONArray next = new JSONArray(result);
                    for(int i=0;i<next.length();i++){
                        JSONObject item=next.optJSONObject(i);
                        if(item==null)continue;
                        String routeId=item.optString("id","");
                        JSONObject saved=item.optJSONObject("route");
                        if(!routeId.isEmpty()&&saved!=null&&
                            saved.optDouble("distanceKm",0)>0&&saved.optInt("durationMinutes",0)>0){
                            routeResults.put(routeId,saved);
                            routeFailures.remove(routeId);
                            routeProviderMissing=false;
                        }
                    }
                    ensureRequestAccount();requestFeed.update(next,System.currentTimeMillis()/1000);
                    bookings = next;
                    bookingSyncAt=android.os.SystemClock.elapsedRealtime();bookingSyncState="ok";renderBookingSync();
                    restoredSession=false;lastSessionRenewal=0;
                    validateTripWatch(next);
                    boolean review=reviewRequestsOnRefresh&&(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA);
                    if(review){reviewRequestsOnRefresh=false;tab="solicitudes";subtab="nuevas";requestFilter="all";requestSearch="";}
                    if (login || review || !result.equals(lastPayload)) {
                        lastPayload = result;
                        if(!login&&!review&&requestsPremium()&&premiumRequestResults!=null&&premiumRequestResults.isAttachedToWindow())refreshRequestsInPlace();else if(!login&&!review&&tripsPremium()&&tripAgendaResults!=null&&tripAgendaResults.isAttachedToWindow())renderTripAgenda();else dashboard();
                    } else {
                        requestVisibleRoutes();
                    }
                    if((BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)&&visible&&!staffUserId.isEmpty()&&staffToken!=null){
                        RequestMonitorService.stopIfOther(this,staffUserId);
                        if(RequestMonitorService.desired(this,staffUserId))startRequestMonitor();
                    }
                    notifyAcceptedProposals(next);
                    syncPreparation();
                    notifyTripReminder(next);
                    notifyNewRequests(next);
                } catch (Exception e) {
                    bookingSyncState="error";renderBookingSync();
                    message("El servidor devolvió un formato incorrecto.");
                    if(login){
                        if(BuildConfig.VIA_ONBOARD_QA)qaWelcome();
                        else if(BuildConfig.VIA_ONLINE_QA)startQaSession(BuildConfig.VIA_DRIVER_PROFILE_QA?"driver":"admin");
                        else if(BuildConfig.VIA_PRODUCTION&&staffToken!=null)sessionRetryScreen("No pudimos leer la agenda. Tu sesión se conserva.");
                        else loginScreen();
                    }
                }
            } else if (status == 401 || status == 403) {
                bookingSyncState="auth";renderBookingSync();
                if(BuildConfig.VIA_PRODUCTION&&staffToken!=null&&StaffSession.read(this)!=null){
                    if(android.os.SystemClock.elapsedRealtime()-lastSessionRenewal>15000||lastSessionRenewal==0)renewStaffSession(login);
                    else if(login)sessionRetryScreen("No se pudo validar el acceso a las solicitudes.");
                    return;
                }
                if(BuildConfig.VIA_ONBOARD_QA){
                    message("La sesión de prueba expiró. Ingresá nuevamente.");
                    qaWelcome();
                }else if(BuildConfig.VIA_ONLINE_QA){
                    message("La sesión QA expiró. Volviendo a conectar.");
                    startQaSession(BuildConfig.VIA_DRIVER_PROFILE_QA?"driver":"admin");
                }else if(login){
                    loginScreen();
                    new AlertDialog.Builder(this).setTitle("No se pudo ingresar")
                      .setMessage("Clave incorrecta o acceso no autorizado.")
                      .setPositiveButton("Entendido", null).show();
                }else{
                    message("La sesión dejó de estar autorizada.");
                    loginScreen();
                }
            } else {
                bookingSyncState="error";renderBookingSync();
                if(login)message(error.isEmpty() ? "No fue posible actualizar las solicitudes." : error);
                if(login){
                    if(BuildConfig.VIA_PRODUCTION&&staffToken!=null&&StaffSession.read(this)!=null)sessionRetryScreen("Sin conexión. Tu sesión se conserva.");
                    else if(BuildConfig.VIA_ONLINE_QA)startQaSession(BuildConfig.VIA_DRIVER_PROFILE_QA?"driver":"admin");
                    else loginScreen();
                }
            }
    }

    // Acceptance is a separate event, scoped to the assigned driver and acknowledged by action.
    private void notifyAcceptedProposals(JSONArray rows) {
        if(biometricBusy())return;
        if(BuildConfig.VIA_PREVIEW||!visible||rows==null||staffToken==null||staffUserId.isEmpty()||tripWatch!=null||liveTripNotice!=null||newRequestDialog!=null)return;
        if(tripReminderDialog!=null)return;
        if(acceptanceDialog!=null){
            boolean valid=false;
            for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(AcceptanceNotice.eligible(r,staffUserId)&&acceptanceDialogId.equals(r.optString("id")))valid=true;}
            if(!valid)acceptanceDialog.dismiss();
            return;
        }
        if(!hasWindowFocus()||authFlow||permissionsGuideActive)return;
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(AcceptanceNotice.eligible(r,staffUserId)&&!AcceptanceNotice.seen(this,staffUserId,r.optString("id"))){showAcceptedBottomSheet(r);return;}
        }
    }

    private void showAcceptedBottomSheet(JSONObject booking) {
        if(!visible||isFinishing()||!AcceptanceNotice.eligible(booking,staffUserId))return;
        final String account=staffUserId,id=booking.optString("id");
        Dialog dialog=new Dialog(this);
        Runnable acknowledge=()->{if(account.equals(staffUserId)){AcceptanceNotice.acknowledge(this,account,id);RequestMonitorService.cancelAcceptance(this,account);AlertSignal.stop(this);}};
        LinearLayout sheet=buildPremiumDialog(booking,true,1,booking.optJSONObject("route"),()->{acknowledge.run();dialog.dismiss();},()->{acknowledge.run();dialog.dismiss();tab="viajes";dashboard();details(booking);});
        acceptanceDialog=dialog;acceptanceDialogId=id;dialog.setCanceledOnTouchOutside(false);
        Runnable pulse=new Runnable(){public void run(){if(acceptanceDialog==dialog&&visible&&dialog.isShowing()&&account.equals(staffUserId)){AlertSignal.replayExternal(MainActivity.this);handler.postDelayed(this,AlertSignal.REPEAT_MS);}}};
        dialog.setOnCancelListener(d->acknowledge.run());
        dialog.setOnDismissListener(d->{handler.removeCallbacks(pulse);AlertSignal.stop(this);if(acceptanceDialog==dialog){acceptanceDialog=null;acceptanceDialogId="";}scheduleRequestAlerts();});
        dialog.setContentView(sheet);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams params=w.getAttributes();params.width=WindowManager.LayoutParams.MATCH_PARENT;params.height=WindowManager.LayoutParams.WRAP_CONTENT;params.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;params.dimAmount=.18f;params.y=0;w.setAttributes(params);}
        handler.post(pulse);
    }

    private void notifyTripReminder(JSONArray rows){
        if(biometricBusy())return;
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||!visible||isFinishing()||authFlow||permissionsGuideActive||staffToken==null||staffUserId.isEmpty()||!hasWindowFocus()||tripWatch!=null||liveTripNotice!=null||newRequestDialog!=null||acceptanceDialog!=null||tripReminderDialog!=null)return;
        JSONObject trip=TripReminderNotice.next(this,rows,staffUserId);if(trip==null)return;
        final String account=staffUserId,id=trip.optString("id");
        Dialog dialog=new Dialog(this);PremiumAlertCard card=new PremiumAlertCard(this);LinearLayout sheet=card.column();sheet.setPadding(dp(14),dp(5),dp(14),dp(12));sheet.setBackground(card.sheet());
        sheet.addView(card.grip(),new LinearLayout.LayoutParams(-1,dp(14)));LinearLayout header=card.row();header.addView(card.bell(),new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout words=card.column();LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(10);header.addView(words,wp);words.addView(card.text(trip.optInt("_reminderStage")==1?"Traslado próximo":"Prepará tu traslado",18,PremiumAlertCard.INK,true));words.addView(card.text(TripReminderNotice.label(this,account,trip),12,PremiumAlertCard.MUTED,false));sheet.addView(header);
        card.gap(sheet,8);ScrollView reminderScroll=new ScrollView(this);LinearLayout reminderContent=card.column();card.summary(reminderContent,trip,false,authorizedPassengerPhoto(trip));reminderScroll.addView(reminderContent);int cap=Math.max(dp(100),getResources().getDisplayMetrics().heightPixels-dp(170));reminderContent.measure(View.MeasureSpec.makeMeasureSpec(Math.max(dp(100),getResources().getDisplayMetrics().widthPixels-dp(28)),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));sheet.addView(reminderScroll,new LinearLayout.LayoutParams(-1,Math.min(cap,reminderContent.getMeasuredHeight())));card.gap(sheet,8);
        TextView seen=card.action("Entendido",false),open=card.action(trip.optInt("_reminderStage")==1?"Ver traslado  ›":"Preparar traslado  ›",true);Runnable ack=()->{if(account.equals(staffUserId))TripReminderNotice.acknowledge(this,account,trip);};seen.setOnClickListener(v->{ack.run();dialog.dismiss();});open.setOnClickListener(v->{ack.run();dialog.dismiss();JSONObject current=findTrip(bookings,id);if(TripReminderNotice.assigned(current,account)){tab="viajes";dashboard();details(current);}else fetchBookings(false);});sheet.addView(card.actions(seen,open));
        dialog.setContentView(sheet);tripReminderDialog=dialog;dialog.setCanceledOnTouchOutside(false);dialog.setOnCancelListener(d->ack.run());dialog.setOnDismissListener(d->{if(tripReminderDialog==dialog)tripReminderDialog=null;AlertSignal.stop(this);scheduleRequestAlerts();});dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);WindowManager.LayoutParams lp=w.getAttributes();lp.width=-1;lp.height=-2;lp.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;lp.dimAmount=.18f;w.setAttributes(lp);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);}if(!TripReminderNotice.posted(this,account,trip)){AlertSignal.playInside(this,"reminder:"+account+":"+TripReminderNotice.key(trip));TripReminderNotice.markPosted(this,account,trip);}
    }

    private boolean newRequestEligible(JSONObject r){
        return r!=null && (!BuildConfig.VIA_PRODUCTION||ReservationClock.offerActive(r,System.currentTimeMillis()/1000)) && r.optBoolean("newRequestAlertAllowed",true) && RequestAlertQueue.eligible(r.optString("status"),r.optString("id",""),r.optBoolean("canQuote",false),r.optBoolean("canRelease",false));
    }

    private android.content.SharedPreferences newRequestPrefs(){
        return getSharedPreferences("via_new_request_alerts_v351",MODE_PRIVATE);
    }
    private String newRequestKey(String id){
        String who=staffUserId;
        return RequestAlertQueue.key(who,id);
    }

    private void notifyNewRequests(JSONArray rows){
        if(biometricBusy())return;
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||staffToken==null||!RequestMonitorService.desired(this,staffUserId))return;
        if(!visible||isFinishing()||rows==null||authFlow||reviewRequestsOnRefresh||permissionsGuideActive||tripWatch!=null||liveTripNotice!=null||
            (operatorKey==null&&staffToken==null))return;
        // Consume only alerts suppressed by the central policy, never hide the actual booking.
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(r!=null&&!r.optBoolean("newRequestAlertAllowed",true)&&RequestAlertQueue.eligible(r.optString("status"),r.optString("id",""),r.optBoolean("canQuote",false),r.optBoolean("canRelease",false))){
                String key=newRequestKey(ScheduleAlert.eventId(r));
                if(!key.isEmpty())newRequestPrefs().edit().putBoolean(key,true).apply();
            }
        }
        if(!AlertHours.allowsNow(this,staffUserId)){
            if(newRequestDialog!=null)newRequestDialog.dismiss();
            return;
        }
        if(newRequestDialog!=null){
            boolean stillOpen=false;
            for(int i=0;i<rows.length();i++){
                JSONObject r=rows.optJSONObject(i);
                if(newRequestEligible(r)&&newRequestDialogId.equals(ScheduleAlert.eventId(r)))stillOpen=true;
            }
            if(!stillOpen)newRequestDialog.dismiss();
        }
        if(newRequestDialog!=null||acceptanceDialog!=null||tripReminderDialog!=null||!hasWindowFocus())return;
        java.util.ArrayList<RequestAlertQueue.Entry> entries=new java.util.ArrayList<>();
        java.util.HashMap<String,JSONObject> byId=new java.util.HashMap<>();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(!newRequestEligible(r))continue;
            String id=ScheduleAlert.eventId(r),key=newRequestKey(id);
            if(key.isEmpty())continue;
            entries.add(new RequestAlertQueue.Entry(id,ScheduleAlert.order(r)));
            byId.putIfAbsent(id,r);
        }
        RequestAlertQueue.Selection next=RequestAlertQueue.next(entries,id->newRequestPrefs().getBoolean(newRequestKey(id),false));
        if(!staffUserId.equals(alertSequenceAccount)){alertSequenceAccount=staffUserId;alertSequenceReviewed=0;}
        if(next!=null)showNewRequestDialog(byId.get(next.id),next.count);
        else alertSequenceReviewed=0;
    }

    private GradientDrawable requestAlertSatin(int top,int bottom,int radius,int border){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{top,bottom});
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1),border);
        return d;
    }

    private void showNewRequestDialog(JSONObject booking,int pending){
        if(!visible||isFinishing()||newRequestDialog!=null||booking==null||!AlertHours.allowsNow(this,staffUserId))return;
        final String account=staffUserId,id=booking.optString("id",""),eventId=ScheduleAlert.eventId(booking),seenKey=newRequestKey(eventId);
        if(seenKey.isEmpty())return;
        Dialog dialog=new Dialog(this);
        final boolean[] acknowledged={false};
        Runnable acknowledge=()->{
            if(acknowledged[0]||!account.equals(staffUserId))return;
            acknowledged[0]=true;alertSequenceReviewed++;
            newRequestPrefs().edit().putBoolean(seenKey,true).apply();
            RequestMonitorService.cancelAlert(this,account,id);AlertSignal.stop(this);
        };
        JSONObject route=routeResults.get(id);if(route==null)route=booking.optJSONObject("route");
        LinearLayout sheet=buildPremiumDialog(booking,false,pending,route,()->{acknowledge.run();dialog.dismiss();},()->{
            JSONObject current=null;
            for(int i=0;i<bookings.length();i++){JSONObject r=bookings.optJSONObject(i);if(newRequestEligible(r)&&id.equals(r.optString("id")))current=r;}
            acknowledge.run();dialog.dismiss();tab="solicitudes";subtab="nuevas";dashboard();if(current!=null)details(current);
        });
        newRequestDialog=dialog;newRequestDialogId=eventId;
        dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(false);dialog.setOnCancelListener(d->acknowledge.run());
        Runnable pulse=new Runnable(){public void run(){if(newRequestDialog==dialog&&visible&&dialog.isShowing()&&account.equals(staffUserId)){if(!AlertHours.allowsNow(MainActivity.this,account)){dialog.dismiss();return;}AlertSignal.playInside(MainActivity.this,seenKey);handler.postDelayed(this,AlertSignal.REPEAT_MS);}}};
        dialog.setOnDismissListener(d->{handler.removeCallbacks(pulse);AlertSignal.stop(this);if(newRequestDialog==dialog){newRequestDialog=null;newRequestDialogId="";}scheduleRequestAlerts();});
        dialog.setContentView(sheet);dialog.show();handler.post(pulse);
        Window w=dialog.getWindow();if(w!=null){
            w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params=w.getAttributes();params.width=WindowManager.LayoutParams.MATCH_PARENT;params.height=WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;params.dimAmount=.25f;params.y=0;w.setAttributes(params);w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
    }
    private LinearLayout buildPremiumDialog(JSONObject booking,boolean accepted,int pending,JSONObject route,Runnable seen,Runnable open){
        PremiumAlertCard card=new PremiumAlertCard(this);
        LinearLayout sheet=card.column();sheet.setPadding(dp(14),dp(5),dp(14),dp(10));sheet.setBackground(card.sheet());
        View grip=card.grip();sheet.addView(grip,new LinearLayout.LayoutParams(-1,dp(14)));
        LinearLayout header=card.row();FrameLayout bells=new FrameLayout(this);View normalBell=card.bell(),peekBell=card.peekBell();bells.addView(normalBell,new FrameLayout.LayoutParams(-1,-1));bells.addView(peekBell,new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER));header.addView(bells,new LinearLayout.LayoutParams(dp(44),dp(44)));View peekDivider=new View(this);peekDivider.setBackgroundColor(0xff9dd5c3);LinearLayout.LayoutParams sep=new LinearLayout.LayoutParams(dp(1),dp(30));sep.leftMargin=dp(7);header.addView(peekDivider,sep);
        LinearLayout words=card.column();LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(9);header.addView(words,wp);
        boolean modified=!accepted&&ScheduleAlert.changed(booking);
        words.addView(card.text(accepted?"Cotización aceptada":modified?"Solicitud modificada":pending==1?"Nuevo traslado":"Nuevos traslados",18,PremiumAlertCard.INK,true));
        String regularSubtitle=accepted?"1 reserva por confirmar":modified?"El pasajero cambió fecha u hora":pending==1?"1 solicitud pendiente":pending+" solicitudes pendientes";TextView subtitle=card.text(regularSubtitle,12,PremiumAlertCard.MUTED,false);words.addView(subtitle);
        TextView arrow=card.text("⌄",20,PremiumAlertCard.DARK,false);arrow.setGravity(Gravity.CENTER);arrow.setBackground(card.gradient(0xffe8f6f0,0xffd3eee3,22,0));header.addView(arrow,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView close=card.text("×",23,PremiumAlertCard.INK,false);close.setGravity(Gravity.CENTER);close.setContentDescription("Cerrar aviso");close.setOnClickListener(v->seen.run());header.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));sheet.addView(header);TextView peekHint=card.peekHint(accepted);sheet.addView(peekHint,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout content=card.column(),summary=card.column(),full=card.column();card.gap(content,6);card.summary(summary,booking,accepted,authorizedPassengerPhoto(booking));content.addView(summary,new LinearLayout.LayoutParams(-1,-2));card.gap(full,7);card.metrics(full,booking,route);content.addView(full,new LinearLayout.LayoutParams(-1,-2));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        sheet.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        TextView later=card.action("Visto",false),view=card.action(accepted?"Ver reserva  ›":"Ver solicitud  ›",true);later.setOnClickListener(v->seen.run());view.setOnClickListener(v->open.run());
        LinearLayout actions=card.actions(later,view);actions.setPadding(0,dp(8),0,0);sheet.addView(actions);
        final int[] stage={OverlayStages.FULL};
        Runnable layout=()->{
            boolean peek=stage[0]==OverlayStages.PEEK;peekHint.setVisibility(peek?View.VISIBLE:View.GONE);peekBell.setVisibility(peek?View.VISIBLE:View.GONE);normalBell.setVisibility(peek?View.GONE:View.VISIBLE);peekDivider.setVisibility(peek?View.VISIBLE:View.GONE);sheet.setBackground(peek?card.peekSheet():card.sheet());subtitle.setText(peek&&!modified?card.peekSubtitle(staffName,accepted,pending):regularSubtitle);
            scroll.setVisibility(stage[0]==OverlayStages.PEEK?View.GONE:View.VISIBLE);full.setVisibility(stage[0]==OverlayStages.FULL?View.VISIBLE:View.GONE);actions.setVisibility(stage[0]==OverlayStages.FULL?View.VISIBLE:View.GONE);
            arrow.setText(stage[0]==OverlayStages.FULL?"⌄":"⌃");arrow.setContentDescription(stage[0]==OverlayStages.FULL?"Minimizar aviso":"Expandir aviso");
            int width=Math.max(dp(120),getResources().getDisplayMetrics().widthPixels-dp(28)),cap=OverlayStages.maxHeight(getResources().getDisplayMetrics().heightPixels,stage[0]);
            content.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            ViewGroup.LayoutParams scrollParams=scroll.getLayoutParams();scrollParams.height=Math.min(content.getMeasuredHeight(),Math.max(dp(60),cap-dp(stage[0]==OverlayStages.FULL?132:76)));scroll.setLayoutParams(scrollParams);scroll.scrollTo(0,0);scroll.post(()->scroll.scrollTo(0,0));
        };
        View.OnTouchListener touch=new View.OnTouchListener(){float x,y;public boolean onTouch(View v,android.view.MotionEvent e){switch(e.getActionMasked()){case android.view.MotionEvent.ACTION_DOWN:x=e.getRawX();y=e.getRawY();return true;case android.view.MotionEvent.ACTION_UP:int action=OverlayGesture.resolve(e.getRawY()-y,e.getRawX()-x,dp(14),true);if(action==OverlayGesture.TOGGLE)v.performClick();else{stage[0]=OverlayStages.next(stage[0],action);layout.run();}return true;default:return true;}}};
        for(View v:new View[]{grip,header,words,arrow,peekHint}){v.setOnClickListener(w->{stage[0]=OverlayStages.next(stage[0],OverlayGesture.TOGGLE);layout.run();});v.setOnTouchListener(touch);}
        layout.run();return sheet;
    }
    private Bitmap authorizedPassengerPhoto(JSONObject booking){
        String value=booking.optString("passengerPhotoJpegBase64","");
        if(!booking.optBoolean("passengerPhotoAuthorized",false)||value.isEmpty()||value.length()>350000)return null;
        try{byte[] bytes=Base64.decode(value,Base64.DEFAULT);if(bytes.length<4||bytes.length>260000||(bytes[0]&255)!=255||(bytes[1]&255)!=216)return null;
            BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);
            if(opt.outWidth<1||opt.outHeight<1||opt.outWidth>4096||opt.outHeight>4096)return null;
            opt.inSampleSize=1;while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>256)opt.inSampleSize*=2;
            opt.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);
        }catch(RuntimeException ignored){return null;}
    }
    private void premiumAlertPoint(LinearLayout parent,String marker,String title,String address,boolean origin){
        LinearLayout line=row();line.setGravity(Gravity.TOP);
        TextView pin=text(marker,12,Color.WHITE,true);pin.setGravity(Gravity.CENTER);pin.setBackground(bg(origin?TEAL_DARK:0xff228f85,18,0));
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(25),dp(25));pp.topMargin=dp(5);line.addView(pin,pp);
        LinearLayout words=column();LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(9);line.addView(words,wp);
        addLine(words,title,11,MUTED,false,2);addLine(words,prettyAddress(address),15,INK,true,0);parent.addView(line);
    }
    private void alertMetric(LinearLayout parent,String glyph,String title,String value,int margin){
        LinearLayout tile=row();tile.setGravity(Gravity.CENTER_VERTICAL);tile.setPadding(dp(7),dp(9),dp(6),dp(9));
        tile.setBackground(requestAlertSatin(0xffedf6f2,0xffe2efea,12,0xffe0ece7));
        AlertGlyph icon=new AlertGlyph(this,glyph,TEAL_DARK);tile.addView(icon,new LinearLayout.LayoutParams(dp(22),dp(23)));
        LinearLayout words=column();LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(0,-2,1);wp.leftMargin=dp(5);tile.addView(words,wp);
        addLine(words,title,10,MUTED,false,2);TextView v=text(value,13,INK,true);v.setMaxLines(2);words.addView(v);
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-1,1);tp.leftMargin=dp(margin);parent.addView(tile,tp);
    }

    private String passengerInitials(String name){
        String[] parts=name.trim().split("\\s+");
        String first=parts[0].isEmpty()?"P":parts[0].substring(0,parts[0].offsetByCodePoints(0,1));
        String last=parts.length>1?parts[parts.length-1]:"";
        return (first+(last.isEmpty()?"":last.substring(0,last.offsetByCodePoints(0,1)))).toUpperCase(java.util.Locale.ROOT);
    }

    private void compactAlertPoint(LinearLayout parent,String marker,String address,String label){
        LinearLayout line=row();
        TextView pin=text(marker,13,TEAL_DARK,true);pin.setGravity(Gravity.CENTER);
        line.addView(pin,new LinearLayout.LayoutParams(dp(22),dp(24)));
        TextView name=text(prettyAddress(address),13,INK,true);
        name.setContentDescription(label+": "+prettyAddress(address));
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(name,new LinearLayout.LayoutParams(0,-2,1));parent.addView(line);
    }

    private boolean requestNotificationPermission(){
        return android.os.Build.VERSION.SDK_INT<33||checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    private void startRequestMonitor(){
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||!visible||staffToken==null||staffUserId.isEmpty()||!requestNotificationPermission())return;
        RequestMonitorService.setDriverName(staffUserId,staffName);
        if(RequestMonitorService.runningFor(staffUserId)){RequestMonitorService.updateToken(staffUserId,staffToken);return;}
        long now=android.os.SystemClock.elapsedRealtime();
        if(lastMonitorAttempt!=0&&now-lastMonitorAttempt<10000)return;
        lastMonitorAttempt=now;
        try{RequestMonitorService.start(this,staffUserId,staffToken);}
        catch(Exception e){message("No se pudo iniciar el monitoreo externo. Las solicitudes siguen disponibles en la APK.");}
    }
    private void changeRequestAvailability(boolean on){
        if(staffUserId.isEmpty()||staffToken==null)return;
        if(on&&!requestNotificationPermission()){
            dashboard();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},354);return;
        }
        RequestMonitorService.setDesired(this,staffUserId,on);
        alertServiceAttempted=true;
        if(on){lastMonitorAttempt=0;startRequestMonitor();scheduleRequestAlerts();}

        else {RequestMonitorService.stop(this);RequestMonitorService.clearAlerts(this);AlertSignal.stop(this);if(newRequestDialog!=null)newRequestDialog.dismiss();}
        dashboard();
    }
    private String monitorStatusText(){
        if(!RequestMonitorService.desired(this,staffUserId))return "Avisos silenciados";
        if(!requestNotificationPermission())return "Activá notificaciones de Android";
        if(!RequestMonitorService.runningFor(staffUserId))return "Avisos internos · "+RequestMonitorService.status();
        return android.provider.Settings.canDrawOverlays(this)?(RequestMonitorService.autoOpen(this,staffUserId)?"Monitoreo activo · apertura automática":"Monitoreo activo · emergente externo"):"Monitoreo activo · notificación Android";
    }
    private String externalPermissionText(){
        if(!requestNotificationPermission())return "Configurar permisos de avisos";
        return android.provider.Settings.canDrawOverlays(this)?"Emergente externo autorizado":"Completar permiso de emergente externo";
    }
    private boolean overlayAllowed(){return android.provider.Settings.canDrawOverlays(this);}
    private void schedulePermissionsGuide(){
        handler.removeCallbacks(initialPermissionsGuide);
        if((BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)&&visible&&!isFinishing()&&!isDestroyed())handler.postDelayed(initialPermissionsGuide,350);
    }
    private void maybeGuideAlertPermissions(){
        if(staffToken==null||biometricBusy())return;
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||!visible||isFinishing()||isDestroyed()||!hasWindowFocus()||permissionsGuideActive||newRequestDialog!=null||acceptanceDialog!=null||tripWatch!=null||liveTripNotice!=null)return;
        if(getSharedPreferences(GUIDE_PREF,MODE_PRIVATE).getBoolean("explained",false))return;
        if(requestNotificationPermission()&&overlayAllowed()){
            getSharedPreferences(GUIDE_PREF,MODE_PRIVATE).edit().putBoolean("explained",true).apply();return;
        }
        showAlertPermissionsGuide();
    }
    private void showAlertPermissionsGuide(){
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||permissionsGuideActive||isFinishing()||isDestroyed())return;
        permissionsGuideActive=true;
        new AlertDialog.Builder(this).setTitle("Configurá tus avisos")
            .setMessage("Para recibir nuevas solicitudes aunque uses otra aplicación, Vía Traslados necesita autorización de Android para las notificaciones y para mostrar el aviso sobre otras apps. Te guiamos en dos pasos. Podés continuar sin permisos y consultar las solicitudes dentro de la aplicación.")
            .setNegativeButton("Más tarde",(d,w)->finishPermissionsGuide())
            .setPositiveButton("Continuar",(d,w)->{
                if(!requestNotificationPermission()&&android.os.Build.VERSION.SDK_INT>=33){
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},GUIDE_NOTIFICATION);
                }else guideOverlayStep();
            }).setOnCancelListener(d->finishPermissionsGuide()).show();
    }
    private void guideOverlayStep(){
        if(isFinishing()||isDestroyed()){permissionsGuideActive=false;return;}
        if(overlayAllowed()){finishPermissionsGuide();return;}
        new AlertDialog.Builder(this).setTitle("Permitir avisos sobre otras apps")
            .setMessage("Android abrirá sus ajustes. Si aparece una lista, elegí Vía Traslados y activá Mostrar sobre otras aplicaciones. Después regresá con Atrás. Este permiso no autoriza acceder al contenido de otras apps.")
            .setNegativeButton("Más tarde",(d,w)->finishPermissionsGuide())
            .setPositiveButton("Abrir ajustes",(d,w)->{
                try{startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())),GUIDE_OVERLAY);}
                catch(RuntimeException e){finishPermissionsGuide();message("No se pudieron abrir los ajustes de Android. Podés reintentar desde Configurar permisos de avisos.");}
            }).setOnCancelListener(d->finishPermissionsGuide()).show();
    }
    private void finishPermissionsGuide(){
        permissionsGuideActive=false;
        getSharedPreferences(GUIDE_PREF,MODE_PRIVATE).edit().putBoolean("explained",true).apply();
        refreshMonitorLabels();
        if(visible&&staffToken!=null&&RequestMonitorService.desired(this,staffUserId)){
            lastMonitorAttempt=0;startRequestMonitor();
        }
        scheduleRequestAlerts();
    }
    private void configureExternalPopup(){
        if(requestsPremium()&&requestNotificationPermission()&&overlayAllowed()){openPremiumExternalPopup();return;}
        if(requestNotificationPermission()&&overlayAllowed()){
            new AlertDialog.Builder(this).setTitle("Sonido y vibración")
                .setMessage(AlertSignal.diagnostic(this)+"\n\nProbá una secuencia de aviso o revisá el canal de notificaciones.")
                .setNeutralButton("Ajustes Android",(d,w)->{try{startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,AlertSignal.CHANNEL));}catch(RuntimeException e){message("Revisá Ajustes > Aplicaciones > Vía Traslados > Notificaciones.");}})
                .setNegativeButton("Cerrar",null).setPositiveButton("Probar aviso",(d,w)->{boolean played=AlertSignal.replayExternal(this);if(!played)message(AlertSignal.diagnostic(this));handler.postDelayed(()->{if(newRequestDialog==null&&acceptanceDialog==null)AlertSignal.stop(this);},AlertSignal.REPEAT_MS);}).show();return;
        }
        showAlertPermissionsGuide();
    }
    private void configureAlertMode(){
        if(requestsPremium()){openPremiumAlertMode();return;}
        final String account=staffUserId;
        new AlertDialog.Builder(this).setTitle("Modo de alerta")
            .setSingleChoiceItems(new String[]{"Discreto · emergente inferior","Automático · abrir Vía Traslados"},RequestMonitorService.autoOpen(this,account)?1:0,(d,index)->{
                d.dismiss();if(!account.equals(staffUserId))return;
                if(index==0){RequestMonitorService.setAutoOpen(this,account,false);dashboard();return;}
                new AlertDialog.Builder(this).setTitle("Apertura automática")
                  .setMessage("Vía Traslados intentará pasar a primer plano al llegar un pedido. Puede interrumpir otras apps. Usá este modo solo cuando no estés conduciendo ni siguiendo una navegación. Podés cambiarlo en cualquier momento.")
                  .setNegativeButton("Cancelar",null).setPositiveButton("Activar",(confirm,which)->{
                      if(!account.equals(staffUserId))return;
                      RequestMonitorService.setAutoOpen(this,account,true);dashboard();
                      if(!android.provider.Settings.canDrawOverlays(this))configureExternalPopup();
                  }).show();
            }).setNegativeButton("Cerrar",null).show();
    }
    private void openPremiumExternalPopup(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);LinearLayout body=ui.col();Dialog[] d={null};
        ui.line(body,AlertSignal.diagnostic(this),12,RequestsPremiumUi.MUTED,false);ui.gap(body,9);
        requestMenuAction(ui,body,d,"bell","Probar aviso",()->{boolean played=AlertSignal.replayExternal(this);if(!played)message(AlertSignal.diagnostic(this));handler.postDelayed(()->{if(newRequestDialog==null&&acceptanceDialog==null)AlertSignal.stop(this);},AlertSignal.REPEAT_MS);});
        requestMenuAction(ui,body,d,"settings","Ajustes de Android",()->{try{startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,AlertSignal.CHANNEL));}catch(RuntimeException e){message("Revisá Ajustes > Aplicaciones > Vía Traslados > Notificaciones.");}});
        d[0]=ui.sheet("Sonido y vibración","Monitoreo externo",body);requestOptionsDialog=d[0];
    }
    private void openPremiumAlertMode(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);String account=staffUserId;
        ui.choices("Modo de alerta","Elegí cómo se presentan las nuevas solicitudes.",new String[]{"Discreto · emergente inferior","Automático · abrir Vía Traslados"},RequestMonitorService.autoOpen(this,account)?1:0,index->{
            if(!account.equals(staffUserId)||staffToken==null)return;
            if(index==0){RequestMonitorService.setAutoOpen(this,account,false);dashboard();return;}
            LinearLayout body=ui.col();Dialog[] d={null};ui.line(body,"Vía Traslados intentará pasar a primer plano al llegar un pedido. Puede interrumpir otras apps. Usá este modo solo cuando no estés conduciendo ni siguiendo una navegación.",13,RequestsPremiumUi.INK,false);ui.gap(body,10);
            ui.append(body,ui.action("check","Activar apertura automática",true,()->{if(!account.equals(staffUserId)||staffToken==null)return;if(d[0]!=null)d[0].dismiss();RequestMonitorService.setAutoOpen(this,account,true);dashboard();if(!android.provider.Settings.canDrawOverlays(this))configureExternalPopup();}),48,0);
            d[0]=ui.sheet("Apertura automática","Confirmación requerida",body);requestOptionsDialog=d[0];
        });
    }
    private void addRequestAvailability(){
        if(!(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)||staffToken==null||staffUserId.isEmpty())return;
        boolean on=RequestMonitorService.desired(this,staffUserId),running=RequestMonitorService.runningFor(staffUserId);
        LinearLayout panel=column();panel.setPadding(dp(12),dp(2),dp(12),dp(4));
        LinearLayout hero=row();hero.setPadding(dp(10),dp(5),dp(9),dp(5));hero.setMinimumHeight(dp(62));
        if(liveManagement()){ManagementExperience.surface(hero,on?ManagementExperience.AVAILABLE:ManagementExperience.ICE,15,"");hero.setElevation(dp(3));}else if(waveDashboard())new RequestsPremiumUi(this).surface(hero,on,15,2);else{hero.setBackground(dashboardGradient(on?0xff008b78:0xfff1f6f7,on?0xff063c50:0xffdce8eb,15,on?0xff55c5ad:0xffb6cdd1));hero.setElevation(dp(2));}
        LinearLayout emblem=column();emblem.setGravity(Gravity.CENTER);GradientDrawable halo=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{on?0xff087b65:0xffe7eff1,on?0xff05483f:0xffcbdde0});halo.setShape(GradientDrawable.OVAL);halo.setStroke(dp(2),on?0xff92ef8a:0xff94aeb3);emblem.setBackground(halo);
        emblem.addView(new AlertGlyph(this,"car",on?Color.WHITE:TEAL_DARK),new LinearLayout.LayoutParams(dp(27),dp(27)));hero.addView(emblem,new LinearLayout.LayoutParams(dp(43),dp(43)));if(liveManagement()&&on&&running)ManagementExperience.breathe(emblem);
        LinearLayout words=column();words.setPadding(dp(9),0,dp(4),0);
        compactLine(words,on?"●  Disponible":"○  No disponible",18,on?Color.WHITE:INK,true,1);
        boolean inHours=AlertHours.allowsNow(this,staffUserId);
        compactLine(words,on?(running&&inHours&&requestNotificationPermission()?"Recibiendo nuevas solicitudes":!inHours?AlertHours.load(this,staffUserId).currentStatus():"Monitoreo en preparación"):"Solicitudes sin aviso automático",11,on?0xffd6f3e9:MUTED,false,0);hero.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.Switch toggle=new android.widget.Switch(this);toggle.setChecked(on);toggle.setShowText(false);toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));toggle.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff42c86b,0xff849da5}));
        toggle.setContentDescription("Disponibilidad para recibir solicitudes");toggle.setOnCheckedChangeListener((v,checked)->{if(liveManagement())ManagementExperience.sound(this);changeRequestAvailability(checked);});hero.addView(toggle,new LinearLayout.LayoutParams(dp(53),dp(48)));appendCard(panel,hero,5);
        LinearLayout controls=row();controls.setPadding(dp(6),dp(3),dp(6),dp(3));if(liveManagement())ManagementExperience.surface(controls,ManagementExperience.ICE,13,"");else if(waveDashboard())new RequestsPremiumUi(this).surface(controls,false,13,1);else controls.setBackground(dashboardGradient(Color.WHITE,0xffe7f4f4,12,0xffc4dcda));
        monitorStatusLabel=text(monitorStatusText(),10,TEAL_DARK,true);monitorStatusLabel.setMaxLines(2);monitorStatusLabel.setGravity(Gravity.CENTER);monitorStatusLabel.setContentDescription("Reactivar monitoreo externo");Runnable reactivate=()->{lastMonitorAttempt=0;if(!requestNotificationPermission())requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},354);else if(on)startRequestMonitor();};if(liveManagement())ManagementExperience.click(monitorStatusLabel,reactivate);else monitorStatusLabel.setOnClickListener(v->reactivate.run());
        controls.addView(monitorStatusLabel,new LinearLayout.LayoutParams(0,dp(44),1.1f));
        View separator=new View(this);separator.setBackgroundColor(0xffb9d7d6);controls.addView(separator,new LinearLayout.LayoutParams(dp(1),dp(28)));
        externalPermissionLabel=text(externalPermissionText(),10,TEAL_DARK,true);externalPermissionLabel.setMaxLines(2);externalPermissionLabel.setGravity(Gravity.CENTER);if(liveManagement())ManagementExperience.click(externalPermissionLabel,this::configureExternalPopup);else externalPermissionLabel.setOnClickListener(v->configureExternalPopup());controls.addView(externalPermissionLabel,new LinearLayout.LayoutParams(0,dp(44),1.1f));
        if(on){View divider=new View(this);divider.setBackgroundColor(0xffb9d7d6);controls.addView(divider,new LinearLayout.LayoutParams(dp(1),dp(28)));TextView mode=text(RequestMonitorService.autoOpen(this,staffUserId)?"Modo: Automático ›":"Modo: Discreto ›",10,TEAL_DARK,true);mode.setMaxLines(2);mode.setGravity(Gravity.CENTER);if(liveManagement())ManagementExperience.click(mode,this::configureAlertMode);else mode.setOnClickListener(v->configureAlertMode());controls.addView(mode,new LinearLayout.LayoutParams(0,dp(44),0.85f));}
        panel.addView(controls);root.addView(panel,new LinearLayout.LayoutParams(-1,-2));
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==GUIDE_NOTIFICATION&&(BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)){
            // Do not change availability merely because a system permission was granted.
            guideOverlayStep();return;
        }
        if(code==354&&results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)changeRequestAvailability(true);
    }

    // V1.1.3: native dashboard surfaces; original handlers and permissions stay unchanged.
    private boolean premiumManagement(){return !BuildConfig.VIA_DRIVER_PROFILE_QA&&(BuildConfig.VIA_PRODUCTION||("admin".equals(staffRole)&&"administrar".equals(tab)));}
    private boolean compactManagement(){return BuildConfig.VIA_PRODUCTION&&premiumManagement();}
    private boolean liveManagement(){return "admin".equals(staffRole)&&"administrar".equals(tab)&&premiumManagement();}
    private boolean managementReferenceShown;
    private TextView managementVersionBadge;
    private void setManagementWindow(boolean active){managementReferenceShown=active;if(!active&&root!=null){root.setClipChildren(true);root.setClipToPadding(true);}Window w=getWindow();w.setStatusBarColor(active?0xff082e39:Color.WHITE);int flags=w.getDecorView().getSystemUiVisibility();w.getDecorView().setSystemUiVisibility(active?flags&~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:flags|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);}
    private ManagementExperience.Wait managementRefreshWait,managementVersionWait,managementTeamWait,managementServiceWait;
    private View managementVersionTile,managementTeamTile,managementServiceTile;
    private void clearManagementWaits(){for(ManagementExperience.Wait w:new ManagementExperience.Wait[]{managementRefreshWait,managementVersionWait,managementTeamWait,managementServiceWait})if(w!=null)w.stop(false);managementRefreshWait=managementVersionWait=managementTeamWait=managementServiceWait=null;managementVersionTile=managementTeamTile=managementServiceTile=null;managementVersionBadge=null;}
    private ManagementExperience.Wait startManagementWait(View v){if(!liveManagement()||v==null||!v.isAttachedToWindow())return null;ManagementExperience.Wait w=new ManagementExperience.Wait(v);w.start();return w;}
    private void endManagementWait(ManagementExperience.Wait w,boolean ok){if(w!=null)w.stop(ok);}
    private GradientDrawable dashboardGradient(int start,int end,int radius,int border){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end});
        g.setCornerRadius(dp(radius));if(border!=0)g.setStroke(dp(1),border);return g;
    }
    private android.graphics.drawable.Drawable dashboardBackdrop(int start,int end,int radius,int border){return dashboardBackdrop(start,end,radius,border,"");}
    private android.graphics.drawable.Drawable dashboardBackdrop(int start,int end,int radius,int border,String artwork){
        return new android.graphics.drawable.Drawable(){
            private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(android.graphics.Canvas c){
                android.graphics.Rect bounds=getBounds();
                float x=bounds.left,y=bounds.top,w=bounds.width(),h=bounds.height(),r=dp(radius);
                if(w<=0||h<=0)return;
                android.graphics.RectF area=new android.graphics.RectF(x,y,x+w,y+h);
                android.graphics.Path clip=new android.graphics.Path();clip.addRoundRect(area,r,r,android.graphics.Path.Direction.CW);
                c.save();c.clipPath(clip);
                paint.setStyle(android.graphics.Paint.Style.FILL);
                paint.setShader(new android.graphics.LinearGradient(x,y,x+w,y+h,start,end,android.graphics.Shader.TileMode.CLAMP));c.drawRect(area,paint);
                paint.setShader(null);
                android.graphics.Bitmap art="requests-car".equals(artwork)?AuthArt.car(MainActivity.this):DashboardArt.bitmap(artwork);
                if(art!=null){
                    float aw=Math.min(w*.45f,h*art.getWidth()/art.getHeight()*1.25f);
                    android.graphics.RectF dst=new android.graphics.RectF(x+w-aw,y,x+w,y+h);
                    int layer=c.saveLayer(dst,null);paint.setFilterBitmap(true);paint.setAlpha(175);
                    float scale=Math.max(aw/art.getWidth(),h/art.getHeight());
                    float sw=aw/scale,sh=h/scale;
                    android.graphics.Rect src=new android.graphics.Rect(Math.max(0,Math.round(art.getWidth()-sw)),Math.max(0,Math.round((art.getHeight()-sh)/2)),art.getWidth(),Math.min(art.getHeight(),Math.round((art.getHeight()+sh)/2)));
                    c.drawBitmap(art,src,dst,paint);paint.setAlpha(255);
                    paint.setShader(new android.graphics.LinearGradient(dst.left,y,dst.left+aw*.60f,y,0x00ffffff,0xffffffff,android.graphics.Shader.TileMode.CLAMP));
                    paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));c.drawRect(dst,paint);paint.setXfermode(null);paint.setShader(null);c.restoreToCount(layer);
                }
                paint.setColor(0x0830b29c);
                android.graphics.Path wave=new android.graphics.Path();wave.moveTo(x+w*.43f,y+h);wave.cubicTo(x+w*.76f,y+h*.82f,x+w*.68f,y+h*.24f,x+w,y+h*.06f);wave.lineTo(x+w,y+h);wave.close();c.drawPath(wave,paint);
                paint.setColor(0x06139d89);wave.reset();wave.moveTo(x+w*.60f,y+h);wave.cubicTo(x+w*.84f,y+h*.70f,x+w*.87f,y+h*.54f,x+w,y+h*.45f);wave.lineTo(x+w,y+h);wave.close();c.drawPath(wave,paint);
                c.restore();if(border!=0){paint.setColor(border);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(dp(1));area.inset(dp(1)*.5f,dp(1)*.5f);c.drawRoundRect(area,r,r,paint);paint.setStyle(android.graphics.Paint.Style.FILL);}
            }
            @Override public void setAlpha(int a){}
            @Override public void setColorFilter(android.graphics.ColorFilter f){}
            @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
            @Override public void getOutline(android.graphics.Outline outline){outline.setRoundRect(getBounds(),dp(radius));}
        };
    }
    private void dashboardSurface(LinearLayout box,int start,int end,int padding){
        box.setBackground(dashboardBackdrop(start,end,16,0xffd6e8e3));
        box.setPadding(dp(padding),dp(padding),dp(padding),dp(padding));
        box.setElevation(dp(2));box.setClipToOutline(true);
    }
    private View dashboardIcon(String kind,boolean strong,int size){
        android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
        frame.setBackground(dashboardGradient(strong?0xff008e70:0xffeefaf5,strong?0xff00554d:0xffcceee1,12,0));
        AlertGlyph icon=new AlertGlyph(this,kind,strong?Color.WHITE:TEAL_DARK);
        android.widget.FrameLayout.LayoutParams p=new android.widget.FrameLayout.LayoutParams(dp(size-13),dp(size-13),Gravity.CENTER);
        frame.addView(icon,p);return frame;
    }
    private void dashboardHeading(LinearLayout parent,String kind,String title,String subtitle){
        LinearLayout line=row();line.addView(dashboardIcon(kind,true,38),new LinearLayout.LayoutParams(dp(38),dp(38)));
        LinearLayout words=column();LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(0,-2,1);w.leftMargin=dp(10);
        addLine(words,title,16,INK,true,2);if(!subtitle.isEmpty())addLine(words,subtitle,11,MUTED,false,0);
        line.addView(words,w);parent.addView(line,new LinearLayout.LayoutParams(-1,-2));spacer(parent,9);
    }
    private LinearLayout dashboardTile(String kind,String title,String detail,int tint,Runnable action){
        LinearLayout tile=column();dashboardSurface(tile,Color.WHITE,tint,11);
        LinearLayout top=row();top.addView(dashboardIcon(kind,false,32),new LinearLayout.LayoutParams(dp(32),dp(32)));
        View gap=new View(this);top.addView(gap,new LinearLayout.LayoutParams(0,1,1));
        TextView arrow=text("›",20,TEAL_DARK,true);top.addView(arrow);tile.addView(top);spacer(tile,6);
        addLine(tile,title,14,INK,true,3);addLine(tile,detail,11,MUTED,false,0);
        tile.setMinimumHeight(dp(100));tile.setOnClickListener(v->action.run());tile.setFocusable(true);
        tile.setContentDescription(title+". "+detail);return tile;
    }
    private void dashboardGrid(LinearLayout parent,java.util.ArrayList<LinearLayout> tiles){
        for(int i=0;i<tiles.size();i+=2){
            LinearLayout pair=row();pair.setGravity(Gravity.TOP);
            pair.addView(tiles.get(i),new LinearLayout.LayoutParams(0,-2,1));
            if(i+1<tiles.size()){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(9);pair.addView(tiles.get(i+1),p);}
            appendCard(parent,pair,10);
        }
    }
    private LinearLayout dashboardMetric(String kind,String value,String label,boolean attention){
        LinearLayout tile=row();dashboardSurface(tile,Color.WHITE,attention?0xfffff4e0:0xffeff8f4,11);
        tile.addView(dashboardIcon(kind,false,34),new LinearLayout.LayoutParams(dp(34),dp(34)));
        LinearLayout words=column();LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(0,-2,1);w.leftMargin=dp(8);
        addLine(words,value,21,attention?ORANGE:INK,true,2);addLine(words,label,11,MUTED,false,0);tile.addView(words,w);return tile;
    }
    private LinearLayout statTile(String value, String label, boolean featured) {
        LinearLayout tile = column();
        tile.setPadding(dp(15),dp(13),dp(15),dp(13));
        tile.setBackground(bg(featured ? SOFT : Color.WHITE, 14, featured ? 0 : BORDER));
        addLine(tile, value, 24, featured ? TEAL_DARK : INK, true, 3);
        addLine(tile, label, 12, MUTED, false, 0);
        return tile;
    }

    private void scheduleProfileCheck(long delay){
        handler.removeCallbacks(profileCheck);
        if(driverProfile!=null&&visible)handler.postDelayed(profileCheck,delay);
    }
    private void checkDriverProfile(){
        if(driverProfile==null||!visible||isFinishing()||staffToken==null||staffUserId.isEmpty())return;
        boolean idle=hasWindowFocus()&&!authFlow&&tripWatch==null&&liveTripNotice==null&&newRequestDialog==null&&acceptanceDialog==null;
        driverProfile.setAccount(staffUserId);if(idle&&(BuildConfig.VIA_PRODUCTION||!"admin".equals(staffRole)))driverProfile.checkReminder();
        scheduleProfileCheck(60000);
    }
    private TextView updateReleasePill(boolean inHeader){
        TextView pill=text("",inHeader?10:11,0xff075b49,true);
        pill.setTag("update-release-pill");pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(!inHeader);if(inHeader)pill.setMaxLines(2);
        pill.setIncludeFontPadding(false);pill.setPadding(dp(inHeader?5:10),dp(3),dp(inHeader?5:10),dp(3));
        pill.setBackground(dashboardGradient(0xffe9fbf3,0xffc5eee0,18,0xff72bda7));pill.setMinHeight(dp(30));
        pill.setVisibility(View.GONE);pill.setFocusable(true);return pill;
    }
    private void dashboard() {
        if (operatorKey == null && staffToken == null) return;
        if(MobilityQaUi.available(BuildConfig.VIA_PRODUCTION,mobilityQaActor()))
            handler.post(()->MobilityQaUi.openIntent(this,BuildConfig.VIA_PRODUCTION,this::mobilityQaActor,getIntent()));
        if(appUpdates!=null)appUpdates.account(staffToken==null?"":staffUserId);
        maybeOpenUpdate();
        authFlow = false;
        routeLabels.clear();
        routeSpinners.clear();
        routeCredits.clear();
        routeCards.clear();
        routeCardBookings.clear();
        int restoreHistoryY=historyPremium()&&historyScroll!=null&&historyScroll.isAttachedToWindow()&&historyGeneration==sessionGeneration?historyScroll.getScrollY():0;
        ensureHistoryAccount();historyScroll=null;historyClosureLabels.clear();
        clearManagementWaits();root.removeAllViews();
        ensureRequestAccount();premiumRequestResults=null;premiumRequestTabCounts=null;requestBellBadge=null;requestAgeViews.clear();
        ensureTripAgendaAccount();tripAgendaResults=null;tripAgendaCounts=null;
        if(liveManagement()&&compactManagement()){renderManagementReference();return;}
        if(managementReferenceShown)setManagementWindow(false);
        root.setBackgroundColor(liveManagement()?0xffe5eff0:waveDashboard()?0xfff0faf8:premiumManagement()?0xfff2f8f6:LIGHT);

        LinearLayout header = row();
        header.setPadding(dp(compactManagement()?12:17), dp(compactManagement()?4:premiumManagement()?6:9), dp(compactManagement()?12:17), dp(compactManagement()?4:premiumManagement()?6:9));
        header.setBackgroundColor(Color.WHITE);

        android.widget.ImageView emblem=new android.widget.ImageView(this);
        emblem.setImageResource(R.drawable.driver_icon);emblem.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        emblem.setContentDescription("Vía Traslados");
        header.addView(emblem,new LinearLayout.LayoutParams(dp(39),dp(39)));
        if(liveManagement())ManagementExperience.surface(header,ManagementExperience.DOCK,0,"hero");else if(waveDashboard())header.setBackground(dashboardBackdrop(0xfffbfffe,0xffc5f0e8,0,0,"requests-car"));else if(premiumManagement())header.setBackground(dashboardBackdrop(Color.WHITE,0xffdceff1,0,0));

        LinearLayout brand = column();
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -2, 1);
        bl.leftMargin = dp(11);
        header.addView(brand, bl);
        addLine(brand, "Vía Traslados", compactManagement()?17:18, liveManagement()?Color.WHITE:INK, true, compactManagement()?1:3);
        final boolean commercialHeader=commercialAvailable()&&("administrar".equals(tab)||(!"admin".equals(staffRole)&&"viajes".equals(tab)));
        if(commercialHeader){TextView greeting=text("Hola, "+CommercialShareFlow.firstName(staffName),12,liveManagement()?0xffd6f4ed:TEAL_DARK,true);greeting.setSingleLine(true);greeting.setEllipsize(android.text.TextUtils.TruncateAt.END);brand.addView(greeting);}
        else addLine(brand, "ajustes".equals(tab)?"Ajustes":"historial".equals(tab)?"Historial":"viajes".equals(tab)?"Agenda de traslados":"admin".equals(staffRole) ? "Centro de operaciones" : "Mi espacio de conductor",
            12, MUTED, false, 0);

        final boolean eligibleUpdate=appUpdates!=null&&staffToken!=null&&!staffUserId.isEmpty();
        boolean hasAcceptedBadge=false;for(int i=0;i<bookings.length();i++){JSONObject r=bookings.optJSONObject(i);if(r!=null&&"accepted".equals(r.optString("status"))&&(!BuildConfig.VIA_PRODUCTION||ReservationClock.offerActive(r,System.currentTimeMillis()/1000))){hasAcceptedBadge=true;break;}}
        final boolean inHeader=eligibleUpdate&&!requestsPremium()&&(!hasAcceptedBadge||commercialHeader)&&AppUpdateFlow.headerFits(getResources().getConfiguration().screenWidthDp,getResources().getConfiguration().fontScale)&&(!commercialHeader||getResources().getConfiguration().screenWidthDp>=360);
        TextView headerUpdate=null;
        if(inHeader){
            headerUpdate=updateReleasePill(true);
            if(commercialHeader){headerUpdate.setSingleLine(true);headerUpdate.setMaxLines(1);}
            LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(dp(commercialHeader?82:92),dp(38));up.rightMargin=dp(6);
            header.addView(headerUpdate,up);
        }
        TextView refresh = actionText("↻", TEAL_DARK, v -> {
            if(appUpdates!=null)appUpdates.refreshRelease();
            routeProviderMissing=false;
            routeFailures.clear();
            routeLastFailureAt=0;
            fetchBookings(false);
        });
        refresh.setTextSize(21);
        refresh.setBackground(dashboardGradient(0xfffaffff,0xffd5eeea,12,0xffc2e0da));
        refresh.setContentDescription("Actualizar solicitudes");
        if(requestsPremium())addPremiumRequestHeaderActions(header);else if(!commercialHeader)header.addView(refresh,new LinearLayout.LayoutParams(dp(38),dp(38)));
        if(commercialHeader){CommercialPremiumUi ui=new CommercialPremiumUi(this);FrameLayout sync=ui.icon("refresh","Actualizar solicitudes",this::syncCommercialData);FrameLayout more=ui.icon("more","Herramientas comerciales",()->{});more.setOnClickListener(v->openCommercialMenu(more));if(liveManagement()){ManagementExperience.surface(sync,ManagementExperience.ICE,19,"");ManagementExperience.surface(more,ManagementExperience.ICE,19,"");ManagementExperience.click(sync,()->{if(managementRefreshWait!=null)return;managementRefreshWait=startManagementWait(sync);syncCommercialData();if(!loading){endManagementWait(managementRefreshWait,false);managementRefreshWait=null;}});ManagementExperience.click(more,()->openCommercialMenu(more));}header.addView(sync,new LinearLayout.LayoutParams(dp(38),dp(38)));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(38),dp(38));mp.leftMargin=dp(5);header.addView(more,mp);}
        int acceptedCount=0;long now=System.currentTimeMillis()/1000;for(int i=0;i<bookings.length();i++){JSONObject r=bookings.optJSONObject(i);if(r!=null&&"accepted".equals(r.optString("status"))&&(!BuildConfig.VIA_PRODUCTION||ReservationClock.offerActive(r,now)))acceptedCount++;}
        TextView commercialAcceptedBadge=null;
        if (acceptedCount>0&&!requestsPremium()) {
            TextView badge=text(acceptedCount+" aceptada"+(acceptedCount==1?"":"s"),10,TEAL_DARK,true);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(dp(8),dp(5),dp(8),dp(5));
            badge.setBackground(dashboardGradient(0xfff2fff6,0xffd2eee0,11,0xffbce0ce));
            badge.setContentDescription(acceptedCount+" presupuestos aceptados sin confirmar. Abrir Mis viajes.");
            badge.setClickable(true);
            badge.setFocusable(true);
            badge.setOnClickListener(v->{tab="viajes";dashboard();});
            LinearLayout.LayoutParams badgeParams=new LinearLayout.LayoutParams(-2,dp(34));
            badgeParams.leftMargin=dp(7);
            if(commercialHeader)commercialAcceptedBadge=badge;else header.addView(badge,badgeParams);
        }
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        bookingSyncLabel=text("",10,MUTED,false);bookingSyncLabel.setGravity(Gravity.CENTER);bookingSyncLabel.setPadding(dp(8),dp(2),dp(8),dp(2));
        if((eligibleUpdate&&!inHeader)||commercialAcceptedBadge!=null){
            LinearLayout syncRow=row();syncRow.setGravity(Gravity.CENTER_VERTICAL);syncRow.setPadding(dp(10),0,dp(10),0);
            syncRow.addView(bookingSyncLabel,new LinearLayout.LayoutParams(0,-2,1));
            if(commercialAcceptedBadge!=null)syncRow.addView(commercialAcceptedBadge,new LinearLayout.LayoutParams(-2,dp(30)));
            TextView updatePill=eligibleUpdate&&!inHeader?updateReleasePill(false):null;if(updatePill!=null)syncRow.addView(updatePill,new LinearLayout.LayoutParams(-2,-2));
            root.addView(syncRow,new LinearLayout.LayoutParams(-1,-2));if(appUpdates!=null)appUpdates.bindIndicator(inHeader?headerUpdate:updatePill,inHeader);
        }else{root.addView(bookingSyncLabel,new LinearLayout.LayoutParams(-1,-2));if(appUpdates!=null)appUpdates.bindIndicator(headerUpdate,inHeader);}
        renderBookingSync();
        if(requestsPremium()&&driverProfile!=null&&staffToken!=null)scheduleProfileCheck(800);
        monitorStatusLabel=null;externalPermissionLabel=null;
        if(!"ajustes".equals(tab)&&!"historial".equals(tab))addRequestAvailability();
        if(driverProfile!=null&&staffToken!=null&&!staffUserId.isEmpty())driverProfile.setAccount(staffUserId);
        if(!requestsPremium()&&!"ajustes".equals(tab)&&!"historial".equals(tab)&&!"viajes".equals(tab)&&driverProfile!=null&&staffToken!=null&&!staffUserId.isEmpty()){
            driverProfile.setAccount(staffUserId);
            LinearLayout profileActions=row();profileActions.setPadding(dp(14),dp(3),dp(14),dp(3));
            if(BuildConfig.VIA_PRODUCTION||!"admin".equals(staffRole))profileActions.addView(compactManagement()?compactProfile("person","Mi perfil",()->driverProfile.open()):button("Mi perfil",false,v->driverProfile.open()),new LinearLayout.LayoutParams(0,dp(compactManagement()?48:45),1));
            if("admin".equals(staffRole))profileActions.addView(compactManagement()?compactProfile("document","Revisar fichas",()->driverProfile.reviewList()):button("Revisar fichas",false,v->driverProfile.reviewList()),new LinearLayout.LayoutParams(0,dp(compactManagement()?48:45),1));
            if(premiumManagement()&&profileActions.getChildCount()==2){LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)profileActions.getChildAt(1).getLayoutParams();p.leftMargin=dp(8);profileActions.getChildAt(1).setLayoutParams(p);}
            root.addView(profileActions);
            scheduleProfileCheck(800);
        }
        if (BuildConfig.VIA_ONLINE_QA) {
            TextView qa=text(BuildConfig.VIA_DRIVER_PROFILE_QA?"V37 · QA":BuildConfig.VIA_ONBOARD_QA?
                (BuildConfig.VERSION_CODE == 34 ? "V34 · CATÁLOGO DE VEHÍCULOS · QA AISLADA" : "V33 · REGISTRO DE CONDUCTORES · QA AISLADA") :
                "V32 · PRUEBA ONLINE · D1 QA AISLADA · SIN PRODUCCIÓN",
                10,TEAL_DARK,true);
            qa.setGravity(Gravity.CENTER);
            qa.setBackgroundColor(SOFT);
            qa.setPadding(dp(7),dp(8),dp(7),dp(8));
            root.addView(qa,new LinearLayout.LayoutParams(-1,-2));
        }else if(BuildConfig.VIA_PRODUCTION){
            // Banner independiente del APK de demostración; evita confusiones en Samsung.
            TextView prod=text("V"+AppUpdateFlow.displayVersion(BuildConfig.VERSION_NAME)+" · PRODUCCIÓN · API REAL",10,TEAL_DARK,true);
            prod.setGravity(Gravity.CENTER);
            prod.setPadding(dp(7),dp(8),dp(7),dp(8));
            if(premiumManagement()){
                if(liveManagement()){ManagementExperience.surface(prod,ManagementExperience.AVAILABLE,14,"");prod.setTextColor(Color.WHITE);}else prod.setBackground(dashboardGradient(0xffedf9f5,0xffd2eee3,14,0));
                prod.setPadding(dp(12),dp(compactManagement()?2:5),dp(12),dp(compactManagement()?2:5));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.gravity=Gravity.CENTER_HORIZONTAL;p.setMargins(0,dp(2),0,dp(compactManagement()?2:4));root.addView(prod,p);
            }else{prod.setBackgroundColor(SOFT);root.addView(prod,new LinearLayout.LayoutParams(-1,-2));}
        }else if (BuildConfig.VIA_PREVIEW) {
            TextView demo=text(BuildConfig.VIA_OPERATION_PREVIEW ?
                "V31 · FICHA OPERATIVA PREMIUM · DEMO AISLADA" :
                BuildConfig.VIA_LAYOUT_PREVIEW ?
                "V30 · DETALLE Y COTIZACIÓN · DEMO SIN PRODUCCIÓN" :
                BuildConfig.VIA_BUSINESS_PREVIEW ?
                "V29 · SOCIOS Y TARIFAS · DEMO SIN PRODUCCIÓN" :
                BuildConfig.VIA_DENSE_PREVIEW ?
                "V28 · DEMO PREMIUM COMPACTA · SIN PRODUCCIÓN" :
                "V27 · DEMO SIN CONEXIÓN A PRODUCCIÓN",
                10,TEAL_DARK,true);
            demo.setGravity(Gravity.CENTER);
            demo.setPadding(dp(8),dp(7),dp(8),dp(7));
            demo.setBackgroundColor(SOFT);
            root.addView(demo,new LinearLayout.LayoutParams(-1,-2));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->requestVisibleRoutes());
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout content = column();
        content.setPadding(dp(compactManagement()?12:"solicitudes".equals(tab)?13:17),dp(compactManagement()?4:10),dp(compactManagement()?12:"solicitudes".equals(tab)?13:17),dp(compactManagement()?4:12));
        scroll.addView(content);
        if(historyPremium()){historyScroll=scroll;if(restoreHistoryY>0)scroll.post(()->{if(historyScroll==scroll)scroll.scrollTo(0,restoreHistoryY);});}
        if ("administrar".equals(tab)) manage(content);
        else if ("ajustes".equals(tab)) settings(content);
        else if ("historial".equals(tab)) lists(content, "historial");
        else if ("viajes".equals(tab)) lists(content, "viajes");
        else lists(content, "solicitudes");
        navigation();
        // Consultar solo tarjetas visibles: no realizar decenas de llamadas
        // si la lista contiene muchos viajes o se actualiza cada 30 segundos.
        handler.post(()->{if(!isFinishing())requestVisibleRoutes();});
    }

    // The definitive Gestión composition is isolated from every other tab and dialog.
    // Native text, controls, permissions and existing operations remain authoritative.
    private void renderManagementReference(){
        setManagementWindow(true);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xff57848e,0xffdcecf2,0xffe9f4f8,0xffdcecf2}));
        root.setClipChildren(false);root.setClipToPadding(false);
        LinearLayout scenic=column();ManagementExperience.surface(scenic,ManagementExperience.DOCK,0,"hero");
        LinearLayout top=row();top.setPadding(dp(11),0,dp(11),dp(4));
        android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);
        logo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);logo.setContentDescription("Vía Traslados");
        top.addView(logo,new LinearLayout.LayoutParams(dp(43),dp(43)));
        LinearLayout brand=column();brand.setPadding(dp(8),0,0,0);
        TextView title=text("Vía Traslados",18,Color.WHITE,true);title.setIncludeFontPadding(false);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD_ITALIC);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setShadowLayer(dp(2),0,dp(1),0xa6002333);brand.addView(title);
        TextView greet=text(staffName.trim().isEmpty()?"Centro de operaciones":"Hola, "+CommercialShareFlow.firstName(staffName),12,Color.WHITE,false);greet.setIncludeFontPadding(false);greet.setSingleLine(true);greet.setEllipsize(android.text.TextUtils.TruncateAt.END);greet.setCompoundDrawablePadding(dp(3));greet.setCompoundDrawablesWithIntrinsicBounds(ManagementReferenceArt.compoundGlyph(this,"person",Color.WHITE,12),null,null,null);brand.addView(greet);
        top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout sync=new FrameLayout(this);ManagementExperience.surface(sync,ManagementExperience.TEAL,30,"refresh");
        sync.addView(ManagementReferenceArt.glyph(this,"refresh",Color.WHITE,true),new FrameLayout.LayoutParams(dp(26),dp(26),Gravity.CENTER));
        sync.setContentDescription("Actualizar solicitudes");sync.setFocusable(true);
        ManagementExperience.click(sync,()->{if(managementRefreshWait!=null)return;managementRefreshWait=startManagementWait(sync);if(appUpdates!=null)appUpdates.refreshRelease();routeProviderMissing=false;routeFailures.clear();routeLastFailureAt=0;fetchBookings(false);if(!loading){endManagementWait(managementRefreshWait,false);managementRefreshWait=null;}});
        // Scale the visible discs independently of their existing touch regions.
        top.addView(referenceDisc(sync,33),new LinearLayout.LayoutParams(dp(38),dp(38)));
        if(commercialAvailable()){
            FrameLayout more=new FrameLayout(this);ManagementExperience.surface(more,ManagementExperience.BLUE,28,"");
            more.addView(ManagementReferenceArt.glyph(this,"more",Color.WHITE,false),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));more.setContentDescription("Herramientas comerciales");more.setFocusable(true);ManagementExperience.click(more,()->openCommercialMenu(more));
            LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(36),dp(36));mp.leftMargin=dp(1);top.addView(referenceDisc(more,31),mp);
        }
        scenic.addView(top,new LinearLayout.LayoutParams(-1,dp(48)));
        if(MobilityQaUi.available(BuildConfig.VIA_PRODUCTION,mobilityQaActor()))
            scenic.addView(button("Movilidad personalizada · QA",false,v->MobilityQaUi.open(this,BuildConfig.VIA_PRODUCTION,this::mobilityQaActor,null)));
        // Keep the sync label and optional controls in one measured strip. The native
        // 30dp update action must not push the management cards below the viewport.
        LinearLayout strip=column();strip.setMinimumHeight(dp(38));strip.setGravity(Gravity.BOTTOM);
        LinearLayout syncRow=row();syncRow.setPadding(dp(10),0,dp(10),dp(3));
        bookingSyncLabel=text("",11,Color.WHITE,true);bookingSyncLabel.setIncludeFontPadding(false);bookingSyncLabel.setGravity(Gravity.CENTER);bookingSyncLabel.setShadowLayer(dp(2),0,dp(1),0xc0002835);
        // Anchor the caption left of the vehicle, respecting the remaining space with badges.
        FrameLayout syncArea=new FrameLayout(this);bookingSyncLabel.setMinWidth(0);
        syncArea.addView(bookingSyncLabel,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        syncRow.addView(syncArea,new LinearLayout.LayoutParams(0,-2,1));
        int accepted=0;long now=System.currentTimeMillis()/1000;for(int i=0;i<bookings.length();i++){JSONObject j=bookings.optJSONObject(i);if(j!=null&&"accepted".equals(j.optString("status"))&&(!BuildConfig.VIA_PRODUCTION||ReservationClock.offerActive(j,now)))accepted++;}
        if(accepted>0){TextView badge=text(accepted+" aceptada"+(accepted==1?"":"s"),10,0xff13473d,true);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(5),dp(3),dp(5),dp(3));badge.setBackground(dashboardGradient(0xffe9fff4,0xffd2eee0,10,0xffc7e4d4));badge.setContentDescription(accepted+" presupuestos aceptados sin confirmar. Abrir Mis viajes.");ManagementExperience.click(badge,()->{tab="viajes";dashboard();});syncRow.addView(badge,new LinearLayout.LayoutParams(-2,dp(24)));}
        TextView update=appUpdates!=null&&staffToken!=null&&!staffUserId.isEmpty()?updateReleasePill(false):null;if(update!=null)syncRow.addView(update,new LinearLayout.LayoutParams(-2,-2));
        strip.addView(syncRow,new LinearLayout.LayoutParams(-1,-2));
        scenic.addView(strip,new LinearLayout.LayoutParams(-1,-2));root.addView(scenic,new LinearLayout.LayoutParams(-1,-2));
        if(appUpdates!=null)appUpdates.bindIndicator(update,false);
        renderBookingSync();
        monitorStatusLabel=null;externalPermissionLabel=null;
        if(staffToken!=null&&!staffUserId.isEmpty())referenceAvailability();
        if(driverProfile!=null&&staffToken!=null&&!staffUserId.isEmpty()){
            driverProfile.setAccount(staffUserId);LinearLayout profiles=row();profiles.setClipChildren(false);profiles.setClipToPadding(false);profiles.setPadding(dp(11),dp(2),dp(11),dp(3));
            profiles.addView(referenceProfile("person","Mi perfil",()->driverProfile.open()),new LinearLayout.LayoutParams(0,dp(46),1));
            LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,dp(46),1);pp.leftMargin=dp(8);
            profiles.addView(referenceProfile("file","Revisar fichas",()->driverProfile.reviewList()),pp);root.addView(profiles);scheduleProfileCheck(800);
        }
        LinearLayout release=row();release.setGravity(Gravity.CENTER);release.setPadding(dp(6),dp(2),dp(9),dp(2));ManagementExperience.surface(release,ManagementExperience.AVAILABLE,20,"");
        release.addView(ManagementReferenceArt.medallion(this,"check",Color.WHITE,0xff21db49,0xff006c1e,true),new LinearLayout.LayoutParams(dp(15),dp(15)));
        TextView prod=text(BuildConfig.VIA_PRODUCTION?"V"+AppUpdateFlow.displayVersion(BuildConfig.VERSION_NAME)+" · PRODUCCIÓN · API REAL":"QA ANDROID · DATOS DE PRUEBA",10,Color.WHITE,true);prod.setIncludeFontPadding(false);prod.setPadding(dp(4),0,0,0);release.addView(prod,new LinearLayout.LayoutParams(-2,-2));
        LinearLayout.LayoutParams releaseParams=new LinearLayout.LayoutParams(-2,-2);releaseParams.gravity=Gravity.CENTER_HORIZONTAL;releaseParams.topMargin=dp(4);releaseParams.bottomMargin=dp(2);root.addView(release,releaseParams);
        ScrollView scroll=new ScrollView(this);scroll.setTag("reference-management-scroll");scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.setClipToPadding(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=column();content.setPadding(dp(11),dp(3),dp(11),dp(3));content.setClipChildren(false);content.setClipToPadding(false);scroll.addView(content);
        compactManage(content);navigation();
        handler.post(()->{if(!isFinishing())requestVisibleRoutes();});
    }
    private FrameLayout referenceDisc(FrameLayout button,int size){
        FrameLayout touch=new FrameLayout(this);
        touch.addView(button,new FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER));
        touch.setOnClickListener(v->button.performClick());
        touch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return touch;
    }
    private CharSequence statusCaption(String title,String detail,boolean good){
        android.text.SpannableString s=new android.text.SpannableString(title+"\n"+detail);
        s.setSpan(new android.text.style.ForegroundColorSpan(0xff122829),0,title.length(),0);
        s.setSpan(new android.text.style.ForegroundColorSpan(good?0xff075e35:0xff93601b),title.length()+1,s.length(),0);return s;
    }
    private void refreshMonitorLabels(){
        if(managementReferenceShown){
            boolean desired=RequestMonitorService.desired(this,staffUserId);
            boolean permission=requestNotificationPermission();
            boolean running=desired&&permission&&RequestMonitorService.runningFor(staffUserId);
            if(monitorStatusLabel!=null){monitorStatusLabel.setText(statusCaption("Monitoreo "+(running?"activo":"interno"),running?"Conectado":!desired?"Silenciado":!permission?"Permiso pendiente":"En preparación",running));monitorStatusLabel.setContentDescription(monitorStatusText());}
            if(externalPermissionLabel!=null){boolean granted=permission&&overlayAllowed();externalPermissionLabel.setText(statusCaption("Emergente externo",granted?"Autorizado":"Permiso pendiente",granted));externalPermissionLabel.setContentDescription(externalPermissionText());}
        }else{if(monitorStatusLabel!=null)monitorStatusLabel.setText(monitorStatusText());if(externalPermissionLabel!=null)externalPermissionLabel.setText(externalPermissionText());}
    }
    private LinearLayout referenceStatusCell(String kind,TextView label,Runnable action){
        LinearLayout cell=row();cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(4),0,dp(2),0);
        cell.addView(ManagementReferenceArt.glyph(this,kind,0xff075d42,false),new LinearLayout.LayoutParams(dp(24),dp(24)));
        label.setPadding(dp(3),0,0,0);label.setMaxLines(2);label.setIncludeFontPadding(false);cell.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        cell.setFocusable(true);ManagementExperience.click(cell,action);return cell;
    }
    private void referenceAvailability(){
        boolean on=RequestMonitorService.desired(this,staffUserId),running=RequestMonitorService.runningFor(staffUserId);
        LinearLayout panel=column();panel.setPadding(dp(11),dp(2),dp(11),dp(3));panel.setClipChildren(false);
        LinearLayout hero=row();hero.setPadding(dp(8),dp(5),dp(8),dp(5));hero.setMinimumHeight(dp(57));hero.setElevation(dp(3));
        ManagementExperience.surface(hero,on?ManagementExperience.AVAILABLE:ManagementExperience.ICE,15,on?"available":"");
        View emblem=ManagementReferenceArt.medallion(this,"car",on?Color.WHITE:TEAL_DARK,on?0xff09c829:0xffd8efec,on?0xff006a1a:0xffa8c8c7,on);
        hero.addView(emblem,new LinearLayout.LayoutParams(dp(47),dp(47)));if(on&&running)ManagementExperience.breathe(emblem);
        LinearLayout words=column();words.setPadding(dp(7),0,dp(3),0);LinearLayout status=row();
        TextView dot=text(on?"●":"○",15,on?0xff49ff14:0xff799491,true);dot.setShadowLayer(dp(3),0,0,on?0xff83ff6e:0);status.addView(dot,new LinearLayout.LayoutParams(dp(18),-2));
        TextView available=text(on?"Disponible":"No disponible",20,on?Color.WHITE:INK,true);available.setIncludeFontPadding(false);status.addView(available,new LinearLayout.LayoutParams(0,-2,1));words.addView(status);
        boolean inHours=AlertHours.allowsNow(this,staffUserId);compactLine(words,on?(running&&inHours&&requestNotificationPermission()?"Recibiendo nuevas solicitudes":!inHours?AlertHours.load(this,staffUserId).currentStatus():"Monitoreo en preparación"):"Solicitudes sin aviso automático",11,on?Color.WHITE:MUTED,false,0);hero.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.Switch toggle=new android.widget.Switch(this);toggle.setChecked(on);toggle.setShowText(false);toggle.setSwitchMinWidth(dp(44));toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        GradientDrawable track=new GradientDrawable();track.setCornerRadius(dp(13));track.setSize(dp(44),dp(22));track.setColor(Color.WHITE);
        toggle.setTrackDrawable(track);
        toggle.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff09e000,0xff849da5}));
        toggle.setContentDescription("Disponibilidad para recibir solicitudes");toggle.setOnCheckedChangeListener((v,checked)->{ManagementExperience.sound(this);changeRequestAvailability(checked);});hero.addView(toggle,new LinearLayout.LayoutParams(dp(48),dp(48)));appendCard(panel,hero,5);
        LinearLayout controls=row();controls.setPadding(dp(4),0,dp(4),0);controls.setElevation(dp(3));ManagementExperience.surface(controls,ManagementExperience.ICE,13,"");
        monitorStatusLabel=text("",9.4f,INK,true);externalPermissionLabel=text("",9.4f,INK,true);
        LinearLayout monitor=referenceStatusCell("wifi",monitorStatusLabel,()->{lastMonitorAttempt=0;if(!requestNotificationPermission())requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},354);else if(on)startRequestMonitor();});
        controls.addView(monitor,new LinearLayout.LayoutParams(0,dp(39),1.02f));View sep=new View(this);sep.setBackgroundColor(0xff89c4ce);controls.addView(sep,new LinearLayout.LayoutParams(dp(1),dp(24)));
        controls.addView(referenceStatusCell("shield",externalPermissionLabel,this::configureExternalPopup),new LinearLayout.LayoutParams(0,dp(39),1.14f));
        if(on){View sep2=new View(this);sep2.setBackgroundColor(0xff89c4ce);controls.addView(sep2,new LinearLayout.LayoutParams(dp(1),dp(24)));TextView mode=text("",9.4f,INK,true);mode.setText(statusCaption("Modo",RequestMonitorService.autoOpen(this,staffUserId)?"Automático ›":"Discreto ›",true));controls.addView(referenceStatusCell("leaf",mode,this::configureAlertMode),new LinearLayout.LayoutParams(0,dp(39),.83f));}
        panel.addView(controls);root.addView(panel,new LinearLayout.LayoutParams(-1,-2));refreshMonitorLabels();
    }
    private View referenceProfile(String kind,String title,Runnable action){
        LinearLayout profile=row();profile.setGravity(Gravity.CENTER);profile.setElevation(dp(4));ManagementExperience.surface(profile,"person".equals(kind)?ManagementExperience.IVORY:ManagementExperience.ICE,14,"profile-"+kind);
        profile.addView(ManagementReferenceArt.glyph(this,kind,0xff075340,false),new LinearLayout.LayoutParams(dp(27),dp(27)));TextView label=text(title,13.5f,0xff142426,true);label.setIncludeFontPadding(false);label.setPadding(dp(7),0,0,0);profile.addView(label);
        if("file".equals(kind)){TextView arrow=text("›",19,TEAL_DARK,true);arrow.setPadding(dp(8),0,0,0);profile.addView(arrow);}
        profile.setContentDescription(title);profile.setFocusable(true);ManagementExperience.click(profile,action);return profile;
    }

    private void addPremiumRequestHeaderActions(LinearLayout header){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);
        FrameLayout bell=ui.icon("bell","Centro de notificaciones",()->openRequestNotifications());
        requestBellBadge=ui.chip("",Color.WHITE,0xff00a65e);FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);requestBellBadge.setTextSize(9);requestBellBadge.setPadding(dp(3),dp(1),dp(3),dp(1));bell.addView(requestBellBadge,badge);
        header.addView(bell,new LinearLayout.LayoutParams(dp(37),dp(40)));updateRequestBell();
        FrameLayout menu=ui.icon("more","Menú de operaciones",()->openRequestMenu());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(37),dp(40));p.leftMargin=dp(5);header.addView(menu,p);
    }
    private void requestMenuAction(RequestsPremiumUi ui,LinearLayout body,Dialog[] sheet,String glyph,String label,Runnable action){
        ui.append(body,ui.action(glyph,label,false,()->{if(sheet[0]!=null)sheet[0].dismiss();action.run();}),48,6);
    }
    private void openRequestMenu(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);LinearLayout body=ui.col();Dialog[] d={null};String account=staffUserId;
        Runnable profile=()->{if(staffToken!=null&&account.equals(staffUserId)&&driverProfile!=null)driverProfile.open();};
        if(commercialAvailable()){requestMenuAction(ui,body,d,"send","Enviar tarjeta por WhatsApp",()->{if(account.equals(staffUserId))openCommercialShare(false);});if(commercialOwner())requestMenuAction(ui,body,d,"person","Mi tarjeta personalizada",()->{if(account.equals(staffUserId))openCommercialShare(true);});}
        if(driverProfile!=null&&staffToken!=null)requestMenuAction(ui,body,d,"person","Mi perfil",profile);
        if(driverProfile!=null&&staffToken!=null&&"admin".equals(staffRole))requestMenuAction(ui,body,d,"document","Revisar fichas",()->{if(account.equals(staffUserId)&&"admin".equals(staffRole)&&staffToken!=null)driverProfile.reviewList();});
        requestMenuAction(ui,body,d,"refresh","Sincronizar ahora",()->{if(appUpdates!=null)appUpdates.refreshRelease();routeProviderMissing=false;routeFailures.clear();routeLastFailureAt=0;fetchBookings(false);});
        if(appUpdates!=null&&staffToken!=null)requestMenuAction(ui,body,d,"refresh","Buscar actualizaciones",()->appUpdates.check(true));
        requestMenuAction(ui,body,d,"settings","Ajustes",()->{tab="ajustes";dashboard();});d[0]=ui.sheet("Centro de operaciones","Accesos rápidos",body);requestOptionsDialog=d[0];
    }
    private void openRequestNotifications(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);LinearLayout body=ui.col();Dialog[] d={null};String account=staffUserId;
        int n=requestFeed.unread();ui.line(body,n+" aviso"+(n==1?"":"s")+" sin leer",14,RequestsPremiumUi.GREEN,true);ui.gap(body,5);
        if(n>0)ui.append(body,ui.action("check","Marcar todo como leído",false,()->{if(!account.equals(staffUserId))return;requestFeed.markAll();updateRequestBell();if(d[0]!=null)d[0].dismiss();openRequestNotifications();}),44,6);
        if(requestFeed.rows().isEmpty())ui.line(body,"No hay avisos recibidos en esta sesión.",13,RequestsPremiumUi.MUTED,false);
        for(RequestPresentation.Feed.Notice notice:requestFeed.rows()){
            LinearLayout item=ui.col();ui.surface(item,false,13,1);item.setPadding(dp(10),dp(7),dp(10),dp(7));
            LinearLayout line=ui.row();TextView title=ui.text(notice.label,14,RequestsPremiumUi.INK,true);line.addView(title,new LinearLayout.LayoutParams(0,-2,1));if(!requestFeed.read.contains(notice.key))line.addView(ui.chip("Nuevo",0xff00674a,0xffd1f7e3));item.addView(line);
            ui.line(item,notice.id+" · "+java.time.Instant.ofEpochSecond(notice.at).atZone(RequestPresentation.UY).format(java.time.format.DateTimeFormatter.ofPattern("d MMM · HH:mm",RequestPresentation.ES)),11,RequestsPremiumUi.MUTED,false);
            item.setFocusable(true);item.setOnClickListener(v->{if(!account.equals(staffUserId)||staffToken==null)return;requestFeed.mark(notice.key);updateRequestBell();if(d[0]!=null)d[0].dismiss();JSONObject current=findTrip(bookings,notice.id);if(current!=null)details(current);else message("La reserva ya no está disponible para esta cuenta.");});ui.append(body,item,-2,6);
        }
        if(appUpdates!=null&&staffToken!=null)ui.append(body,ui.action("refresh","Comprobar actualizaciones",false,()->{if(d[0]!=null)d[0].dismiss();appUpdates.check(true);}),48,4);
        d[0]=ui.sheet("Notificaciones","Avisos reales recibidos por esta cuenta en la sesión",body);requestOptionsDialog=d[0];
    }
    private void premiumRequests(LinearLayout body){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);body.setClipChildren(false);body.setClipToPadding(false);
        LinearLayout title=ui.row();title.addView(ui.glyph("layers",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(26),dp(26)));TextView t=ui.text("Solicitudes",20,RequestsPremiumUi.INK,true);t.setPadding(dp(5),0,dp(4),0);title.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout expand=ui.action("down","Expandir todo",false,()->{requestFold.everything(true);if(premiumRequestResults!=null)showBookings(premiumRequestResults,"solicitudes");});
        LinearLayout collapse=ui.action("up","Contraer todo",false,()->{requestFold.everything(false);if(premiumRequestResults!=null)showBookings(premiumRequestResults,"solicitudes");});
        for(LinearLayout v:new LinearLayout[]{expand,collapse}){TextView label=(TextView)v.getChildAt(v.getChildCount()-1);label.setTextSize(9.5f);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(85),dp(38));p.leftMargin=dp(3);title.addView(v,p);}ui.append(body,title,42,5);
        premiumRequestTabCounts=new TextView[2];ui.append(body,ui.segment(new String[]{"Nuevas ("+count("requested")+")",("admin".equals(staffRole)?"Con ofertas (":"Mis ofertas (")+count("quoted")+")"},new String[]{"bell","tag"},"nuevas".equals(subtab)?0:1,i->{String next=i==0?"nuevas":"ofertas";if(!next.equals(subtab)){subtab=next;dashboard();}},premiumRequestTabCounts),43,6);
        LinearLayout tools=ui.row();LinearLayout order=ui.action("calendar",("created".equals(requestOrder)?"Fecha de recepción":"Fecha del viaje")+(requestDescending?" ↓":" ↑"),false,()->selectPremiumRequestOrder());
        tools.addView(order,new LinearLayout.LayoutParams(0,dp(42),1.35f));
        LinearLayout filter=ui.action("filter","all".equals(requestFilter)?"Filtro":"airport".equals(requestFilter)?"Aeropuerto":"Equipaje",false,()->selectPremiumRequestFilter());LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,dp(42),1);fp.leftMargin=dp(5);tools.addView(filter,fp);
        FrameLayout search=ui.icon("search",requestSearchVisible?"Cerrar búsqueda":"Buscar solicitud",()->{requestSearchVisible=!requestSearchVisible;if(!requestSearchVisible)requestSearch="";dashboard();});LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(43),dp(42));sp.leftMargin=dp(5);tools.addView(search,sp);ui.append(body,tools,42,7);
        if(requestSearchVisible){LinearLayout find=ui.row();ui.surface(find,false,12,0);EditText input=new EditText(this);input.setSingleLine(true);input.setTextSize(13);input.setTextColor(RequestsPremiumUi.INK);input.setHint("Dirección, pasajero o número");input.setText(requestSearch);input.setBackgroundColor(Color.TRANSPARENT);input.setPadding(dp(10),0,dp(5),0);input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);find.addView(input,new LinearLayout.LayoutParams(0,dp(44),1));find.addView(ui.icon("cancel","Limpiar búsqueda",()->input.setText("")),new LinearLayout.LayoutParams(dp(42),dp(42)));ui.append(body,find,46,6);input.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence x,int a,int c,int f){}public void onTextChanged(CharSequence x,int a,int b,int c){requestSearch=x.toString();if(premiumRequestResults!=null)showBookings(premiumRequestResults,"solicitudes");}public void afterTextChanged(android.text.Editable e){}});}
        premiumRequestResults=ui.col();premiumRequestResults.setClipChildren(false);premiumRequestResults.setClipToPadding(false);body.addView(premiumRequestResults);showBookings(premiumRequestResults,"solicitudes");
    }
    private void selectPremiumRequestOrder(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);int current="created".equals(requestOrder)?(requestDescending?3:2):(requestDescending?1:0);
        ui.choices("Ordenar solicitudes","La agrupación utiliza la misma fecha que el orden elegido.",new String[]{"Fecha del viaje · próximas primero","Fecha del viaje · más lejanas primero","Fecha de recepción · antiguas primero","Fecha de recepción · recientes primero"},current,i->{requestOrder=i>=2?"created":"trip";requestDescending=i%2==1;dashboard();});
    }
    private void selectPremiumRequestFilter(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);ui.choices("Filtrar solicitudes","Elegí qué solicitudes querés visualizar.",new String[]{"Todas las solicitudes","Con aeropuerto","Con equipaje"},"airport".equals(requestFilter)?1:"luggage".equals(requestFilter)?2:0,i->{requestFilter=i==1?"airport":i==2?"luggage":"all";dashboard();});
    }
    private void renderPremiumRequestGroups(LinearLayout container,java.util.List<JSONObject> rows){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);requestAgeViews.clear();boolean reception="created".equals(requestOrder);String prefix=subtab+"|"+requestOrder+"|";
        java.util.LinkedHashMap<String,java.util.LinkedHashMap<String,java.util.List<JSONObject>>> months=new java.util.LinkedHashMap<>();
        for(JSONObject item:RequestPresentation.sorted(rows,reception,requestDescending)){String day=RequestPresentation.day(item,reception),month=RequestPresentation.month(day);months.computeIfAbsent(month,k->new java.util.LinkedHashMap<>()).computeIfAbsent(day,k->new java.util.ArrayList<>()).add(item);}
        if(rows.isEmpty()){LinearLayout empty=ui.col();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(12),dp(18),dp(12),dp(18));ui.surface(empty,false,18,1);empty.addView(ui.art("coast"),new LinearLayout.LayoutParams(dp(170),dp(84)));ui.gap(empty,9);TextView label=ui.text("Sin solicitudes para mostrar",17,RequestsPremiumUi.INK,true);label.setGravity(Gravity.CENTER);empty.addView(label);TextView msg=ui.text("all".equals(requestFilter)&&requestSearch.isEmpty()?"Las solicitudes que ingresen aparecerán automáticamente.":"Probá quitar los filtros o cambiar la búsqueda.",12,RequestsPremiumUi.MUTED,false);msg.setGravity(Gravity.CENTER);empty.addView(msg);ui.append(container,empty,-2,8);}
        int dayCount=0;boolean firstMonth=true;long now=System.currentTimeMillis()/1000;
        for(java.util.Map.Entry<String,java.util.LinkedHashMap<String,java.util.List<JSONObject>>> month:months.entrySet()){
            String mk=prefix+"m:"+month.getKey();int total=0;for(java.util.List<JSONObject> day:month.getValue().values())total+=day.size();dayCount+=month.getValue().size();boolean monthOpen=requestFold.open(mk,firstMonth);boolean monthDefault=firstMonth;firstMonth=false;
            ui.append(container,ui.heading(RequestPresentation.monthLabel(month.getKey()),total+" solicitud"+(total==1?"":"es"),true,monthOpen,()->{requestFold.set(mk,!monthOpen);showBookings(container,"solicitudes");}),40,6);
            if(!monthOpen)continue;boolean firstDay=true;
            for(java.util.Map.Entry<String,java.util.List<JSONObject>> day:month.getValue().entrySet()){
                String dk=prefix+"d:"+day.getKey();boolean dayOpen=requestFold.open(dk,monthDefault&&firstDay);firstDay=false;int size=day.getValue().size();
                ui.append(container,ui.heading(RequestPresentation.dayLabel(day.getKey()),RequestPresentation.relativeDay(day.getKey(),now)+" · "+size+" solicitud"+(size==1?"":"es"),false,dayOpen,()->{requestFold.set(dk,!dayOpen);showBookings(container,"solicitudes");}),38,6);
                if(dayOpen)for(JSONObject item:day.getValue())premiumRequestCard(container,item,prefix,ui);
            }
        }
        TextView footer=ui.text(rows.size()+" solicitud"+(rows.size()==1?"":"es")+" en "+dayCount+" fecha"+(dayCount==1?"":"s")+" · Actualización cada 20 s",11,RequestsPremiumUi.MUTED,false);footer.setGravity(Gravity.CENTER);footer.setPadding(0,dp(3),0,dp(5));container.addView(footer);
    }
    private void premiumRequestCard(LinearLayout parent,JSONObject item,String prefix,RequestsPremiumUi ui){
        String id=item.optString("id"),status=item.optString("status"),key=prefix+"r:"+id;boolean expanded=requestFold.open(key,true);
        LinearLayout tile=ui.col();tile.setPadding(dp(9),dp(7),dp(9),dp(7));ui.surface(tile,false,14,2);tile.setClipChildren(false);tile.setClipToPadding(false);
        LinearLayout head=ui.row();head.addView(ui.glyph("calendar",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(25),dp(25)));LinearLayout words=ui.col();words.setPadding(dp(6),0,dp(3),0);ui.line(words,"Traslado programado",10,RequestsPremiumUi.MUTED,false);ui.line(words,compactDate(item.optString("date"))+" · "+item.optString("time"),16,RequestsPremiumUi.INK,true);head.addView(words,new LinearLayout.LayoutParams(0,-2,1));head.addView(ui.chip("requested".equals(status)?"Nueva":"Con oferta","requested".equals(status)?0xff245c14:0xff14569b,"requested".equals(status)?0xffddf9bb:0xffd6edff));
        TextView age=ui.chip("",RequestsPremiumUi.GREEN,0xffd8f8e4);age.setTextSize(10);styleRequestAge(age,item,System.currentTimeMillis()/1000);requestAgeViews.put(age,item);LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-2,-2);ap.leftMargin=dp(4);head.addView(age,ap);
        FrameLayout more=ui.icon("more","Opciones de "+id,()->openRequestCardMenu(item));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(32),dp(40));mp.leftMargin=dp(3);head.addView(more,mp);tile.addView(head);head.setContentDescription((expanded?"Contraer ":"Expandir ")+"solicitud "+id);head.setFocusable(true);head.setOnClickListener(v->{requestFold.set(key,!expanded);if(premiumRequestResults!=null)showBookings(premiumRequestResults,"solicitudes");});
        LinearLayout received=ui.row();TextView ref=ui.text(id,10,RequestsPremiumUi.MUTED,false);received.addView(ref,new LinearLayout.LayoutParams(0,-2,1));TextView receipt=ui.text("Recibida: "+RequestPresentation.receipt(item),10,RequestsPremiumUi.MUTED,false);receipt.setGravity(Gravity.END);received.addView(receipt);tile.addView(received);ui.gap(tile,4);
        LinearLayout route=ui.row();LinearLayout stops=ui.col();stops.setPadding(0,0,dp(4),0);
        premiumRequestPoint(ui,stops,"A",prettyAddress(item.optString("origin")),true,expanded);ui.gap(stops,3);premiumRequestPoint(ui,stops,"B",prettyAddress(item.optString("destination")),false,expanded);route.addView(stops,new LinearLayout.LayoutParams(0,-2,1));
        if(expanded&&getResources().getConfiguration().fontScale<=1.15f&&getResources().getConfiguration().screenWidthDp>=360){String dest=item.optString("destination").toLowerCase(java.util.Locale.ROOT);if(dest.contains("aeropuerto")||dest.contains("airport")||dest.contains("punta del este"))route.addView(ui.art(dest.contains("aeropuerto")||dest.contains("airport")?"airport":"coast"),new LinearLayout.LayoutParams(dp(92),dp(60)));}tile.addView(route);
        if(expanded){
            ui.gap(tile,6);LinearLayout metrics=ui.row();metrics.addView(ui.glyph("route",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));android.widget.ProgressBar spinner=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleSmall);spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));metrics.addView(spinner,new LinearLayout.LayoutParams(dp(12),dp(12)));TextView routeValue=ui.text("Calculando ruta…",11,RequestsPremiumUi.GREEN,true);routeValue.setMaxLines(2);metrics.addView(routeValue,new LinearLayout.LayoutParams(0,-2,1));metrics.addView(ui.glyph("person",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(17),dp(17)));metrics.addView(ui.text(item.optInt("passengers",1)+" pax",11,RequestsPremiumUi.INK,true));metrics.addView(ui.glyph("bag",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));metrics.addView(ui.text(item.optInt("bags",0)+" val.",11,RequestsPremiumUi.INK,true));tile.addView(metrics);
            TextView attribution=ui.text("",9,RequestsPremiumUi.MUTED,false);String source="Powered by Geoapify · © OpenStreetMap contributors";android.text.SpannableString license=new android.text.SpannableString(source);int geo=source.indexOf("Geoapify"),osm=source.indexOf("© OpenStreetMap");license.setSpan(new android.text.style.URLSpan("https://www.geoapify.com/"),geo,geo+8,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);license.setSpan(new android.text.style.URLSpan("https://www.openstreetmap.org/copyright"),osm,source.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);attribution.setText(BuildConfig.VIA_PREVIEW||BuildConfig.VIA_ONLINE_QA?"Ruta de ensayo":license);attribution.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());tile.addView(attribution);if(!id.isEmpty()){routeLabels.put(id,routeValue);routeSpinners.put(id,spinner);routeCredits.put(id,attribution);routeCards.put(id,tile);routeCardBookings.put(id,item);JSONObject saved=item.optJSONObject("route");if(saved!=null&&saved.optDouble("distanceKm",0)>0&&saved.optInt("durationMinutes",0)>0)routeResults.put(id,saved);showRouteState(id);}else{spinner.setVisibility(View.GONE);attribution.setVisibility(View.GONE);routeValue.setText("Ruta pendiente");}
            if("quoted".equals(status)&&item.optInt("price",0)>0)ui.line(tile,"Oferta: $ "+String.format(RequestPresentation.ES,"%,d",item.optInt("price"))+" UYU",12,RequestsPremiumUi.GREEN,true);
            ui.gap(tile,5);LinearLayout actions=ui.row();LinearLayout see=ui.action("document","Ver detalle",false,()->openCurrentRequest(id,false));actions.addView(see,new LinearLayout.LayoutParams(0,dp(43),1));
            if("requested".equals(status)&&item.optBoolean("canQuote",BuildConfig.VIA_PREVIEW||"admin".equals(staffRole))){LinearLayout q=ui.action("tag","Sugerir precio  →",true,()->openCurrentRequest(id,true));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(43),1.45f);p.leftMargin=dp(6);actions.addView(q,p);}tile.addView(actions);
        }else{TextView open=ui.text("Expandir solicitud  ⌄",10,RequestsPremiumUi.GREEN,true);open.setGravity(Gravity.END);open.setPadding(0,dp(4),0,dp(4));open.setOnClickListener(v->{requestFold.set(key,true);if(premiumRequestResults!=null)showBookings(premiumRequestResults,"solicitudes");});tile.addView(open);}
        ui.append(parent,tile,-2,8);
    }
    private void premiumRequestPoint(RequestsPremiumUi ui,LinearLayout parent,String mark,String address,boolean origin,boolean expanded){
        LinearLayout line=ui.row();line.setGravity(Gravity.TOP);TextView circle=ui.text(mark,12,Color.WHITE,true);circle.setGravity(Gravity.CENTER);circle.setBackground(dashboardGradient(origin?0xff00977d:0xff00b95e,origin?0xff00695a:0xff009344,30,0));line.addView(circle,new LinearLayout.LayoutParams(dp(23),dp(23)));TextView t=ui.text(address,12,RequestsPremiumUi.INK,true);t.setPadding(dp(6),dp(3),0,dp(2));if(!expanded){t.setMaxLines(1);t.setEllipsize(android.text.TextUtils.TruncateAt.END);}line.addView(t,new LinearLayout.LayoutParams(0,-2,1));parent.addView(line);
    }
    private void openCurrentRequest(String id,boolean quoteAction){JSONObject current=findTrip(bookings,id);if(current==null){message("La solicitud ya no está disponible.");return;}if(quoteAction){if(!"requested".equals(current.optString("status"))||!current.optBoolean("canQuote",BuildConfig.VIA_PREVIEW||"admin".equals(staffRole))){message("La solicitud ya no admite cotización.");return;}quote(current);}else details(current);}
    private void openRequestCardMenu(JSONObject item){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);LinearLayout body=ui.col();Dialog[] d={null};String id=item.optString("id"),account=staffUserId;requestMenuAction(ui,body,d,"document","Ver detalle",()->{if(account.equals(staffUserId))openCurrentRequest(id,false);});
        if("requested".equals(item.optString("status"))&&item.optBoolean("canQuote",BuildConfig.VIA_PREVIEW||"admin".equals(staffRole)))requestMenuAction(ui,body,d,"tag","Sugerir precio",()->{if(account.equals(staffUserId))openCurrentRequest(id,true);});
        requestMenuAction(ui,body,d,"document","Copiar identificador",()->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cb!=null&&account.equals(staffUserId)){cb.setPrimaryClip(android.content.ClipData.newPlainText("Reserva",id));message("Identificador copiado.");}});
        requestMenuAction(ui,body,d,"down","Expandir / contraer solicitud",()->{if(!account.equals(staffUserId))return;String key=subtab+"|"+requestOrder+"|r:"+id;requestFold.set(key,!requestFold.open(key,true));if(premiumRequestResults!=null)showBookings(premiumRequestResults,"solicitudes");});
        d[0]=ui.sheet("Opciones de solicitud",id,body);requestOptionsDialog=d[0];
    }

    private void renderBookingSync(){
        if(bookingSyncLabel==null)return;
        long age=bookingSyncAt==0?0:Math.max(0,(android.os.SystemClock.elapsedRealtime()-bookingSyncAt)/1000);
        String since=age<60?"hace "+age+" s":age<3600?"hace "+(age/60)+" min":"hace "+(age/3600)+" h";
        String value;int color;
        if("auth".equals(bookingSyncState)){value="Sesión · verificando acceso";color=0xffa67525;}
        else if("error".equals(bookingSyncState)){value=bookingSyncAt==0?"No se pudo sincronizar":"Datos anteriores · "+since;color=0xffa67525;}
        else if("loading".equals(bookingSyncState)){value=liveManagement()?"◌  Actualizando información…":"Actualizando información…";color=liveManagement()?0xff94651c:0xff347eaf;}
        else if(bookingSyncAt==0){value="Sin datos sincronizados";color=MUTED;}
        else if(age>60){value="Última sincronización · "+since;color=0xffa67525;}
        else{value="● Sincronizado · "+since;color=0xff197763;}
        if(managementReferenceShown){if("loading".equals(bookingSyncState)){value="Actualizando información…  ● ● ●";color=0xffe8fff8;}else if("error".equals(bookingSyncState)||"auth".equals(bookingSyncState)||age>60){color=0xffffe4a2;}else color=Color.WHITE;if(managementVersionBadge!=null)managementVersionBadge.setVisibility(appUpdates!=null&&appUpdates.hasAuthorizedOffer()?View.VISIBLE:View.GONE);}
        bookingSyncLabel.setText(value);bookingSyncLabel.setTextColor(color);if(requestsPremium()){bookingSyncLabel.setOnClickListener(v->{if(appUpdates!=null)appUpdates.refreshRelease();routeFailures.clear();routeProviderMissing=false;routeLastFailureAt=0;fetchBookings(false);});bookingSyncLabel.setContentDescription(value+". Sincronizar ahora");}
    }

    private int count(String status) {
        int n=0;
        for (int i=0;i<bookings.length();i++)
            if (status.equals(bookings.optJSONObject(i).optString("status"))) n++;
        return n;
    }

    // V27: cabecera densa y utilitaria. Los tres controles tienen comportamiento real.
    private TextView requestControl(String label, View.OnClickListener action) {
        TextView chip=text(label,12,TEAL_DARK,true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(40));
        chip.setPadding(dp(9),dp(6),dp(9),dp(6));
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setBackground(ripple(Color.WHITE,BORDER,11));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(action);
        return chip;
    }

    private void selectRequestOrder() {
        final String[] options={"Fecha del viaje · próximas primero","Fecha de creación · recientes primero"};
        int selected="created".equals(requestOrder)?1:0;
        new AlertDialog.Builder(this).setTitle("Ordenar solicitudes")
            .setSingleChoiceItems(options,selected,(dialog,position)->{
                requestOrder=position==1?"created":"trip";
                dialog.dismiss();
                dashboard();
            }).setNegativeButton("Cancelar",null).show();
    }

    private void selectRequestFilter() {
        final String[] options={"Todas las solicitudes","Con aeropuerto","Con equipaje"};
        int selected="airport".equals(requestFilter)?1:
            "luggage".equals(requestFilter)?2:0;
        new AlertDialog.Builder(this).setTitle("Filtrar solicitudes")
            .setSingleChoiceItems(options,selected,(dialog,position)->{
                requestFilter=position==1?"airport":position==2?"luggage":"all";
                dialog.dismiss();
                dashboard();
            }).setNegativeButton("Cancelar",null).show();
    }

    private boolean requestMatches(JSONObject item) {
        if(!"all".equals(requestFilter)) {
            if("luggage".equals(requestFilter)&&item.optInt("bags",0)<1)return false;
            if("airport".equals(requestFilter)){
                String route=(item.optString("origin","")+" "+
                    item.optString("destination","")).toLowerCase(java.util.Locale.ROOT);
                if(!route.contains("aeropuerto")&&!route.contains("airport"))return false;
            }
        }
        String needle=requestSearch.trim().toLowerCase(java.util.Locale.ROOT);
        if(needle.isEmpty())return true;
        String haystack=(item.optString("id","")+" "+
            item.optString("origin","")+" "+item.optString("destination","")+" "+
            item.optString("name","")).toLowerCase(java.util.Locale.ROOT);
        return haystack.contains(needle);
    }

    private void showBookings(LinearLayout container,String mode) {
        // Remover las referencias a tarjetas anteriores después de buscar o filtrar.
        routeLabels.clear();
        routeSpinners.clear();
        routeCredits.clear();
        routeCards.clear();
        routeCardBookings.clear();
        container.removeAllViews();
        if("solicitudes".equals(mode)&&MobilityQaUi.available(BuildConfig.VIA_PRODUCTION,mobilityQaActor()))
            container.addView(button("Movilidad personalizada · QA",false,v->MobilityQaUi.open(this,BuildConfig.VIA_PRODUCTION,this::mobilityQaActor,null)));
        java.util.List<JSONObject> rows=new java.util.ArrayList<>();
        for(int i=0;i<bookings.length();i++){
            JSONObject item=bookings.optJSONObject(i);
            if(item==null)continue;
            if(MobilityQaUi.available(BuildConfig.VIA_PRODUCTION,mobilityQaActor())&&"hourly".equals(item.optString("serviceType")))continue;
            String state=item.optString("status","");
            boolean include;
            if("solicitudes".equals(mode)){
                include="nuevas".equals(subtab)?"requested".equals(state):"quoted".equals(state);
                if(include)include=requestMatches(item);
            }else if("historial".equals(mode))
                include=("completed".equals(state)||"cancelled".equals(state))&&("all".equals(historyFilter)||state.equals(historyFilter));
            else
                include="accepted".equals(state)||"confirmed".equals(state)
                    ||"en_route".equals(state)||"arrived".equals(state)||"in_progress".equals(state);
            if(include)rows.add(item);
        }
        if("solicitudes".equals(mode)&&requestsPremium()){renderPremiumRequestGroups(container,rows);handler.post(()->{if(!isFinishing())requestVisibleRoutes();});return;}
        if("solicitudes".equals(mode)){
            if("created".equals(requestOrder)){
                rows.sort((a,b)->Long.compare(b.optLong("created_at",0),
                    a.optLong("created_at",0)));
            }else{
                rows.sort((a,b)->{
                    String da=a.optString("date","")+" "+a.optString("time","");
                    String db=b.optString("date","")+" "+b.optString("time","");
                    return da.compareTo(db);
                });
            }
        }
        if("historial".equals(mode)&&historyPremium()){renderPremiumHistory(container);handler.post(()->{if(!isFinishing())requestVisibleRoutes();});return;}
        if("historial".equals(mode))rows.sort((a,b)->(b.optString("date")+" "+b.optString("time")).compareTo(a.optString("date")+" "+a.optString("time")));
        if(rows.isEmpty()){
            LinearLayout empty=card();
            empty.setPadding(dp(16),dp(15),dp(16),dp(15));
            addLine(empty,"historial".equals(mode)?"Sin movimientos para mostrar":"Sin solicitudes para mostrar",15,INK,true,5);
            addLine(empty,"Probá otra pestaña o quitá los filtros.",
                12,MUTED,false,0);
            appendCard(container,empty,8);
        }else{String month="";for(JSONObject item:rows){if("historial".equals(mode)){String d=item.optString("date");String group=d.length()>=7?d.substring(0,7):"Sin fecha";if(!group.equals(month)){month=group;String title=group;try{title=java.time.YearMonth.parse(group).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",new java.util.Locale("es","UY")));}catch(Exception ignored){}compactLine(container,title.toUpperCase(new java.util.Locale("es","UY")),12,TEAL_DARK,true,5);}}bookingCard(container,item);}}
        if("solicitudes".equals(mode)){
            String count=rows.size()+" resultado"+(rows.size()==1?"":"s");
            addLine(container,count+" · Actualización cada 20 s",11,MUTED,false,5);
        }
        handler.post(()->{if(!isFinishing())requestVisibleRoutes();});
    }

    private void lists(LinearLayout body, String mode) {
        if("solicitudes".equals(mode)&&requestsPremium()){premiumRequests(body);return;}
        if("viajes".equals(mode)&&tripsPremium()){premiumTrips(body);return;}
        if("solicitudes".equals(mode)){
            addLine(body,"Solicitudes",20,INK,true,7);
            LinearLayout tabs=row();
            tabs.setPadding(dp(3),dp(3),dp(3),dp(3));
            tabs.setBackground(bg(Color.rgb(231,241,239),12,0));
            String[] options={"Nuevas ("+count("requested")+")",
                ("admin".equals(staffRole)?"Con ofertas (":"Mis ofertas (")+
                count("quoted")+")"};
            String[] ids={"nuevas","ofertas"};
            for(int i=0;i<ids.length;i++){
                final String next=ids[i];
                boolean chosen=next.equals(subtab);
                TextView button=text(options[i],12,chosen?Color.WHITE:TEAL_DARK,chosen);
                button.setGravity(Gravity.CENTER);
                button.setSingleLine(true);
                button.setBackground(ripple(chosen?TEAL:Color.TRANSPARENT,0,10));
                button.setClickable(true);
                button.setFocusable(true);
                button.setContentDescription("Mostrar "+options[i]);
                button.setOnClickListener(v->{if(!next.equals(subtab)){subtab=next;dashboard();}});
                LinearLayout.LayoutParams part=new LinearLayout.LayoutParams(0,dp(40),1);
                if(i>0)part.leftMargin=dp(2);
                tabs.addView(button,part);
            }
            body.addView(tabs,new LinearLayout.LayoutParams(-1,dp(46)));
            spacer(body,7);

            LinearLayout toolbar=row();
            TextView order=requestControl("↕  "+
                ("created".equals(requestOrder)?"Recientes":"Fecha del viaje"),v->selectRequestOrder());
            toolbar.addView(order,new LinearLayout.LayoutParams(0,dp(40),1));
            TextView filter=requestControl("⚑  "+("all".equals(requestFilter)?
                "Filtro":"airport".equals(requestFilter)?"Aeropuerto":"Equipaje"),
                v->selectRequestFilter());
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,dp(40),0.84f);
            fp.leftMargin=dp(7);
            toolbar.addView(filter,fp);
            TextView search=requestControl("⌕",v->{
                requestSearchVisible=!requestSearchVisible;
                if(!requestSearchVisible)requestSearch="";
                dashboard();
            });
            search.setTextSize(21);
            search.setContentDescription(requestSearchVisible?"Cerrar búsqueda":"Buscar solicitud");
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(42),dp(40));
            sp.leftMargin=dp(7);
            toolbar.addView(search,sp);
            body.addView(toolbar);
            if(requestSearchVisible){
                EditText input=new EditText(this);
                input.setSingleLine(true);
                input.setTextSize(14);
                input.setTextColor(INK);
                input.setHintTextColor(MUTED);
                input.setHint("Buscar por dirección, pasajero o número");
                input.setBackground(bg(Color.WHITE,11,BORDER));
                input.setPadding(dp(13),dp(9),dp(13),dp(9));
                input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
                input.setText(requestSearch);
                LinearLayout.LayoutParams inputParams=new LinearLayout.LayoutParams(-1,dp(43));
                inputParams.topMargin=dp(8);
                body.addView(input,inputParams);
                // Se actualiza solo la lista, no la Activity ni el teclado.
                // Listener conectado después de crear el contenedor de resultados.
                LinearLayout results=column();
                LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);
                rp.topMargin=dp(10);
                body.addView(results,rp);
                input.addTextChangedListener(new android.text.TextWatcher(){
                    @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                    @Override public void onTextChanged(CharSequence s,int start,int before,int count){
                        requestSearch=s.toString();
                        showBookings(results,mode);
                    }
                    @Override public void afterTextChanged(android.text.Editable s){}
                });
                showBookings(results,mode);
                return;
            }
            spacer(body,8);
        }else if("viajes".equals(mode)){
            if(staffToken!=null&&!staffUserId.isEmpty()){
                if("admin".equals(staffRole)){
                    LinearLayout toggle=row();
                    toggle.addView(button("Mi agenda",personalAgenda,v->{personalAgenda=true;dashboard();}),new LinearLayout.LayoutParams(0,dp(45),1));
                    toggle.addView(button("Todos los viajes",!personalAgenda,v->{personalAgenda=false;dashboard();}),new LinearLayout.LayoutParams(0,dp(45),1));
                    body.addView(toggle);spacer(body,9);
                }
                if(!"admin".equals(staffRole)||personalAgenda){showPersonalAgenda(body);return;}
            }
            addLine(body,"Mis viajes",22,INK,true,4);
            addLine(body,"Aceptados, confirmados y en curso",12,MUTED,false,12);
        }else{
            showHistory(body);return;
        }
        LinearLayout results=column();
        body.addView(results,new LinearLayout.LayoutParams(-1,-2));
        showBookings(results,mode);
    }

    private void premiumTrips(LinearLayout body){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);ensureTripAgendaAccount();body.setClipChildren(false);body.setClipToPadding(false);
        final boolean admin="admin".equals(staffRole);
        if(admin)ui.append(body,ui.segment(new String[]{"Mi agenda","Todos los viajes"},new String[]{"calendar","layers"},personalAgenda?0:1,i->{if(personalAgenda!=(i==0)){personalAgenda=i==0;resetTripAgendaFilters();dashboard();}},null),42,6);
        LinearLayout heading=ui.row();heading.addView(ui.glyph("calendar",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(27),dp(27)));
        LinearLayout title=ui.col();title.setPadding(dp(6),0,0,0);ui.line(title,!admin||personalAgenda?"Mi agenda":"Todos los viajes",20,RequestsPremiumUi.INK,true);
        ui.line(title,"Próximos servicios · hora de Uruguay",11,RequestsPremiumUi.MUTED,false);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        heading.addView(ui.icon("more","Opciones de agenda",()->tripAgendaOptions()),new LinearLayout.LayoutParams(dp(42),dp(42)));ui.append(body,heading,-2,6);
        LinearLayout totals=ui.row();tripAgendaCounts=new TextView[4];
        String[] labels={"Programados","En curso","Por revisar","Por confirmar"},keys={"scheduled","running","review","accepted"};
        String[] glyphs={"calendar","route","clock","check"};
        for(int i=0;i<labels.length;i++){final String key=keys[i];LinearLayout metric=ui.col();metric.setPadding(dp(6),dp(6),dp(6),dp(6));ui.surface(metric,key.equals(tripState),12,1);
            if(!key.equals(tripState)&&i==2)metric.setBackground(ui.gradient(0xfffffdf8,0xffffefd7,12,0xffe8d8bb));
            int ink=key.equals(tripState)?Color.WHITE:i==2?0xff92601b:RequestsPremiumUi.GREEN;
            LinearLayout h=ui.row();h.addView(ui.glyph(glyphs[i],ink),new LinearLayout.LayoutParams(dp(17),dp(17)));TextView value=ui.text("0",18,ink,true);value.setPadding(dp(3),0,0,0);h.addView(value);metric.addView(h);tripAgendaCounts[i]=value;
            TextView label=ui.text(labels[i],10,key.equals(tripState)?Color.WHITE:RequestsPremiumUi.INK,true);label.setMaxLines(2);metric.addView(label);metric.setContentDescription(labels[i]);metric.setFocusable(true);metric.setOnClickListener(v->{tripState=key.equals(tripState)?"all":key;dashboard();});LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=dp(5);totals.addView(metric,p);
        }ui.append(body,totals,-2,6);
        LinearLayout tools=ui.row();String dateLabel="today".equals(tripDate)?"Hoy":"tomorrow".equals(tripDate)?"Mañana":"week".equals(tripDate)?"7 días":"Fecha";
        String stateLabel="scheduled".equals(tripState)?"Programados":"running".equals(tripState)?"En curso":"review".equals(tripState)?"Por revisar":"accepted".equals(tripState)?"Por confirmar":"Estado";
        View[] controls={ui.action("calendar",dateLabel,false,()->tripDateOptions()),ui.action("check",stateLabel,false,()->tripStateOptions()),ui.action("filter",tripUnassigned?"Sin asignar":"Filtro",false,()->tripAgendaOptions())};
        for(View c:controls){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(42),1);if(tools.getChildCount()>0)p.leftMargin=dp(4);tools.addView(c,p);}
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(42),dp(42));sp.leftMargin=dp(4);tools.addView(ui.icon("search",tripSearchVisible?"Cerrar búsqueda":"Buscar viaje",()->{tripSearchVisible=!tripSearchVisible;if(!tripSearchVisible)tripSearch="";dashboard();}),sp);ui.append(body,tools,-2,6);
        if(tripSearchVisible){LinearLayout find=ui.row();ui.surface(find,false,12,0);EditText input=new EditText(this);input.setSingleLine(true);input.setTextSize(13);input.setHint("Ruta, pasajero o número");input.setText(tripSearch);input.setBackgroundColor(Color.TRANSPARENT);input.setPadding(dp(9),0,0,0);find.addView(input,new LinearLayout.LayoutParams(0,dp(44),1));find.addView(ui.icon("cancel","Limpiar búsqueda",()->input.setText("")),new LinearLayout.LayoutParams(dp(42),dp(42)));ui.append(body,find,46,5);input.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence x,int a,int c,int f){}public void onTextChanged(CharSequence x,int a,int b,int c){tripSearch=x.toString();renderTripAgenda();}public void afterTextChanged(android.text.Editable e){}});}
        tripAgendaResults=ui.col();tripAgendaResults.setClipChildren(false);tripAgendaResults.setClipToPadding(false);body.addView(tripAgendaResults);renderTripAgenda();
    }
    private void tripDateOptions(){RequestsPremiumUi ui=new RequestsPremiumUi(this);String[] keys={"all","today","tomorrow","week"};ui.choices("Fecha del traslado","Horario local de Uruguay",new String[]{"Todas las fechas","Hoy","Mañana","Próximos 7 días"},java.util.Arrays.asList(keys).indexOf(tripDate),i->{tripDate=keys[i];dashboard();});}
    private void tripStateOptions(){RequestsPremiumUi ui=new RequestsPremiumUi(this);String[] keys={"all","scheduled","running","review","accepted"};ui.choices("Estado del traslado","Filtrá los servicios visibles",new String[]{"Todos","Programados","En curso","Por revisar","Por confirmar"},java.util.Arrays.asList(keys).indexOf(tripState),i->{tripState=keys[i];dashboard();});}
    private void tripAgendaOptions(){
        RequestsPremiumUi ui=new RequestsPremiumUi(this);LinearLayout body=ui.col();Dialog[] sheet={null};String account=staffUserId;
        requestMenuAction(ui,body,sheet,"sort",tripDescending?"Orden: más recientes primero":"Orden: próximos primero",()->{if(account.equals(staffUserId)){tripDescending=!tripDescending;dashboard();}});
        requestMenuAction(ui,body,sheet,"down","Expandir todo",()->{tripFold.everything(true);renderTripAgenda();});
        requestMenuAction(ui,body,sheet,"up","Contraer todo",()->{tripFold.everything(false);renderTripAgenda();});
        if("admin".equals(staffRole)&&!personalAgenda)requestMenuAction(ui,body,sheet,"person",tripUnassigned?"Mostrar todos los conductores":"Solo viajes sin asignar",()->{if(account.equals(staffUserId)){tripUnassigned=!tripUnassigned;dashboard();}});
        requestMenuAction(ui,body,sheet,"cancel","Restablecer filtros",()->{resetTripAgendaFilters();dashboard();});
        sheet[0]=ui.sheet("Opciones de viajes","Organizá tu agenda sin modificar las reservas.",body);
    }
    private void renderTripAgenda(){
        if(tripAgendaResults==null||!tripsPremium())return;
        routeLabels.clear();routeSpinners.clear();routeCredits.clear();routeCards.clear();routeCardBookings.clear();
        LinearLayout container=tripAgendaResults;container.removeAllViews();RequestsPremiumUi ui=new RequestsPremiumUi(this);long now=System.currentTimeMillis()/1000;
        java.util.List<JSONObject> all=TripAgendaPresentation.scope(bookings,staffUserId,"admin".equals(staffRole),personalAgenda,now),visibleRows=new java.util.ArrayList<>();
        int[] counts=new int[4];for(JSONObject item:all){counts[TripAgendaPresentation.bucket(item,now)]++;if("accepted".equals(item.optString("status")))counts[3]++;if(TripAgendaPresentation.matches(item,tripState,tripDate,tripSearch,tripUnassigned,now))visibleRows.add(item);}
        if(tripAgendaCounts!=null)for(int i=0;i<4;i++)tripAgendaCounts[i].setText(""+counts[i]);
        java.util.LinkedHashMap<String,java.util.List<JSONObject>> groups=new java.util.LinkedHashMap<>();
        for(JSONObject item:TripAgendaPresentation.sorted(visibleRows,now,tripDescending)){String key=TripAgendaPresentation.group(item,now);groups.computeIfAbsent(key,k->new java.util.ArrayList<>()).add(item);}
        if(groups.isEmpty()){LinearLayout empty=ui.col();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(12),dp(13),dp(12),dp(13));ui.surface(empty,false,16,1);empty.addView(ui.art("coast"),new LinearLayout.LayoutParams(dp(160),dp(80)));ui.gap(empty,5);ui.line(empty,all.isEmpty()?"No hay próximos servicios":"Sin viajes para mostrar",16,RequestsPremiumUi.INK,true);TextView msg=ui.text(all.isEmpty()?"Los traslados futuros aparecerán aquí.":"Probá cambiar la fecha, el estado o la búsqueda.",12,RequestsPremiumUi.MUTED,false);msg.setGravity(Gravity.CENTER);empty.addView(msg);
            if(all.isEmpty()){
                final String account=staffUserId;
                int pending=QuoteSchedule.pending(bookings,account,now);
                if(pending>0){
                    msg.setText(pending==1?"Una cotización tuya ya ocupa horario.":pending+" cotizaciones tuyas ya ocupan horario.");
                    ui.gap(empty,7);
                    ui.append(empty,ui.action("tag","Ver ofertas pendientes",false,()->{
                        if(staffToken==null||!account.equals(staffUserId))return;
                        tab="solicitudes";subtab="ofertas";requestFilter="all";requestSearch="";requestSearchVisible=false;
                        dashboard();fetchBookings(false);
                    }),44,0);
                }
            }
            ui.append(container,empty,-2,6);}
        int index=0;for(java.util.Map.Entry<String,java.util.List<JSONObject>> entry:groups.entrySet()){String k=entry.getKey();String label="running".equals(k)?"En curso":"review".equals(k)?"Por revisar":RequestPresentation.relativeDay(k,now)+" · "+RequestPresentation.dayLabel(k);boolean expanded=tripFold.open("day|"+k,index++==0||"running".equals(k)||"review".equals(k));
            ui.append(container,ui.heading(label,entry.getValue().size()+" servicio"+(entry.getValue().size()==1?"":"s"),true,expanded,()->{tripFold.set("day|"+k,!expanded);renderTripAgenda();}),38,5);
            if(expanded)for(JSONObject item:entry.getValue())premiumTripAgendaCard(container,item,now,ui);
        }
        TextView footer=ui.text(visibleRows.size()+" servicios · Actualización cada 20 s",11,RequestsPremiumUi.MUTED,false);footer.setGravity(Gravity.CENTER);ui.append(container,footer,-2,6);handler.post(()->{if(!isFinishing())requestVisibleRoutes();});
    }
    private JSONObject currentAgendaTrip(String id,String account){if(!account.equals(staffUserId)||!tripsPremium())return null;JSONObject current=findTrip(bookings,id);if(current==null||!TripAgendaPresentation.active(current))return null;if(!"admin".equals(staffRole)||personalAgenda){if(!account.equals(current.optString("assignedDriverId")))return null;}return current;}
    private void agendaOpen(String id,String account,boolean maps){JSONObject current=currentAgendaTrip(id,account);if(current==null){message("El traslado ya no está disponible en esta agenda.");return;}if(maps)openMaps(current);else details(current);}
    private void premiumTripAgendaCard(LinearLayout parent,JSONObject item,long now,RequestsPremiumUi ui){
        String id=item.optString("id"),account=staffUserId,status=item.optString("status"),key="trip|"+id;boolean expanded=tripFold.open(key,true),review=ReservationClock.review(item,now);
        LinearLayout tile=ui.col();tile.setPadding(dp(9),dp(7),dp(9),dp(7));ui.surface(tile,false,15,1);LinearLayout head=ui.row();
        head.addView(ui.glyph("calendar",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(24),dp(24)));LinearLayout words=ui.col();words.setPadding(dp(6),0,dp(3),0);ui.line(words,compactDate(item.optString("date"))+" · "+item.optString("time"),15,RequestsPremiumUi.INK,true);ui.line(words,id,10,RequestsPremiumUi.MUTED,false);head.addView(words,new LinearLayout.LayoutParams(0,-2,1));TextView statusChip=ui.chip(agendaStatus(item,now),review?0xff95621e:stateColor(status),review?0xffffefd3:stateTint(status));statusChip.setMaxLines(2);statusChip.setMaxWidth(dp(108));head.addView(statusChip);
        head.addView(ui.icon("more","Opciones del viaje "+id,()->{LinearLayout menu=ui.col();Dialog[] sheet={null};requestMenuAction(ui,menu,sheet,"document","Ver detalle",()->agendaOpen(id,account,false));requestMenuAction(ui,menu,sheet,"route","Abrir ruta",()->agendaOpen(id,account,true));requestMenuAction(ui,menu,sheet,expanded?"up":"down",expanded?"Contraer tarjeta":"Expandir tarjeta",()->{tripFold.set(key,!expanded);renderTripAgenda();});sheet[0]=ui.sheet("Opciones del viaje",id,menu);}),new LinearLayout.LayoutParams(dp(40),dp(42)));tile.addView(head);
        LinearLayout routeRow=ui.row();LinearLayout route=ui.col();premiumRequestPoint(ui,route,"A",prettyAddress(item.optString("origin")),true,expanded);premiumRequestPoint(ui,route,"B",prettyAddress(item.optString("destination")),false,expanded);routeRow.addView(route,new LinearLayout.LayoutParams(0,-2,1));
        if(expanded){String address=(item.optString("origin")+" "+item.optString("destination")).toLowerCase(java.util.Locale.ROOT);routeRow.addView(ui.art(address.contains("aeropuerto")||address.contains("airport")?"airport":"coast"),new LinearLayout.LayoutParams(dp(88),dp(54)));}tile.addView(routeRow);
        if(expanded){
            LinearLayout metrics=ui.row();metrics.addView(ui.glyph("route",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));
            android.widget.ProgressBar spin=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleSmall);spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));metrics.addView(spin,new LinearLayout.LayoutParams(dp(12),dp(12)));
            TextView value=ui.text("Calculando ruta…",11,RequestsPremiumUi.GREEN,true);value.setMaxLines(2);metrics.addView(value,new LinearLayout.LayoutParams(0,-2,1));metrics.addView(ui.glyph("person",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(17),dp(17)));metrics.addView(ui.text(item.optInt("passengers",1)+" pax ",11,RequestsPremiumUi.INK,true));metrics.addView(ui.glyph("bag",RequestsPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));metrics.addView(ui.text(item.optInt("bags",0)+" val.",11,RequestsPremiumUi.INK,true));tile.addView(metrics);
            TextView credit=ui.text("",9,RequestsPremiumUi.MUTED,false);String source="Powered by Geoapify · © OpenStreetMap contributors";android.text.SpannableString license=new android.text.SpannableString(source);license.setSpan(new android.text.style.URLSpan("https://www.geoapify.com/"),source.indexOf("Geoapify"),source.indexOf("Geoapify")+8,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);license.setSpan(new android.text.style.URLSpan("https://www.openstreetmap.org/copyright"),source.indexOf("© OpenStreetMap"),source.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);credit.setText(BuildConfig.VIA_PREVIEW||BuildConfig.VIA_ONLINE_QA?"Ruta de ensayo":license);credit.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());tile.addView(credit);
            if(!id.isEmpty()){routeLabels.put(id,value);routeSpinners.put(id,spin);routeCredits.put(id,credit);routeCards.put(id,tile);routeCardBookings.put(id,item);JSONObject saved=item.optJSONObject("route");if(saved!=null&&saved.optDouble("distanceKm",0)>0&&saved.optInt("durationMinutes",0)>0)routeResults.put(id,saved);showRouteState(id);}else{spin.setVisibility(View.GONE);credit.setVisibility(View.GONE);value.setText("Ruta pendiente");}
            if("admin".equals(staffRole)&&!personalAgenda){String assigned=item.optString("assignedDriverName","");ui.line(tile,assigned.isEmpty()||"null".equals(assigned)?"Sin conductor asignado":"Conductor: "+assigned,11,RequestsPremiumUi.MUTED,true);}
            if(!review&&"confirmed".equals(status)&&account.equals(item.optString("assignedDriverId")))ui.line(tile,"Salida sugerida: "+DriverAgenda.suggested(item,TripReminderNotice.travel(this,account)+TripReminderNotice.margin(this,account)),11,RequestsPremiumUi.GREEN,true);
            LinearLayout actions=ui.row();actions.addView(ui.action("document","Ver detalle",false,()->agendaOpen(id,account,false)),new LinearLayout.LayoutParams(0,dp(43),1));LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(0,dp(43),1);ap.leftMargin=dp(4);actions.addView(ui.action("route","Abrir ruta",false,()->agendaOpen(id,account,true)),ap);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,dp(43),1.2f);bp.leftMargin=dp(4);actions.addView(ui.action("settings",review?"Revisar":"Gestionar",true,()->agendaOpen(id,account,false)),bp);ui.append(tile,actions,-2,4);
        }else{TextView open=ui.text("Expandir viaje  ⌄",11,RequestsPremiumUi.GREEN,true);open.setGravity(Gravity.END);open.setOnClickListener(v->{tripFold.set(key,true);renderTripAgenda();});tile.addView(open);}
        ui.append(parent,tile,-2,6);
    }

    private String historyFilter="all";
    private void showHistory(LinearLayout body){
        if(historyPremium()){premiumHistory(body);return;}
        LinearLayout title=row();title.addView(dashboardIcon("clock",false,32),new LinearLayout.LayoutParams(dp(32),dp(32)));LinearLayout words=column();words.setPadding(dp(7),0,0,0);compactLine(words,"Historial",21,INK,true,0);compactLine(words,"Registro de servicios cerrados",11,MUTED,false,0);title.addView(words,new LinearLayout.LayoutParams(0,-2,1));appendCard(body,title,7);
        int done=0,cancel=0;for(int i=0;i<bookings.length();i++){JSONObject item=bookings.optJSONObject(i);if(item==null)continue;if("completed".equals(item.optString("status")))done++;else if("cancelled".equals(item.optString("status")))cancel++;}
        LinearLayout metrics=row();String[] counts={""+(done+cancel),""+done,""+cancel},labels={"Total","Finalizados","Cancelados"};
        for(int i=0;i<3;i++){LinearLayout tile=column();dashboardSurface(tile,Color.WHITE,i==2?0xfff8e9e3:0xffe1f4ed,6);compactLine(tile,counts[i],20,i==2?0xff99564a:TEAL_DARK,true,0);compactLine(tile,labels[i],10,INK,false,0);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=dp(5);metrics.addView(tile,p);}
        appendCard(body,metrics,6);
        LinearLayout filters=row();String[] keys={"all","completed","cancelled"},names={"Todos","Finalizados","Cancelados"};
        for(int i=0;i<3;i++){final String key=keys[i];TextView filter=requestControl(names[i],v->{historyFilter=key;dashboard();});if(key.equals(historyFilter)){filter.setTextColor(Color.WHITE);filter.setBackground(dashboardGradient(0xff009582,0xff074c61,11,0));}LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(42),1);if(i>0)p.leftMargin=dp(4);filters.addView(filter,p);}
        appendCard(body,filters,7);
        LinearLayout results=column();body.addView(results);showBookings(results,"historial");
    }


    private final RequestPresentation.Fold historyFold=new RequestPresentation.Fold();
    private final java.util.Map<String,java.time.Instant> historyClosures=new java.util.HashMap<>();
    private final java.util.Map<String,Long> historyClosureRetry=new java.util.HashMap<>();
    private final java.util.Map<String,TextView> historyClosureLabels=new java.util.HashMap<>();
    private final java.util.Set<String> historyClosurePending=new java.util.HashSet<>();
    private final java.util.Map<String,java.util.List<Runnable>> historyClosureWaiters=new java.util.HashMap<>();
    private String historyAccount="",historyRequestToken;
    private long historyGeneration=-1;
    private ScrollView historyScroll;
    private void ensureHistoryAccount(){
        String account=staffToken==null?"":staffUserId;
        if(!account.equals(historyAccount)||historyGeneration!=sessionGeneration){
            historyAccount=account;historyGeneration=sessionGeneration;historyFilter="all";historyFold.clear();
            historyClosures.clear();historyClosureRetry.clear();historyClosureLabels.clear();historyClosurePending.clear();historyClosureWaiters.clear();historyScroll=null;
        }
        if(!java.util.Objects.equals(historyRequestToken,staffToken)){historyRequestToken=staffToken;historyClosurePending.clear();historyClosureWaiters.clear();}
    }
    private java.time.Instant historyClosure(JSONObject r){
        java.time.Instant at=HistoryPresentation.closure(r);return at!=null?at:historyClosures.get(HistoryPresentation.identity(r));
    }
    private JSONObject currentHistory(String id,String account,long generation){
        if(staffToken==null||!account.equals(staffUserId)||generation!=sessionGeneration)return null;
        JSONObject r=findTrip(bookings,id);return HistoryPresentation.closed(r)?r:null;
    }
    private void premiumHistory(LinearLayout body){
        ensureHistoryAccount();HistoryPremiumUi h=new HistoryPremiumUi(this);
        body.setClipChildren(false);body.setClipToPadding(false);
        int done=0,cancelled=0;for(JSONObject r:HistoryPresentation.rows(bookings,"all")){if("completed".equals(r.optString("status")))done++;else cancelled++;}
        h.ui.append(body,h.heading(),-2,7);h.ui.append(body,h.counters(done,cancelled),-2,7);
        h.ui.append(body,h.filters(historyFilter,key->{if(!historyFilter.equals(key)){historyFilter=key;historyScroll=null;dashboard();}}),44,7);
        LinearLayout results=column();results.setClipChildren(false);results.setClipToPadding(false);body.addView(results);
        showBookings(results,"historial");
    }
    private void renderPremiumHistory(LinearLayout parent){
        HistoryPremiumUi h=new HistoryPremiumUi(this);historyClosureLabels.clear();
        java.util.Map<String,java.util.List<JSONObject>> groups=new java.util.LinkedHashMap<>();
        for(JSONObject r:HistoryPresentation.rows(bookings,historyFilter))groups.computeIfAbsent(HistoryPresentation.month(r),x->new java.util.ArrayList<>()).add(r);
        if(groups.isEmpty()){
            LinearLayout empty=h.ui.col();empty.setPadding(dp(13),dp(12),dp(13),dp(12));h.ui.surface(empty,false,14,1);
            h.ui.line(empty,"Sin movimientos para mostrar",15,RequestsPremiumUi.INK,true);h.ui.line(empty,"Elegí otro filtro para consultar los servicios cerrados.",12,RequestsPremiumUi.MUTED,false);h.ui.append(parent,empty,-2,6);return;
        }
        String account=staffUserId;long generation=sessionGeneration;
        for(java.util.Map.Entry<String,java.util.List<JSONObject>> g:groups.entrySet()){
            String key="history:"+g.getKey();boolean expanded=historyFold.open(key,true);
            h.ui.append(parent,h.month(HistoryPresentation.monthTitle(g.getKey()),String.valueOf(g.getValue().size()),expanded,()->{historyFold.set(key,!expanded);showBookings(parent,"historial");}),34,6);
            if(!expanded)continue;
            for(JSONObject r:g.getValue()){
                String id=r.optString("id");
                HistoryPremiumUi.Card c=h.card(r,compactDate(r.optString("date"))+" · "+r.optString("time"),prettyAddress(r.optString("origin")),prettyAddress(r.optString("destination")),historyClosure(r),
                    ()->{JSONObject item=currentHistory(id,account,generation);if(item==null){message("El traslado ya no está disponible.");return;}details(item);},
                    ()->{JSONObject item=currentHistory(id,account,generation);if(item==null){message("El traslado ya no está disponible.");return;}openHistorySummary(item,account,generation);});
                if(!id.isEmpty()){
                    routeLabels.put(id,c.route);routeSpinners.put(id,c.spinner);routeCredits.put(id,c.credit);routeCards.put(id,c.view);routeCardBookings.put(id,r);
                    JSONObject saved=r.optJSONObject("route");if(saved!=null&&saved.optDouble("distanceKm",0)>0&&saved.optInt("durationMinutes",0)>0)routeResults.put(id,saved);
                    historyClosureLabels.put(id,c.closure);showRouteState(id);
                    if(historyClosure(r)==null&&historyClosureRetry.containsKey(HistoryPresentation.identity(r)))h.closure(c.closure,r,null,"Sin registro");
                }else{c.spinner.setVisibility(View.GONE);c.credit.setVisibility(View.GONE);c.route.setText("Ruta no disponible");}
                h.ui.append(parent,c.view,-2,7);
            }
        }
    }
    private void openHistorySummary(JSONObject item,String account,long generation){
        HistoryPremiumUi h=new HistoryPremiumUi(this);String id=item.optString("id");
        HistoryPremiumUi.DialogSummary summary=h.summary(item,compactDate(item.optString("date"))+" · "+item.optString("time"),prettyAddress(item.optString("origin")),prettyAddress(item.optString("destination")),historyClosure(item),()->{
            JSONObject current=currentHistory(id,account,generation);if(current==null){message("El traslado ya no está disponible.");return;}
            openMaps(current);
        });
        if(historyClosure(item)==null)loadHistoryClosure(item,true,()->{
            JSONObject current=currentHistory(id,account,generation);if(!summary.dialog.isShowing()||current==null||!HistoryPresentation.identity(item).equals(HistoryPresentation.identity(current)))return;
            java.time.Instant at=historyClosure(current);h.closure(summary.time,item,at,at==null?"Sin registro":null);
            summary.note.setText("Finalización anterior al horario previsto.");summary.note.setVisibility(HistoryPresentation.early(item,at)?View.VISIBLE:View.GONE);
        });
    }
    private void loadHistoryClosure(JSONObject item,boolean manual,Runnable after){
        ensureHistoryAccount();
        if(!historyPremium()||historyClosure(item)!=null){if(after!=null)after.run();return;}
        String id=item.optString("id"),key=HistoryPresentation.identity(item),account=staffUserId;long generation=sessionGeneration;
        boolean founder="admin".equals(staffRole)&&canManageRoles;
        if(id.isEmpty()||(!founder&&!account.equals(item.optString("assignedDriverId")))){if(after!=null)after.run();return;}
        if(historyClosurePending.contains(key)){if(after!=null)historyClosureWaiters.computeIfAbsent(key,k->new java.util.ArrayList<>()).add(after);return;}
        if(!manual&&(!historyClosurePending.isEmpty()||historyClosureRetry.getOrDefault(key,0L)>android.os.SystemClock.elapsedRealtime()))return;
        historyClosurePending.add(key);if(after!=null)historyClosureWaiters.computeIfAbsent(key,k->new java.util.ArrayList<>()).add(after);
        String endpoint=(founder?"/api/admin/reservation-center/":"/api/staff/reservation-timeline/")+Uri.encode(id);
        api("GET",endpoint,null,(code,body,error)->{
            if(generation!=sessionGeneration||!account.equals(staffUserId))return;
            historyClosurePending.remove(key);JSONObject current=currentHistory(id,account,generation);
            if(current!=null&&key.equals(HistoryPresentation.identity(current))){
                java.time.Instant at=null;
                if(code==200)try{at=HistoryPresentation.fromEvents(current,new JSONObject(body).optJSONArray("events"));}catch(Exception ignored){}
                if(at!=null){historyClosures.put(key,at);historyClosureRetry.remove(key);}else historyClosureRetry.put(key,android.os.SystemClock.elapsedRealtime()+120000L);
                TextView label=historyClosureLabels.get(id);if(historyPremium()&&label!=null&&label.isAttachedToWindow())new HistoryPremiumUi(this).closure(label,current,at,"Sin registro");
            }
            java.util.List<Runnable> waiters=historyClosureWaiters.remove(key);if(waiters!=null)for(Runnable waiter:waiters)waiter.run();
            if(historyPremium())handler.postDelayed(()->{if(!isFinishing()&&historyPremium())requestVisibleRoutes();},250);
        });
    }

    private String agendaStatus(JSONObject item,long now){
        String label=ReservationClock.reviewLabel(item,now);
        return label.isEmpty()?("accepted".equals(item.optString("status"))?"Pendiente de confirmar":statusName(item.optString("status"))):label;
    }
    private LinearLayout agendaRow(JSONObject item,long now,boolean review){
        LinearLayout entry=row();dashboardSurface(entry,Color.WHITE,review?0xfffff3e2:0xffedf7f6,8);
        LinearLayout date=column();date.setGravity(Gravity.CENTER);date.setPadding(dp(5),dp(5),dp(5),dp(5));date.setBackground(dashboardGradient(0xfff4fcfc,review?0xfff8e5cc:0xffd9eeee,10,0xffc8dfdf));
        String raw=item.optString("date");compactLine(date,raw.length()==10?raw.substring(8):"—",21,0xff154d61,true,0);compactLine(date,compactDate(raw),10,0xff285a73,false,2);compactLine(date,item.optString("time","—"),12,0xff285a73,true,0);entry.addView(date,new LinearLayout.LayoutParams(dp(56),-2));
        LinearLayout words=column();words.setPadding(dp(9),0,dp(4),0);
        compactRouteRow(words,"A",item.optString("origin"),true);spacer(words,3);compactRouteRow(words,"B",item.optString("destination"),false);
        TextView tag=text(agendaStatus(item,now),11,review||"accepted".equals(item.optString("status"))?0xff915e20:TEAL_DARK,true);tag.setPadding(dp(6),dp(3),dp(6),dp(3));tag.setBackground(bg(review||"accepted".equals(item.optString("status"))?0xffffefd3:0xffd9f3e7,9,0));words.addView(tag,new LinearLayout.LayoutParams(-2,-2));
        entry.addView(words,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=text("›",21,TEAL_DARK,true);entry.addView(arrow,new LinearLayout.LayoutParams(dp(16),-2));entry.setFocusable(true);entry.setOnClickListener(v->details(item));return entry;
    }
    private void showPersonalAgenda(LinearLayout body){
        LinearLayout title=row();title.addView(dashboardIcon("calendar",false,32),new LinearLayout.LayoutParams(dp(32),dp(32)));LinearLayout titleWords=column();titleWords.setPadding(dp(7),0,0,0);compactLine(titleWords,"Mi agenda",21,INK,true,0);compactLine(titleWords,"Próximos servicios · hora de Uruguay",11,MUTED,false,0);title.addView(titleWords,new LinearLayout.LayoutParams(0,-2,1));appendCard(body,title,5);
        long now=System.currentTimeMillis()/1000;
        java.util.List<JSONObject> rows=DriverAgenda.rows(bookings,staffUserId,now),active=new java.util.ArrayList<>(),review=new java.util.ArrayList<>();
        int running=0;
        for(JSONObject item:rows){if(ReservationClock.review(item,now))review.add(item);else{active.add(item);if(DriverAgenda.rank(item,now)==0)running++;}}
        LinearLayout totals=row();String[] labels={"Programados","En curso","Por revisar"},numbers={""+(active.size()-running),""+running,""+review.size()};
        for(int i=0;i<3;i++){LinearLayout metric=column();dashboardSurface(metric,Color.WHITE,i==2?0xffffefd9:0xffdff1ed,5);compactLine(metric,numbers[i],19,i==2?0xff996520:TEAL_DARK,true,0);compactLine(metric,labels[i],10,INK,false,0);LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(0,-2,1);if(i>0)m.leftMargin=dp(5);totals.addView(metric,m);}
        appendCard(body,totals,7);
        if(!active.isEmpty()){
            JSONObject next=active.get(0);int rank=DriverAgenda.rank(next,now);
            LinearLayout hero=column();hero.setPadding(dp(11),dp(9),dp(11),dp(9));hero.setBackground(dashboardGradient(0xff008579,0xff06354b,16,0xff62cec1));hero.setElevation(dp(2));
            LinearLayout top=row();TextView head=text(rank==0?"TRASLADO EN CURSO":"PRÓXIMO TRASLADO",11,0xffd1f6ec,true);top.addView(head,new LinearLayout.LayoutParams(0,-2,1));TextView chip=text(agendaStatus(next,now),11,"accepted".equals(next.optString("status"))?0xff633d09:0xff075546,true);chip.setPadding(dp(6),dp(4),dp(6),dp(4));chip.setBackground(bg("accepted".equals(next.optString("status"))?0xffffd98a:0xffc9f6df,10,0));top.addView(chip);hero.addView(top);
            LinearLayout metrics=row();LinearLayout primary=column();compactLine(primary,next.optString("time","—"),28,Color.WHITE,true,0);compactLine(primary,compactDate(next.optString("date")),12,0xffdceef3,false,0);metrics.addView(primary,new LinearLayout.LayoutParams(0,-2,1));
            if(rank==2&&"confirmed".equals(next.optString("status"))){LinearLayout departure=column();compactLine(departure,"Salida sugerida",11,0xffdceef3,false,0);compactLine(departure,DriverAgenda.suggested(next,TripReminderNotice.travel(this,staffUserId)+TripReminderNotice.margin(this,staffUserId)),15,Color.WHITE,true,0);metrics.addView(departure,new LinearLayout.LayoutParams(0,-2,1));}
            hero.addView(metrics);spacer(hero,4);TextView routeLine=text(prettyAddress(next.optString("origin"))+" → "+prettyAddress(next.optString("destination")),13,Color.WHITE,true);routeLine.setMaxLines(3);routeLine.setEllipsize(android.text.TextUtils.TruncateAt.END);hero.addView(routeLine);spacer(hero,4);
            JSONObject route=routeResults.get(next.optString("id"));if(route==null)route=next.optJSONObject("route");
            compactLine(hero,(route==null?"":routeMetrics(route)+" · ")+next.optInt("passengers",1)+" pax · "+next.optInt("bags",0)+" val.",11,0xffdcf4f0,false,5);
            hero.addView(settingsAction("route","Ver detalle",0xffdbeeea,TEAL_DARK,()->details(next)),new LinearLayout.LayoutParams(-1,-2));
            appendCard(body,hero,8);
            if(active.size()>1){compactLine(body,"Próximos traslados · "+(active.size()-1),15,INK,true,5);for(int i=1;i<active.size();i++)appendCard(body,agendaRow(active.get(i),now,false),5);}
        }else{LinearLayout empty=card();dashboardSurface(empty,Color.WHITE,0xffe6f4ef,10);compactLine(empty,"No hay próximos servicios",15,INK,true,2);compactLine(empty,"Los traslados futuros aparecerán aquí.",12,MUTED,false,0);appendCard(body,empty,7);}
        if(!review.isEmpty()){
            LinearLayout incident=card();dashboardSurface(incident,Color.WHITE,0xfffff3df,8);dashboardHeading(incident,"clock","Reservas por revisar · "+review.size(),"Fuera de plazo o con horario inválido");
            LinearLayout items=column();items.setVisibility(View.GONE);
            TextView expand=actionText("Ver incidencias  ›",0xff8d5c20,v->{items.setVisibility(items.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);});incident.addView(expand,new LinearLayout.LayoutParams(-1,dp(44)));
            for(JSONObject item:review)appendCard(items,agendaRow(item,now,true),5);incident.addView(items);appendCard(body,incident,6);
        }
    }

    // Los kilómetros permanecen vinculados a la reserva y se solicitan una sola vez
    // por sesión. No repetimos llamadas de rutas con el refresco de 30 segundos.
    private final java.util.Map<String,JSONObject> routeResults=new java.util.HashMap<>();
    private final java.util.Set<String> routeStarted=new java.util.HashSet<>();
    private final java.util.Map<String,String> routeFailures=new java.util.HashMap<>();
    private final java.util.Map<String,TextView> routeLabels=new java.util.HashMap<>();
    private final java.util.Map<String,View> routeCards=new java.util.HashMap<>();
    private final java.util.Map<String,JSONObject> routeCardBookings=new java.util.HashMap<>();
    private final java.util.Map<String,android.widget.ProgressBar> routeSpinners=new java.util.HashMap<>();
    private final java.util.Map<String,TextView> routeCredits=new java.util.HashMap<>();
    private boolean routeProviderMissing=false;
    private long routeLastFailureAt=0;

    private String prettyAddress(String raw) {
        if(raw==null)return "";
        String value=raw.trim().replaceAll("\\s+"," ");
        value=value.replaceAll("(?i),\\s*Montevideo\\s*,\\s*Montevideo\\s*$",", Montevideo");
        String[] parts=value.split(",\\s*",-1);
        java.util.Locale es=new java.util.Locale("es","UY");
        for(int p=0;p<parts.length;p++){
            String segment=parts[p].trim();
            String onlyLetters=segment.replaceAll("[^\\p{L}]","");
            if(onlyLetters.length()<4 || !onlyLetters.equals(onlyLetters.toUpperCase(es)))continue;
            String low=segment.toLowerCase(es);
            StringBuilder pretty=new StringBuilder();
            boolean wordStart=true;
            for(int i=0;i<low.length();i++){
                char c=low.charAt(i);
                if(Character.isLetter(c)&&wordStart){pretty.append(Character.toUpperCase(c));wordStart=false;}
                else {pretty.append(c);if(!Character.isLetterOrDigit(c))wordStart=true;}
            }
            parts[p]=pretty.toString();
        }
        return android.text.TextUtils.join(", ",parts);
    }

    private String compactDate(String raw) {
        try {return java.time.LocalDate.parse(raw).format(
            java.time.format.DateTimeFormatter.ofPattern("d MMM",new java.util.Locale("es","UY")));}
        catch(Exception ignored){return raw;}
    }

    private String routeMetrics(JSONObject route) {
        if(route==null)return "Ruta pendiente";
        double distance=route.optDouble("distanceKm",Double.NaN);
        int minutes=route.optInt("durationMinutes",-1);
        if(!Double.isFinite(distance)||distance<=0||minutes<=0)return "Ruta pendiente";
        String duration=minutes>=60?
            (minutes/60)+" h "+(minutes%60)+" min":minutes+" min";
        return String.format(new java.util.Locale("es","UY"),"%.1f km · %s",
            distance,duration);
    }

    private void showRouteState(String id) {
        TextView label=routeLabels.get(id);
        android.widget.ProgressBar spinner=routeSpinners.get(id);
        if(label==null)return;
        JSONObject route=routeResults.get(id);
        boolean pending=routeStarted.contains(id) && route==null && !routeFailures.containsKey(id);
        if(spinner!=null)spinner.setVisibility(pending?View.VISIBLE:View.GONE);
        TextView credits=routeCredits.get(id);
        if(credits!=null)credits.setVisibility(route!=null?View.VISIBLE:View.GONE);
        if(route!=null){
            label.setText(routeMetrics(route));
            label.setTextColor(TEAL_DARK);
        }else if(routeProviderMissing||"provider_missing".equals(routeFailures.get(id))){
            label.setText("Ruta pendiente de activar");
            label.setTextColor(MUTED);
        }else if(routeFailures.containsKey(id)){
            label.setText("Ruta no disponible");
            label.setTextColor(MUTED);
        }else {
            label.setText("Calculando ruta…");
            label.setTextColor(MUTED);
        }
    }

    private void requestVisibleRoutes() {
        if(!"solicitudes".equals(tab)&&!"viajes".equals(tab)&&!"historial".equals(tab))
            return;
        if(routeLastFailureAt>0 &&
            android.os.SystemClock.elapsedRealtime()-routeLastFailureAt>120000L){
            routeFailures.clear();
            routeProviderMissing=false;
            routeLastFailureAt=0;
        }
        for(java.util.Map.Entry<String,View> entry:routeCards.entrySet()){
            android.graphics.Rect visibleRect=new android.graphics.Rect();
            View card=entry.getValue();
            if(card.getGlobalVisibleRect(visibleRect)&&visibleRect.height()>dp(20)){
                JSONObject booking=routeCardBookings.get(entry.getKey());
                if(booking!=null){requestRouteAutomatically(booking);if(historyPremium()&&HistoryPresentation.closed(booking))loadHistoryClosure(booking,false,null);}
            }
        }
    }

    private void requestRouteAutomatically(JSONObject booking) {
        String id=booking.optString("id","");
        if(id.isEmpty()||routeResults.containsKey(id)||routeStarted.contains(id))return;
        if(routeProviderMissing) {
            routeFailures.put(id,"provider_missing");
            showRouteState(id);
            return;
        }
        if(routeFailures.containsKey(id)){showRouteState(id);return;}
        routeStarted.add(id);
        showRouteState(id);
        apiBackground("GET","/api/operator/requests/"+Uri.encode(id)+"/route",null,(status,body,error)->{
            routeStarted.remove(id);
            if(status==200){
                try {
                    JSONObject route=new JSONObject(body);
                    if(route.optDouble("distanceKm",0)>0 && route.optInt("durationMinutes",0)>0){
                        routeResults.put(id,route);
                        routeFailures.remove(id);
                        routeLastFailureAt=0;
                        showRouteState(id);
                        return;
                    }
                }catch(Exception ignored){}
            }
            if(status==503){
                try{
                    JSONObject payload=new JSONObject(body);
                    if("route_provider_missing".equals(payload.optString("reason"))){
                        routeProviderMissing=true;
                        routeFailures.put(id,"provider_missing");
                        for(String other:routeLabels.keySet())showRouteState(other);
                    }else routeFailures.put(id,"unavailable");
                }catch(Exception ignored){routeFailures.put(id,"unavailable");}
            }else routeFailures.put(id,"unavailable");
            routeLastFailureAt=android.os.SystemClock.elapsedRealtime();
            showRouteState(id);
        });
    }

    private void compactRouteRow(LinearLayout parent,String pinText,String address,
            boolean origin){
        LinearLayout routeRow=row();
        TextView pin=text(pinText,10,origin?Color.WHITE:TEAL_DARK,true);
        pin.setGravity(Gravity.CENTER);
        pin.setBackground(bg(origin?TEAL:SOFT,8,origin?0:BORDER));
        pin.setContentDescription(origin?"Origen":"Destino");
        LinearLayout.LayoutParams pinParams=new LinearLayout.LayoutParams(dp(22),dp(22));
        routeRow.addView(pin,pinParams);
        TextView value=text(prettyAddress(address),13,INK,true);
        value.setMaxLines(2);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams valueParams=new LinearLayout.LayoutParams(0,-2,1);
        valueParams.leftMargin=dp(9);
        routeRow.addView(value,valueParams);
        parent.addView(routeRow,new LinearLayout.LayoutParams(-1,-2));
    }

    private void bookingCard(LinearLayout parent,JSONObject item){
        final String status=item.optString("status","");
        final String id=item.optString("id","");
        LinearLayout tile=column();
        dashboardSurface(tile,Color.WHITE,0xfff2f8f7,8);
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(v->details(item));
        tile.setContentDescription(statusName(status)+" · "+
            compactDate(item.optString("date",""))+" "+item.optString("time","")+
            " · "+prettyAddress(item.optString("origin"))+" a "+
            prettyAddress(item.optString("destination"))+". Abrir detalle.");

        LinearLayout head=row();
        TextView date=text(compactDate(item.optString("date",""))+
            " · "+item.optString("time",""),14,INK,true);
        date.setSingleLine(true);
        date.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(date,new LinearLayout.LayoutParams(0,-2,1));
        String displayStatus=agendaStatus(item,System.currentTimeMillis()/1000);
        TextView statusChip=text(displayStatus,10,"cancelled".equals(status)?0xff9b5046:ReservationClock.review(item,System.currentTimeMillis()/1000)?0xff95621e:stateColor(status),true);
        statusChip.setGravity(Gravity.CENTER);
        statusChip.setPadding(dp(8),dp(5),dp(8),dp(5));
        statusChip.setBackground(bg(ReservationClock.review(item,System.currentTimeMillis()/1000)?0xffffefd3:stateTint(status),10,0));
        LinearLayout.LayoutParams chipParams=new LinearLayout.LayoutParams(-2,-2);
        chipParams.leftMargin=dp(7);
        head.addView(statusChip,chipParams);
        tile.addView(head);

        LinearLayout second=row();
        TextView reference=text(id,11,MUTED,false);
        reference.setSingleLine(true);
        reference.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        second.addView(reference,new LinearLayout.LayoutParams(0,-2,1));
        if("quoted".equals(status)&&item.optInt("price",0)>0){
            TextView amount=text("$ "+String.format(new java.util.Locale("es","UY"),
                "%,d",item.optInt("price"))+" UYU",12,TEAL_DARK,true);
            second.addView(amount);
        }
        LinearLayout.LayoutParams secondParams=new LinearLayout.LayoutParams(-1,-2);
        secondParams.topMargin=dp(3);
        tile.addView(second,secondParams);
        spacer(tile,7);

        compactRouteRow(tile,"A",item.optString("origin",""),true);
        spacer(tile,4);
        compactRouteRow(tile,"B",item.optString("destination",""),false);
        spacer(tile,8);

        LinearLayout metrics=row();
        LinearLayout distanceGroup=row();
        android.widget.ProgressBar spinner=new android.widget.ProgressBar(this,null,
            android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(TEAL));
        LinearLayout.LayoutParams spinParams=new LinearLayout.LayoutParams(dp(13),dp(13));
        spinParams.rightMargin=dp(5);
        distanceGroup.addView(spinner,spinParams);
        TextView routeValue=text("Calculando ruta…",12,MUTED,true);
        routeValue.setSingleLine(true);
        routeValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
        distanceGroup.addView(routeValue,new LinearLayout.LayoutParams(0,-2,1));
        metrics.addView(distanceGroup,new LinearLayout.LayoutParams(0,-2,1));
        int pax=item.optInt("passengers",1),bags=item.optInt("bags",0);
        TextView capacity=text(pax+" pax · "+bags+" val.",11,MUTED,false);
        capacity.setSingleLine(true);
        capacity.setContentDescription(pax+" pasajero"+(pax==1?"":"s")+
            ", "+bags+" valija"+(bags==1?"":"s"));
        LinearLayout.LayoutParams capParams=new LinearLayout.LayoutParams(-2,-2);
        capParams.leftMargin=dp(6);
        metrics.addView(capacity,capParams);
        tile.addView(metrics);

        // Atribución visible al disponerse de métricas del proveedor, con enlaces.
        TextView attribution=text("",10,MUTED,false);
        String source="Powered by Geoapify · © OpenStreetMap contributors";
        android.text.SpannableString license=new android.text.SpannableString(source);
        int geo=source.indexOf("Geoapify"), osm=source.indexOf("© OpenStreetMap");
        license.setSpan(new android.text.style.URLSpan("https://www.geoapify.com/"),
            geo,geo+"Geoapify".length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        license.setSpan(new android.text.style.URLSpan("https://www.openstreetmap.org/copyright"),
            osm,source.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if(BuildConfig.VIA_ONLINE_QA){
            attribution.setText("Ruta de ensayo · distancias sintéticas");
        }else if(BuildConfig.VIA_PREVIEW){
            attribution.setText("Ruta ilustrativa · sin servicios externos");
        }else{
            attribution.setText(license);
            attribution.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
        LinearLayout.LayoutParams attribParams=new LinearLayout.LayoutParams(-1,-2);
        attribParams.topMargin=dp(3);
        tile.addView(attribution,attribParams);

        if(!id.isEmpty()){
            routeLabels.put(id,routeValue);
            routeSpinners.put(id,spinner);
            routeCredits.put(id,attribution);
            routeCards.put(id,tile);
            routeCardBookings.put(id,item);
            JSONObject saved=item.optJSONObject("route");
            if(saved!=null&&saved.optDouble("distanceKm",0)>0&&
                saved.optInt("durationMinutes",0)>0)routeResults.put(id,saved);
            showRouteState(id);
        }else {
            spinner.setVisibility(View.GONE);
            attribution.setVisibility(View.GONE);
            routeValue.setText("Ruta pendiente");
        }
        // En todas las tarjetas se puede tocar cualquier zona para abrir el detalle.
        // En las cotizadas no duplicamos esa acción en una fila de 42 dp.
        if("requested".equals(status)&&item.optBoolean("canQuote",
            BuildConfig.VIA_PREVIEW||"admin".equals(staffRole))){
            spacer(tile,9);
            View separator=new View(this);
            separator.setBackgroundColor(BORDER);
            tile.addView(separator,new LinearLayout.LayoutParams(-1,dp(1)));
            spacer(tile,5);
            LinearLayout actions=row();
            TextView see=actionText("Ver detalle  ›",TEAL_DARK,v->details(item));
            see.setTextSize(12);
            see.setMinHeight(dp(42));
            see.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            see.setPadding(dp(1),0,0,0);
            actions.addView(see,new LinearLayout.LayoutParams(0,dp(42),1));
            Button quoteButton=button("Sugerir precio",true,v->quote(item));
            quoteButton.setTextSize(12);
            quoteButton.setMinHeight(0);
            quoteButton.setMinimumHeight(0);
            quoteButton.setPadding(dp(9),0,dp(9),0);
            LinearLayout.LayoutParams quoteParams=
                new LinearLayout.LayoutParams(dp(130),dp(42));
            quoteParams.leftMargin=dp(6);
            actions.addView(quoteButton,quoteParams);
            tile.addView(actions);
        }
        appendCard(parent,tile,7);
    }

    static String statusName(String state) {
        switch (state) {
            case "requested": return "Nueva";
            case "quoted": return "Oferta enviada";
            case "accepted": return "Aceptada";
            case "confirmed": return "Confirmada";
            case "en_route": return "En camino";
            case "arrived": return "En origen";
            case "in_progress": return "En viaje";
            case "completed": return "Finalizada";
            case "cancelled": return "Cancelada";
            default: return state;
        }
    }

    private int stateColor(String state) {
        switch(state){
            case "requested": return 0xff096b60;
            case "quoted": return 0xff865411;
            case "accepted": case "en_route": case "arrived": case "in_progress": return 0xff225c9a;
            case "confirmed": return 0xff12643d;
            case "cancelled": return 0xffa12b42;
            default: return 0xff46596b;
        }
    }
    private int stateTint(String state){
        switch(state){
            case "requested": return 0xffe1f7ef;
            case "quoted": return 0xfffff2dc;
            case "confirmed": return 0xffe1f4e6;
            case "accepted": case "en_route": case "arrived": case "in_progress": return 0xffe7f0fa;
            case "cancelled": return 0xffffe8ed;
            default: return 0xffe9eff4;
        }
    }
    private String stateSymbol(String state){
        switch(state){
            case "cancelled": return "×";
            case "confirmed": case "completed": case "accepted": return "✓";
            case "quoted": return "◷";
            case "en_route": case "arrived": case "in_progress": return "→";
            default: return "•";
        }
    }
    private LinearLayout tripStatusChip(String state,String label){
        LinearLayout chip=row();chip.setGravity(Gravity.CENTER_VERTICAL);chip.setPadding(dp(5),dp(3),dp(7),dp(3));chip.setBackground(bg(stateTint(state),16,0));
        TextView icon=text(stateSymbol(state),12,Color.WHITE,true);icon.setGravity(Gravity.CENTER);icon.setIncludeFontPadding(false);icon.setBackground(bg(stateColor(state),12,0));icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.addView(icon,new LinearLayout.LayoutParams(dp(15),dp(15)));
        TextView name=text(label,11,stateColor(state),true);name.setIncludeFontPadding(false);name.setPadding(dp(4),0,0,0);chip.addView(name);return chip;
    }

    // V26: pantalla de consulta a tamaño completo; no un AlertDialog largo.
    private Dialog premiumPage(String eyebrow, String title, String subtitle, String state,
            LinearLayout[] sections) {
        boolean dark="Detalle del traslado".equals(title)&&OperationalCenter.nightMode(this);
        Dialog dialog=new Dialog(this,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page=column();
        page.setBackgroundColor(dark?0xff10252d:LIGHT);
        LinearLayout header=row();
        boolean refined="Detalle del traslado".equals(title)||BuildConfig.VIA_PRODUCTION&&("Equipo y conductores".equals(title)||"Cotizar traslado".equals(title)||"Centro de reservas".equals(title)||"Configuración operativa".equals(title)||"Ficha del integrante".equals(title)||"Horario de alertas".equals(title));
        if(refined){
            LinearLayout brand=row();brand.setGravity(Gravity.CENTER);brand.setPadding(dp(8),dp(3),dp(8),dp(2));
            brand.setBackground(dashboardBackdrop(dark?0xff19313b:0xfffcfefe,dark?0xff274850:0xffdbeef1,0,0));
            android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);
            brand.addView(logo,new LinearLayout.LayoutParams(dp(26),dp(26)));
            TextView brandName=text("Vía Traslados",14,dark?0xffa1dfd1:TEAL_DARK,true);brandName.setPadding(dp(6),0,0,0);brand.addView(brandName);
            page.addView(brand,new LinearLayout.LayoutParams(-1,-2));
            View gold=new View(this);gold.setBackgroundColor(0xffdcc38a);page.addView(gold,new LinearLayout.LayoutParams(-1,dp(1)));
            header.setBackground(dashboardBackdrop(dark?0xff19313b:0xfff7fcfd,dark?0xff274850:0xffd8edf1,0,0));
        }else header.setBackgroundColor(dark?0xff19313b:Color.WHITE);
        header.setPadding(dp(10),dp(5),dp(12),dp(5));
        TextView back=actionText("‹",dark?0xffa1dfd1:TEAL_DARK,v->dialog.dismiss());
        back.setTextSize(28);
        back.setContentDescription("Volver al panel");
        header.addView(back,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout heading=column();
        addLine(heading,title,19,dark?0xffeef7f5:INK,true,2);
        addLine(heading,subtitle,11,dark?0xffb3c8cf:MUTED,false,0);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        if(state!=null&&!state.isEmpty()){
            TextView flag=text(state,11,dark?0xffa1dfd1:TEAL_DARK,true);
            flag.setGravity(Gravity.CENTER);
            flag.setPadding(dp(9),dp(7),dp(9),dp(7));
            flag.setBackground(bg(dark?0xff294b4b:SOFT,12,0));
            header.addView(flag);
        }
        page.addView(header,new LinearLayout.LayoutParams(-1,-2));
        View separator=new View(this);
        separator.setBackgroundColor(dark?0xff35515a:BORDER);
        page.addView(separator,new LinearLayout.LayoutParams(-1,dp(1)));

        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        LinearLayout body=column();
        body.setPadding(dp(12),dp(10),dp(12),dp(12));
        if(eyebrow!=null&&!eyebrow.isEmpty()){
            TextView over=text(eyebrow,10,TEAL_DARK,true);
            over.setLetterSpacing(0.13f);
            body.addView(over);
            spacer(body,10);
        }
        scroll.addView(body);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=column();
        footer.setBackgroundColor(dark?0xff19313b:Color.WHITE);
        footer.setPadding(dp(14),dp(8),dp(14),dp(10));
        sections[0]=body;
        sections[1]=footer;
        page.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(page);
        dialog.show();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawableResource(dark?android.R.color.transparent:android.R.color.white);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT);
        }
        return dialog;
    }

    private boolean tripCompact(){android.content.res.Configuration c=getResources().getConfiguration();return c.screenWidthDp<360||c.screenHeightDp<700;}
    private int tripGap(int normal){return tripCompact()?Math.max(2,normal-3):normal;}
    // Dedicated native trip detail. The approved light theme is independent of Android night mode.
    private Dialog approvedTripDetailPage(String id,String state,LinearLayout[] sections){
        final boolean compact=tripCompact();
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page=column();page.setTag("approved-trip-detail");
        page.setBackground(dashboardGradient(0xfffbfdfd,0xffedf8f5,0,0));page.setClipChildren(false);page.setClipToPadding(false);
        android.widget.FrameLayout hero=new android.widget.FrameLayout(this);
        hero.setBackground(dashboardBackdrop(0xfffbfdfd,0xffdff8ef,0,0));
        android.widget.ImageView vehicle=new android.widget.ImageView(this);
        vehicle.setTag("approved-trip-vehicle");vehicle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        try(java.io.InputStream in=getAssets().open("trip_hero.webp.b64")){
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();byte[] buf=new byte[4096];int n;
            while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
            byte[] encoded=android.util.Base64.decode(bytes.toByteArray(),android.util.Base64.DEFAULT);
            android.graphics.Bitmap image=android.graphics.BitmapFactory.decodeByteArray(encoded,0,encoded.length);
            if(image!=null){
                android.graphics.Bitmap blended=android.graphics.Bitmap.createBitmap(image.getWidth(),image.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas=new android.graphics.Canvas(blended);android.graphics.Paint brush=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG|android.graphics.Paint.FILTER_BITMAP_FLAG);
                canvas.drawBitmap(image,0,0,brush);brush.setShader(new android.graphics.LinearGradient(0,0,image.getWidth()*.12f,0,0x00ffffff,0xffffffff,android.graphics.Shader.TileMode.CLAMP));brush.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
                canvas.drawRect(0,0,image.getWidth(),image.getHeight(),brush);vehicle.setImageBitmap(blended);
            }
        }catch(java.io.IOException|IllegalArgumentException ignored){}
        vehicle.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        hero.addView(vehicle,new android.widget.FrameLayout.LayoutParams(dp(compact?87:112),dp(compact?66:78),Gravity.END|Gravity.BOTTOM));
        LinearLayout titles=column();titles.setPadding(dp(13),dp(compact?2:5),dp(3),dp(compact?2:5));
        LinearLayout brand=row();android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);
        brand.addView(logo,new LinearLayout.LayoutParams(dp(compact?22:27),dp(compact?22:27)));
        TextView brandText=text("Vía Traslados",16,0xff101d2a,true);brandText.setIncludeFontPadding(false);brandText.setPadding(dp(8),0,0,0);brand.addView(brandText);titles.addView(brand);
        LinearLayout titleRow=row();
        TextView back=actionText("‹",TEAL_DARK,v->dialog.dismiss());back.setTextSize(26);back.setPadding(0,0,0,0);back.setMinHeight(0);back.setContentDescription("Volver al panel");titleRow.addView(back,new LinearLayout.LayoutParams(dp(32),dp(compact?36:42)));
        LinearLayout heading=column();compactLine(heading,"Detalle del traslado",compact?16:18,0xff101d2a,true,2);
        LinearLayout sub=row();sub.setGravity(Gravity.CENTER_VERTICAL);
        TextView code=text(id,compact?10:11,0xff53616e,false);code.setIncludeFontPadding(false);sub.addView(code,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout flag=tripStatusChip(state,statusName(state));flag.setTag("trip-status-chip");sub.addView(flag);heading.addView(sub);
        titleRow.addView(heading,new LinearLayout.LayoutParams(0,-2,1));titles.addView(titleRow);
        android.widget.FrameLayout.LayoutParams hp=new android.widget.FrameLayout.LayoutParams(-1,-2);hp.rightMargin=dp(compact?84:105);hero.addView(titles,hp);page.addView(hero,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this);scroll.setTag("approved-trip-scroll");scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout body=column();body.setPadding(dp(compact?10:13),dp(5),dp(compact?10:13),dp(3));body.setClipChildren(false);body.setClipToPadding(false);scroll.setClipToPadding(false);scroll.addView(body);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=column();footer.setPadding(dp(13),dp(5),dp(13),dp(9));footer.setClipChildren(false);footer.setClipToPadding(false);footer.setBackgroundColor(0xfff3faf7);page.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        sections[0]=body;sections[1]=footer;dialog.setContentView(page);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);w.setStatusBarColor(0xfffbfdfd);w.setNavigationBarColor(0xfff3faf7);w.getDecorView().setSystemUiVisibility(w.getDecorView().getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
        return dialog;
    }
    private void tripSurface(LinearLayout card,int end,int pad){
        card.setBackground(dashboardBackdrop(Color.WHITE,end,14,0xffd3e8e4));int inset=tripCompact()?Math.max(4,pad-3):pad;card.setPadding(dp(inset),dp(inset),dp(inset),dp(inset));tripShadow(card,2);card.setClipToOutline(true);
    }
    private void tripShadow(View view,int depth){
        view.setElevation(dp(depth));view.setOutlineAmbientShadowColor(0xffb7cbc7);view.setOutlineSpotShadowColor(0xff90afa8);
    }
    private void tripSection(LinearLayout card,String icon,String label){
        LinearLayout line=row();int size=tripCompact()?21:28;line.addView(dashboardIcon(icon,false,size),new LinearLayout.LayoutParams(dp(size),dp(size)));
        TextView title=text(label,tripCompact()?12:13,0xff101d2a,true);title.setIncludeFontPadding(false);title.setPadding(dp(7),0,0,0);line.addView(title,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);
    }
    private void approvedRoutePoint(LinearLayout parent,String marker,String label,String address,boolean origin){
        LinearLayout line=row();line.setGravity(Gravity.TOP);
        TextView pin=text(marker,13,origin?Color.WHITE:0xff087f77,true);pin.setIncludeFontPadding(false);pin.setGravity(Gravity.CENTER);
        pin.setBackground(dashboardGradient(origin?0xff13b779:0xffddfaef,origin?0xff007b63:0xffbaf2e0,22,0));
        android.widget.FrameLayout point=new android.widget.FrameLayout(this);
        if(origin){View connector=new View(this);connector.setBackgroundColor(0xff20ba91);android.widget.FrameLayout.LayoutParams p=new android.widget.FrameLayout.LayoutParams(dp(2),-1,Gravity.CENTER_HORIZONTAL);p.topMargin=dp(29);point.addView(connector,p);}
        point.addView(pin,new android.widget.FrameLayout.LayoutParams(dp(29),dp(29),Gravity.TOP|Gravity.CENTER_HORIZONTAL));line.addView(point,new LinearLayout.LayoutParams(dp(29),-1));
        LinearLayout words=column();words.setPadding(dp(9),0,0,0);
        TextView routeLabel=text(label,10,0xff075b50,true);routeLabel.setTag("trip-route-label-"+marker);routeLabel.setIncludeFontPadding(false);routeLabel.setPadding(dp(8),dp(tripCompact()?1:3),dp(8),dp(tripCompact()?1:3));routeLabel.setBackground(bg(0xffdcf5eb,12,0));words.addView(routeLabel,new LinearLayout.LayoutParams(-2,-2));
        TextView addressText=text(prettyAddress(address),tripCompact()?12.5f:14,0xff18232d,false);addressText.setTag("trip-route-address-"+marker);addressText.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));addressText.setIncludeFontPadding(false);addressText.setLineSpacing(dp(1),1f);LinearLayout.LayoutParams addressParams=new LinearLayout.LayoutParams(-1,-2);addressParams.topMargin=dp(3);words.addView(addressText,addressParams);
        line.addView(words,new LinearLayout.LayoutParams(0,-2,1));parent.addView(line);
    }
    private void tripContact(LinearLayout card,String icon,String value){
        LinearLayout line=row();line.addView(new AlertGlyph(this,icon,TEAL_DARK),new LinearLayout.LayoutParams(dp(15),dp(15)));
        TextView label=text(value,12,0xff53616e,false);label.setIncludeFontPadding(false);label.setPadding(dp(5),0,0,0);line.addView(label,new LinearLayout.LayoutParams(0,-2,1));card.addView(line);
    }
    private void tripActionStyle(View button){
        button.setBackground(new android.graphics.drawable.Drawable(){
            final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(android.graphics.Canvas c){
                android.graphics.RectF r=new android.graphics.RectF(getBounds());float w=r.width(),h=r.height(),x=r.left,y=r.top,rad=h/2f;
                if(w<=0||h<=0)return;
                android.graphics.Path clip=new android.graphics.Path();clip.addRoundRect(r,rad,rad,android.graphics.Path.Direction.CW);
                c.save();c.clipPath(clip);
                p.setColor(Color.WHITE);p.setShader(new android.graphics.LinearGradient(x,y,x+w,y+h,new int[]{0xff20c7a0,0xff008e79,0xff005c62},null,android.graphics.Shader.TileMode.CLAMP));c.drawRect(r,p);p.setShader(null);
                android.graphics.Path wave=new android.graphics.Path();wave.moveTo(x,y+h*.8f);wave.cubicTo(x+w*.13f,y+h*.12f,x+w*.28f,y+h*.18f,x+w*.43f,y);wave.lineTo(x,y);wave.close();p.setColor(0x48ffffff);c.drawPath(wave,p);
                wave.reset();wave.moveTo(x+w*.58f,y+h);wave.cubicTo(x+w*.83f,y+h*.75f,x+w*.90f,y+h*.22f,x+w,y);wave.lineTo(x+w,y+h);wave.close();p.setColor(0x2200d9bb);c.drawPath(wave,p);c.restore();
            }
            @Override public void setAlpha(int a){}
            @Override public void setColorFilter(android.graphics.ColorFilter f){}
            @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
            @Override public void getOutline(android.graphics.Outline o){o.setRoundRect(getBounds(),getBounds().height()/2f);}
        });tripShadow(button,7);button.setPadding(dp(8),0,dp(8),0);
        if(button instanceof TextView)((TextView)button).setTextSize(16);
    }

    private void premiumFact(LinearLayout parent,String label,String value) {
        LinearLayout tile=column();
        tile.setPadding(dp(13),dp(12),dp(13),dp(12));
        tile.setBackground(bg(SOFT,13,0));
        addLine(tile,label,10,MUTED,true,6);
        addLine(tile,value,15,INK,true,0);
        parent.addView(tile,new LinearLayout.LayoutParams(0,-2,1));
    }

    private void premiumKeyValue(LinearLayout parent,String label,String value,boolean important) {
        addLine(parent,label,10,MUTED,true,4);
        addLine(parent,value,important?15:13,important?INK:MUTED,important,11);
    }

    // Vista V28: detalles completos en menos tarjetas sin ocultar información útil.
    private void routePoint(LinearLayout parent,String marker,String label,String address,
            boolean origin){
        routePoint(parent,marker,label,address,origin,false);
    }

    private void routePoint(LinearLayout parent,String marker,String label,String address,boolean origin,boolean dark){
        LinearLayout row=row();
        row.setGravity(Gravity.TOP);
        TextView pin=text(marker,11,origin?Color.WHITE:TEAL_DARK,true);
        pin.setGravity(Gravity.CENTER);
        pin.setBackground(bg(origin?TEAL_DARK:SOFT,22,0));
        android.widget.FrameLayout markerBox=new android.widget.FrameLayout(this);
        if(origin){View connector=new View(this);connector.setBackgroundColor(0xff8bcfbd);android.widget.FrameLayout.LayoutParams line=new android.widget.FrameLayout.LayoutParams(dp(2),-1,Gravity.CENTER_HORIZONTAL);line.topMargin=dp(26);markerBox.addView(connector,line);}
        markerBox.addView(pin,new android.widget.FrameLayout.LayoutParams(dp(27),dp(27),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        row.addView(markerBox,new LinearLayout.LayoutParams(dp(27),-1));
        LinearLayout content=column();
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
        lp.leftMargin=dp(10);
        row.addView(content,lp);
        addLine(content,label,10,dark?0xffb3c8cf:MUTED,true,5);
        TextView addressView=text(prettyAddress(address),14,dark?0xffeef7f5:INK,false);
        addressView.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        addressView.setLineSpacing(dp(2),1f);
        content.addView(addressView);
        parent.addView(row);
    }

    private LinearLayout metricFact(String kind,String label,String value,int tint,int color,boolean dark){
        LinearLayout line=row();tripSurface(line,tint,8);
        int iconSize=tripCompact()?21:29;line.addView(dashboardIcon(kind,dark,iconSize),new LinearLayout.LayoutParams(dp(iconSize),dp(iconSize)));
        LinearLayout words=column();LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(0,-2,1);w.leftMargin=dp(6);
        compactLine(words,label,tripCompact()?9:10,dark?0xffb3c8cf:MUTED,true,tripCompact()?1:3);compactLine(words,value,tripCompact()?12:14,color,true,0);line.addView(words,w);return line;
    }
    private void details(JSONObject item) {
        details(item,(method,path,payload,reply)->api(method,path,payload,reply::call));
    }
    Dialog details(JSONObject item,OperationalCenter.Api timelineApi) {
        boolean dark=false; // approved light design; no automatic petroleum palette
        int ink=dark?0xffeef7f5:INK, muted=dark?0xffb3c8cf:MUTED, accent=dark?0xffa1dfd1:TEAL_DARK;
        int surface=dark?0xff18323c:Color.WHITE, outline=dark?0xff3b5861:BORDER;
        final String id=item.optString("id","");
        final String state=item.optString("status","");
        LinearLayout[] views=new LinearLayout[2];
        Dialog panel=approvedTripDetailPage(id,state,views);
        TripWatch pickupWatch=watchTrip(panel,item,false);
        LinearLayout body=views[0],footer=views[1];
        final boolean overdueOffer=BuildConfig.VIA_PRODUCTION&&ReservationClock.openOffer(state)&&ReservationClock.review(item,System.currentTimeMillis()/1000);
        if(ReservationClock.review(item,System.currentTimeMillis()/1000)){LinearLayout warning=card();dashboardSurface(warning,surface,dark?0xff49382d:0xffffefda,8);compactLine(warning,agendaStatus(item,System.currentTimeMillis()/1000),15,dark?0xffffd28b:0xff965d20,true,3);compactLine(warning,overdueOffer?"Oferta fuera de plazo. Consultá a administración.":"Revisá el resultado real del servicio antes de cerrarlo.",12,ink,false,0);appendCard(body,warning,tripGap(7));}

        LinearLayout facts=row();facts.setClipChildren(false);facts.setClipToPadding(false);
        LinearLayout date=metricFact("calendar","FECHA Y HORA",compactDate(item.optString("date"))+" · "+item.optString("time"),0xffe3f8eb,ink,dark);
        facts.addView(date,new LinearLayout.LayoutParams(0,-2,1));
        JSONObject route=routeResults.get(id);
        if(route==null)route=item.optJSONObject("route");
        final JSONObject measured=route;
        LinearLayout metric=metricFact("route","DISTANCIA / TIEMPO",measured==null?"Pendiente":routeMetrics(measured),0xffdcf5f2,measured==null?muted:ink,dark);
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(0,-2,1);
        mp.leftMargin=dp(7);
        facts.addView(metric,mp);
        body.addView(facts);
        spacer(body,tripGap(4));

        LinearLayout itinerary=card();
        tripSurface(itinerary,0xfff0faf7,7);
        tripSection(itinerary,"route","TU RECORRIDO");spacer(itinerary,tripGap(5));
        approvedRoutePoint(itinerary,"A","ORIGEN",item.optString("origin"),true);
        spacer(itinerary,tripGap(4));
        approvedRoutePoint(itinerary,"B","DESTINO",item.optString("destination"),false);
        spacer(itinerary,tripGap(5));
        View routeSeparator=new View(this);
        routeSeparator.setBackgroundColor(outline);
        itinerary.addView(routeSeparator,new LinearLayout.LayoutParams(-1,dp(1)));
        spacer(itinerary,tripGap(5));
        int passengerCount=item.optInt("passengers",1),luggageCount=item.optInt("bags",0);
        String paxText=passengerCount+" "+(passengerCount==1?"pasajero":"pasajeros");
        String luggageText=luggageCount+" "+(luggageCount==1?"valija":"valijas");
        LinearLayout serviceData=row();tripSurface(serviceData,0xffedf9f4,6);serviceData.setElevation(0);
        serviceData.addView(new AlertGlyph(this,"person",accent),new LinearLayout.LayoutParams(dp(19),dp(19)));
        TextView pax=text("  "+paxText,12,ink,true);
        serviceData.addView(pax,new LinearLayout.LayoutParams(0,-2,1));View serviceDivider=new View(this);serviceDivider.setBackgroundColor(0xffc8dfd8);LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(dp(1),dp(18));dividerParams.rightMargin=dp(9);serviceData.addView(serviceDivider,dividerParams);
        serviceData.addView(new AlertGlyph(this,"bag",accent),new LinearLayout.LayoutParams(dp(19),dp(19)));
        TextView baggage=text("  "+luggageText,12,ink,true);
        serviceData.addView(baggage);
        itinerary.addView(serviceData);
        // La tarjeta mantiene la misma estructura tanto antes como después de cotizar.
        // El precio es un dato central; nunca queda escondido dentro de textos corridos.
        appendCard(body,itinerary,tripGap(5));
        LinearLayout fare=row();
        fare.setGravity(Gravity.CENTER_VERTICAL);
        fare.setPadding(dp(8),dp(tripCompact()?3:6),dp(8),dp(tripCompact()?3:6));
        fare.setBackground(dashboardBackdrop(item.optInt("price",0)>0?0xfff2fbf6:0xfffff8f8,item.optInt("price",0)>0?0xffe2f6e9:0xffffedf0,12,item.optInt("price",0)>0?0xffc7e7d4:0xffe8c5cd));
        int walletSize=tripCompact()?23:29;fare.addView(dashboardIcon("wallet",true,walletSize),new LinearLayout.LayoutParams(dp(walletSize),dp(walletSize)));
        LinearLayout fareInfo=column();fareInfo.setPadding(dp(7),0,0,0);
        String fareTitle="PRESUPUESTO";
        String fareSubtitle="Pendiente de cotización";
        if(item.optInt("price",0)>0){
            switch(state){
                case "quoted":
                    fareTitle="OFERTA ENVIADA";
                    fareSubtitle="Esperando aceptación del pasajero";
                    break;
                case "accepted":
                    fareTitle="OFERTA ACEPTADA";
                    fareSubtitle="Falta confirmar el servicio";
                    break;
                case "confirmed":
                    fareTitle="VIAJE CONFIRMADO";
                    fareSubtitle="Servicio programado";
                    break;
                default:
                    fareTitle="TARIFA DEL VIAJE";
                    fareSubtitle="Importe acordado";
            }
        }
        compactLine(fareInfo,fareTitle,10,
            item.optInt("price",0)>0?accent:muted,true,2);
        compactLine(fareInfo,fareSubtitle,11,muted,false,0);
        fare.addView(fareInfo,new LinearLayout.LayoutParams(0,-2,1));
        TextView fareAmount=text(item.optInt("price",0)>0?
            "$ "+String.format(new java.util.Locale("es","UY"),
                "%,d",item.optInt("price"))+" UYU":"Sin precio",tripCompact()?15:17,
            item.optInt("price",0)>0?0xff087342:0xff54151a,true);
        fareAmount.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        fareAmount.setMaxLines(2);fareAmount.setIncludeFontPadding(false);fareAmount.setPadding(dp(7),dp(tripCompact()?2:5),dp(7),dp(tripCompact()?2:5));fareAmount.setBackground(bg(item.optInt("price",0)>0?0xffd8f1e2:0xfffce0e6,10,0));fareAmount.setTag("trip-fare-amount");
        LinearLayout.LayoutParams priceParams=new LinearLayout.LayoutParams(-2,-2);
        priceParams.leftMargin=dp(10);
        fare.addView(fareAmount,priceParams);
        appendCard(body,fare,tripGap(4));
        if(measured!=null&&!BuildConfig.VIA_PREVIEW){
            TextView credit=text("",9,muted,false);
            if(BuildConfig.VIA_ONLINE_QA){
                credit.setText("Ruta de ensayo precargada · sin consulta al mapa real");
            }else if(BuildConfig.VIA_PREVIEW){
                credit.setText("Ruta ilustrativa · sin servicios externos");
            }else{
                String attribution="Powered by Geoapify · © OpenStreetMap contributors";
                android.text.SpannableString license=new android.text.SpannableString(attribution);
                int geo=attribution.indexOf("Geoapify");
                int osm=attribution.indexOf("© OpenStreetMap");
                license.setSpan(new android.text.style.URLSpan("https://www.geoapify.com/"),
                    geo,geo+"Geoapify".length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                license.setSpan(new android.text.style.URLSpan("https://www.openstreetmap.org/copyright"),
                    osm,attribution.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                credit.setText(license);
                credit.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            }
            body.addView(credit);
        }
        if(!BuildConfig.VIA_PREVIEW){
            TextView maps=actionText("↗  Abrir ruta en Google Maps",accent,v->openMaps(item));
            maps.setTextSize(13);
            maps.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            maps.setPadding(0,0,0,0);maps.setMinHeight(0);maps.setIncludeFontPadding(false);
            LinearLayout mapsRow=row();mapsRow.setPadding(dp(7),0,dp(7),0);mapsRow.setBackground(bg(0xffe2f5ef,11,0));mapsRow.addView(maps,new LinearLayout.LayoutParams(0,dp(40),1));TextView mapsArrow=text("›",22,accent,true);mapsArrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);mapsArrow.setOnClickListener(v->openMaps(item));mapsRow.addView(mapsArrow);appendCard(body,mapsRow,tripGap(5));
        }
 

        // Pasajero y asignación comparten una sola tarjeta de operaciones.
        LinearLayout people=card();
        tripSurface(people,0xffe5f8f1,6);
        LinearLayout customerHeader=row();
        int personSize=tripCompact()?21:28;customerHeader.addView(dashboardIcon("person",false,personSize),new LinearLayout.LayoutParams(dp(personSize),dp(personSize)));
        LinearLayout customerWords=column();customerWords.setPadding(dp(6),0,dp(3),0);
        final boolean guestPassenger=item.optBoolean("guest",false);
        compactLine(customerWords,guestPassenger?"INVITADO · TEL. SIN VERIFICAR":"PASAJERO",tripCompact()?10:11,0xff354151,true,1);
        compactLine(customerWords,item.optString("name","Sin nombre"),tripCompact()?13:15,ink,true,0);
        customerHeader.addView(customerWords,new LinearLayout.LayoutParams(0,-2,1));
        String phone=item.optString("phone","");
        TextView call=actionText("Llamar",accent,v->{
            if(BuildConfig.VIA_PREVIEW||BuildConfig.VIA_ONLINE_QA){message("QA: números sintéticos, sin llamadas.");return;}
            try{startActivity(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+Uri.encode(phone))));}
            catch(Exception e){message("No se pudo abrir el teléfono.");}
        });
        call.setTextSize(12);call.setTextColor(0xff087342);call.setBackground(ripple(0xffd8f8df,0,14));
        call.setGravity(Gravity.CENTER);call.setMinHeight(0);call.setIncludeFontPadding(false);
        call.setPadding(dp(10),0,dp(10),0);
        call.setEnabled(!phone.isEmpty()&&!"null".equals(phone));
        LinearLayout callChip=row();callChip.setBackground(ripple(0xffd8f8df,0,14));callChip.setPadding(dp(8),0,dp(2),0);tripShadow(callChip,2);callChip.setOnClickListener(v->{if(call.isEnabled())call.performClick();});callChip.setEnabled(call.isEnabled());callChip.addView(new AlertGlyph(this,"phone",0xff087342),new LinearLayout.LayoutParams(dp(18),dp(18)));call.setBackgroundColor(Color.TRANSPARENT);callChip.addView(call,new LinearLayout.LayoutParams(-2,dp(32)));customerHeader.addView(callChip,new LinearLayout.LayoutParams(-2,dp(32)));
        people.addView(customerHeader);
        String email=item.optString("email","");
        LinearLayout contacts=row();contacts.setGravity(Gravity.CENTER_VERTICAL);
        if(!phone.isEmpty()){
            LinearLayout phoneCell=column();tripContact(phoneCell,"phone",phone);contacts.addView(phoneCell,new LinearLayout.LayoutParams(0,-2,1));
        }
        if(!guestPassenger&&!email.isEmpty()&&!"null".equals(email)){
            LinearLayout mailCell=column();tripContact(mailCell,"mail",email);contacts.addView(mailCell,new LinearLayout.LayoutParams(0,-2,1.8f));
        }else if(guestPassenger&&phone.matches("\\+[1-9][0-9]{7,14}")){
            TextView whatsapp=actionText(QuoteShareCard.eligible(item)?"Tarjeta WhatsApp":"WhatsApp",accent,v->{
                if(BuildConfig.VIA_PREVIEW||BuildConfig.VIA_ONLINE_QA||BuildConfig.VIA_DRIVER_PROFILE_QA){message("QA: contacto sintético.");return;}
                if(!commercialAvailable())return;
                if(QuoteShareCard.eligible(item)){openGuestQuoteCard(item);return;}
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/"+phone.substring(1))));}
                catch(Exception e){message("No se pudo abrir WhatsApp.");}
            });whatsapp.setTextSize(12);whatsapp.setGravity(Gravity.CENTER);contacts.addView(whatsapp,new LinearLayout.LayoutParams(-2,dp(36)));
        }
        if(contacts.getChildCount()>0)people.addView(contacts);
        if(BuildConfig.VIA_PRODUCTION&&!guestPassenger&&commercialAvailable()&&QuoteShareCard.supports(item.optString("status"))&&!PassengerNotice.phone(phone).isEmpty()){
            TextView notifyPassenger=actionText("Tarjeta WhatsApp",accent,v->preparePassengerNotice(item.optString("id"),item.optString("status")));
            notifyPassenger.setGravity(Gravity.CENTER);notifyPassenger.setTextSize(13);
            people.addView(notifyPassenger,new LinearLayout.LayoutParams(-1,dp(38)));
        }
        appendCard(body,people,tripGap(7));
        LinearLayout driverCard=card();tripSurface(driverCard,0xfffff3e7,6);
        LinearLayout driverRow=row();
        int carSize=tripCompact()?21:28;driverRow.addView(dashboardIcon("car",false,carSize),new LinearLayout.LayoutParams(dp(carSize),dp(carSize)));
        LinearLayout driverWords=column();driverWords.setPadding(dp(7),0,0,0);compactLine(driverWords,"CONDUCTOR ASIGNADO",tripCompact()?10:11,0xff354151,true,1);
        driverRow.addView(driverWords,new LinearLayout.LayoutParams(0,-2,1));driverCard.addView(driverRow);
        final boolean assignable=!overdueOffer&&"admin".equals(staffRole)&&(
            "requested".equals(state)||"quoted".equals(state)||
            "accepted".equals(state)||"confirmed".equals(state));
        String assigned=item.optString("assignedDriverName","");
        if("null".equals(assigned))assigned="";
        final boolean hasDriver=!assigned.isEmpty();
        compactLine(driverWords,hasDriver?assigned:"Sin asignar",tripCompact()?13:15,ink,true,1);
        String assignmentNote;
        if("completed".equals(state))assignmentNote=hasDriver?"Conductor registrado en el servicio finalizado":"Sin conductor registrado · revisar";
        else if("cancelled".equals(state))assignmentNote=hasDriver?"Conductor registrado antes de la cancelación":"Sin conductor asignado";
        else assignmentNote=hasDriver?"Conductor asignado al traslado":"Pendiente de adjudicación";
        compactLine(driverWords,assignmentNote,tripCompact()?11:12,muted,false,0);
        appendCard(body,driverCard,tripGap(6));
        addLogicalRemoval(panel,body,item,timelineApi);

        String notes=item.optString("notes","");
        if(!notes.isEmpty()&&!"null".equals(notes)&&
            !(BuildConfig.VIA_PREVIEW&&notes.startsWith("Datos inventados"))){
            LinearLayout extra=column();
            extra.setPadding(dp(12),dp(10),dp(12),dp(10));
            extra.setBackground(bg(surface,12,outline));
            addLine(extra,"INDICACIONES DEL PASAJERO",10,accent,true,6);
            addLine(extra,notes,12,ink,false,0);
            appendCard(body,extra,tripGap(10));
        }

        // La actividad comercial tiene un único CTA en el pie. Las operaciones
        // de administración se agrupan y están cerradas por defecto.
        final boolean canQuote=!overdueOffer&&"requested".equals(state)&&item.optBoolean("canQuote",
            BuildConfig.VIA_PREVIEW||"admin".equals(staffRole));
        final boolean canRelease=!overdueOffer&&"requested".equals(state)&&
            item.optBoolean("canRelease",false)&&!hasDriver;
        final boolean assignedToViewer=!item.isNull("assignedDriverId")&&
            staffUserId.equals(item.optString("assignedDriverId",""));
        if(item.optInt("price",0)>0&&staffToken!=null&&!staffUserId.isEmpty()&&("admin".equals(staffRole)||assignedToViewer)){
            showCommercialBreakdown(panel,body,item,timelineApi);
        }
        if(assignedToViewer&&staffToken!=null&&!staffUserId.isEmpty()){
            final String timelineAccount=staffUserId;
            OperationalCenter.timeline(this,body,item,timelineApi,()->panel.isShowing()&&timelineAccount.equals(staffUserId)&&staffToken!=null);
        }
        final boolean cancellable=("admin".equals(staffRole)||assignedToViewer)&&(
            "requested".equals(state)||"quoted".equals(state)||
            "accepted".equals(state)||"confirmed".equals(state)||
            "en_route".equals(state)||"arrived".equals(state));
        if(assignable||canRelease||cancellable||
            (BuildConfig.VIA_ONLINE_QA&&"quoted".equals(state))){
            LinearLayout operations=column();
            operations.setPadding(dp(9),0,dp(9),0);
            operations.setBackground(dashboardBackdrop(Color.WHITE,0xffd9f6ef,14,0xffc8e6df));tripShadow(operations,4);
            LinearLayout actions=column();
            actions.setVisibility(View.GONE);
            TextView expand=actionText("GESTIONAR SOLICITUD     ▾",accent,null);
            expand.setTextSize(12);expand.setMinHeight(0);expand.setIncludeFontPadding(false);expand.setPadding(dp(6),0,dp(6),0);
            expand.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
            expand.setContentDescription("Mostrar opciones administrativas del traslado");
            expand.setOnClickListener(v->{
                boolean open=actions.getVisibility()!=View.VISIBLE;
                actions.setVisibility(open?View.VISIBLE:View.GONE);
                expand.setText(open?"OCULTAR OPCIONES     ▴":"GESTIONAR SOLICITUD     ▾");
                expand.setContentDescription(open?
                    "Ocultar opciones administrativas":"Mostrar opciones administrativas");
            });
            LinearLayout manageRow=row();manageRow.addView(new AlertGlyph(this,"settings",accent),new LinearLayout.LayoutParams(dp(23),dp(23)));manageRow.addView(expand,new LinearLayout.LayoutParams(0,dp(42),1));operations.addView(manageRow);
            if(assignable){
                TextView assign=actionText(hasDriver?
                    "Cambiar conductor   ›":"Asignar conductor manualmente   ›",
                    accent,v->{panel.dismiss();driverAssignmentDialog(item);});
                assign.setTextSize(12);
                assign.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
                actions.addView(assign,new LinearLayout.LayoutParams(-1,dp(43)));
            }
            if(canRelease){
                TextView release=actionText("Liberar para otros conductores   ›",
                    accent,v->new AlertDialog.Builder(this)
                        .setTitle("Liberar solicitud")
                        .setMessage("El viaje se publicará para los conductores contratados habilitados. "+
                            "El primero que envíe una oferta válida quedará adjudicado.")
                        .setNegativeButton("Volver",null)
                        .setPositiveButton("Liberar",(dialog,which)->api("POST",
                            "/api/operator/requests/"+Uri.encode(id)+"/release",
                            new JSONObject(),(status,result,error)->{
                                if(status==200){
                                    panel.dismiss();
                                    message("Solicitud liberada.");
                                    refreshAfterReservationMutation();
                                }else message(error.isEmpty()?
                                    "No se pudo liberar la solicitud.":error);
                            })).show());
                release.setTextSize(12);
                release.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
                actions.addView(release,new LinearLayout.LayoutParams(-1,dp(43)));
            }
            if(BuildConfig.VIA_ONLINE_QA&&"quoted".equals(state)){
                TextView accept=actionText("Simular aceptación del pasajero QA   ›",
                    accent,v->new AlertDialog.Builder(this)
                        .setTitle("Aceptar oferta de prueba")
                        .setMessage("Este paso simula al pasajero, pero registra la "+
                            "aceptación realmente en la base D1 QA.")
                        .setNegativeButton("Volver",null)
                        .setPositiveButton("Aceptar oferta QA",(dialog,which)->{
                            JSONObject payload=new JSONObject();
                            try{payload.put("id",id);}catch(Exception ignored){}
                            api("POST","/api/qa/accept",payload,(status,result,error)->{
                                if(status==200){
                                    panel.dismiss();message("Oferta aceptada en QA.");
                                    fetchBookings(true);
                                }else message(error.isEmpty()?
                                    "No se pudo aceptar la oferta QA.":error);
                            });
                        }).show());
                accept.setTextSize(12);
                accept.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
                actions.addView(accept,new LinearLayout.LayoutParams(-1,dp(43)));
            }
            if(cancellable){
                TextView cancel=actionText("Cancelar solicitud",ORANGE,v->{
                    panel.dismiss();confirmStatus(item,"cancelled","Cancelar solicitud");
                });
                cancel.setTextSize(12);
                cancel.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
                actions.addView(cancel,new LinearLayout.LayoutParams(-1,dp(43)));
            }
            operations.addView(actions);
            appendCard(body,operations,tripGap(4));
        }

        String next="",nextTitle="";
        switch(state){
            case "accepted": if(!overdueOffer){next="confirmed";nextTitle="Confirmar servicio";}break;
            case "confirmed": next="en_route";nextTitle="Ir a recoger";break;
            case "en_route": next="arrived";nextTitle="Llegué";break;
            case "arrived": next="in_progress";nextTitle="Iniciar viaje";break;
            case "in_progress": next="completed";nextTitle="Finalizar viaje";break;
        }
        if(canQuote){
            Button quoteButton=button("Cotizar y tomar viaje   →",true,v->{
                panel.dismiss();quote(item);
            });tripActionStyle(quoteButton);footer.addView(quoteButton,new LinearLayout.LayoutParams(-1,dp(48)));
        }else if(assignable&&!hasDriver){
            Button assignButton=button("Asignar conductor   →",true,v->{
                panel.dismiss();driverAssignmentDialog(item);
            });tripActionStyle(assignButton);footer.addView(assignButton,new LinearLayout.LayoutParams(-1,dp(48)));
        }else if(!next.isEmpty()){
            final String finalState=next,finalTitle=nextTitle;
            if("en_route".equals(finalState)||"arrived".equals(finalState)||"in_progress".equals(finalState)||"completed".equals(finalState)){
                String sliderTitle="en_route".equals(finalState)?"Deslizá para ir a recoger":"arrived".equals(finalState)?"Deslizá para confirmar llegada":"in_progress".equals(finalState)?"Deslizá para iniciar viaje":"Deslizá para finalizar viaje";
                SlideConfirmButton slider=new SlideConfirmButton(this,sliderTitle,()->withFreshTrip(pickupWatch,()->{
                    if(!panel.isShowing())return;
                    try{
                        JSONObject patch=new JSONObject().put("status",finalState);
                        tripWaitPhase(pickupWatch,"Guardando cambio de estado…");
                        operationApi(pickupWatch,"PATCH","/api/operator/requests/"+Uri.encode(id),patch,(code,result,error)->{
                            if(!pickupWatch.account.equals(staffUserId)){finishTripWait(pickupWatch,false);return;}
                            finishTripWait(pickupWatch,false);
                            if(code==200){pickupWatch.sending=true; // Keep the live-state guard closed during the success animation.
                                if(pickupWatch.submit instanceof SlideConfirmButton)((SlideConfirmButton)pickupWatch.submit).showConfirmed();TripConfirmation.play(this);new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{if(!pickupWatch.account.equals(staffUserId))return;panel.dismiss();message("arrived".equals(finalState)?"Llegada registrada.":"en_route".equals(finalState)?"Recogida iniciada.":"in_progress".equals(finalState)?"Viaje iniciado.":"Viaje finalizado.");refreshAfterReservationMutation();offerPassengerNotice(item,finalState);},330);}
                            else{message(error.isEmpty()?"No se confirmó el cambio. Actualizá el viaje antes de reintentar.":error);panel.dismiss();refreshAfterReservationMutation();}
                        });
                    }catch(Exception ex){finishTripWait(pickupWatch,true);message("No se pudo registrar el cambio.");}
                }));
                pickupWatch.submit=slider;
                if("en_route".equals(finalState))pickupPreparation(panel,footer,item,slider);else footer.addView(slider,new LinearLayout.LayoutParams(-1,dp(62)));
            }else{Button confirmButton=button(finalTitle+"   →",true,v->{
                panel.dismiss();confirmStatus(item,finalState,finalTitle);
            });tripActionStyle(confirmButton);footer.addView(confirmButton,new LinearLayout.LayoutParams(-1,dp(48)));}
        }else{
            Button back=button("‹   Volver",true,v->panel.dismiss());back.setTag("trip-back-footer");
            back.setPadding(0,0,0,0);back.setMinHeight(0);tripActionStyle(back);
            footer.addView(back,new LinearLayout.LayoutParams(-1,dp(tripCompact()?38:44)));
        }
        return panel;
    }

    private void showCommercialBreakdown(Dialog panel,LinearLayout body,JSONObject item,OperationalCenter.Api gateway){
        final String account=staffUserId;
        gateway.call("GET","/api/operator/requests/"+Uri.encode(item.optString("id"))+"/quote-breakdown",null,(status,response,error)->{
            if(status!=200||!panel.isShowing()||!account.equals(staffUserId)||staffToken==null)return;
            try{
                JSONObject data=new JSONObject(response),amounts=data.optJSONObject("breakdown"),pair=data.optJSONObject("returnTrip");
                if(amounts==null&&pair==null)return;
                LinearLayout section=column();tripSurface(section,0xfff0faf7,7);
                tripSection(section,"calculator","DESGLOSE COMERCIAL");
                if(amounts!=null){
                    int extras=amounts.optInt("extraTotalUyu",0);
                    if(extras>0){
                        compactLine(section,"Tarifa base del trayecto: $ "+amounts.optInt("outboundUyu"),12,INK,true,2);
                        if(amounts.optInt("tollUyu")>0)compactLine(section,"Peajes ("+amounts.optInt("tollCount")+"): $ "+amounts.optInt("tollUyu"),11,MUTED,false,1);
                        if(amounts.optInt("parkingUyu")>0)compactLine(section,"Estacionamiento: $ "+amounts.optInt("parkingUyu"),11,MUTED,false,1);
                        if(amounts.optInt("waitUyu")>0)compactLine(section,"Espera ("+amounts.optInt("waitMinutes")+" min): $ "+amounts.optInt("waitUyu"),11,MUTED,false,1);
                    }
                    JSONObject referral=amounts.optJSONObject("referral");
                    if(referral!=null&&referral.optInt("amountUyu")>0)compactLine(section,"Derivación: $ "+referral.optInt("amountUyu")+" · aparte, no liquidada",11,MUTED,false,2);
                }
                if(pair!=null){
                    compactLine(section,("return".equals(pair.optString("kind"))?"Regreso vinculado":"Ida vinculada")+" · "+pair.optString("id"),12,INK,true,2);
                    compactLine(section,compactDate(pair.optString("date"))+" · "+pair.optString("time")+" · "+tripCommercialStatus(pair.optString("status"))+" · $ "+pair.optInt("price"),11,MUTED,false,0);
                    compactLine(section,"Reservas y cobros independientes.",10,MUTED,false,0);
                }
                if(section.getChildCount()>1)appendCard(body,section,tripGap(5));
            }catch(Exception ignored){}
        });
    }

    private String tripCommercialStatus(String s){switch(s){case "requested":return "Solicitada";case "quoted":return "Cotizada";case "accepted":return "Aceptada";case "confirmed":return "Confirmada";case "cancelled":return "Cancelada";case "completed":return "Finalizada";default:return "En curso";}}
    // The existing archive is NOT a permanent operational hide. Require a distinct backend capability.
    private void addLogicalRemoval(Dialog panel,LinearLayout body,JSONObject item,OperationalCenter.Api gateway){
        final String account=staffUserId,id=item.optString("id"),state=item.optString("status");
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null||account.isEmpty()||id.isEmpty()||!("cancelled".equals(state)||"completed".equals(state)))return;
        final String endpoint="/api/admin/reservation-center/"+Uri.encode(id);
        gateway.call("GET",endpoint,null,(code,data,error)->{
            if(!panel.isShowing()||!canManageRoles||!account.equals(staffUserId)||staffToken==null||code!=200)return;
            try{
                JSONObject result=new JSONObject(data),record=result.getJSONObject("reservation"),allowed=result.getJSONObject("allowed");
                if(!id.equals(record.getString("id"))||!state.equals(record.getString("status"))||!allowed.optBoolean("softDelete",false))return;
                LinearLayout action=row();action.setTag("trip-logical-removal");
                action.setPadding(dp(8),dp(6),dp(8),dp(6));action.setBackground(dashboardBackdrop(0xfffffbfc,0xffffeef1,14,0xffe9c7ce));tripShadow(action,2);
                // Draw a proper vector eye-off rather than rely on an emoji or font glyph.
                View eyeOff=new View(this){
                    final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    @Override protected void onDraw(android.graphics.Canvas c){
                        super.onDraw(c);float w=getWidth(),h=getHeight();paint.setColor(0xffa12b42);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(dp(1.8f));paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                        android.graphics.Path p=new android.graphics.Path();p.moveTo(w*.13f,h*.5f);p.quadTo(w*.5f,h*.08f,w*.87f,h*.5f);p.quadTo(w*.5f,h*.92f,w*.13f,h*.5f);c.drawPath(p,paint);c.drawCircle(w*.5f,h*.5f,w*.13f,paint);c.drawLine(w*.15f,h*.14f,w*.85f,h*.86f,paint);
                    }
                };
                eyeOff.setBackground(bg(0xfff8dfe5,16,0));eyeOff.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);action.addView(eyeOff,new LinearLayout.LayoutParams(dp(32),dp(32)));
                LinearLayout words=column();words.setPadding(dp(8),0,dp(4),0);
                TextView title=text("Dar de baja",14,0xffa12b42,true);title.setIncludeFontPadding(false);words.addView(title);
                TextView note=text("Ocultar de la operativa",11,0xff683c48,false);note.setIncludeFontPadding(false);words.addView(note);action.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                LinearLayout confirm=row();Button no=button("No",false,v->{}),yes=button("Sí",true,v->{});
                no.setTextSize(12);yes.setTextSize(12);no.setPadding(0,0,0,0);yes.setPadding(0,0,0,0);yes.setBackground(ripple(0xffa12b42,0,12));yes.setTextColor(Color.WHITE);
                no.setTag("trip-hide-no");yes.setTag("trip-hide-yes");no.setContentDescription("No dar de baja");yes.setContentDescription("Sí, dar de baja la reserva");
                confirm.addView(no,new LinearLayout.LayoutParams(dp(48),dp(44)));LinearLayout.LayoutParams yp=new LinearLayout.LayoutParams(dp(48),dp(44));yp.leftMargin=dp(5);confirm.addView(yes,yp);
                TextView open=actionText("›",0xffa12b42,v->{});open.setContentDescription("Confirmar baja lógica");open.setGravity(Gravity.CENTER);action.addView(open,new LinearLayout.LayoutParams(dp(44),dp(44)));action.addView(confirm);
                confirm.setVisibility(View.GONE);
                Runnable prompt=()->{open.setVisibility(View.GONE);confirm.setVisibility(View.VISIBLE);note.setText("¿Es una reserva de prueba?");};
                open.setOnClickListener(v->prompt.run());words.setOnClickListener(v->prompt.run());eyeOff.setOnClickListener(v->prompt.run());
                no.setOnClickListener(v->{confirm.setVisibility(View.GONE);open.setVisibility(View.VISIBLE);note.setText("Ocultar de la operativa");});
                yes.setOnClickListener(v->{
                    if(!panel.isShowing()||!canManageRoles||!account.equals(staffUserId)||staffToken==null)return;
                    yes.setEnabled(false);no.setEnabled(false);note.setText("Verificando baja…");
                    try{
                        JSONObject payload=new JSONObject().put("action","soft-delete").put("testReservation",true).put("reason","Reserva de prueba: baja lógica confirmada por el fundador").put("expectedStatus",state).put("updatedAt",record.getString("updatedAt")).put("eventRevision",record.getLong("eventRevision")).put("auditRevision",record.getLong("auditRevision"));
                        gateway.call("PATCH",endpoint,payload,(status,response,failure)->{
                            if(!panel.isShowing()||!account.equals(staffUserId))return;
                            boolean hidden=false;try{hidden=status==200&&new JSONObject(response).optBoolean("softDeleted",false);}catch(Exception ignored){}
                            if(hidden){panel.dismiss();message("Reserva dada de baja.");refreshAfterReservationMutation();}
                            else{yes.setEnabled(true);no.setEnabled(true);note.setText("No se aplicó la baja. Actualizá y reintentá.");}
                        });
                    }catch(Exception e){yes.setEnabled(true);no.setEnabled(true);note.setText("No se pudo validar la reserva.");}
                });
                appendCard(body,action,5);
            }catch(Exception ignored){/* fail closed on older or incompatible backend */}
        });
    }

    // Preparation is automatic; only a deliberate slide starts collection.
    private void pickupPreparation(Dialog panel,LinearLayout footer,JSONObject trip,SlideConfirmButton slider){
        final String account=staffUserId;
        TextView countdown=text("",12,MUTED,true);countdown.setGravity(Gravity.CENTER);countdown.setPadding(0,0,0,dp(6));footer.addView(countdown);
        footer.addView(slider,new LinearLayout.LayoutParams(-1,dp(62)));
        final Boolean[] previousReady={null};
        Runnable tick=new Runnable(){public void run(){
            if(!panel.isShowing()||!account.equals(staffUserId))return;
            long remaining=TripReminderNotice.remaining(trip,System.currentTimeMillis()/1000);
            int lead=TripReminderNotice.travel(MainActivity.this,account)+TripReminderNotice.margin(MainActivity.this,account);
            boolean ready=remaining!=Long.MIN_VALUE&&TripReminderPolicy.ready(remaining,lead);
            if(previousReady[0]==null||previousReady[0]!=ready){slider.setEnabled(ready);slider.setAlpha(ready?1f:.55f);previousReady[0]=ready;}
            if(remaining==Long.MIN_VALUE)countdown.setText("Horario no disponible");
            else if(remaining<=0)countdown.setText("Horario de recogida alcanzado");
            else {long minutes=(remaining+59)/60;countdown.setText("Recogida en "+(minutes/1440>0?(minutes/1440)+" d ":"")+(minutes%1440/60>0?(minutes%1440/60)+" h ":"")+(minutes%60)+" min · "+(TripReminderPolicy.ready(remaining,lead)?"Salida habilitada":"Recogida aún no habilitada"));}
            footer.postDelayed(this,1000);
        }};tick.run();
    }
    private long preparationSyncAt=0;private String preparationSyncAccount="";
    private void syncPreparation(){
        if(staffToken==null||staffUserId.isEmpty())return;
        String account=staffUserId;long now=android.os.SystemClock.elapsedRealtime();
        if(account.equals(preparationSyncAccount)&&preparationSyncAt>0&&now-preparationSyncAt<60000)return;
        preparationSyncAccount=account;preparationSyncAt=now;
        api("GET","/api/staff/trip-preparation",null,(code,body,error)->{
            if(!account.equals(staffUserId))return;
            if(code==200)try{TripReminderNotice.applyGlobal(this,new JSONObject(body).optJSONObject("config"));}catch(Exception ignored){}
        });
    }
    private void openOperationalPreparation(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final String account=staffUserId;LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=premiumPage("","Configuración operativa","Preparación de toda la flota","",sections);
        OperationalCenter.preparation(this,sections,panel,(method,path,payload,reply)->api(method,path,payload,reply::call),()->panel.isShowing()&&account.equals(staffUserId)&&canManageRoles);
    }
    private Dialog approvedReservationPage(LinearLayout[] sections){
        ReservationPremiumUi ui=new ReservationPremiumUi(this);Dialog d=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page=column();page.setTag("approved-reservation-center");page.setBackground(ui.grad(0xfffbfefd,0xffeef8f5,0,0));
        LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);brand.setPadding(dp(9),dp(4),dp(9),dp(4));brand.setBackground(ui.waves());
        View menu=ui.iconButton("menu","Volver al centro de operaciones",d::dismiss);brand.addView(menu,new LinearLayout.LayoutParams(dp(35),dp(38)));
        LinearLayout identity=row();identity.setGravity(Gravity.CENTER);android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);identity.addView(logo,new LinearLayout.LayoutParams(dp(30),dp(30)));
        TextView name=ui.text("Vía Traslados",17,0xff005e4e,true);name.setPadding(dp(5),0,0,0);identity.addView(name);brand.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        View bell=ui.iconButton("bell","Diagnóstico de alertas",()->{d.dismiss();if(canManageRoles&&staffToken!=null)openAlertDiagnostics();});brand.addView(bell,new LinearLayout.LayoutParams(dp(33),dp(38)));
        View profile=ui.iconButton("person","Mi perfil",()->{d.dismiss();if(staffToken!=null&&driverProfile!=null)driverProfile.open();});LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(34),dp(38));pp.leftMargin=dp(5);brand.addView(profile,pp);page.addView(brand);
        LinearLayout hero=row();hero.setGravity(Gravity.CENTER_VERTICAL);hero.setPadding(dp(8),dp(5),dp(8),dp(5));hero.setBackground(ui.waves());
        hero.addView(ui.iconButton("back","Volver",d::dismiss),new LinearLayout.LayoutParams(dp(32),dp(40)));
        LinearLayout words=column();words.setPadding(dp(6),0,0,0);compactLine(words,"Centro de reservas",18,ReservationPremiumUi.INK,true,2);compactLine(words,"Supervisión y gestión operativa",10.5f,MUTED,false,0);hero.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.ImageView suv=new android.widget.ImageView(this);suv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);suv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        try(java.io.InputStream in=getAssets().open("trip_hero.webp.b64")){java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);byte[] raw=android.util.Base64.decode(out.toByteArray(),android.util.Base64.DEFAULT);suv.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.length));}catch(Exception ignored){}
        hero.addView(suv,new LinearLayout.LayoutParams(dp(93),dp(49)));page.addView(hero);
        ScrollView scroll=new ScrollView(this);scroll.setTag("approved-reservation-scroll");scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        LinearLayout body=column();body.setFocusableInTouchMode(true);body.setPadding(dp(8),dp(7),dp(8),dp(7));scroll.addView(body);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=column();footer.setPadding(dp(6),dp(3),dp(6),dp(5));
        String account=staffUserId;Runnable[] targets={()->{},()->openCompactTeam(),()->openReservationVehicles(),()->openOperationalPreparation()};
        Runnable[] guarded=new Runnable[4];for(int i=0;i<4;i++){final int ix=i;guarded[i]=()->{if(ix==0)return;if(!d.isShowing()||!account.equals(staffUserId)||!canManageRoles||staffToken==null)return;d.dismiss();targets[ix].run();};}
        footer.addView(ui.nav(new String[]{"Reservas","Conductores","Vehículos","Configuración"},new String[]{"calendar","people","car","settings"},guarded));page.addView(footer);
        sections[0]=body;sections[1]=footer;d.setContentView(page);d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xfffbfefd));w.setLayout(-1,-1);w.setStatusBarColor(0xfffbfefd);w.setNavigationBarColor(0xffe8f7f2);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);w.getDecorView().setSystemUiVisibility(w.getDecorView().getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}return d;
    }
    private void openReservationVehicles(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final String account=staffUserId;LinearLayout[] sections=new LinearLayout[2];Dialog d=premiumPage("","Vehículos","Flota registrada en el equipo","",sections);LinearLayout body=sections[0];
        compactLine(body,"Consultando flota…",13,MUTED,false,4);
        api("GET","/api/admin/operational-roster",null,(code,response,error)->{
            if(!d.isShowing()||!account.equals(staffUserId)||!canManageRoles)return;body.removeAllViews();
            if(code!=200){compactLine(body,"No se pudo consultar la flota. Volvé a intentarlo.",13,ORANGE,true,4);return;}
            try{JSONArray team=new JSONObject(response).getJSONArray("drivers");int shown=0;ReservationPremiumUi ui=new ReservationPremiumUi(this);
                for(int i=0;i<team.length();i++){JSONObject member=team.optJSONObject(i);if(member==null)continue;JSONObject vehicle=member.optJSONObject("vehicle");if(vehicle==null||vehicle.isNull("plate")||vehicle.optString("plate").isEmpty())continue;shown++;
                    LinearLayout tile=row();tile.setPadding(dp(10),dp(9),dp(10),dp(9));ui.surface(tile,Color.WHITE,0xffe5faf0,14,0xffd4e8df,2);tile.addView(ui.glyph("car",ReservationPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(40),dp(40)));
                    LinearLayout info=column();info.setPadding(dp(10),0,0,0);compactLine(info,vehicle.optString("make","")+" "+vehicle.optString("model",""),15,INK,true,3);compactLine(info,vehicle.optString("plate")+" · "+member.optString("name"),12,MUTED,false,3);compactLine(info,vehicle.isNull("passengerCapacity")||vehicle.isNull("luggageCapacity")?"Capacidad no informada":vehicle.optInt("passengerCapacity")+" pax · "+vehicle.optInt("luggageCapacity")+" valijas",11,TEAL_DARK,true,0);tile.addView(info,new LinearLayout.LayoutParams(0,-2,1));appendCard(body,tile,7);
                }if(shown==0)compactLine(body,"No hay vehículos registrados.",14,MUTED,false,4);
            }catch(Exception e){compactLine(body,"Respuesta de flota inválida.",13,ORANGE,true,4);}
        });
        sections[1].addView(button("Volver a reservas",false,v->{d.dismiss();openReservationCenter();}),new LinearLayout.LayoutParams(-1,dp(46)));
    }
    private void openReservationCenter(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final String account=staffUserId;LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=approvedReservationPage(sections);
        OperationalCenter.reservations(this,sections,panel,(method,path,payload,reply)->api(method,path,payload,reply::call),()->panel.isShowing()&&account.equals(staffUserId)&&canManageRoles,item->{
            if(!panel.isShowing()||!account.equals(staffUserId)||!canManageRoles||staffToken==null)return;
            String state=item.optString("status");
            if(!java.util.Arrays.asList("requested","quoted","accepted","confirmed").contains(state)||ReservationClock.review(item,System.currentTimeMillis()/1000)){message("La reserva no admite asignación en su estado actual.");return;}
            // Existing assignment dialog obtains the current options and authorization from the server.
            panel.dismiss();driverAssignmentDialog(item);
        });
    }

    private void openMaps(JSONObject item) {
        if(BuildConfig.VIA_PREVIEW){message("Demo: no se abre navegación real.");return;}
        try {
            String origin=URLEncoder.encode(item.optString("origin"),"UTF-8");
            String dest=URLEncoder.encode(item.optString("destination"),"UTF-8");
            String url="https://www.google.com/maps/dir/?api=1&origin="
                +origin+"&destination="+dest+"&travelmode=driving";
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch(Exception e) { message("No fue posible abrir el mapa."); }
    }

    private TripWatch watchTrip(Dialog panel,JSONObject item,boolean quoting){return watchTrip(panel,item,quoting,true);}
    private TripWatch watchTrip(Dialog panel,JSONObject item,boolean quoting,boolean refreshOnOpen){
        clearTripWatch();
        TripWatch w=new TripWatch(panel,item,staffUserId,quoting);
        if(!BuildConfig.VIA_PRODUCTION)return w;
        tripWatch=w;
        panel.setOnDismissListener(ignored->{
            finishTripWait(w,false);
            if(tripWatch==w){
                tripWatch=null;
                if(w.confirmation!=null)w.confirmation.dismiss();
                scheduleRequestAlerts();
            }
        });
        handler.removeCallbacks(poll);
        if(visible){handler.postDelayed(poll,5000);if(refreshOnOpen)fetchBookings(false);}
        return w;
    }
    private void clearTripWatch(){
        TripWatch w=tripWatch;tripWatch=null;
        if(w!=null){finishTripWait(w,false);if(w.confirmation!=null)w.confirmation.dismiss();w.panel.dismiss();}
    }
    private JSONObject findTrip(JSONArray rows,String id){
        if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null&&id.equals(r.optString("id")))return r;}
        return null;
    }
    private int tripGuard(TripWatch w,JSONObject current){
        if(current!=null&&w.state.equals(current.optString("status"))&&(w.scheduleRevision!=ScheduleAlert.revision(current)||!w.scheduleDate.equals(current.optString("date"))||!w.scheduleTime.equals(current.optString("time"))))return LiveTripGuard.CHANGED;
        return LiveTripGuard.check(w.state,w.assignment,w.quoting,w.canQuote,w.canRelease,current!=null,
            current==null?"":current.optString("status",""),current==null?"":current.optString("assignedDriverId",""),
            current!=null&&current.optBoolean("canQuote",false),current!=null&&current.optBoolean("canRelease",false));
    }
    private void validateTripWatch(JSONArray rows){
        TripWatch w=tripWatch;
        if(w==null||!w.panel.isShowing()||w.sending||!visible)return;
        int result=tripGuard(w,findTrip(rows,w.id));
        if(result!=LiveTripGuard.OK)invalidateTrip(w,result);
    }
    private void invalidateTrip(TripWatch w,int result){
        if(tripWatch!=w)return;
        finishTripWait(w,false);if(w.submit!=null)w.submit.setEnabled(false);
        tripWatch=null;
        if(w.confirmation!=null)w.confirmation.dismiss();
        w.panel.dismiss();
        if(!visible||isFinishing()||isDestroyed())return;
        if(liveTripNotice!=null)liveTripNotice.dismiss();
        boolean cancelled=result==LiveTripGuard.CANCELLED;
        AlertDialog notice=new AlertDialog.Builder(this)
            .setTitle(cancelled?"Solicitud cancelada":result==LiveTripGuard.MISSING?"Solicitud no disponible":"Solicitud actualizada")
            .setMessage((cancelled?"El traslado fue cancelado mientras lo estabas gestionando.":result==LiveTripGuard.MISSING?
                "El traslado ya no está disponible para tu cuenta. Puede haber sido cancelado o adjudicado a otro conductor.":
                "El horario, estado o asignación del traslado cambió. Volvé al listado para consultar los datos actuales antes de cotizar.")+"\n\n"+w.id)
            .setPositiveButton("Volver a solicitudes",(dialog,which)->{
                tab="solicitudes";subtab="nuevas";dashboard();fetchBookings(false);
            }).setCancelable(false).create();
        liveTripNotice=notice;
        notice.setOnDismissListener(dialog->{if(liveTripNotice==notice)liveTripNotice=null;scheduleRequestAlerts();});
        notice.show();
    }
    private void beginTripWait(TripWatch w,String phase){
        w.sending=true;if(w.submit!=null)w.submit.setEnabled(false);
        if(w.wait==null)w.wait=new OperationWait(this,phase);else w.wait.phase(phase);
    }
    private void tripWaitPhase(TripWatch w,String phase){if(w.wait!=null)w.wait.phase(phase);}
    private void finishTripWait(TripWatch w,boolean enable){
        if(w.wait!=null){w.wait.close();w.wait=null;}
        w.sending=false;if(enable&&w.submit!=null)w.submit.setEnabled(true);
    }
    private void operationApi(TripWatch w,String method,String path,JSONObject payload,Done done){
        apiOn(executor,method,path,payload,done,()->{
            if(tripWatch!=w)return;
            finishTripWait(w,false);w.panel.dismiss();
            message("La sesión cambió. Actualizá la reserva y verificá su estado antes de reintentar.");
            fetchBookings(false);
        });
    }
    private void withFreshTrip(TripWatch w,Runnable action){
        if(!BuildConfig.VIA_PRODUCTION){action.run();return;}
        if(tripWatch!=w||!w.panel.isShowing()||w.sending||!w.account.equals(staffUserId))return;
        beginTripWait(w,"Verificando estado de la reserva…");
        operationApi(w,"GET","/api/operator/requests",null,(status,response,error)->{
            if(tripWatch!=w||!w.panel.isShowing()||!w.account.equals(staffUserId)){finishTripWait(w,false);return;}
            if(status!=200){
                finishTripWait(w,true);
                message("No se pudo verificar el estado. No se envió ningún cambio. Intentá nuevamente.");return;
            }
            try{
                JSONArray fresh=new JSONArray(response);JSONObject current=findTrip(fresh,w.id);
                int result=tripGuard(w,current);
                if(result!=LiveTripGuard.OK){bookings=fresh;invalidateTrip(w,result);return;}
                if(!visible){finishTripWait(w,true);return;}
                action.run();
            }catch(Exception e){finishTripWait(w,true);message("No se pudo verificar la solicitud. No se envió ningún cambio.");}
        });
    }
    // The server rejected the write. Only a fresh, same-session feed may identify another booking.
    private void showQuoteConflicts(TripWatch watch,JSONArray rows){
        if(tripWatch!=watch||!watch.panel.isShowing()||!visible||!watch.account.equals(staffUserId))return;
        java.util.List<JSONObject> matches=QuoteSchedule.conflicts(findTrip(rows,watch.id),rows,watch.account);
        watch.confirmation=QuoteConflictSheet.show(this,matches,id->openQuoteConflict(watch,id));
    }
    private void openQuoteConflict(TripWatch watch,String conflictId){
        if(tripWatch!=watch||watch.sending||!watch.panel.isShowing()||!watch.account.equals(staffUserId))return;
        beginTripWait(watch,"Verificando el cruce de horario…");
        operationApi(watch,"GET","/api/operator/requests",null,(code,response,error)->{
            finishTripWait(watch,true);
            if(tripWatch!=watch||!watch.panel.isShowing()||!visible||!watch.account.equals(staffUserId))return;
            JSONArray fresh;
            try{
                if(code!=200)throw new org.json.JSONException("Unavailable");
                fresh=new JSONArray(response);
            }catch(org.json.JSONException invalid){
                message("No se pudo verificar el cruce. Tu propuesta sigue abierta.");return;
            }
            JSONObject target=findTrip(fresh,watch.id);
            int guard=tripGuard(watch,target);
            if(guard!=LiveTripGuard.OK){bookings=fresh;invalidateTrip(watch,guard);return;}
            for(JSONObject item:QuoteSchedule.conflicts(target,fresh,watch.account)){
                if(conflictId.equals(item.optString("id"))){
                    bookings=fresh;
                    details(item); // Replaces the quote watch with the normal guarded detail screen.
                    return;
                }
            }
            showQuoteConflicts(watch,fresh);
        });
    }
    private void styleQuoteBand(LinearLayout band,boolean selected){
        band.setSelected(selected);
        band.setBackground(dashboardBackdrop(selected?0xff0f9a83:0xfffffefa,selected?0xff087069:0xfff7efde,12,selected?0xff53c4b3:0xffe5dfd2));
        for(int n=0;n<band.getChildCount();n++)if(band.getChildAt(n) instanceof TextView)((TextView)band.getChildAt(n)).setTextColor(selected?Color.WHITE:INK);
    }

    private android.graphics.drawable.Drawable quoteGlyph(String kind,int color,int size){
        AlertGlyph glyph=new AlertGlyph(this,kind,color);int pixels=dp(size);glyph.layout(0,0,pixels,pixels);
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(pixels,pixels,android.graphics.Bitmap.Config.ARGB_8888);glyph.draw(new android.graphics.Canvas(bitmap));
        android.graphics.drawable.BitmapDrawable drawable=new android.graphics.drawable.BitmapDrawable(getResources(),bitmap);drawable.setBounds(0,0,pixels,pixels);return drawable;
    }
    private void quoteMetric(LinearLayout parent,String icon,String value,boolean compact){
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
        if(!compact){AlertGlyph glyph=new AlertGlyph(this,icon,TEAL_DARK);line.addView(glyph,new LinearLayout.LayoutParams(dp(16),dp(16)));}
        TextView amount=text(value,compact?11:13,INK,true);amount.setIncludeFontPadding(false);amount.setPadding(dp(compact?0:3),0,0,0);line.addView(amount,new LinearLayout.LayoutParams(0,-2,1));parent.addView(line,new LinearLayout.LayoutParams(-1,-2));
    }
    private Dialog approvedQuotePage(String id,LinearLayout[] sections){
        final boolean compact=tripCompact();
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page=column();page.setTag("approved-quote-page");
        page.setBackground(dashboardGradient(0xfffcfefe,0xffeff8f6,0,0));
        LinearLayout hero=column();hero.setPadding(dp(10),dp(compact?2:4),dp(10),dp(compact?3:5));
        hero.setBackground(dashboardBackdrop(0xfffcfefe,0xffdff2f3,0,0));
        LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=actionText("‹",TEAL_DARK,v->dialog.dismiss());back.setContentDescription("Volver al panel");back.setTextSize(26);back.setPadding(0,0,0,0);back.setMinHeight(0);back.setIncludeFontPadding(false);
        brand.addView(back,new LinearLayout.LayoutParams(dp(32),dp(compact?28:34)));
        LinearLayout identity=row();identity.setGravity(Gravity.CENTER);
        android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);
        identity.addView(logo,new LinearLayout.LayoutParams(dp(24),dp(24)));
        TextView name=text("Vía Traslados",compact?14:16,0xff10262a,true);name.setPadding(dp(5),0,0,0);identity.addView(name);
        brand.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        TextView badge=text("+ Nueva solicitud",compact?9:10,0xff075b50,true);
        badge.setPadding(dp(6),dp(4),dp(6),dp(4));badge.setBackground(bg(0xffe9f8f5,12,0xff89bfb3));brand.addView(badge);hero.addView(brand);
        LinearLayout title=row();title.setGravity(Gravity.CENTER_VERTICAL);
        int icon=compact?28:35;title.addView(dashboardIcon("tag",true,icon),new LinearLayout.LayoutParams(dp(icon),dp(icon)));
        LinearLayout words=column();words.setPadding(dp(8),0,0,0);compactLine(words,"Cotizar traslado",compact?18:21,INK,true,1);compactLine(words,id,11,MUTED,false,0);
        title.addView(words,new LinearLayout.LayoutParams(0,-2,1));hero.addView(title);page.addView(hero);
        ScrollView scroll=new ScrollView(this);scroll.setTag("approved-quote-scroll");scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout body=column();body.setFocusableInTouchMode(true);body.setPadding(dp(compact?8:10),dp(5),dp(compact?8:10),dp(3));body.setClipChildren(false);body.setClipToPadding(false);
        scroll.setClipToPadding(false);scroll.addView(body);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=column();footer.setPadding(dp(10),dp(5),dp(10),dp(8));footer.setBackgroundColor(0xfff3faf7);page.addView(footer);
        sections[0]=body;sections[1]=footer;dialog.setContentView(page);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);w.setStatusBarColor(0xfff8fcfd);w.setNavigationBarColor(0xfff3faf7);w.getDecorView().setSystemUiVisibility(w.getDecorView().getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
        return dialog;
    }

    private void quote(JSONObject item) {
        quote(item,(method,path,payload,reply)->api(method,path,payload,reply::call));
    }
    Dialog quote(JSONObject item,OperationalCenter.Api guideApi) {
        if(!item.optBoolean("canQuote",BuildConfig.VIA_PREVIEW||
            "admin".equals(staffRole))) {
            message("Esta solicitud aún no está habilitada para tu cuenta.");
            return null;
        }
        String id=item.optString("id","");
        LinearLayout[] views=new LinearLayout[2];
        Dialog panel=approvedQuotePage(id,views);
        TripWatch watch=watchTrip(panel,item,true);
        LinearLayout body=views[0],footer=views[1];
        final boolean compact=tripCompact();
        LinearLayout route=row();tripSurface(route,0xfff7fcfa,compact?5:8);
        LinearLayout points=column();
        approvedRoutePoint(points,"A","ORIGEN",item.optString("origin"),true);
        spacer(points,compact?1:5);
        approvedRoutePoint(points,"B","DESTINO",item.optString("destination"),false);
        if(compact){
            TextView originText=points.findViewWithTag("trip-route-address-A"),destinationText=points.findViewWithTag("trip-route-address-B");
            originText.setTextSize(11.5f);destinationText.setTextSize(11.5f);
        }
        route.addView(points,new LinearLayout.LayoutParams(0,-2,1));
        JSONObject measured=routeResults.get(id);
        if(measured==null)measured=item.optJSONObject("route");
        LinearLayout metrics=column();metrics.setGravity(Gravity.CENTER_VERTICAL);
        metrics.setPadding(dp(7),0,0,0);
        View separator=new View(this);separator.setBackgroundColor(0xffd4e6e0);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(1),-1);sp.leftMargin=dp(5);route.addView(separator,sp);
        double km=measured==null?Double.NaN:measured.optDouble("distanceKm",Double.NaN);
        int minutes=measured==null?-1:measured.optInt("durationMinutes",-1);
        quoteMetric(metrics,"pin",Double.isFinite(km)&&km>0?String.format(new java.util.Locale("es","UY"),"%.1f km",km):"— km",compact);
        spacer(metrics,compact?2:4);
        quoteMetric(metrics,"clock",minutes>0?minutes+" min":"— min",compact);
        route.addView(metrics,new LinearLayout.LayoutParams(dp(compact?60:88),-1));
        appendCard(body,route,tripGap(5));
        LinearLayout kindRow=row();kindRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView kindTitle=text("Tipo de traslado",compact?10:12,INK,true);kindRow.addView(kindTitle);
        String kind=item.optString("serviceType",item.optString("tripType",""));
        String normalized=kind.toLowerCase(java.util.Locale.ROOT);
        String kindLabel=normalized.equals("airport")||normalized.equals("aeropuerto")?"Aeropuerto":normalized.equals("interdepartmental")||normalized.equals("interdepartamental")?"Interdepartamental":"Sin clasificar";
        String[] kindLabels={"Aeropuerto","Interdepartamental","Con regreso"};
        TextView[] kinds=new TextView[3];
        for(int i=0;i<kinds.length;i++){
            TextView chip=text(kindLabels[i],compact?8.5f:10,TEAL_DARK,true);chip.setGravity(Gravity.CENTER);chip.setIncludeFontPadding(false);chip.setPadding(dp(3),dp(4),dp(3),dp(4));chip.setSingleLine(true);
            chip.setContentDescription("Clasificación: "+kindLabels[i]);kinds[i]=chip;
            LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(0,-2,i==1?1.4f:1f);kp.leftMargin=dp(3);kindRow.addView(chip,kp);
        }
        java.util.function.IntConsumer markKind=active->{for(int i=0;i<kinds.length;i++){kinds[i].setSelected(i==active);kinds[i].setBackground(bg(i==active?0xff087d70:0xfff8fcfa,12,0xffc5e3dc));kinds[i].setTextColor(i==active?Color.WHITE:TEAL_DARK);}};
        final int[] primaryKind={kindLabel.equals("Aeropuerto")?0:kindLabel.equals("Interdepartamental")?1:-1};markKind.accept(primaryKind[0]);
        appendCard(body,kindRow,tripGap(5));
        LinearLayout guideCard=column();tripSurface(guideCard,0xfff7fcfa,7);
        tripSection(guideCard,"coins","Tarifa de referencia");
        compactLine(guideCard,"Valores orientativos en pesos uruguayos",10,0xff52635e,false,5);
        LinearLayout bands=row();guideCard.addView(bands);
        appendCard(body,guideCard,tripGap(5));
        TextView info=text("Consultando tarifa orientativa…",compact?10:11,MUTED,false);info.setIncludeFontPadding(false);
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,-2);
        ip.topMargin=dp(4);
        body.addView(info,ip);
        spacer(body,compact?0:3);
        LinearLayout calc=column();tripSurface(calc,0xfff6fbf8,7);tripSection(calc,"calculator","Cómo se calculó");
        LinearLayout calculation=row();calculation.setGravity(Gravity.TOP);
        TextView breakdown=text("Detalle disponible cuando se calcula la ruta.",compact?10:11,0xff43554e,false);
        breakdown.setIncludeFontPadding(false);calculation.addView(breakdown,new LinearLayout.LayoutParams(0,-2,1.4f));
        View calcDivider=new View(this);calcDivider.setBackgroundColor(0xffd4e6e0);LinearLayout.LayoutParams cdp=new LinearLayout.LayoutParams(dp(1),-1);cdp.leftMargin=dp(5);cdp.rightMargin=dp(5);calculation.addView(calcDivider,cdp);
        LinearLayout returnBox=column();
        LinearLayout returnTitle=row();returnTitle.setGravity(Gravity.CENTER_VERTICAL);
        TextView rt=text("Regreso contratado",compact?9.5f:11,INK,true);rt.setIncludeFontPadding(false);returnTitle.addView(rt,new LinearLayout.LayoutParams(0,-2,1));returnBox.addView(returnTitle);
        TextView returnInfo=text("Sin segundo trayecto confirmado",compact?9:10,0xff52635e,false);
        returnInfo.setIncludeFontPadding(false);returnBox.addView(returnInfo);
        android.widget.Switch returnSwitch=new android.widget.Switch(this);
        returnSwitch.setContentDescription("Aplicar tarifa de regreso contratado");returnSwitch.setTag("quote-return-switch");returnSwitch.setVisibility(View.GONE);returnSwitch.setShowText(false);
        returnSwitch.setScaleX(compact?.8f:1f);returnSwitch.setScaleY(compact?.8f:1f);
        returnTitle.addView(returnSwitch,new LinearLayout.LayoutParams(dp(compact?35:42),dp(24)));
        final JSONObject[] returnCandidate={null};
        final String[] beforeReturn={""};
        TextView pairTotal=text("",compact?9:10,0xff075b50,true);pairTotal.setIncludeFontPadding(false);pairTotal.setVisibility(View.GONE);pairTotal.setTag("quote-return-total");returnBox.addView(pairTotal);
        calculation.addView(returnBox,new LinearLayout.LayoutParams(0,-2,1));
        calc.addView(calculation);appendCard(body,calc,tripGap(5));
        final JSONObject[] tariffConfig={null};
        final int[] extraAmounts={0,0,0},extraCounts={0,0,0};
        final boolean[] extraTrace={false};
        final String[] extraNames={"Peajes","Estacionamiento","Espera"};
        final Button[] extraButtons=new Button[3];
        LinearLayout extraCard=column();tripSurface(extraCard,0xfff6fbf8,6);tripSection(extraCard,"check","Extras · opcionales");
        LinearLayout extraRow=row();
        for(int i=0;i<3;i++){
            Button extra=button(extraNames[i],false,null);extra.setTextSize(compact?10:11);extra.setPadding(dp(3),0,dp(3),0);extra.setMinHeight(0);extra.setEnabled(false);
            extra.setContentDescription("Configurar "+extraNames[i].toLowerCase(java.util.Locale.ROOT));
            if(!compact){extra.setCompoundDrawables(quoteGlyph(new String[]{"toll","parking","clock"}[i],TEAL_DARK,15),null,null,null);extra.setCompoundDrawablePadding(dp(2));}
            LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,dp(compact?32:40),1);if(i>0)ep.leftMargin=dp(4);extraRow.addView(extra,ep);extraButtons[i]=extra;
        }
        extraCard.addView(extraRow);
        android.widget.CheckBox referral=new android.widget.CheckBox(this);referral.setTextSize(11);referral.setTextColor(TEAL_DARK);referral.setVisibility(View.GONE);referral.setTag("quote-referral");
        extraCard.addView(referral,new LinearLayout.LayoutParams(-1,-2));appendCard(body,extraCard,tripGap(4));
         LinearLayout amountBox=row();amountBox.setGravity(Gravity.CENTER_VERTICAL);
        amountBox.setPadding(dp(9),dp(compact?3:7),dp(9),dp(compact?3:7));amountBox.setBackground(dashboardBackdrop(0xff119b83,0xff08675e,14,0xff0b8b75));
        LinearLayout amountLabel=column();amountLabel.setPadding(0,0,dp(8),0);
        compactLine(amountLabel,"Importe al pasajero",compact?11:13,Color.WHITE,true,2);
        compactLine(amountLabel,"(UYU)",11,Color.WHITE,false,0);
        amountBox.addView(amountLabel,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout inputFrame=row();inputFrame.setGravity(Gravity.CENTER_VERTICAL);inputFrame.setPadding(dp(9),0,dp(5),0);inputFrame.setBackground(bg(Color.WHITE,11,0xff479d83));
        TextView currency=text("$",24,0xff08705a,true);inputFrame.addView(currency);
        EditText price=new EditText(this);
        price.setInputType(InputType.TYPE_CLASS_NUMBER);
        price.setSingleLine(true);price.setTextSize(compact?25:30);price.setTypeface(Typeface.DEFAULT,Typeface.BOLD);price.setHint("0");price.setTextColor(0xff152631);
        price.setContentDescription("Importe final al pasajero en pesos uruguayos");price.setTag("quote-edit-amount");
        price.setBackgroundColor(Color.TRANSPARENT);price.setPadding(dp(4),0,dp(4),0);
        inputFrame.addView(price,new LinearLayout.LayoutParams(0,dp(compact?39:48),1));
        TextView pencil=actionText("✎",0xff08705a,v->{price.requestFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(price,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
        pencil.setContentDescription("Editar importe");pencil.setText("");pencil.setPadding(dp(8),0,dp(8),0);pencil.setCompoundDrawables(quoteGlyph("edit",TEAL_DARK,20),null,null,null);inputFrame.addView(pencil,new LinearLayout.LayoutParams(dp(36),dp(compact?39:44)));
        amountBox.addView(inputFrame,new LinearLayout.LayoutParams(0,-2,1.45f));
        appendCard(footer,amountBox,tripGap(5));
        LinearLayout resultCard=row();resultCard.setGravity(Gravity.CENTER_VERTICAL);tripSurface(resultCard,0xffe4f6eb,compact?4:7);
        LinearLayout resultTitle=column();resultTitle.setGravity(Gravity.CENTER);
        TextView resultTitleText=text("Tu resultado",compact?9:11,INK,true);resultTitleText.setGravity(Gravity.CENTER);resultTitleText.setIncludeFontPadding(false);
        int ri=compact?18:22;resultTitle.addView(new AlertGlyph(this,"chart",TEAL_DARK),new LinearLayout.LayoutParams(dp(ri),dp(ri)));resultTitle.addView(resultTitleText,new LinearLayout.LayoutParams(-1,-2));
        resultCard.addView(resultTitle,new LinearLayout.LayoutParams(dp(compact?57:74),-2));
        LinearLayout totals=row();TextView grossText=text("—",compact?12:14,0xff18312b,true),feeText=text("—",compact?12:14,0xff18312b,true),financials=text("—",compact?13:17,0xff12643d,true);
        String[] resultLabels={"Cobrás al pasajero","Comisión","Neto estimado"};TextView[] resultValues={grossText,feeText,financials};
        for(int i=0;i<3;i++){
            LinearLayout cell=column();cell.setGravity(Gravity.CENTER);cell.setPadding(dp(2),dp(3),dp(2),dp(3));
            if(i==2)cell.setBackground(bg(0xffd8f3dd,9,0));
            TextView label=text(resultLabels[i],compact?8.5f:9.5f,i==2?0xff185c36:0xff43554e,i==2);label.setGravity(Gravity.CENTER);label.setIncludeFontPadding(false);cell.addView(label);
            resultValues[i].setGravity(Gravity.CENTER);resultValues[i].setIncludeFontPadding(false);cell.addView(resultValues[i]);
            totals.addView(cell,new LinearLayout.LayoutParams(0,-2,i==2?1.15f:1f));
        }resultCard.addView(totals,new LinearLayout.LayoutParams(0,-2,1));appendCard(footer,resultCard,tripGap(5));
        // The submission confirmation retains the assignment and acceptance explanation.

        Button submit=button("Enviar propuesta y tomar viaje  →",true,null);submit.setBackground(dashboardGradient(0xff149783,0xff075954,14,0));
        if(!compact){submit.setCompoundDrawables(quoteGlyph("send",Color.WHITE,21),null,null,null);submit.setCompoundDrawablePadding(dp(5));}
        footer.addView(submit,new LinearLayout.LayoutParams(-1,dp(compact?39:46)));
        watch.submit=submit;watch.info=info;
        final java.util.function.IntSupplier extrasTotal=()->extraAmounts[0]+extraAmounts[1]+extraAmounts[2];
        final java.util.function.LongSupplier currentPrice=()->{try{return Long.parseLong(price.getText().toString());}catch(Exception e){return 0;}};
        returnSwitch.setOnClickListener(v->{
            JSONObject candidate=returnCandidate[0];
            if(candidate==null||watch.sending){returnSwitch.setChecked(false);return;}
            if(returnSwitch.isChecked()){
                beforeReturn[0]=price.getText().toString();price.setText(String.valueOf(candidate.optInt("fareUyu")+extrasTotal.getAsInt()));
            }else{
                pairTotal.setVisibility(View.GONE);price.setText(beforeReturn[0]);
            }
        });
        for(int i=0;i<3;i++){
            final int index=i;
            extraButtons[i].setOnClickListener(v->{
                if(!extraTrace[0]||tariffConfig[0]==null||watch.sending)return;
                String key=index==0?"tollUyu":index==1?"parkingUyu":"waitPerMinuteUyu";
                int unit=tariffConfig[0].optInt(key,0);
                if(unit<=0)return;
                LinearLayout form=column();form.setPadding(dp(18),dp(8),dp(18),dp(5));
                addLine(form,"Referencia configurada: $ "+unit+(index==0?" por peaje":index==2?" por minuto":" por estacionamiento"),12,0xff43554e,false,6);
                EditText units=new EditText(this);units.setInputType(InputType.TYPE_CLASS_NUMBER);units.setSingleLine(true);
                units.setHint(index==0?"Cantidad de peajes":index==2?"Minutos de espera":"Estacionamiento: 0 o 1");units.setText(String.valueOf(index==1&&extraCounts[index]==0?1:extraCounts[index]));form.addView(units);
                if(index!=1)addLine(form,"La cantidad se multiplica por la referencia. Si la tarifa es cero, no suma.",11,0xff52635e,false,4);
                AlertDialog edit=new AlertDialog.Builder(this).setTitle(extraNames[index]).setView(form).setNegativeButton("Cancelar",null).setNeutralButton("Quitar",null).setPositiveButton("Aplicar",null).create();
                java.util.function.IntConsumer apply=count->{
                    int amount=Math.multiplyExact(count,unit);
                    long total=currentPrice.getAsLong()-extraAmounts[index]+amount;
                    if(total<0||total>10000000){message("Importe fuera de rango.");return;}
                    extraAmounts[index]=amount;extraCounts[index]=count;
                    extraButtons[index].setText(extraNames[index]+(amount>0?" $"+amount:""));
                    extraButtons[index].setSelected(amount>0);
                    price.setText(String.valueOf(total));edit.dismiss();
                };
                edit.show();edit.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->apply.accept(0));
                edit.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                    try{int count=Integer.parseInt(units.getText().toString());int limit=index==0?50:index==1?1:1440;if(count<0||count>limit)throw new IllegalArgumentException();
                        apply.accept(count);
                    }catch(Exception e){units.setError("Ingresá un valor válido.");}
                });
            });
        }
        final int[] feeBps={-1};
        final boolean[] amountEdited={false};
        price.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                amountEdited[0]=true;
                try{
                    long value=Long.parseLong(s.toString());
                    JSONObject linked=returnCandidate[0];
                    if(returnSwitch.isChecked()&&(linked==null||value!=linked.optInt("fareUyu")+extrasTotal.getAsInt()))returnSwitch.setChecked(false);
                    markKind.accept(returnSwitch.isChecked()?2:primaryKind[0]);
                    if(returnSwitch.isChecked()){
                        pairTotal.setText("Ambos: $ "+String.format(new java.util.Locale("es","UY"),"%,d",value+linked.optLong("outboundTotalUyu")));pairTotal.setVisibility(View.VISIBLE);
                    }else pairTotal.setVisibility(View.GONE);
                    for(int i=0;i<bands.getChildCount();i++){View band=bands.getChildAt(i);boolean selected=band.getTag() instanceof Integer&&((Integer)band.getTag()).longValue()+extrasTotal.getAsInt()==value;styleQuoteBand((LinearLayout)band,selected);}
                    grossText.setText("$ "+String.format(new java.util.Locale("es","UY"),"%,d",value));
                    if(feeBps[0]<0){feeText.setText("—");financials.setText("—");return;}
                    double fee=Math.round(value*feeBps[0]/100.0)/100.0;
                    java.util.Locale moneyLocale=new java.util.Locale("es","UY");
                    feeText.setText("$ "+String.format(moneyLocale,fee==Math.rint(fee)?"%,.0f":"%,.2f",fee));
                    double net=value-fee;financials.setText("$ "+String.format(moneyLocale,net==Math.rint(net)?"%,.0f":"%,.2f",net));
                }catch(Exception ignored){returnSwitch.setChecked(false);markKind.accept(primaryKind[0]);pairTotal.setVisibility(View.GONE);grossText.setText("—");feeText.setText("—");financials.setText("—");}
            }
            public void afterTextChanged(android.text.Editable s){}
        });
        guideApi.call("GET","/api/operator/requests/"+Uri.encode(id)+"/price-guide",null,
            (status,response,error)->{
            if(!panel.isShowing()||watch.sending)return;
            bands.removeAllViews();
            if(status!=200){
                if(status==404||status==403){submit.setEnabled(false);info.setText("Esta solicitud ya no está disponible para cotizar.");if(BuildConfig.VIA_PRODUCTION)fetchBookings(false);return;}
                info.setText("No hay guía disponible. Podés cotizar manualmente.");
                return;
            }
            try{
                JSONObject payload=new JSONObject(response);
                JSONObject guide=payload.optJSONObject("guide");
                if(!payload.optBoolean("canQuote",true)){
                    submit.setEnabled(false);
                    info.setText("Esta solicitud ya no se puede cotizar.");
                    if(BuildConfig.VIA_PRODUCTION)fetchBookings(false);
                    return;
                }
                JSONObject example=payload.optJSONObject("exampleAtSuggested");
                if(example!=null)feeBps[0]=example.optInt("commissionBps",-1);else feeBps[0]=payload.optInt("commissionBps",-1);
                if(feeBps[0]<0||feeBps[0]>5000)feeBps[0]=-1;
                if(guide==null){
                    if(price.getText().length()>0)price.setText(price.getText().toString());
                    info.setText("Todavía no está calculada la ruta. Ingresá una tarifa manual.");
                    return;
                }
                JSONObject special=guide.optJSONObject("specialRule");
                if(special!=null){String k=special.optString("kind");primaryKind[0]=k.equals("airport")?0:k.equals("interdepartmental")?1:-1;markKind.accept(primaryKind[0]);}
                int[] values={guide.optInt("minimum"),guide.optInt("suggested"),
                    guide.optInt("maximum")};
                String[] labels={"Referencia","Oferta recomendada","Tope sugerido"};
                for(int i=0;i<3;i++){
                    final int value=values[i];
                    LinearLayout box=column();
                    box.setPadding(dp(3),dp(compact?3:6),dp(3),dp(compact?3:6));

                    TextView title=text(labels[i],compact?8.5f:9,MUTED,true);title.setIncludeFontPadding(false);title.setMinLines(2);title.setMaxLines(2);
                    title.setGravity(Gravity.CENTER);
                    box.addView(title);
                    spacer(box,compact?1:3);
                    TextView sum=text("$ "+
                        String.format(new java.util.Locale("es","UY"),"%,d",value),
                        compact?16:20,i==1?TEAL_DARK:INK,true);sum.setIncludeFontPadding(false);
                    sum.setGravity(Gravity.CENTER);
                    box.addView(sum);
                    styleQuoteBand(box,false);
                    box.setTag(value);box.setFocusable(true);
                    box.setContentDescription(labels[i]+": "+value+" pesos. Usar esta tarifa.");
                    box.setOnClickListener(v->{returnSwitch.setChecked(false);price.setText(String.valueOf(value+extrasTotal.getAsInt()));});
                    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,i==1?1.15f:1f);
                    if(i>0)p.leftMargin=dp(7);
                    bands.addView(box,p);
                }
                if(!amountEdited[0]&&price.getText().length()==0&&values[1]>0)price.setText(String.valueOf(values[1]));else if(price.getText().length()>0)price.setText(price.getText().toString());
                if(payload.optInt("pricingVersion")==137&&guide.has("base")){
                    tariffConfig[0]=payload.optJSONObject("pricing");
                    extraTrace[0]=payload.optInt("extrasTraceVersion",0)==1;
                    int referralUyu=payload.optInt("referralCandidate",0);
                    if(extraTrace[0]&&referralUyu>0){referral.setText("Registrar derivación $ "+referralUyu+" · aparte, sin liquidar");referral.setVisibility(View.VISIBLE);}
                    else{referral.setChecked(false);referral.setVisibility(View.GONE);}
                    String[] extraKeys={"tollUyu","parkingUyu","waitPerMinuteUyu"};
                    for(int i=0;i<extraButtons.length;i++)extraButtons[i].setEnabled(extraTrace[0]&&tariffConfig[0]!=null&&tariffConfig[0].optInt(extraKeys[i],0)>0);
                    if(tariffConfig[0]!=null){
                        int low=100-tariffConfig[0].optInt("lowFactorBps",7500)/100,high=tariffConfig[0].optInt("highFactorBps",15500)/100-100;
                        ((TextView)((LinearLayout)bands.getChildAt(0)).getChildAt(0)).setText("Referencia\n(−"+low+" %)");
                        ((TextView)((LinearLayout)bands.getChildAt(2)).getChildAt(0)).setText("Tope sugerido\n(+"+high+" %)");
                        returnInfo.setText("Regreso: "+tariffConfig[0].optInt("returnFactorBps",5000)/100+" % de la ida. Sin ida compatible aceptada.");
                    }
                    JSONObject linked=payload.optJSONObject("returnCandidate");
                    if(payload.optInt("returnLinkVersion")==1&&extraTrace[0]&&linked!=null&&linked.optInt("fareUyu")>0&&!linked.optString("outboundId").isEmpty()&&linked.has("outboundRevision")){
                        returnCandidate[0]=linked;
                        returnInfo.setText("Ida aceptada: "+linked.optString("date")+" "+linked.optString("time")+"\nRegreso $ "+linked.optInt("fareUyu"));
                        returnSwitch.setVisibility(View.VISIBLE);
                    }
                    java.util.Locale locale=new java.util.Locale("es","UY");
                    double base=guide.optDouble("base"),distance=guide.optDouble("distance"),duration=guide.optDouble("time");
                    String minimum=guide.optBoolean("minimumApplied")?String.format(locale,"\nMínimo + $ %,.0f",Math.max(0,values[1]-base-distance-duration)):"";
                    breakdown.setText(String.format(locale,"Base por traslado   $ %,.0f\nKilometraje   $ %,.0f\nTiempo estimado   $ %,.0f%s\nTotal orientativo   $ %,d",base,distance,duration,minimum,values[1]));
                    if(special!=null)breakdown.setText("Regla especial · "+special.optString("label")+"\nTotal orientativo   $ "+String.format(locale,"%,d",values[1]));
                    info.setText(extraTrace[0]?"":"Extras no habilitados hasta disponer de registro seguro.");info.setVisibility(extraTrace[0]?View.GONE:View.VISIBLE);
                }else{breakdown.setText("El servidor todavía no informa el desglose. Usá los importes orientativos.");info.setText("No incluye peajes, esperas ni regreso vacío.");}
            }catch(Exception e){info.setText("No se pudo interpretar la guía. Cotizá manualmente.");}
        });
        submit.setOnClickListener(v->{
            final int value;
            final JSONObject selectedExtras,selectedReturn;
            final boolean selectedReferral=referral.isShown()&&referral.isChecked();
            try{
                value=Integer.parseInt(price.getText().toString().trim());
                if(value<1||value>10000000||value<=extrasTotal.getAsInt())throw new IllegalArgumentException();
                selectedExtras=extraTrace[0]?new JSONObject().put("tollCount",extraCounts[0]).put("parking",extraCounts[1]==1).put("waitMinutes",extraCounts[2]).put("tollUyu",extraAmounts[0]).put("parkingUyu",extraAmounts[1]).put("waitUyu",extraAmounts[2]):null;
                JSONObject linked=returnCandidate[0];
                selectedReturn=returnSwitch.isChecked()&&linked!=null?new JSONObject().put("outboundId",linked.getString("outboundId")).put("outboundRevision",linked.getLong("outboundRevision")):null;
            }catch(Exception e){message("Ingresá una tarifa válida en pesos uruguayos.");return;}
            AlertDialog confirm=new AlertDialog.Builder(this)
                .setTitle("Confirmar propuesta")
                .setMessage("Ofertar $ "+String.format(new java.util.Locale("es","UY"),"%,d",value)+
                    " UYU"+(extrasTotal.getAsInt()>0?" (incluye $ "+extrasTotal.getAsInt()+" de extras)":"")+" y adjudicarte este viaje. El pasajero todavía deberá aceptar tu propuesta."+(selectedReturn==null?"":" El regreso es una reserva independiente; la ida conserva su importe y estado.")+(selectedReferral?" La derivación queda registrada aparte, sin cobro ni descuento automático.":""))
                .setNegativeButton("Volver",null)
                .setPositiveButton("Enviar y tomar",null).create();
            watch.confirmation=confirm;
            confirm.show();
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
                if(watch.sending)return;
                confirm.dismiss();
                withFreshTrip(watch,()->{
                    submit.setEnabled(false);
                    try{
                        JSONObject patch=new JSONObject().put("status","quoted").put("price",value).put("scheduleRevision",watch.scheduleRevision);
                        if(selectedExtras!=null)patch.put("quoteExtras",selectedExtras);
                        if(selectedReturn!=null)patch.put("returnLink",selectedReturn);
                        if(selectedReferral)patch.put("referralAcknowledged",true);
                        tripWaitPhase(watch,"Enviando propuesta…");
                        operationApi(watch,"PATCH","/api/operator/requests/"+Uri.encode(id),patch,
                            (status,result,error)->{
                            if((BuildConfig.VIA_PRODUCTION||BuildConfig.VIA_DRIVER_PROFILE_QA)&&tripWatch!=watch){finishTripWait(watch,false);return;}
                            if(status==200){
                                finishTripWait(watch,false);
                                panel.dismiss();
                                message("Propuesta enviada. El viaje quedó asignado a tu cuenta.");
                                offerPassengerNotice(item,"quoted");
                                refreshAfterReservationMutation();
                            }else if(BuildConfig.VIA_PRODUCTION){
                                // Do not re-enable from a rejected write before checking current state.
                                tripWaitPhase(watch,"Verificando resultado…");
                                operationApi(watch,"GET","/api/operator/requests",null,(code,bodyText,problem)->{
                                    finishTripWait(watch,false);
                                    if(tripWatch!=watch||!watch.panel.isShowing()||!watch.account.equals(staffUserId))return;
                                    boolean verified=false;
                                    if(code==200)try{
                                        JSONArray fresh=new JSONArray(bodyText);
                                        int guard=tripGuard(watch,findTrip(fresh,id));
                                        if(guard!=LiveTripGuard.OK){bookings=fresh;invalidateTrip(watch,guard);return;}
                                        verified=true;
                                        submit.setEnabled(true);
                                        if(QuoteSchedule.rejected(status,error)){
                                            showQuoteConflicts(watch,fresh);
                                            return;
                                        }
                                    }catch(org.json.JSONException malformed){ /* Never link stale records. */ }
                                    if(!verified)info.setText("No pudimos verificar el estado. Volvé al listado antes de reintentar.");
                                    message(error.isEmpty()?"No se pudo confirmar el envío. Revisá el estado del traslado.":error);
                                    fetchBookings(false);
                                });
                            }else{finishTripWait(watch,true);message(error);fetchBookings(false);}
                        });
                    }catch(Exception e){finishTripWait(watch,true);message("No se pudo enviar la cotización.");}
                });
            });
        });
        return panel;
    }

    // Only after a committed operation. Dismissal never changes a booking.
    private void offerPassengerNotice(JSONObject item,String state){
        if(!BuildConfig.VIA_PRODUCTION||!visible||!commercialAvailable()||!QuoteShareCard.supports(state)||isFinishing()||isDestroyed())return;
        final String id=item.optString("id","");
        if(!id.matches("VIA-[A-Z0-9-]{3,80}"))return;
        final long session=sessionGeneration;
        final String account=staffUserId;
        final boolean quote="quoted".equals(state);
        PassengerNoticeUi.offer(this,quote,()->{
            if(session==sessionGeneration&&account.equals(staffUserId)&&visible&&commercialAvailable())preparePassengerNotice(id,state);
        });
    }

    private void preparePassengerNotice(String id,String state){
        if(!BuildConfig.VIA_PRODUCTION||!visible||!commercialAvailable()||guestCardWait!=null||!id.matches("VIA-[A-Z0-9-]{3,80}"))return;
        final CommercialShareFlow flow=commercialFlow();
        final OperationWait wait=new OperationWait(this,"Preparando tarjeta de WhatsApp…");
        guestCardWait=wait;
        apiOn(executor,"GET","/api/operator/requests?noticeFor="+Uri.encode(id),null,(status,body,error)->{
            wait.close();
            if(guestCardWait!=wait)return;
            guestCardWait=null;
            if(!visible||!flow.checkSession())return;
            if(status!=200){message("No pudimos verificar el viaje. Volvé a intentarlo desde el detalle.");return;}
            try{
                JSONObject current=findTrip(new JSONArray(body),id);
                if(current==null||!state.equals(current.optString("status"))){
                    message("El viaje cambió. Revisá el detalle antes de compartirlo.");return;
                }
                if(current.optBoolean("guest",false)){openGuestQuoteCard(current,state);return;}
                String phone=PassengerNotice.phone(current.optString("phone",""));
                if(phone.isEmpty()||current.isNull("email")||current.optString("email","").trim().isEmpty()){
                    message("No hay un contacto disponible para WhatsApp.");return;
                }
                if(!QuoteShareCard.shareable(current,"")){
                    message("No pudimos preparar la tarjeta. Revisá el contacto y el estado de la reserva.");return;
                }
                QuoteShareCard.show(this,current,"",flow);
            }catch(Exception ex){message("No pudimos abrir WhatsApp. Volvé a intentarlo desde el detalle.");}
        },()->{wait.close();if(guestCardWait==wait)guestCardWait=null;});
    }

    // Retrieve the server's current authorized quote and share link only after the committed change.
    private void openGuestQuoteCard(JSONObject item){openGuestQuoteCard(item,null);}
    private void openGuestQuoteCard(JSONObject item,String expectedState){
        if(BuildConfig.VIA_PREVIEW||BuildConfig.VIA_ONLINE_QA||BuildConfig.VIA_DRIVER_PROFILE_QA||!commercialAvailable()||!item.optBoolean("guest",false))return;
        final String id=item.optString("id","");
        if(!id.matches("VIA-[A-Z0-9-]{3,80}"))return;
        if(!visible||guestCardWait!=null)return;
        final CommercialShareFlow flow=commercialFlow();
        final OperationWait wait=new OperationWait(this,"Preparando tarjeta de WhatsApp…");guestCardWait=wait;
        apiOn(executor,"GET","/api/operator/requests/"+Uri.encode(id)+"/guest-quote-link",null,(status,result,error)->{
            wait.close();if(guestCardWait!=wait)return;guestCardWait=null;
            if(!visible||!flow.checkSession())return;
            if(status!=200){message(error.isEmpty()?"No se pudo preparar el enlace. Podés reintentar desde la reserva.":error);return;}
            try{
                JSONObject data=new JSONObject(result),booking=data.getJSONObject("booking");
                String link=data.isNull("link")?"":data.optString("link","");
                if(!id.equals(booking.optString("id"))||!QuoteShareCard.shareable(booking,link))throw new IllegalArgumentException();
                if(expectedState!=null&&!expectedState.equals(booking.optString("status"))){message("El estado cambió. Compartí la tarjeta actual desde el detalle.");return;}
                QuoteShareCard.show(this,booking,link,flow);
            }catch(Exception e){message("No se pudo abrir la tarjeta de esta reserva.");}
        },()->{wait.close();if(guestCardWait==wait)guestCardWait=null;});
    }

    private void confirmStatus(JSONObject item,String next,String title) {
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title)
          .setMessage("¿Confirmás este cambio de estado para " + item.optString("id") + "?")
          .setNegativeButton("Volver",null)
          .setPositiveButton("Confirmar",null).create();
        dialog.show();
        TripWatch watch=watchTrip(dialog,item,false,false);
        watch.submit=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        watch.submit.setOnClickListener(v->{
            withFreshTrip(watch,()->{
                try{
                    JSONObject patch=new JSONObject().put("status",next);
                    tripWaitPhase(watch,"Guardando cambio de estado…");
                    operationApi(watch,"PATCH","/api/operator/requests/"+Uri.encode(watch.id),patch,(status,result,error)->{
                        finishTripWait(watch,false);
                        dialog.dismiss();
                        if(status==200){
                            message("confirmed".equals(next)?"Servicio confirmado.":"Solicitud actualizada.");
                            offerPassengerNotice(item,next);
                            refreshAfterReservationMutation();
                        }else{
                            message("No se pudo confirmar el resultado. Actualizá y verificá el estado antes de reintentar."+(error.isEmpty()?"":" "+error));
                            refreshAfterReservationMutation();
                        }
                    });
                }catch(Exception e){finishTripWait(watch,true);message("No se pudo preparar la solicitud.");}
            });
        });
    }


    private EditText formInput(LinearLayout parent, String hint, int type) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setInputType(type);
        input.setTextSize(15);
        input.setPadding(dp(13), dp(8), dp(13), dp(8));
        input.setBackground(bg(LIGHT, 12, Color.rgb(212, 230, 226)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(53));
        p.bottomMargin = dp(11);
        parent.addView(input, p);
        return input;
    }

    private LinearLayout formContainer() {
        LinearLayout layout = column();
        layout.setPadding(dp(20), dp(12), dp(20), dp(7));
        return layout;
    }

    private void accountLogin() {
        LinearLayout form=formContainer();
        EditText phone=formInput(form,"Celular, por ejemplo 099 123 456",
            InputType.TYPE_CLASS_PHONE);
        EditText password=formInput(form,"Contraseña",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
            .setTitle("Acceso con celular")
            .setMessage("La dirección de correo se usa solamente para verificar la cuenta y recuperar el acceso.")
            .setView(form)
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Ingresar",(dialog,which)->{
                JSONObject p=new JSONObject();
                try{
                    p.put("phone",phone.getText().toString().trim());
                    p.put("password",password.getText().toString());
                }catch(Exception ignored){}
                password.setText("");
                signInPending();
                api("POST","/api/staff/login-phone",p,(status,result,error)->{
                    if(status==200){
                        try{
                            JSONObject response=new JSONObject(result);
                            JSONObject user=response.getJSONObject("user");
                            staffToken=response.getString("token");
                            staffRefreshToken=response.getString("refreshToken");
                            operatorKey=null;
                            staffRole=user.getString("role");
                            staffUserId=user.optString("id","");
                            JSONObject capabilities=user.optJSONObject("capabilities");
                            canManageRoles="admin".equals(staffRole)&&capabilities!=null&&capabilities.optBoolean("manageTeam",false);
                            staffName=user.optString("name","");rememberCommercialContact(user);
                            rememberActiveSession();
                            tab="solicitudes";
                            adminLoaded=false;
                            fetchBookings(true);
                            offerBiometric();
                        }catch(Exception e){
                            loginScreen();
                            message("No se pudo completar el ingreso.");
                        }
                    }else{
                        loginScreen();
                        new AlertDialog.Builder(this).setTitle("No se pudo ingresar")
                            .setMessage(error.isEmpty()?"Comprobá tu celular y contraseña.":error)
                            .setPositiveButton("Entendido",null).show();
                    }
                });
            }).show();
    }

    private void offerBiometric(){
        if(staffRefreshToken==null||!BiometricVault.supported(this)||biometricBusy())return;
        if(BiometricVault.belongsTo(this,staffUserId))return;
        // Legacy or other-account enrollment must be rebound only after password login.
        if(BiometricVault.hasBinding(this))BiometricVault.clear(this,"Cambio de cuenta");
        showBiometricOffer();
    }
    private Dialog showBiometricOffer(){
        final String account=staffUserId;
        final Dialog dialog=new Dialog(this);biometricOfferDialog=dialog;
        dialog.setOnDismissListener(d->{if(biometricOfferDialog==dialog)biometricOfferDialog=null;maybeLaunchBiometricEnrollment();});
        LinearLayout panel=column();panel.setBackground(AuthPremium.surface(this,3));panel.setPadding(dp(14),dp(12),dp(14),dp(14));
        LinearLayout top=row();top.setGravity(Gravity.CENTER_VERTICAL);top.setBackground(AuthPremium.surface(this,2));top.setPadding(dp(10),0,dp(5),0);
        android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);top.addView(logo,new LinearLayout.LayoutParams(dp(28),dp(28)));
        TextView brand=text("Vía Traslados",14,Color.WHITE,true);brand.setPadding(dp(8),0,0,0);top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));TextView close=actionText("×",Color.WHITE,v->dialog.dismiss());close.setTextSize(23);close.setContentDescription("Cerrar");top.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));panel.addView(top);spacer(panel,12);
        android.widget.FrameLayout emblem=new android.widget.FrameLayout(this);emblem.setBackground(bg(AuthPremium.DEEP,32,AuthPremium.GOLD));emblem.addView(new AlertGlyph(this,"fingerprint",0xfff0d58c),new android.widget.FrameLayout.LayoutParams(dp(38),dp(38),Gravity.CENTER));LinearLayout.LayoutParams center=new LinearLayout.LayoutParams(dp(58),dp(58));center.gravity=Gravity.CENTER;panel.addView(emblem,center);spacer(panel,8);
        TextView title=text("Ingresar con huella",19,AuthPremium.DEEP,true);title.setGravity(Gravity.CENTER);panel.addView(title);spacer(panel,6);
        TextView ask=text("¿Querés activar la huella para futuros ingresos?",14,INK,false);ask.setGravity(Gravity.CENTER);panel.addView(ask);spacer(panel,10);
        LinearLayout secure=row();secure.setPadding(dp(10),dp(9),dp(10),dp(9));secure.setBackground(bg(0xffe2f0f3,12,0));secure.addView(new AlertGlyph(this,"lock",TEAL_DARK),new LinearLayout.LayoutParams(dp(25),dp(28)));TextView explanation=text("Solo se guarda una sesión cifrada con Android Keystore; nunca tu contraseña.",12,INK,false);explanation.setPadding(dp(9),0,0,0);secure.addView(explanation,new LinearLayout.LayoutParams(0,-2,1));panel.addView(secure);spacer(panel,12);
        LinearLayout actions=row();Button later=button("Ahora no",false,v->dialog.dismiss());later.setTextSize(13);actions.addView(later,new LinearLayout.LayoutParams(0,dp(48),1));Button activate=button("Activar huella",true,v->{if(account.equals(staffUserId))saveBiometric();dialog.dismiss();});activate.setTextSize(13);activate.setBackground(AuthPremium.surface(this,2));LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(48),1.25f);right.leftMargin=dp(8);actions.addView(activate,right);panel.addView(actions);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);dialog.setContentView(scroll);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(380)),-2);w.setDimAmount(.42f);}
        return dialog;
    }

    private boolean biometricSavePending=false,biometricEnrollmentQueued=false;
    private Dialog biometricOfferDialog,biometricResultDialog;
    private long biometricEnrollmentGeneration;
    private String biometricEnrollmentAccount="";
    private boolean biometricBusy(){
        return biometricSavePending||biometricEnrollmentQueued||biometricLoginPending||
            (biometricOfferDialog!=null&&biometricOfferDialog.isShowing())||
            (biometricResultDialog!=null&&biometricResultDialog.isShowing());
    }
    private void saveBiometric(){
        if(staffToken==null||staffRefreshToken==null||staffUserId.isEmpty()){message("Ingresá primero con tu celular y contraseña.");return;}
        if(biometricSavePending||biometricEnrollmentQueued)return;
        biometricEnrollmentQueued=true;
        biometricEnrollmentGeneration=sessionGeneration;biometricEnrollmentAccount=staffUserId;
        maybeLaunchBiometricEnrollment();
    }
    private void maybeLaunchBiometricEnrollment(){
        if(!biometricEnrollmentQueued||biometricSavePending||!visible||!hasWindowFocus()||isDestroyed()||isFinishing()||
            (biometricOfferDialog!=null&&biometricOfferDialog.isShowing()))return;
        final long generation=biometricEnrollmentGeneration;final String account=biometricEnrollmentAccount;
        root.post(()->{
            if(!biometricEnrollmentQueued||biometricSavePending||!visible||!hasWindowFocus()||isDestroyed()||isFinishing())return;
            if(generation!=sessionGeneration||!account.equals(staffUserId)||staffToken==null||staffRefreshToken==null){biometricEnrollmentQueued=false;return;}
            biometricEnrollmentQueued=false;biometricSavePending=true;
            BiometricVault.save(this,account,staffRefreshToken,()->generation==sessionGeneration&&account.equals(staffUserId)&&staffToken!=null,(saved,detail)->{
                biometricSavePending=false;
                if(isDestroyed()||isFinishing()||generation!=sessionGeneration||!account.equals(staffUserId))return;
                boolean confirmed=saved&&BiometricVault.hasSavedFor(this,account);
                if(confirmed&&"ajustes".equals(tab))dashboard();
                AlertDialog.Builder result=new AlertDialog.Builder(this)
                    .setTitle(confirmed?"Huella vinculada correctamente":"No se activó la huella")
                    .setMessage(confirmed?"Tu cuenta quedó vinculada a la huella de este teléfono. Podés cerrar la aplicación o bloquear el acceso y volver a ingresar con huella.":"La huella todavía no quedó vinculada. "+detail)
                    .setPositiveButton(confirmed?"Entendido":"Reintentar",(d,w)->{if(!confirmed)saveBiometric();});
                if(!confirmed)result.setNegativeButton("Más tarde",null);
                biometricResultDialog=result.create();
                biometricResultDialog.setOnDismissListener(d->{biometricResultDialog=null;maybeLaunchBiometricEnrollment();scheduleRequestAlerts();schedulePermissionsGuide();});
                biometricResultDialog.show();
            });
        });
    }
    
    private boolean autoBiometricPending=false,biometricLoginPending=false;
    private void maybeAutoBiometric(){
        if(!autoBiometricPending||!visible||!hasWindowFocus()||staffToken!=null||isFinishing()||isDestroyed())return;
        final long generation=sessionGeneration;
        root.post(()->{if(autoBiometricPending&&!isDestroyed()&&!isFinishing()&&visible&&hasWindowFocus()&&staffToken==null&&sessionGeneration==generation)biometricLogin();});
    }
    private void biometricLogin(){
        if(biometricLoginPending||staffToken!=null||isFinishing()||isDestroyed())return;
        autoBiometricPending=false;biometricLoginPending=true;final long generation=sessionGeneration;
        final String enrolledOwner=BiometricVault.owner(this);
        BiometricVault.unlock(this,(refresh,error)->{
            biometricLoginPending=false;
            if(isDestroyed()||isFinishing()||generation!=sessionGeneration||staffToken!=null)return;
            if(refresh==null){if(error!=null)new AlertDialog.Builder(this).setTitle("Acceso con huella").setMessage(error).setPositiveButton("Entendido",null).show();return;}
            JSONObject payload=new JSONObject();
            try{payload.put("refreshToken",refresh);}catch(Exception ignored){}
            signInPending();
            api("POST","/api/staff/refresh",payload,(status,body,err)->{
                if(status==200){
                    try{
                        JSONObject data=new JSONObject(body);
                        JSONObject user=data.getJSONObject("user");
                        String actor=user.getString("id");
                        if(!enrolledOwner.isEmpty()&&!enrolledOwner.equals(actor)){BiometricVault.clear(this);loginScreen();message("La huella corresponde a otra sesión. Ingresá con contraseña.");return;}
                        staffToken=data.getString("token");
                        staffRefreshToken=data.optString("refreshToken",refresh);
                        operatorKey=null;
                        staffRole=user.getString("role");
                        staffUserId=user.optString("id","");
                        JSONObject capabilities=user.optJSONObject("capabilities");
                        canManageRoles="admin".equals(staffRole)&&capabilities!=null&&
                            capabilities.optBoolean("manageTeam",false);
                        staffName=user.optString("name","");rememberCommercialContact(user);
                        rememberActiveSession();
                        tab="admin".equals(staffRole)?"administrar":"viajes";
                        adminLoaded=false;
                        fetchBookings(true);
                    }catch(Exception e){loginScreen();message("No se pudo abrir la sesión.");}
                }else{
                    if(status==401||status==403){BiometricVault.clear(this,"Sesión biométrica revocada por el servidor");StaffSession.Saved active=StaffSession.read(this);if(active!=null&&refresh.equals(active.refresh))StaffSession.clear(this);}
                    loginScreen();
                    if(status!=401&&status!=403){message("No se pudo conectar. Tu acceso con huella se conserva.");return;}
                    new AlertDialog.Builder(this)
                        .setTitle("Reingreso necesario")
                        .setMessage("La sesión biométrica venció o fue revocada. Ingresá con tu celular y contraseña.")
                        .setPositiveButton("Entendido",null).show();
                }
            });
        });
    }

    private void verifyEmailDialog(String address) {
        LinearLayout page = authPage("PASO 02  /  02", "Confirmá tu correo",
            "Ingresá el código de seis cifras que enviamos a " + address +
            ". Podés seguir trabajando mientras llega.");
        LinearLayout notice = row();
        notice.setPadding(dp(12), dp(12), dp(12), dp(12));
        notice.setBackground(bg(SOFT, 12, 0));
        TextView note = text("✉   Código válido durante 10 minutos", 12, TEAL_DARK, false);
        notice.addView(note);
        page.addView(notice, new LinearLayout.LayoutParams(-1, -2));
        spacer(page, 27);
        EditText code = authField(page, "CÓDIGO DE VERIFICACIÓN", "·  ·  ·  ·  ·  ·",
            InputType.TYPE_CLASS_NUMBER, false);
        code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        code.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        Button check = button("Confirmar correo  →", true, null);
        check.setTextSize(15);
        page.addView(check, new LinearLayout.LayoutParams(-1, dp(52)));
        LinearLayout wait = authWaiting(page);
        TextView error = authError(page);

        check.setOnClickListener(v -> {
            String digits = code.getText().toString().trim();
            if (!digits.matches("[0-9]{6}")) {
                authErrorText(error, "Ingresá las seis cifras del correo.");
                return;
            }
            authErrorText(error, "");
            authBusy(wait, check, true, "Verificando tu código de forma segura…");
            JSONObject p = new JSONObject();
            try { p.put("email", address); p.put("code", digits); } catch(Exception ignored) {}
            api("POST", "/api/staff/verify-email", p, (status, body, reason) -> {
                authBusy(wait, check, false, "");
                if (status == 200) {
                    try {
                        JSONObject response = new JSONObject(body);
                        accountResult(response.optBoolean("accountReady", false),
                            response.optString("role", "driver"));
                    } catch(Exception ignored) { accountResult(false, "driver"); }
                } else {
                    code.setText("");
                    authErrorText(error, reason.isEmpty() ?
                        "El código no es válido o venció. Probá otra vez." : reason);
                }
            });
        });
        code.setOnEditorActionListener((v, actionId, event) -> {
            if(actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                check.performClick(); return true;
            }
            return false;
        });
        spacer(page, 19);
        LinearLayout links = row();
        TextView resend = actionText("Reenviar código", TEAL_DARK, v -> {
            authErrorText(error, "");
            resendCode(address, wait, check, error);
        });
        links.addView(resend, new LinearLayout.LayoutParams(0, dp(46), 1));
        TextView later = actionText("Más tarde", MUTED, v -> loginScreen());
        links.addView(later, new LinearLayout.LayoutParams(0, dp(46), 1));
        page.addView(links);
        spacer(page, 12);
        addLine(page, "Revisá también la carpeta de spam. No compartas el código con nadie.",
            12, MUTED, false, 0);
    }

    private void resendCode(String address, LinearLayout wait, Button button, TextView error) {
        authBusy(wait, button, true, "Solicitando otro código…");
        JSONObject p = new JSONObject();
        try { p.put("email", address); } catch(Exception ignored) {}
        api("POST", "/api/staff/resend-email", p, (status, body, reason) -> {
            authBusy(wait, button, false, "");
            if(status == 200) {
                try {
                    int seconds = new JSONObject(body).optInt("waitSeconds", 0);
                    authErrorText(error, seconds > 0 ?
                        "Ya se solicitó un código. Podés volver a intentarlo en " + seconds + " segundos." :
                        "Solicitud recibida. Si tu correo sigue pendiente, llegará un código.");
                } catch(Exception ignored) {
                    authErrorText(error, "Solicitud recibida. Revisá el correo.");
                }
            } else authErrorText(error, reason.isEmpty() ?
                "No pudimos solicitar otro código. Intentá nuevamente." : reason);
        });
    }

    private void askEmailForVerification() {
        LinearLayout page = authPage("VERIFICACIÓN", "Retomá tu registro",
            "Si ya creaste tu cuenta, ingresá el correo que utilizaste para continuar.");
        EditText email = authField(page, "CORREO ELECTRÓNICO", "nombre@correo.com",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, false);
        Button go = button("Continuar  →", true, v -> {
            String address = email.getText().toString().trim();
            if(address.contains("@") && address.contains("."))verifyEmailDialog(address);
            else message("Ingresá un correo electrónico válido.");
        });
        page.addView(go, new LinearLayout.LayoutParams(-1, dp(52)));
    }


    private void passwordResetStart(String previousPhone) {
        LinearLayout page = authPage("RECUPERAR ACCESO", "Tu contraseña",
            "Ingresá el celular con el que te registraste. Si tu cuenta tiene el correo confirmado, enviaremos allí un código de recuperación.");
        EditText phone = authField(page,"CELULAR","099 123 456",
            InputType.TYPE_CLASS_PHONE,false);
        phone.setText(previousPhone == null || previousPhone.trim().isEmpty() ?
            getSharedPreferences("via_preferences", MODE_PRIVATE).getString("last_phone", "") :
            previousPhone.trim());
        Button send = button("Enviar código  →",true,null);
        page.addView(send,new LinearLayout.LayoutParams(-1,dp(52)));
        LinearLayout wait = authWaiting(page);
        TextView error = authError(page);
        spacer(page,16);
        addLine(page, "Por seguridad, no indicamos si un celular está registrado. El código solamente llega al correo ya verificado.",
            12,MUTED,false,0);
        send.setOnClickListener(v->{
            String number=phone.getText().toString().trim();
            if(number.replaceAll("[^0-9]","").length()<9){
                authErrorText(error,"Ingresá un celular válido.");
                return;
            }
            authErrorText(error,"");
            authBusy(wait,send,true,"Preparando tu recuperación de forma segura…");
            JSONObject p=new JSONObject();
            try{p.put("phone",number);}catch(Exception ignored){}
            api("POST","/api/staff/password-reset/request",p,(status,body,reason)->{
                authBusy(wait,send,false,"");
                if(status==200){
                    getSharedPreferences("via_preferences", MODE_PRIVATE)
                        .edit().putString("last_phone",number).apply();
                    passwordResetConfirm(number);
                }else authErrorText(error,reason.isEmpty()?
                    "No pudimos solicitar el código. Intentá nuevamente." : reason);
            });
        });
    }

    private void passwordResetConfirm(String phone) {
        LinearLayout page=authPage("RECUPERAR ACCESO  /  02", "Creá una contraseña",
            "Si tu correo estaba verificado, recibirás un código de seis cifras. Ingresalo junto con tu nueva contraseña.");
        EditText code=authField(page,"CÓDIGO DE SEIS CIFRAS","·  ·  ·  ·  ·  ·",
            InputType.TYPE_CLASS_NUMBER,false);
        code.setFilters(new android.text.InputFilter[]{
            new android.text.InputFilter.LengthFilter(6)});
        EditText pass=authField(page,"NUEVA CONTRASEÑA","Mínimo 12 caracteres",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,true);
        EditText repeat=authField(page,"REPETIR CONTRASEÑA","Repetí la contraseña",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,true);
        Button update=button("Guardar contraseña  →",true,null);
        page.addView(update,new LinearLayout.LayoutParams(-1,dp(52)));
        LinearLayout wait=authWaiting(page);
        TextView error=authError(page);
        spacer(page,13);
        addLine(page,"El código vence en 10 minutos y solo puede usarse una vez. Revisá spam si no encontrás el correo.",
            12,MUTED,false,11);
        TextView resend=actionText("Solicitar otro código",TEAL_DARK,v->
            passwordResetStart(phone));
        page.addView(resend);
        update.setOnClickListener(v->{
            String digits=code.getText().toString().trim();
            String password=pass.getText().toString();
            if(!digits.matches("[0-9]{6}")){
                authErrorText(error,"Ingresá las seis cifras que recibiste.");
                return;
            }
            if(password.length()<12||password.length()>128){
                authErrorText(error,"Usá una contraseña de 12 a 128 caracteres.");
                return;
            }
            if(!password.equals(repeat.getText().toString())){
                authErrorText(error,"Las contraseñas no coinciden.");
                return;
            }
            authErrorText(error,"");
            authBusy(wait,update,true,"Guardando tu contraseña de forma segura…");
            JSONObject p=new JSONObject();
            try{
                p.put("phone",phone);
                p.put("code",digits);
                p.put("newPassword",password);
            }catch(Exception ignored){}
            api("POST","/api/staff/password-reset/confirm",p,(status,body,reason)->{
                authBusy(wait,update,false,"");
                pass.setText("");repeat.setText("");code.setText("");
                if(status==200){
                    BiometricVault.clear(this);
                    StaffSession.clear(this);
                    LinearLayout done=authPage("ACCESO RESTABLECIDO","Todo pronto.",
                        "Tu contraseña fue actualizada. Ya podés ingresar con tu celular y la nueva clave.");
                    LinearLayout success=card();
                    addLine(success,"✓  Contraseña cambiada",17,TEAL_DARK,true,8);
                    addLine(success,"Las sesiones anteriores se cerraron para proteger tu cuenta.",
                        13,MUTED,false,0);
                    appendCard(done,success,18);
                    done.addView(button("Ir a ingresar  →",true,x->loginScreen()),
                        new LinearLayout.LayoutParams(-1,dp(52)));
                } else authErrorText(error,reason.isEmpty()?
                    "El código es inválido o venció. Solicitá uno nuevo." : reason);
            });
        });
    }

    private void driverRegister() {
        LinearLayout page = authPage("PASO 01  /  02", "Creá tu cuenta",
            "Un registro simple, con tus datos personales. Después verificás tu correo para activar el acceso.");
        EditText name = authField(page, "NOMBRE Y APELLIDO", "Tu nombre completo",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, false);
        EditText phone = authField(page, "CELULAR", "099 123 456", InputType.TYPE_CLASS_PHONE, false);
        phone.setText(getSharedPreferences("via_preferences", MODE_PRIVATE).getString("last_phone", ""));
        EditText email = authField(page, "CORREO ELECTRÓNICO", "nombre@correo.com",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, false);
        EditText password = authField(page, "CONTRASEÑA", "Mínimo 12 caracteres",
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true);
        password.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        spacer(page, 2);
        Button submit = button("Crear cuenta  →", true, null);
        submit.setTextSize(15);
        page.addView(submit, new LinearLayout.LayoutParams(-1, dp(52)));
        LinearLayout wait = authWaiting(page);
        TextView error = authError(page);
        spacer(page, 14);
        addLine(page, "Tus datos se transmiten de forma segura. La cuenta solo se activa después de verificar el correo.",
            12, MUTED, false, 0);
        submit.setOnClickListener(v -> {
            String fullName=name.getText().toString().trim();
            String number=phone.getText().toString().trim();
            String address=email.getText().toString().trim();
            String secret=password.getText().toString();
            if(fullName.length()<3) { authErrorText(error,"Ingresá tu nombre completo."); return; }
            if(number.replaceAll("[^0-9]","").length()<9) {
                authErrorText(error,"Revisá el número de celular."); return;
            }
            if(!address.contains("@")||!address.contains(".")) {
                authErrorText(error,"Ingresá un correo válido."); return;
            }
            if(secret.length()<12) {
                authErrorText(error,"La contraseña debe tener al menos 12 caracteres."); return;
            }
            authErrorText(error, "");
            authBusy(wait, submit, true, "Creando tu cuenta y preparando el correo…");
            JSONObject p = new JSONObject();
            try {
                p.put("name", fullName);
                p.put("phone", number);
                p.put("email", address);
                p.put("password", secret);
            } catch(Exception ignored) {}
            api("POST", "/api/staff/register-phone", p, (status, body, reason) -> {
                authBusy(wait, submit, false, "");
                if(status == 201) {
                    getSharedPreferences("via_preferences", MODE_PRIVATE)
                        .edit().putString("last_phone",number).apply();
                    password.setText("");
                    verifyEmailDialog(address);
                    try {
                        if(!new JSONObject(body).optBoolean("emailSent", false))
                            message("La cuenta se creó, pero el correo no salió. Usá «Reenviar código».");
                    } catch(Exception ignored) {}
                } else {
                    authErrorText(error, reason.isEmpty() ?
                        "No pudimos completar el registro. Revisá los datos." : reason);
                }
            });
        });
        password.setOnEditorActionListener((v, actionId, event) -> {
            if(actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                submit.performClick();return true;
            }
            return false;
        });
    }

    private void bootstrapAdmin() {
        if(operatorKey==null){message("Se requiere la clave maestra.");return;}
        LinearLayout form=formContainer();
        EditText name=formInput(form,"Nombre y apellido del administrador",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText phone=formInput(form,"Celular del administrador",InputType.TYPE_CLASS_PHONE);
        EditText email=formInput(form,"Correo del administrador",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password=formInput(form,"Contraseña propia, mínimo 12 caracteres",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("Crear administrador principal")
            .setMessage("La cuenta requerirá validar el correo, pero después ingresarás usando tu celular y contraseña.")
            .setView(form)
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Crear administrador",(d,w)->{
                String address=email.getText().toString().trim();
                JSONObject p=new JSONObject();
                try{
                    p.put("name",name.getText().toString().trim());
                    p.put("phone",phone.getText().toString().trim());
                    p.put("email",address);
                    p.put("password",password.getText().toString());
                }catch(Exception ignored){}
                password.setText("");
                api("POST","/api/admin/bootstrap-phone",p,(status,body,error)->{
                    if(status==201){
                        message("Administrador creado. Ahora verificá tu correo.");
                        verifyEmailDialog(address);
                    }else new AlertDialog.Builder(this)
                        .setTitle("No se pudo crear")
                        .setMessage(error.isEmpty()?"Revisá los datos":error)
                        .setPositiveButton("Entendido",null).show();
                });
            }).show();
    }

    private void linkExistingAdmin(){
        if(operatorKey==null){message("Ingresá primero con la clave maestra.");return;}
        LinearLayout form=formContainer();
        EditText phone=formInput(form,"Tu número de celular",InputType.TYPE_CLASS_PHONE);
        EditText email=formInput(form,"Correo del administrador ya registrado",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        new AlertDialog.Builder(this).setTitle("Vincular celular a mi cuenta")
            .setMessage("Para el administrador creado con la versión anterior. Mantendrás la misma contraseña y confirmarás el correo.")
            .setView(form)
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Vincular",(d,w)->{
                String address=email.getText().toString().trim();
                JSONObject p=new JSONObject();
                try{
                    p.put("email",address);
                    p.put("phone",phone.getText().toString().trim());
                }catch(Exception ignored){}
                api("POST","/api/admin/link-phone",p,(status,body,error)->{
                    if(status==200){
                        try{
                            if(new JSONObject(body).optBoolean("emailVerificationRequired",false))
                                verifyEmailDialog(address);
                            else message("El celular ya estaba vinculado.");
                        }catch(Exception e){verifyEmailDialog(address);}
                    }else new AlertDialog.Builder(this).setTitle("No se pudo vincular")
                        .setMessage(error.isEmpty()?"Revisá los datos":error)
                        .setPositiveButton("Entendido",null).show();
                });
            }).show();
    }

    private void loadAdmin() {
        managedOperationalRoster=null;
        final String session=staffToken;
        api("GET", "/api/admin/drivers", null, (status, result, error) -> {
            if(!java.util.Objects.equals(session,staffToken)||!"admin".equals(staffRole))return;
            if (status != 200) { message(error.isEmpty()?"No se pudieron consultar conductores":error); return; }
            try { managedDrivers = new JSONObject(result).getJSONArray("drivers"); }
            catch (Exception e) { message("Lista de conductores inválida"); return; }
            if(BuildConfig.VIA_ONBOARD_QA&&"admin".equals(staffRole)){
                api("GET","/api/qa/driver-applications",null,
                    (code,body,problem)->{
                        if(code==200)try{
                            int next=new JSONObject(body).optInt("pending",0);
                            boolean changed=qaPendingCount!=next;
                            qaPendingCount=next;
                            if(changed&&"administrar".equals(tab)&&adminLoaded)
                                dashboard();
                        }catch(Exception ignored){}
                    });
            }
            api("GET", "/api/admin/settings", null, (code, data, err) -> {
                if(!java.util.Objects.equals(session,staffToken)||!"admin".equals(staffRole))return;
                if (code != 200) { canManageRoles=false;managedAdmins=new JSONArray();adminLoaded=true;if("administrar".equals(tab))dashboard();message("No se pudo consultar configuración");return; }
                try {
                    siteEnabled = new JSONObject(data).getBoolean("publicEnabled");
                    // La lista de administradores solamente se solicita si el
                    // servidor autorizó expresamente esa capacidad en la sesión.
                    managedAdmins = new JSONArray();
                    if(staffToken == null || !canManageRoles) {
                        if(staffToken==null){adminLoaded=true;if("administrar".equals(tab))dashboard();return;}
                        api("GET","/api/admin/team-directory",null,(directoryStatus,directoryResult,directoryError)->{
                            if(!java.util.Objects.equals(session,staffToken)||!"admin".equals(staffRole))return;
                            if(directoryStatus==200)try{managedAdmins=new JSONObject(directoryResult).getJSONArray("admins");}catch(Exception ignored){}
                            adminLoaded=true;if("administrar".equals(tab))dashboard();
                        });
                    } else api("GET", "/api/admin/team", null, (teamStatus, teamResult, teamError) -> {
                        if(!java.util.Objects.equals(session,staffToken)||!"admin".equals(staffRole))return;
                        if(teamStatus == 200) {
                            try {
                                JSONObject dataTeam = new JSONObject(teamResult);
                                managedAdmins = dataTeam.getJSONArray("admins");
                                canManageRoles = dataTeam.optBoolean("canManageRoles", false);
                            } catch(Exception ignored) { canManageRoles = false; }
                        }else{canManageRoles=false;managedAdmins=new JSONArray();}
                        if(canManageRoles&&staffToken!=null){
                            api("GET","/api/admin/operational-roster",null,(rosterStatus,rosterBody,rosterError)->{
                                if(!java.util.Objects.equals(session,staffToken)||!"admin".equals(staffRole)||!canManageRoles)return;
                                if(rosterStatus==200)try{managedOperationalRoster=new JSONObject(rosterBody).getJSONArray("drivers");}catch(Exception ignored){}
                                adminLoaded=true;if("administrar".equals(tab))dashboard();
                            });
                        }else{adminLoaded=true;if("administrar".equals(tab))dashboard();}
                    });
                } catch (Exception e) { canManageRoles=false;managedAdmins=new JSONArray();adminLoaded=true;if("administrar".equals(tab))dashboard();message("Configuración inválida"); }
            });
        });
    }

    private void openDriverAlertControls(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        LinearLayout[] panels=new LinearLayout[2];
        Dialog dialog=premiumPage("GESTIÓN DE CONDUCTORES","Alertas de nuevas solicitudes","Control por cuenta","Administración",panels);
        LinearLayout body=panels[0],footer=panels[1];
        addLine(body,"Consultando usuarios…",13,MUTED,false,8);
        footer.addView(button("Cerrar",false,v->dialog.dismiss()),new LinearLayout.LayoutParams(-1,dp(46)));
        api("GET","/api/admin/new-request-alerts",null,(code,result,error)->{
            if(!dialog.isShowing())return;
            body.removeAllViews();
            if(code!=200){addLine(body,error.isEmpty()?"No se pudo consultar el control de alertas.":error,13,ORANGE,false,8);return;}
            addLine(body,"Silenciá nuevos pedidos sin afectar cotizaciones, disponibilidad ni avisos de viajes asignados.",13,MUTED,false,13);
            try{
                JSONArray users=new JSONObject(result).getJSONArray("users");
                for(int i=0;i<users.length();i++){
                    JSONObject u=users.optJSONObject(i);if(u==null)continue;
                    final String id=u.getString("id"),name=u.optString("name","Conductor");
                    LinearLayout tile=card(),line=row(),words=new LinearLayout(this);words.setOrientation(LinearLayout.VERTICAL);
                    line.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                    addLine(words,name,15,INK,true,4);
                    final boolean[] saved={u.optBoolean("enabled",true)};
                    TextView state=text(saved[0]?"Alertas habilitadas":"Alertas silenciadas",12,saved[0]?TEAL_DARK:MUTED,false);words.addView(state);
                    android.widget.Switch sw=new android.widget.Switch(this);sw.setChecked(saved[0]);sw.setContentDescription("Alertas de nuevas solicitudes para "+name);
                    line.addView(sw);tile.addView(line);appendCard(body,tile,9);
                    final boolean[] reverting={false};
                    sw.setOnCheckedChangeListener((button,on)->{
                        if(reverting[0])return;sw.setEnabled(false);state.setText("Guardando…");
                        JSONObject payload=new JSONObject();try{payload.put("enabled",on);}catch(Exception e){sw.setEnabled(true);return;}
                        api("PATCH","/api/admin/new-request-alerts/"+Uri.encode(id),payload,(status,response,problem)->{
                            if(!dialog.isShowing())return;
                            boolean ok=false;try{ok=status==200&&new JSONObject(response).getBoolean("enabled")==on;}catch(Exception ignored){}
                            if(ok){saved[0]=on;if(id.equals(staffUserId))fetchBookings(false);}
                            else{reverting[0]=true;sw.setChecked(saved[0]);reverting[0]=false;message(problem.isEmpty()?"No se guardó el cambio":problem);}
                            state.setText(saved[0]?"Alertas habilitadas":"Alertas silenciadas");state.setTextColor(saved[0]?TEAL_DARK:MUTED);sw.setEnabled(true);
                        });
                    });
                }
            }catch(Exception e){addLine(body,"Respuesta inválida del servidor.",13,ORANGE,false,8);}
        });
    }

    private void openDashboardCommercial(){
        if(!"admin".equals(staffRole)&&!BuildConfig.VIA_DRIVER_PROFILE_QA)return;
        LinearLayout[] sections=new LinearLayout[2];Dialog dialog=premiumPage("","Operación y desarrollo","Herramientas comerciales y distribución","",sections);
        sections[1].setVisibility(View.GONE);
        LinearLayout body=sections[0];java.util.ArrayList<LinearLayout> tiles=new java.util.ArrayList<>();
        if(canManageRoles&&"admin".equals(staffRole)&&appUpdates!=null)tiles.add(dashboardTile("layers","Centro de versiones","V"+AppUpdateFlow.displayVersion(BuildConfig.VERSION_NAME),0xffeef4f7,()->{dialog.dismiss();openAppVersions();}));
        if(canManageRoles&&staffToken!=null)tiles.add(dashboardTile("bell","Alertas de nuevos viajes","Elegí quién recibe avisos",0xffeaf8f1,()->{dialog.dismiss();openDriverAlertControls();}));
        dashboardGrid(body,tiles);
        LinearLayout hotel=card();dashboardSurface(hotel,0xfffffaf0,0xffe6f6ed,14);hotel.setBackground(dashboardBackdrop(0xfffffaf0,0xffe6f6ed,16,0xffd6e8e3,"hotel"));
        LinearLayout words=column();words.setPadding(0,0,dp(86),0);
        dashboardHeading(words,"hotel","Presentación a hoteles","Personalizá una propuesta institucional y revisá su contenido.");hotel.addView(words);
        LinearLayout.LayoutParams action=new LinearLayout.LayoutParams(-1,dp(48));action.rightMargin=dp(82);
        hotel.addView(button("Propuesta comercial",true,v->{dialog.dismiss();openCommercialMail();}),action);appendCard(body,hotel,12);
        if(canManageRoles){
            LinearLayout service=card();dashboardSurface(service,Color.WHITE,0xffe1f5eb,13);
            dashboardHeading(service,"screen","Web de pasajeros",siteEnabled?"Servicio habilitado":"Servicio suspendido");
            addLine(service,siteEnabled?"Los pasajeros pueden consultar y solicitar traslados.":"Las solicitudes nuevas están detenidas.",12,MUTED,false,8);
            service.addView(button(siteEnabled?"Suspender solicitudes":"Reactivar servicio",!siteEnabled,v->{dialog.dismiss();confirmServiceSwitch();}),new LinearLayout.LayoutParams(-1,dp(48)));appendCard(body,service,12);
        }
    }

    private View compactProfile(String kind,String label,Runnable action){
        LinearLayout line=row();line.setGravity(Gravity.CENTER);line.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x20007872),dashboardGradient(Color.WHITE,0xffedf8f6,13,0xffc7dfdf),null));line.setElevation(dp(2));
        line.addView(new AlertGlyph(this,kind,TEAL_DARK),new LinearLayout.LayoutParams(dp(20),dp(20)));
        TextView words=text(label,13,TEAL_DARK,true);LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(-2,-2);w.leftMargin=dp(7);line.addView(words,w);
        line.setContentDescription(label);if(liveManagement()){ManagementExperience.surface(line,"person".equals(kind)?ManagementExperience.IVORY:ManagementExperience.ICE,13,"");ManagementExperience.click(line,action);}else line.setOnClickListener(v->action.run());line.setFocusable(true);return line;
    }
    // Remove redundant font padding, never shrink the configured font scale or clip labels.
    private void compactLine(LinearLayout parent,String label,float size,int color,boolean bold,int bottom){
        TextView view=text(label,size,color,bold);view.setIncludeFontPadding(false);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(bottom);parent.addView(view,p);
    }
    private LinearLayout compactTile(String kind,String title,String detail,int tint,Runnable action){return compactTile(kind,title,detail,tint,action,false);}
    private LinearLayout compactTile(String kind,String title,String detail,int tint,Runnable action,boolean premium){
        LinearLayout tile=row();dashboardSurface(tile,Color.WHITE,tint,5);
        if(premium){ManagementExperience.surface(tile,ManagementExperience.palette(kind),13,kind);tile.setElevation(dp(3));tile.setPadding(dp(7),dp(3),dp(5),dp(3));}
        tile.setMinimumHeight(dp(premium?48:50));int glyphColor="bell".equals(kind)||"settings".equals(kind)?0xffffd232:"calendar".equals(kind)?0xffffd8db:"layers".equals(kind)?0xff8cf6ff:Color.WHITE;View glyph=premium?("hotel".equals(kind)?ManagementReferenceArt.medallion(this,kind,Color.WHITE,0xffefb82c,0xffa97404,true):ManagementReferenceArt.glyph(this,kind,glyphColor,true)):dashboardIcon(kind,false,28);tile.addView(glyph,new LinearLayout.LayoutParams(dp(premium?34:28),dp(premium?34:28)));
        LinearLayout words=column();LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(0,-2,1);w.leftMargin=dp(5);
        int fg=premium&&!"hotel".equals(kind)?Color.WHITE:INK;int sub=premium&&!"hotel".equals(kind)?0xfff3fcff:premium?0xff172a2a:MUTED;
        compactLine(words,title,12,fg,true,0);compactLine(words,detail,premium?10.0f:10,sub,false,0);tile.addView(words,w);
        if(premium&&!"hotel".equals(kind)){for(int n=0;n<words.getChildCount();n++)if(words.getChildAt(n) instanceof TextView)((TextView)words.getChildAt(n)).setShadowLayer(dp(1),0,dp(1),0x66002332);}
        if(premium&&"hotel".equals(kind)){
            // Keep the subtitle clear of the bell without reducing its height.
            ((TextView)words.getChildAt(1)).setTextScaleX(.89f);
        }
        TextView arrow=text("›",19,premium?fg:TEAL_DARK,true);
        if(premium&&"hotel".equals(kind)){arrow.setTextColor(Color.WHITE);arrow.setShadowLayer(dp(2),0,dp(1),0xff4c3213);}
        arrow.setGravity(Gravity.CENTER);if(premium&&"layers".equals(kind)){FrameLayout end=new FrameLayout(this);end.addView(arrow,new FrameLayout.LayoutParams(-1,-1));managementVersionBadge=text("!",10,Color.WHITE,true);managementVersionBadge.setIncludeFontPadding(false);managementVersionBadge.setGravity(Gravity.CENTER);managementVersionBadge.setBackground(bg(0xffe52033,10,0xffff777c));managementVersionBadge.setVisibility(appUpdates!=null&&appUpdates.hasAuthorizedOffer()?View.VISIBLE:View.GONE);managementVersionBadge.setContentDescription("Nueva versión disponible");end.addView(managementVersionBadge,new FrameLayout.LayoutParams(dp(13),dp(13),Gravity.TOP|Gravity.RIGHT));tile.addView(end,new LinearLayout.LayoutParams(dp(15),dp(40)));}else tile.addView(arrow,new LinearLayout.LayoutParams(dp(premium?10:12),-2));
        tile.setContentDescription(title+". "+detail);if(premium)ManagementExperience.click(tile,action);else tile.setOnClickListener(v->action.run());tile.setFocusable(true);return tile;
    }
    private void compactPair(LinearLayout parent,View first,View second,int margin){
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);line.setClipChildren(false);line.setClipToPadding(false);
        line.addView(first,new LinearLayout.LayoutParams(0,-2,1));
        if(second!=null){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(7);line.addView(second,p);}
        appendCard(parent,line,margin);
    }
    private LinearLayout compactMetric(String kind,String value,String label,boolean attention){return compactMetric(kind,value,label,attention,false);}
    private LinearLayout compactMetric(String kind,String value,String label,boolean attention,boolean premium){
        LinearLayout tile=row();dashboardSurface(tile,Color.WHITE,0xffedf8f3,5);
        if(premium){ManagementExperience.surface(tile,attention?ManagementExperience.IVORY:"document".equals(kind)?ManagementExperience.METRIC:ManagementExperience.GREEN,13,"metric-"+kind);tile.setElevation(dp(3));tile.setPadding(dp(7),dp(4),dp(6),dp(4));}
        tile.setMinimumHeight(dp(48));View icon=premium?ManagementReferenceArt.medallion(this,kind,Color.WHITE,"people".equals(kind)?0xff19e629:0xff137e95,"people".equals(kind)?0xff00951d:0xff034852,true):dashboardIcon(kind,false,30);tile.addView(icon,new LinearLayout.LayoutParams(dp(premium?38:30),dp(premium?38:30)));
        LinearLayout words=column();LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(0,-2,1);w.leftMargin=dp(8);
        boolean dark=premium&&!attention&&"document".equals(kind);compactLine(words,value,premium?21:19,dark?Color.WHITE:attention?ORANGE:INK,true,0);compactLine(words,label,11,dark?Color.WHITE:premium?0xff122f2d:MUTED,false,0);tile.addView(words,w);return tile;
    }
    private void compactManage(LinearLayout content){
        LinearLayout heading=row();LinearLayout headingWords=column();compactLine(headingWords,"Gestión de traslados",20,0xff123c45,true,1);compactLine(headingWords,"Servicio, conductores y autorizaciones",10.5f,MUTED,false,0);heading.addView(headingWords,new LinearLayout.LayoutParams(0,-2,1));heading.addView(ManagementReferenceArt.ribbon(this),new LinearLayout.LayoutParams(dp(80),dp(25)));appendCard(content,heading,5);
        if(!adminLoaded){compactLine(content,"◌  Consultando estado del servicio…",13,0xff94651c,true,7);loadAdmin();return;}
        int pending=0,approved=0;
        for(int i=0;i<managedDrivers.length();i++){JSONObject d=managedDrivers.optJSONObject(i);if(d==null)continue;
            if("pending".equals(d.optString("status")))pending++;else if("approved".equals(d.optString("status")))approved++;}
        int operational=0;if(canManageRoles&&managedOperationalRoster!=null)for(int i=0;i<managedOperationalRoster.length();i++){JSONObject member=managedOperationalRoster.optJSONObject(i);if(member!=null&&member.optBoolean("eligible"))operational++;}
        compactPair(content,compactMetric("document",""+pending,"Por aprobar",pending>0,true),compactMetric("people",canManageRoles?(managedOperationalRoster==null?"—":""+operational):""+approved,canManageRoles?"Habilitados":"Conductores activos",false,true),5);
        if(canManageRoles){
            LinearLayout service=row();service.setClipChildren(false);service.setClipToPadding(false);
            LinearLayout web=row();web.setElevation(dp(3));web.setMinimumHeight(dp(48));web.setPadding(dp(4),dp(3),dp(6),dp(3));
            ManagementExperience.surface(web,ManagementExperience.AVAILABLE,13,"laptop");
            View photoSpace=new View(this);photoSpace.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);web.addView(photoSpace,new LinearLayout.LayoutParams(dp(48),dp(36)));
            LinearLayout words=column();words.setPadding(dp(2),0,0,0);
            compactLine(words,"WEB DE PASAJEROS",9.5f,Color.WHITE,true,0);
            compactLine(words,siteEnabled?"● Servicio activo":"● Servicio suspendido",10,siteEnabled?0xffdeffdf:0xffffd9a6,true,0);
            web.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            web.addView(ManagementReferenceArt.glyph(this,"external",Color.WHITE,false),new LinearLayout.LayoutParams(dp(16),dp(16)));
            web.setContentDescription("Abrir web de pasajeros. "+(siteEnabled?"Servicio activo":"Servicio suspendido"));web.setFocusable(true);ManagementExperience.click(web,()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://viatraslados.com")));}catch(RuntimeException e){message("No se pudo abrir la web de pasajeros.");}});
            web.setTag("management-service-web");service.addView(web,new LinearLayout.LayoutParams(0,dp(48),1));
            TextView toggle=actionText(siteEnabled?"Suspender solicitudes":"Reactivar servicio",Color.WHITE,null);toggle.setTextSize(11.5f);toggle.setIncludeFontPadding(false);toggle.setMinHeight(dp(48));toggle.setPadding(dp(7),dp(3),dp(5),dp(3));toggle.setTextColor(Color.WHITE);toggle.setElevation(dp(3));toggle.setCompoundDrawablePadding(dp(4));
            toggle.setCompoundDrawablesWithIntrinsicBounds(ManagementReferenceArt.compoundGlyph(this,siteEnabled?"pause":"check",0xffffe5a3,28),null,null,null);
            ManagementExperience.surface(toggle,siteEnabled?ManagementExperience.DANGER:ManagementExperience.AVAILABLE,13,"");ManagementExperience.click(toggle,this::confirmServiceSwitch);managementServiceTile=toggle;toggle.setTag("management-service-stop");
            LinearLayout.LayoutParams sw=new LinearLayout.LayoutParams(0,dp(48),1);sw.leftMargin=dp(7);service.addView(toggle,sw);appendCard(content,service,5);
        }
        java.util.ArrayList<LinearLayout> tiles=new java.util.ArrayList<>();
        if(canManageRoles&&"admin".equals(staffRole)&&staffToken!=null)tiles.add(compactTile("shield","Tráfico y seguridad","Visitas y protección",0xffe8f2f7,()->openTraffic(),true));
        if(canManageRoles&&"admin".equals(staffRole)&&appUpdates!=null)tiles.add(compactTile("layers","Centro de versiones","APK y distribución",0xffebf3f7,()->openAppVersions(),true));
        if("admin".equals(staffRole))tiles.add(compactTile("hotel","Presentación a hoteles","Propuesta institucional",0xfffaf4e8,()->openDashboardCommercial(),true));
        if(canManageRoles&&staffToken!=null)tiles.add(compactTile("bell","Alertas por conductor","Nuevas solicitudes",0xffe9f6f0,()->openDriverAlertControls(),true));
        tiles.add(compactTile("people","Equipo y conductores","Roles y autorizaciones",0xffeaf5f1,()->openCompactTeam(),true));
        if(canManageRoles&&staffToken!=null)tiles.add(compactTile("calculator","Despacho y tarifas","Precios y comisiones",0xffe8f1f7,()->openCompactDispatch(),true));
        if(canManageRoles&&staffToken!=null)tiles.add(compactTile("calendar","Centro de reservas","Supervisión de traslados",0xffe8f2f7,()->openReservationCenter(),true));
        if(canManageRoles&&staffToken!=null)tiles.add(compactTile("settings","Configuración operativa","Avisos y preparación",0xffe8f1f7,()->openOperationalPreparation(),true));
        for(LinearLayout tile:tiles){String label=String.valueOf(tile.getContentDescription());if(label.startsWith("Centro de versiones"))managementVersionTile=tile;if(label.startsWith("Equipo y conductores"))managementTeamTile=tile;}
        for(int i=0;i<tiles.size();i+=2)compactPair(content,tiles.get(i),i+1<tiles.size()?tiles.get(i+1):null,5);
        LinearLayout summary=row();dashboardSurface(summary,Color.WHITE,0xffedf8f3,0);
        if(canManageRoles){summary.addView(referenceSummaryMetric("shield",""+managedAdmins.length(),"Administradores"),new LinearLayout.LayoutParams(0,-2,.94f));View divider=new View(this);divider.setBackgroundColor(0xff8fc5cc);summary.addView(divider,new LinearLayout.LayoutParams(dp(1),dp(23)));}
        summary.addView(referenceSummaryMetric("people",canManageRoles?(managedOperationalRoster==null?"—":""+operational):""+managedDrivers.length(),canManageRoles?"Habilitados para conducir":"Conductores"),new LinearLayout.LayoutParams(0,-2,1.06f));
        ManagementExperience.surface(summary,ManagementExperience.ICE,14,"");ManagementExperience.click(summary,this::openCompactTeam);summary.setFocusable(true);summary.setContentDescription("Consultar equipo y conductores");appendCard(content,summary,2);
    }
    private LinearLayout referenceSummaryMetric(String kind,String value,String label){LinearLayout part=row();part.setPadding(dp(6),dp(3),dp(5),dp(3));part.setMinimumHeight(dp(42));part.addView(ManagementReferenceArt.medallion(this,kind,0xff07503d,0xffeffff7,0xff8adbc2,false),new LinearLayout.LayoutParams(dp(34),dp(34)));LinearLayout words=row();words.setPadding(dp(6),0,0,0);TextView number=text(value,19,0xff142c2c,true);number.setIncludeFontPadding(false);words.addView(number,new LinearLayout.LayoutParams(-2,-2));TextView caption=text(label,10.6f,0xff122829,true);caption.setIncludeFontPadding(false);caption.setPadding(dp(4),0,0,0);words.addView(caption,new LinearLayout.LayoutParams(0,-2,1));part.addView(words,new LinearLayout.LayoutParams(0,-2,1));return part;}
    private void openCompactDispatch(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        LinearLayout[] sections=new LinearLayout[2];Dialog panel=premiumPage("","Despacho y tarifas","Configuración económica y operativa","",sections);sections[1].setVisibility(View.GONE);
        LinearLayout body=sections[0];LinearLayout hero=card();dashboardSurface(hero,0xff00675e,0xff139781,14);
        addLine(hero,"GESTIÓN COMERCIAL",10,0xffd2efe8,true,6);addLine(hero,"Despacho y tarifas",22,Color.WHITE,true,4);addLine(hero,"Configuración económica y operativa",12,Color.WHITE,false,0);appendCard(body,hero,12);
        appendCard(body,compactTile("people","Socios, contratados y permisos","Modalidades y acceso a solicitudes",0xffeaf5ef,()->{panel.dismiss();openCommercialDashboard();}),8);
        appendCard(body,compactTile("calculator","Tarifas sugeridas","Parámetros de precios",0xffeaf3f8,()->{panel.dismiss();openPricingSettings();}),8);
        appendCard(body,compactTile("percent","Comisiones","Condiciones comerciales por conductor",0xfffaf4e8,()->{panel.dismiss();openCommercialDashboard();}),8);
        appendCard(body,compactTile("wallet","Liquidaciones","Comisiones devengadas y saldos",0xffeaf5ef,()->{panel.dismiss();openCommissionLedger();}),8);

    }
    private void openCompactTeam(){
        if(!"admin".equals(staffRole)||staffToken==null||!adminLoaded)return;
        if(!canManageRoles){renderCompactTeam(null);return;}
        if(managementTeamWait!=null)return;managementTeamWait=startManagementWait(managementTeamTile);final ManagementExperience.Wait indicator=managementTeamWait;
        final String account=staffUserId;final String session=staffToken;
        api("GET","/api/admin/operational-roster",null,(code,response,error)->{
            endManagementWait(indicator,code==200);if(managementTeamWait==indicator)managementTeamWait=null;
            if(!account.equals(staffUserId)||!java.util.Objects.equals(session,staffToken)||!canManageRoles)return;
            JSONArray roster=null;if(code==200)try{roster=new JSONObject(response).getJSONArray("drivers");}catch(Exception ignored){}
            renderCompactTeam(roster);
        });
    }
    private void renderCompactTeam(JSONArray roster){
        LinearLayout[] sections=new LinearLayout[2];Dialog panel=premiumPage("","Equipo y conductores","Servicio, permisos y equipo habilitado","",sections);sections[1].setVisibility(View.GONE);
        LinearLayout content=sections[0];
        if(managedAdmins.length()>0){
            LinearLayout heading=row();heading.addView(dashboardIcon("people",false,36),new LinearLayout.LayoutParams(dp(36),dp(36)));
            LinearLayout labels=column();LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(0,-2,1);headingParams.leftMargin=dp(8);
            compactLine(labels,"Administradores",19,INK,true,2);compactLine(labels,"Equipo de administración del servicio",12,MUTED,false,0);heading.addView(labels,headingParams);
            TextView total=text(""+managedAdmins.length(),14,0xff215e7b,true);total.setPadding(dp(12),dp(5),dp(12),dp(5));total.setBackground(bg(0xffdceef5,14,0));heading.addView(total);content.addView(heading);spacer(content,9);
            LinearLayout group=card();dashboardSurface(group,Color.WHITE,0xfff1f8fb,6);
            for(int i=0;i<managedAdmins.length();i++){
                JSONObject admin=managedAdmins.optJSONObject(i);if(admin==null)continue;
                LinearLayout person=row();dashboardSurface(person,0xfff8fcfd,0xffe2f1f6,9);
                String id=admin.optString("id"),name=admin.optString("name","Administrador"),phone=admin.optString("phone","");
                if(!phone.contains("*")&&phone.length()>4)phone=phone.substring(0,phone.length()-4)+"****";
                person.addView(dashboardIcon("person",false,36),new LinearLayout.LayoutParams(dp(36),dp(36)));
                LinearLayout details=column();LinearLayout.LayoutParams personSpace=new LinearLayout.LayoutParams(0,-2,1);personSpace.leftMargin=dp(9);
                compactLine(details,name,14,INK,true,2);if(!phone.isEmpty()&&!"null".equals(phone))compactLine(details,phone,12,MUTED,false,3);
                JSONObject operational=null;if(roster!=null)for(int n=0;n<roster.length();n++){JSONObject member=roster.optJSONObject(n);if(member!=null&&id.equals(member.optString("id"))){operational=member;break;}}
                final JSONObject member=operational;
                TextView role=text(member!=null&&member.optBoolean("eligible")?"Administrador · Conductor":"Administrador",11,0xff215e7b,true);role.setPadding(dp(7),dp(3),dp(7),dp(3));role.setBackground(bg(0xffdceef5,12,0));details.addView(role,new LinearLayout.LayoutParams(-2,-2));
                person.addView(details,personSpace);
                TextView menu=actionText("⋮",0xff215e7b,null);menu.setTextSize(20);menu.setContentDescription("Opciones de "+name);
                menu.setBackground(ripple(0xffe0f0f5,0,12));menu.setOnClickListener(v->{
                    android.widget.PopupMenu popup=new android.widget.PopupMenu(this,menu);
                    popup.getMenu().add("Ver ficha").setOnMenuItemClickListener(m->{openAdminMember(admin,member);return true;});
                    if(canManageRoles&&!id.isEmpty()&&!id.equals(staffUserId))popup.getMenu().add("Retirar permiso de administración").setOnMenuItemClickListener(m->{panel.dismiss();confirmTeamRole(id,name,"driver");return true;});
                    popup.show();
                });person.addView(menu,new LinearLayout.LayoutParams(dp(48),dp(48)));appendCard(group,person,i+1<managedAdmins.length()?6:0);
            }
            appendCard(content,group,12);
        }else if(!canManageRoles){
            compactLine(content,"Administradores",19,INK,true,4);
            compactLine(content,"Directorio del equipo no disponible",12,MUTED,false,10);
        }
        LinearLayout headerDrivers=row();
        headerDrivers.addView(dashboardIcon("car",false,36),new LinearLayout.LayoutParams(dp(36),dp(36)));
        TextView title=text("Conductores sin rol administrativo",16,INK,true);title.setPadding(dp(8),0,0,0);
        headerDrivers.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView counts=text(managedDrivers.length()+" registrados",12,0xff896126,true);counts.setPadding(dp(9),dp(5),dp(9),dp(5));counts.setBackground(bg(0xfff6e9cc,14,0));
        headerDrivers.addView(counts);
        content.addView(headerDrivers);
        spacer(content,11);
        if(managedDrivers.length()==0){
            LinearLayout empty=card();dashboardSurface(empty,0xfffffcf6,0xfff5e8cd,12);
            dashboardHeading(empty,"people","Sin conductores adicionales","");
            addLine(empty,roster==null?"Los administradores figuran arriba. Habilitación operativa aún no consultada.":"Los administradores habilitados para conducir figuran arriba. Las nuevas solicitudes aparecerán aquí.",
                13,MUTED,false,0);
            appendCard(content,empty,13);
        }
        for(int i=0;i<managedDrivers.length();i++){
            JSONObject driver=managedDrivers.optJSONObject(i);
            if(driver==null)continue;
            String id=driver.optString("id"),status=driver.optString("status");
            boolean verified=driver.optBoolean("emailVerified",false);
            LinearLayout c=card();dashboardSurface(c,Color.WHITE,0xfff0f8f4,13);
            LinearLayout upper=row();
            TextView name=text(driver.optString("name","Sin nombre"),16,INK,true);
            upper.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            TextView statusTag=text("pending".equals(status)?"PENDIENTE":
                "approved".equals(status)?"ACTIVO":"revoked".equals(driver.optString("lifecycle"))?"REVOCADO":"BLOQUEADO",11,
                "approved".equals(status)?TEAL_DARK:ORANGE,true);
            statusTag.setPadding(dp(7),dp(5),dp(7),dp(5));
            statusTag.setBackground(bg("approved".equals(status)?SOFT:
                Color.rgb(255,245,234),12,0));
            upper.addView(statusTag);
            c.addView(upper);
            spacer(c,8);
            addLine(c,driver.optString("phone","Sin celular"),13,INK,false,3);
            addLine(c,driver.optString("email",""),12,MUTED,false,5);
            JSONObject vehicle=driver.optJSONObject("vehicle");
            if(vehicle!=null&&!vehicle.optString("plate","").isEmpty()&&
                !"null".equals(vehicle.optString("plate"))){
                addLine(c,vehicle.optString("make","")+" "+vehicle.optString("model","")+
                    " · "+vehicle.optString("plate"),12,TEAL_DARK,true,8);
            }else addLine(c,"Vehículo sin registrar",12,MUTED,false,8);
            addLine(c,verified?"✓ Correo verificado":"• Correo pendiente de verificación",
                12,verified?TEAL:ORANGE,false,13);
            String target="approved".equals(status)?"blocked":"approved";
            String action="approved".equals(status)?"Bloquear acceso":"Aprobar conductor";
            Button control=button(action,!"approved".equals(status),
                v->{panel.dismiss();confirmDriverStatus(id,driver.optString("name"),target);});
            if("approved".equals(target)&&!verified){
                control.setEnabled(false);
                control.setAlpha(0.45f);
            }
            c.addView(control,new LinearLayout.LayoutParams(-1,dp(44)));
            if(canManageRoles){spacer(c,8);c.addView(button("Revocar o eliminar conductor",false,v->{panel.dismiss();driverLifecycleDialog(driver);}),new LinearLayout.LayoutParams(-1,dp(44)));}
            if(canManageRoles && "approved".equals(status) && verified) {
                spacer(c,8);
                Button delegate=button("Nombrar administrador",false,
                    v->{panel.dismiss();confirmTeamRole(id,driver.optString("name"),"admin");});
                c.addView(delegate,new LinearLayout.LayoutParams(-1,dp(44)));
            }
            if("approved".equals(status)){
                spacer(c,8);
                c.addView(button("Editar vehículo y capacidad",false,
                    v->{panel.dismiss();editDriverVehicle(driver);}),new LinearLayout.LayoutParams(-1,dp(44)));
            }
            appendCard(content,c,10);
        }

        spacer(content,5);LinearLayout note=card();dashboardSurface(note,0xfff4f9fc,0xffe4f0f7,9);compactLine(note,"ⓘ  Los conductores bloqueados pierden acceso a sus viajes y a las sesiones con huella.",12,0xff36566c,false,0);appendCard(content,note,8);
    }

    private void openAdminMember(JSONObject admin,JSONObject member){
        LinearLayout[] sections=new LinearLayout[2];Dialog panel=premiumPage("","Ficha del integrante",admin.optString("name","Administrador"),"",sections);
        LinearLayout body=sections[0],footer=sections[1];
        LinearLayout info=card();dashboardSurface(info,Color.WHITE,0xffe2f1f6,12);
        addLine(info,admin.optString("name","Administrador"),19,INK,true,8);
        addLine(info,"Administrador",13,TEAL_DARK,true,6);
        String phone=admin.optString("phone","");if(!phone.isEmpty()&&!"null".equals(phone)){if(!phone.contains("*")&&phone.length()>4)phone=phone.substring(0,phone.length()-4)+"****";addLine(info,phone,13,MUTED,false,6);}
        appendCard(body,info,10);
        LinearLayout driving=card();dashboardSurface(driving,Color.WHITE,0xffeaf5f1,12);
        addLine(driving,"HABILITACIÓN OPERATIVA",11,TEAL_DARK,true,8);
        if(member==null)addLine(driving,"No se pudo verificar la habilitación operativa.",13,MUTED,false,4);
        else{
            addLine(driving,member.optBoolean("eligible")?"Conductor habilitado":"Habilitación pendiente de verificación",15,member.optBoolean("eligible")?TEAL_DARK:ORANGE,true,6);
            addLine(driving,member.optBoolean("emailVerified")?"Correo verificado":"Correo sin verificar",12,MUTED,false,5);
            addLine(driving,"Modalidad interna: socio · sin comisión",13,INK,false,6);
            JSONObject vehicle=member.optJSONObject("vehicle");String plate=vehicle==null?"":vehicle.optString("plate","");
            addLine(driving,plate.isEmpty()||"null".equals(plate)?"Vehículo sin registrar":vehicle.optString("make","")+" "+vehicle.optString("model","")+" · "+plate,13,INK,false,5);
        }
        appendCard(body,driving,10);
        addLine(body,"La versión instalada y la actividad del integrante requieren una consulta de diagnóstico independiente.",12,MUTED,false,8);
        footer.addView(button("Cerrar",false,v->panel.dismiss()),new LinearLayout.LayoutParams(-1,dp(46)));
    }

    private void manage(LinearLayout content) {
        if(!"admin".equals(staffRole)){
            addLine(content,"Acceso restringido",19,ORANGE,true,0);
            return;
        }
        if(MobilityQaUi.available(BuildConfig.VIA_PRODUCTION,mobilityQaActor()))
            content.addView(button("Movilidad personalizada · QA",false,v->MobilityQaUi.open(this,BuildConfig.VIA_PRODUCTION,this::mobilityQaActor,null)));
        if(BuildConfig.VIA_DRIVER_PROFILE_QA){addLine(content,"Administración",23,INK,true,8);content.addView(button("Gestionar fichas de conductores",true,v->driverProfile.reviewList()),new LinearLayout.LayoutParams(-1,dp(50)));spacer(content,10);content.addView(button("Propuesta comercial",true,v->openCommercialMail()),new LinearLayout.LayoutParams(-1,dp(50)));spacer(content,10);content.addView(button("Solicitudes",false,v->{tab="solicitudes";dashboard();}),new LinearLayout.LayoutParams(-1,dp(50)));return;}
        if(compactManagement()){compactManage(content);return;}
        addLine(content,"Gestión de traslados",24,INK,true,3);
        addLine(content,"Servicio, conductores y autorizaciones",12,MUTED,false,12);
        if(!adminLoaded){
            LinearLayout loading=card();
            addLine(loading,"Consultando estado del servicio…",14,MUTED,false,0);
            appendCard(content,loading,15);
            loadAdmin();
            return;
        }

        int pending=0,approved=0,blocked=0;
        for(int i=0;i<managedDrivers.length();i++){
            JSONObject d=managedDrivers.optJSONObject(i);
            if(d==null)continue;
            String status=d.optString("status");
            if("pending".equals(status))pending++;
            else if("approved".equals(status))approved++;
            else blocked++;
        }
        LinearLayout stats=row();
        stats.addView(dashboardMetric("document",String.valueOf(pending),"Por aprobar",pending>0),
            new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams second=new LinearLayout.LayoutParams(0,-2,1);
        second.leftMargin=dp(8);
        stats.addView(dashboardMetric("people",String.valueOf(approved),"Habilitados",false),second);
        content.addView(stats);
        if(BuildConfig.VIA_ONBOARD_QA){
            spacer(content,11);
            LinearLayout intake=card();
            LinearLayout top=row();
            TextView title=text("Inscripciones de conductores",16,INK,true);
            top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            TextView counter=text(qaPendingCount+" pendiente"+(qaPendingCount==1?"":"s"),
                11,qaPendingCount>0?ORANGE:TEAL_DARK,true);
            counter.setPadding(dp(10),dp(6),dp(10),dp(6));
            counter.setBackground(bg(qaPendingCount>0?
                Color.rgb(255,245,234):SOFT,13,0));
            top.addView(counter);
            intake.addView(top);
            spacer(intake,8);
            addLine(intake,"Revisá identidad ficticia, vehículo y fotografía "+
                "antes de habilitar un nuevo conductor.",12,MUTED,false,12);
            intake.addView(button("Abrir bandeja de solicitudes",true,
                v->openQaApplications()),new LinearLayout.LayoutParams(-1,dp(46)));
            spacer(intake,8);
            intake.addView(button("Configurar formulario de inscripción",false,
                v->configureQaEnrollment()),new LinearLayout.LayoutParams(-1,dp(44)));
            appendCard(content,intake,17);
        }
        spacer(content,12);

        if(canManageRoles){
        LinearLayout service=card();
        dashboardSurface(service,Color.WHITE,0xffdff5ec,12);
        LinearLayout header=row();
        TextView label=text("WEB DE PASAJEROS",12,MUTED,true);
        label.setLetterSpacing(0.08f);
        header.addView(dashboardIcon("screen",true,34),new LinearLayout.LayoutParams(dp(34),dp(34)));
        LinearLayout.LayoutParams labelSpace=new LinearLayout.LayoutParams(0,-2,1);labelSpace.leftMargin=dp(9);header.addView(label,labelSpace);
        TextView pill=text(siteEnabled?"ACTIVA":"SUSPENDIDA",11,
            siteEnabled?TEAL_DARK:ORANGE,true);
        pill.setPadding(dp(10),dp(6),dp(10),dp(6));
        pill.setBackground(bg(siteEnabled?SOFT:Color.rgb(255,245,234),15,0));
        header.addView(pill);
        service.addView(header);
        spacer(service,7);
        addLine(service,siteEnabled?"Servicio habilitado":"Servicio suspendido",
            17,INK,true,4);
        addLine(service,siteEnabled?
            "Los pasajeros pueden consultar y solicitar traslados.":
            "Las solicitudes nuevas están detenidas. Podés reactivar el servicio desde aquí.",
            13,MUTED,false,15);
        Button toggle=button(siteEnabled?"Suspender solicitudes":"Reactivar servicio",
            !siteEnabled,v->confirmServiceSwitch());
        service.addView(toggle,new LinearLayout.LayoutParams(-1,dp(46)));
        appendCard(content,service,12);
        }

        java.util.ArrayList<LinearLayout> tiles=new java.util.ArrayList<>();
        if(canManageRoles&&"admin".equals(staffRole)&&staffToken!=null)tiles.add(dashboardTile("shield","Tráfico y seguridad","Visitas, actividad y protección",0xffe6f2f7,()->openTraffic()));
        if(canManageRoles&&"admin".equals(staffRole)&&appUpdates!=null)tiles.add(dashboardTile("layers","Centro de versiones",canManageRoles?"Compilaciones y distribución":"Versiones informadas",0xffeef4f7,()->openAppVersions()));
        if("admin".equals(staffRole)||BuildConfig.VIA_DRIVER_PROFILE_QA)tiles.add(dashboardTile("hotel","Presentación a hoteles","Propuesta institucional",0xfffaf4e8,()->openDashboardCommercial()));
        if(canManageRoles&&staffToken!=null)tiles.add(dashboardTile("bell","Alertas por conductor","Avisos de nuevas solicitudes",0xffeaf8f1,()->openDriverAlertControls()));
        dashboardGrid(content,tiles);
        spacer(content,6);
        addLine(content,"Conductores y administradores",21,INK,true,3);
        addLine(content,"Servicio, permisos y equipo habilitado",12,MUTED,false,10);
        if(canManageRoles){LinearLayout adminMetric=dashboardMetric("shield",String.valueOf(managedAdmins.length()),"Administradores",false);appendCard(content,adminMetric,12);}
        LinearLayout headerDrivers=row();
        TextView title=text("Conductores",21,INK,true);
        headerDrivers.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView counts=text(managedDrivers.length()+" registrados",12,MUTED,false);
        headerDrivers.addView(counts);
        content.addView(headerDrivers);
        spacer(content,11);
        if(managedDrivers.length()==0){
            LinearLayout empty=card();dashboardSurface(empty,Color.WHITE,0xffe6f5ef,14);
            dashboardHeading(empty,"people","Todavía no hay conductores","");
            addLine(empty,"Las solicitudes de registro aparecerán acá para que las apruebes.",
                13,MUTED,false,0);
            appendCard(content,empty,13);
        }
        for(int i=0;i<managedDrivers.length();i++){
            JSONObject driver=managedDrivers.optJSONObject(i);
            if(driver==null)continue;
            String id=driver.optString("id"),status=driver.optString("status");
            boolean verified=driver.optBoolean("emailVerified",false);
            LinearLayout c=card();dashboardSurface(c,Color.WHITE,0xfff0f8f4,13);
            LinearLayout upper=row();
            TextView name=text(driver.optString("name","Sin nombre"),16,INK,true);
            upper.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            TextView statusTag=text("pending".equals(status)?"PENDIENTE":
                "approved".equals(status)?"ACTIVO":"revoked".equals(driver.optString("lifecycle"))?"REVOCADO":"BLOQUEADO",11,
                "approved".equals(status)?TEAL_DARK:ORANGE,true);
            statusTag.setPadding(dp(7),dp(5),dp(7),dp(5));
            statusTag.setBackground(bg("approved".equals(status)?SOFT:
                Color.rgb(255,245,234),12,0));
            upper.addView(statusTag);
            c.addView(upper);
            spacer(c,8);
            addLine(c,driver.optString("phone","Sin celular"),13,INK,false,3);
            addLine(c,driver.optString("email",""),12,MUTED,false,5);
            JSONObject vehicle=driver.optJSONObject("vehicle");
            if(vehicle!=null&&!vehicle.optString("plate","").isEmpty()&&
                !"null".equals(vehicle.optString("plate"))){
                addLine(c,vehicle.optString("make","")+" "+vehicle.optString("model","")+
                    " · "+vehicle.optString("plate"),12,TEAL_DARK,true,8);
            }else addLine(c,"Vehículo sin registrar",12,MUTED,false,8);
            addLine(c,verified?"✓ Correo verificado":"• Correo pendiente de verificación",
                12,verified?TEAL:ORANGE,false,13);
            String target="approved".equals(status)?"blocked":"approved";
            String action="approved".equals(status)?"Bloquear acceso":"Aprobar conductor";
            Button control=button(action,!"approved".equals(status),
                v->confirmDriverStatus(id,driver.optString("name"),target));
            if("approved".equals(target)&&!verified){
                control.setEnabled(false);
                control.setAlpha(0.45f);
            }
            c.addView(control,new LinearLayout.LayoutParams(-1,dp(44)));
            if(canManageRoles){spacer(c,8);c.addView(button("Revocar o eliminar conductor",false,v->driverLifecycleDialog(driver)),new LinearLayout.LayoutParams(-1,dp(44)));}
            if(canManageRoles && "approved".equals(status) && verified) {
                spacer(c,8);
                Button delegate=button("Nombrar administrador",false,
                    v->confirmTeamRole(id,driver.optString("name"),"admin"));
                c.addView(delegate,new LinearLayout.LayoutParams(-1,dp(44)));
            }
            if("approved".equals(status)){
                spacer(c,8);
                c.addView(button("Editar vehículo y capacidad",false,
                    v->editDriverVehicle(driver)),new LinearLayout.LayoutParams(-1,dp(44)));
            }
            appendCard(content,c,10);
        }
        if(canManageRoles) {
            LinearLayout commercial=card();dashboardSurface(commercial,Color.WHITE,0xffe4f4ed,13);
            dashboardHeading(commercial,"layers","Despacho y tarifas","Configuración operativa, precios y liquidaciones");
            addLine(commercial,"Modalidades privadas y permisos de cotización",
                15,INK,true,7);
            addLine(commercial,"Configuración de condiciones comerciales de cada conductor.",12,MUTED,false,12);
            commercial.addView(button("Socios, contratados y permisos",false,
                v->openCommercialDashboard()),new LinearLayout.LayoutParams(-1,dp(44)));
            spacer(commercial,8);
            commercial.addView(button("Parámetros de precios sugeridos",false,
                v->openPricingSettings()),new LinearLayout.LayoutParams(-1,dp(44)));
            spacer(commercial,8);
            commercial.addView(button("Comisiones devengadas y liquidaciones",false,
                v->openCommissionLedger()),new LinearLayout.LayoutParams(-1,dp(44)));
            appendCard(content,commercial,13);
            spacer(content,18);
            addLine(content,"Administradores",21,INK,true,5);
            addLine(content,"Vos decidís quién puede administrar el servicio.",
                13,MUTED,false,15);
            for(int i=0;i<managedAdmins.length();i++) {
                JSONObject admin=managedAdmins.optJSONObject(i);
                if(admin==null)continue;
                LinearLayout a=card();dashboardSurface(a,Color.WHITE,0xffe9f6ef,12);
                String id=admin.optString("id");
                boolean founder=id.equals(staffUserId);
                LinearLayout person=row();person.addView(dashboardIcon("person",false,39),new LinearLayout.LayoutParams(dp(39),dp(39)));
                LinearLayout details=column();LinearLayout.LayoutParams personSpace=new LinearLayout.LayoutParams(0,-2,1);personSpace.leftMargin=dp(10);
                addLine(details,admin.optString("name","Administrador"),15,INK,true,3);
                addLine(details,admin.optString("phone",""),12,MUTED,false,3);
                addLine(details,"Administrador",11,TEAL_DARK,true,0);person.addView(details,personSpace);a.addView(person);spacer(a,6);
                if(!founder){
                    a.addView(button("Retirar permiso de administración",false,
                        v->confirmTeamRole(id,admin.optString("name"),"driver")),
                        new LinearLayout.LayoutParams(-1,dp(44)));
                }
                appendCard(content,a,9);
            }
        }
        spacer(content,5);
        addLine(content,"Los conductores bloqueados pierden acceso a sus viajes y a las sesiones con huella.",
            12,MUTED,false,13);
    }

    // V33: bandeja de aprobación. Solo se usa en D1 QA con identidades ficticias.
    private void openQaApplications(){
        if(!BuildConfig.VIA_ONBOARD_QA||!"admin".equals(staffRole))return;
        LinearLayout[] panels=new LinearLayout[2];
        Dialog dialog=premiumPage("ADMISIÓN DE CONDUCTORES",
            "Solicitudes pendientes","Fotos y vehículos de ensayo","QA",panels);
        LinearLayout list=panels[0];
        addLine(list,"Consultando registros de prueba…",12,MUTED,false,0);
        api("GET","/api/qa/driver-applications",null,(status,result,error)->{
            if(!dialog.isShowing())return;
            list.removeAllViews();
            if(status!=200){
                addLine(list,error.isEmpty()?"No se pudo consultar la bandeja.":error,
                    13,ORANGE,false,0);
                return;
            }
            try{
                JSONObject answer=new JSONObject(result);
                JSONArray items=answer.getJSONArray("items");
                qaPendingCount=answer.optInt("pending",0);
                addLine(list,qaPendingCount+" solicitud(es) por revisar",
                    14,qaPendingCount>0?TEAL_DARK:MUTED,true,14);
                for(int i=0;i<items.length();i++){
                    JSONObject entry=items.optJSONObject(i);
                    if(entry==null)continue;
                    JSONObject car=entry.optJSONObject("vehicle");
                    String name=entry.optString("name","Conductor QA");
                    boolean pending="pending".equals(entry.optString("status"));
                    LinearLayout tile=card();
                    LinearLayout heading=row();
                    TextView person=text(name,15,INK,true);
                    heading.addView(person,new LinearLayout.LayoutParams(0,-2,1));
                    TextView badge=text(pending?"PENDIENTE":
                        "approved".equals(entry.optString("status"))?"APROBADO":"RECHAZADO",
                        10,pending?ORANGE:TEAL_DARK,true);
                    heading.addView(badge);
                    tile.addView(heading);
                    spacer(tile,8);
                    addLine(tile,car==null?"Sin vehículo":
                        car.optString("make")+" "+car.optString("model")+" · "+
                        car.optInt("year")+" · "+car.optString("plate"),
                        12,TEAL_DARK,true,6);
                    addLine(tile,entry.optString("email"),11,MUTED,false,10);
                    tile.addView(button("Ver solicitud y fotografía",false,
                        v->openQaApplication(entry)),new LinearLayout.LayoutParams(-1,dp(44)));
                    appendCard(list,tile,10);
                }
                if(items.length()==0)addLine(list,"No hay solicitudes registradas.",
                    13,MUTED,false,0);
            }catch(Exception e){
                addLine(list,"No se pudo interpretar la bandeja.",13,ORANGE,false,0);
            }
        });
    }

    private void openQaApplication(JSONObject entry){
        if(!BuildConfig.VIA_ONBOARD_QA||!"admin".equals(staffRole))return;
        String id=entry.optString("id"),name=entry.optString("name","Conductor");
        JSONObject car=entry.optJSONObject("vehicle");
        LinearLayout[] panels=new LinearLayout[2];
        Dialog dialog=premiumPage("REVISIÓN DE INSCRIPCIÓN",
            name,"Datos y fotografía del vehículo","QA",panels);
        LinearLayout body=panels[0],footer=panels[1];
        addLine(body,"DATOS DE CONTACTO",10,TEAL_DARK,true,10);
        LinearLayout personal=card();
        addLine(personal,entry.optString("email"),13,INK,true,6);
        addLine(personal,entry.optString("phone"),12,MUTED,false,0);
        appendCard(body,personal,13);
        addLine(body,"VEHÍCULO SOLICITADO",10,TEAL_DARK,true,10);
        LinearLayout vehicle=card();
        if(car!=null){
            addLine(vehicle,car.optString("make")+" "+car.optString("model"),
                18,INK,true,8);
            addLine(vehicle,"Año "+car.optInt("year")+" · Matrícula "+
                car.optString("plate"),13,TEAL_DARK,true,5);
            addLine(vehicle,"Color: "+car.optString("color")+
                " · "+car.optInt("passengers")+" pasajeros · "+
                car.optInt("bags")+" valijas",12,MUTED,false,10);
        }
        ImageView image=new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setContentDescription("Fotografía del vehículo de prueba");
        image.setBackground(bg(SOFT,12,BORDER));
        vehicle.addView(image,new LinearLayout.LayoutParams(-1,dp(190)));
        appendCard(body,vehicle,14);
        if(car!=null&&car.optBoolean("hasPhoto",false)){
            api("GET","/api/qa/driver-applications/"+Uri.encode(id)+"/photo",
                null,(status,result,error)->{
                    if(!dialog.isShowing())return;
                    if(status==200)try{
                        String photo=new JSONObject(result).optString("jpegBase64","");
                        byte[] bytes=Base64.decode(photo,Base64.DEFAULT);
                        Bitmap bmp=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                        if(bmp!=null)image.setImageBitmap(bmp);
                    }catch(Exception ignored){}
                });
        }else addLine(body,"Sin fotografía adjunta.",12,MUTED,false,7);
        if("pending".equals(entry.optString("status"))){
            LinearLayout actions=row();
            Button reject=button("Rechazar",false,
                v->qaDecide(id,"reject",name,dialog));
            actions.addView(reject,new LinearLayout.LayoutParams(0,dp(46),1));
            Button approve=button("Aprobar inscripción",true,
                v->qaDecide(id,"approve",name,dialog));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(46),1);
            p.leftMargin=dp(9);
            actions.addView(approve,p);
            footer.addView(actions);
        }else addLine(body,"Solicitud "+entry.optString("status")+
            ". No se puede modificar una solicitud ya procesada.",
            12,MUTED,false,0);
    }

    private void qaDecide(String id,String action,String name,Dialog parent){
        boolean approve="approve".equals(action);
        LinearLayout form=formContainer();
        EditText note=formInput(form,"Nota de revisión (opcional)",
            InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
            .setTitle(approve?"Aprobar conductor":"Rechazar solicitud")
            .setMessage(approve?
                "¿Confirmás que "+name+" podrá ingresar y, según sus permisos, "+
                    "ver solicitudes liberadas?":
                "El conductor no podrá ingresar mientras su solicitud esté rechazada.")
            .setView(form)
            .setNegativeButton("Volver",null)
            .setPositiveButton(approve?"Aprobar":"Rechazar",(dialog,which)->{
                JSONObject p=new JSONObject();
                try{p.put("action",action).put("note",
                    note.getText().toString().trim());}catch(Exception ignored){}
                api("PATCH","/api/qa/driver-applications/"+Uri.encode(id),
                    p,(status,result,error)->{
                        if(status==200){
                            parent.dismiss();
                            message(approve?"Inscripción aprobada en QA.":
                                "Solicitud rechazada en QA.");
                            loadAdmin();
                            openQaApplications();
                        }else message(error.isEmpty()?
                            "No se pudo procesar la solicitud.":error);
                    });
            }).show();
    }

    private void configureQaEnrollment(){
        if(!BuildConfig.VIA_ONBOARD_QA||!"admin".equals(staffRole))return;
        LinearLayout[] panels=new LinearLayout[2];
        Dialog dialog=premiumPage("FORMULARIO DE INSCRIPCIÓN",
            "Configuración de altas","Solo entornos QA","Admin",panels);
        LinearLayout body=panels[0],footer=panels[1];
        addLine(body,"El administrador controla si se reciben nuevas solicitudes "+
            "y si debe adjuntarse una fotografía.",13,MUTED,false,13);
        android.widget.CheckBox open=new android.widget.CheckBox(this);
        open.setText("Permitir nuevas inscripciones");
        open.setTextColor(INK);
        open.setTextSize(14);
        open.setChecked(true);
        body.addView(open);
        android.widget.CheckBox photo=new android.widget.CheckBox(this);
        photo.setText("Exigir fotografía del vehículo");
        photo.setTextColor(INK);
        photo.setTextSize(14);
        photo.setChecked(true);
        body.addView(photo);
        spacer(body,14);
        addLine(body,"Siempre obligatorios: nombre, celular, correo, "+
            "contraseña, marca, modelo, año, matrícula y capacidad.",
            12,MUTED,false,14);
        api("GET","/api/qa/driver-form",null,(status,result,error)->{
            if(status==200)try{
                JSONObject config=new JSONObject(result).getJSONObject("config");
                open.setChecked(config.optBoolean("open",true));
                photo.setChecked(config.optBoolean("photoRequired",true));
            }catch(Exception ignored){}
        });
        Button save=button("Guardar configuración",true,null);
        footer.addView(save,new LinearLayout.LayoutParams(-1,dp(46)));
        save.setOnClickListener(v->{
            JSONObject p=new JSONObject();
            try{p.put("open",open.isChecked())
                .put("photoRequired",photo.isChecked());}catch(Exception ignored){}
            save.setEnabled(false);
            api("PATCH","/api/qa/driver-form",p,(status,result,error)->{
                save.setEnabled(true);
                if(status==200){dialog.dismiss();
                    message("Formulario de inscripción actualizado.");}
                else message(error.isEmpty()?
                    "No se pudo guardar la configuración.":error);
            });
        });
    }

    // Modalidad comercial visible exclusivamente al administrador fundador.
    private void openCommercialDashboard() {
        if(!canManageRoles||staffToken==null)return;
        LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=premiumPage("CONFIGURACIÓN PRIVADA","Modelo de conductores",
            "Configuración privada","Permisos",sections);
        LinearLayout body=sections[0];
        addLine(body,"Definí quién puede cotizar solicitudes nuevas y quién puede liberarlas. "+
            "Esta clasificación no aparece en las cuentas de conductores.",13,MUTED,false,12);
        LinearLayout list=column();
        body.addView(list);
        addLine(list,"Consultando perfiles comerciales…",13,MUTED,false,0);
        api("GET","/api/admin/operational-roster",null,(status,result,error)->{
            if(!panel.isShowing())return;
            list.removeAllViews();
            if(status!=200){
                addLine(list,error.isEmpty()?"No se pudieron cargar las condiciones.":error,
                    13,ORANGE,false,0);
                return;
            }
            try{
                JSONArray rows=new JSONObject(result).getJSONArray("drivers");
                for(int i=0;i<rows.length();i++){
                    JSONObject driver=rows.optJSONObject(i);
                    if(driver==null)continue;
                    LinearLayout card=card();
                    addLine(card,driver.optString("name","Conductor"),15,INK,true,5);
                    addLine(card,"partner".equals(driver.optString("mode"))?"Socio":"Contratado",
                        12,TEAL_DARK,true,5);
                    addLine(card,"Cotización general: "+
                        (driver.optBoolean("canQuoteAll")?"habilitada":"no habilitada")+
                        " · Liberación: "+(driver.optBoolean("canRelease")?"sí":"no"),
                        11,MUTED,false,10);
                    if(driver.optBoolean("commercialEditable",false))card.addView(button("Editar permisos y comisión",false,v->{
                        panel.dismiss();
                        editCommercialDriver(driver);
                    }),new LinearLayout.LayoutParams(-1,dp(44)));
                    else addLine(card,"Administrador · modalidad de socio según reglas vigentes · sin comisión",12,MUTED,false,0);
                    appendCard(list,card,10);
                }
                if(rows.length()==0)addLine(list,"No hay conductores registrados.",13,MUTED,false,0);
            }catch(Exception ex){
                addLine(list,"Respuesta comercial inválida.",13,ORANGE,false,0);
            }
        });
    }

    private void editCommercialDriver(JSONObject driver) {
        if(!canManageRoles||staffToken==null)return;
        LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=premiumPage("ÚNICAMENTE ADMINISTRACIÓN","Permisos comerciales",
            driver.optString("name","Conductor"),"Privado",sections);
        LinearLayout body=sections[0],footer=sections[1];
        addLine(body,"MODALIDAD INTERNA",10,TEAL_DARK,true,12);
        android.widget.RadioGroup options=new android.widget.RadioGroup(this);
        options.setOrientation(android.widget.RadioGroup.VERTICAL);
        android.widget.RadioButton partner=new android.widget.RadioButton(this);
        partner.setId(View.generateViewId());partner.setText("Socio · sin comisión");
        partner.setTextSize(14);partner.setTextColor(INK);
        android.widget.RadioButton contractor=new android.widget.RadioButton(this);
        contractor.setId(View.generateViewId());contractor.setText("Contratado · comisión");
        contractor.setTextSize(14);contractor.setTextColor(INK);
        options.addView(partner);
        options.addView(contractor);
        options.check("partner".equals(driver.optString("mode"))?
            partner.getId():contractor.getId());
        body.addView(options);
        spacer(body,12);
        android.widget.CheckBox quoteAll=new android.widget.CheckBox(this);
        quoteAll.setText("Puede ver y cotizar solicitudes generales");
        quoteAll.setTextColor(INK);
        quoteAll.setTextSize(13);
        quoteAll.setChecked(driver.optBoolean("canQuoteAll",false));
        body.addView(quoteAll);
        android.widget.CheckBox release=new android.widget.CheckBox(this);
        release.setText("Puede liberar solicitudes a contratados");
        release.setTextColor(INK);
        release.setTextSize(13);
        release.setChecked(driver.optBoolean("canRelease",false));
        body.addView(release);
        spacer(body,12);
        addLine(body,"COMISIÓN % SOBRE LA COTIZACIÓN",10,MUTED,true,7);
        EditText fee=new EditText(this);
        fee.setSingleLine(true);fee.setTextSize(17);
        fee.setInputType(InputType.TYPE_CLASS_NUMBER);
        fee.setText(String.valueOf(driver.optInt("commissionBps",2500)/100));
        fee.setBackground(bg(Color.WHITE,12,BORDER));
        fee.setPadding(dp(12),dp(8),dp(12),dp(8));
        body.addView(fee,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView note=text("Ejemplo contratado: cotización $ 4.000 · "+
            "comisión 25% = $ 1.000 · conductor recibe $ 3.000.",12,MUTED,false);
        body.addView(note);
        options.setOnCheckedChangeListener((group,checkedId)->{
            boolean isPartner=checkedId==partner.getId();
            release.setEnabled(isPartner);
            if(!isPartner)release.setChecked(false);
            fee.setEnabled(!isPartner);
            if(isPartner)fee.setText("0");
            else if("0".equals(fee.getText().toString()))fee.setText("25");
        });
        boolean initialPartner=options.getCheckedRadioButtonId()==partner.getId();
        release.setEnabled(initialPartner);
        fee.setEnabled(!initialPartner);
        TextView error=text("",12,ORANGE,false);
        footer.addView(error);
        Button save=button("Guardar permisos",true,null);
        footer.addView(save,new LinearLayout.LayoutParams(-1,dp(46)));
        save.setOnClickListener(v->{
            try{
                boolean isPartner=options.getCheckedRadioButtonId()==partner.getId();
                int bps=Integer.parseInt(fee.getText().toString().trim())*100;
                JSONObject patch=new JSONObject()
                    .put("mode",isPartner?"partner":"contractor")
                    .put("canQuoteAll",quoteAll.isChecked())
                    .put("canRelease",isPartner&&release.isChecked())
                    .put("commissionBps",isPartner?0:bps);
                save.setEnabled(false);
                api("PATCH","/api/admin/drivers/"+
                    Uri.encode(driver.optString("id"))+"/commercial",patch,(status,result,problem)->{
                    if(status==200){
                        panel.dismiss();
                        message("Permisos comerciales actualizados.");
                        openCommercialDashboard();
                    }else{
                        error.setText(problem.isEmpty()?"No se pudieron guardar los cambios.":problem);
                        save.setEnabled(true);
                    }
                });
            }catch(Exception ex){error.setText("Ingresá una comisión válida entre 0 y 50%.");}
        });
    }

    private void openCommissionLedger(){
        if(!canManageRoles||staffToken==null)return;
        LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=premiumPage("SOLO ADMINISTRACIÓN","Comisiones",
            "Viajes completados · pesos uruguayos","Interno",sections);
        LinearLayout body=sections[0];
        addLine(body,"Las comisiones se registran al completar los viajes. "+
            "Marcar una liquidación no realiza transferencias ni cobros automáticos.",
            12,MUTED,false,12);
        LinearLayout list=column();
        body.addView(list);
        addLine(list,"Consultando liquidaciones…",13,MUTED,false,0);
        api("GET","/api/admin/commissions",null,(status,result,error)->{
            if(!panel.isShowing())return;
            list.removeAllViews();
            if(status!=200){
                addLine(list,error.isEmpty()?"Sin acceso al registro de comisiones.":error,
                    13,ORANGE,false,0);
                return;
            }
            try{
                JSONArray entries=new JSONObject(result).getJSONArray("items");
                double total=0;
                for(int i=0;i<entries.length();i++){
                    JSONObject entry=entries.optJSONObject(i);
                    if(entry==null)continue;
                    String state=entry.optString("paymentStatus");
                    if("pending".equals(state))total+=entry.optDouble("commissionUyu",0);
                }
                addLine(list,"Pendiente: $ "+String.format(new java.util.Locale("es","UY"),
                    "%,.2f",total)+" UYU",18,TEAL_DARK,true,14);
                for(int i=0;i<entries.length();i++){
                    JSONObject entry=entries.optJSONObject(i);
                    if(entry==null)continue;
                    LinearLayout tile=card();
                    addLine(tile,entry.optString("driverName","Conductor"),
                        15,INK,true,5);
                    addLine(tile,entry.optString("bookingId",""),11,MUTED,false,8);
                    addLine(tile,"Comisión: $ "+String.format(
                        new java.util.Locale("es","UY"),"%,.2f",
                        entry.optDouble("commissionUyu",0))+" · "+
                        ("paid".equals(entry.optString("paymentStatus"))?"Pagada":
                          "waived".equals(entry.optString("paymentStatus"))?
                          "Sin comisión":"Pendiente"),
                        13,TEAL_DARK,true,8);
                    if("pending".equals(entry.optString("paymentStatus"))){
                        String id=entry.optString("bookingId","");
                        tile.addView(button("Registrar pago recibido",false,v->
                            confirmCommissionPayment(id,entry.optString("driverName"),panel)),
                            new LinearLayout.LayoutParams(-1,dp(44)));
                    }
                    appendCard(list,tile,9);
                }
                if(entries.length()==0)
                    addLine(list,"No hay viajes completados con comisión registrada.",
                        13,MUTED,false,0);
            }catch(Exception ex){
                addLine(list,"No se pudo leer el registro de comisiones.",13,ORANGE,false,0);
            }
        });
    }

    private void confirmCommissionPayment(String id,String name,Dialog parent){
        LinearLayout form=formContainer();
        EditText reference=formInput(form,"Referencia del pago recibido",
            InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
            .setTitle("Registrar liquidación")
            .setMessage("Confirmá que recibiste la comisión de "+name+
                ". Esta acción únicamente registra el pago; no mueve dinero.")
            .setView(form)
            .setNegativeButton("Volver",null)
            .setPositiveButton("Registrar",(dialog,which)->{
                String ref=reference.getText().toString().trim();
                if(ref.length()<3){message("Ingresá una referencia verificable.");return;}
                try{
                    JSONObject patch=new JSONObject().put("status","paid").put("reference",ref);
                    api("PATCH","/api/admin/commissions/"+Uri.encode(id),patch,
                        (status,result,error)->{
                            if(status==200){
                                parent.dismiss();
                                message("Liquidación registrada.");
                                openCommissionLedger();
                            }else message(error.isEmpty()?"No se pudo registrar el pago.":error);
                        });
                }catch(Exception e){message("No se pudo preparar la liquidación.");}
            }).show();
    }

    private void openPricingSettings(){
        if(!canManageRoles||staffToken==null)return;
        LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=premiumPage("","Guía de tarifas","Configuración y reglas comerciales · UYU","",sections);
        LinearLayout body=sections[0],footer=sections[1];
        final String[] keys={"baseUyu","perKmUyu","perMinuteUyu","minTargetUyu","minFloorUyu","lowFactorBps","highFactorBps","returnFactorBps","tollUyu","parkingUyu","waitPerMinuteUyu","referralUyu"};
        final String[] titles={"Base por traslado","Por kilómetro","Por minuto estimado","Mínimo sugerido","Piso del rango","Descuento orientativo (%)","Ajuste superior (%)","Regreso contratado (%)","Por peaje","Estacionamiento","Por minuto de espera","Comisión por derivación"};
        final int[] proposed={0,50,0,850,650,25,55,50,0,0,0,500};
        final EditText[] fields=new EditText[keys.length];
        final boolean[] extended={false},loaded={false};
        addLine(body,"Los valores opcionales en cero no suman al precio.",11,0xff45625c,false,5);
        LinearLayout base=column();tripSurface(base,0xfff0faf7,7);
        LinearLayout commercial=column();tripSurface(commercial,0xfff7f9fa,7);
        LinearLayout optional=column();tripSurface(optional,0xfff0faf7,7);
        tripSection(base,"wallet","PARÁMETROS DE CÁLCULO");
        tripSection(commercial,"spark","RANGO Y REGRESO");
        tripSection(optional,"wallet","ADICIONALES · UYU");
        for(int i=0;i<keys.length;i++){
            LinearLayout group=i<5?base:i<8?commercial:optional;
            LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);
            TextView label=text(titles[i],12,0xff253b35,false);
            line.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            EditText field=new EditText(this);field.setInputType(InputType.TYPE_CLASS_NUMBER);field.setSingleLine(true);field.setTextSize(15);field.setTextColor(0xff18232d);field.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            field.setPadding(dp(8),0,dp(8),0);field.setBackground(bg(Color.WHITE,9,0xffbfdcd3));field.setContentDescription(titles[i]);field.setEnabled(false);
            line.addView(field,new LinearLayout.LayoutParams(dp(83),dp(36)));group.addView(line);spacer(group,3);fields[i]=field;
        }
        appendCard(body,base,6);appendCard(body,commercial,6);appendCard(body,optional,6);
        TextView preview=text("Cargando parámetros…",12,0xff285a4a,true);
        preview.setPadding(dp(8),dp(6),dp(8),dp(6));preview.setBackground(bg(0xffe6f5ee,10,0));body.addView(preview);
        Runnable update=()->{
            try{
                int b=Integer.parseInt(fields[0].getText().toString()),k=Integer.parseInt(fields[1].getText().toString()),t=Integer.parseInt(fields[2].getText().toString()),min=Integer.parseInt(fields[3].getText().toString());
                long total=Math.round(Math.max(min,b+133d*k+120d*t)/10d)*10;
                preview.setText("Ejemplo · 133 km / 120 min: $ "+String.format(new java.util.Locale("es","UY"),"%,d",total));
            }catch(Exception e){preview.setText("Completá los parámetros para simular.");}
        };
        for(EditText field:fields)field.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence x,int a,int b,int c){}
            public void onTextChanged(CharSequence x,int a,int b,int c){if(loaded[0])update.run();}
            public void afterTextChanged(android.text.Editable x){}
        });
        LinearLayout rulesCard=column();
        Button routeRules=button("Tarifas especiales por recorrido  ›",false,v->openRoutePricingRules());
        rulesCard.addView(routeRules,new LinearLayout.LayoutParams(-1,dp(48)));rulesCard.setVisibility(View.GONE);appendCard(body,rulesCard,6);
        TextView problem=text("",11,0xffa12b42,false);footer.addView(problem);
        Button save=button("Guardar parámetros de tarifa",true,null);save.setEnabled(false);
        Button proposal=button("Usar propuesta de Álvaro",false,v->{
            if(!loaded[0]||!extended[0])return;
            for(int i=0;i<fields.length;i++)fields[i].setText(String.valueOf(proposed[i]));
            problem.setText("Vista previa: no se guardó ningún cambio.");update.run();
        });proposal.setVisibility(View.GONE);footer.addView(proposal,new LinearLayout.LayoutParams(-1,dp(40)));
        footer.addView(save,new LinearLayout.LayoutParams(-1,dp(46)));
        api("GET","/api/admin/pricing",null,(status,data,error)->{
            if(!panel.isShowing())return;
            if(status!=200){problem.setText("No se pudieron cargar las tarifas.");return;}
            try{
                JSONObject response=new JSONObject(data);
                JSONObject p=response.getJSONObject("config");
                rulesCard.setVisibility(response.optInt("routeRulesVersion")==1?View.VISIBLE:View.GONE);
                extended[0]=p.has("returnFactorBps")&&p.has("tollUyu")&&p.has("parkingUyu")&&p.has("waitPerMinuteUyu")&&p.has("referralUyu");
                int count=extended[0]?keys.length:7;
                for(int i=0;i<count;i++){
                    int n=p.getInt(keys[i]);if(i==5)n=100-n/100;else if(i==6)n=n/100-100;else if(i==7)n=n/100;
                    fields[i].setText(String.valueOf(n));fields[i].setEnabled(true);
                }
                if(!extended[0]){optional.setVisibility(View.GONE);((View)fields[7].getParent()).setVisibility(View.GONE);}
                proposal.setVisibility(extended[0]?View.VISIBLE:View.GONE);
                loaded[0]=true;save.setEnabled(true);update.run();
            }catch(Exception e){problem.setText("Configuración no verificable. No se habilitó el guardado.");}
        });
        save.setOnClickListener(v->{
            if(!loaded[0])return;
            try{
                JSONObject config=new JSONObject();int count=extended[0]?keys.length:7;
                for(int i=0;i<count;i++){
                    int n=Integer.parseInt(fields[i].getText().toString().trim());
                    if(i==5)n=(100-n)*100;else if(i==6)n=(100+n)*100;else if(i==7)n=n*100;
                    config.put(keys[i],n);
                }
                save.setEnabled(false);
                api("PATCH","/api/admin/pricing",config,(status,data,error)->{
                    if(status==200){panel.dismiss();message("Parámetros de precios actualizados.");}
                    else{save.setEnabled(true);problem.setText(error.isEmpty()?"Revisá los valores.":error);}
                });
            }catch(Exception e){problem.setText("Ingresá valores numéricos válidos.");}
        });
    }

    // Geographic rules are separate from the general tariff parameters. No draft writes until explicit save.
    private void openRoutePricingRules(){
        if(!canManageRoles||staffToken==null)return;
        final String account=staffUserId;
        LinearLayout[] sections=new LinearLayout[2];
        Dialog panel=premiumPage("","Tarifas especiales","Reglas por zonas verificadas · UYU","",sections);
        LinearLayout body=sections[0],footer=sections[1];
        addLine(body,"La regla se aplica únicamente si las coordenadas registradas de ambos extremos coinciden con una sola zona configurada. En caso de duda se conserva la tarifa general.",12,MUTED,false,8);
        LinearLayout list=column();body.addView(list,new LinearLayout.LayoutParams(-1,-2));
        TextView note=text("Cargando reglas…",12,MUTED,false);footer.addView(note);
        Button add=button("Agregar regla",false,null);add.setEnabled(false);footer.addView(add,new LinearLayout.LayoutParams(-1,dp(44)));
        Button save=button("Guardar reglas especiales",true,null);save.setEnabled(false);footer.addView(save,new LinearLayout.LayoutParams(-1,dp(46)));
        final java.util.ArrayList<JSONObject> drafts=new java.util.ArrayList<>();
        final String[] revision={null};
        final boolean[] saving={false};
        Runnable[] render={null};
        render[0]=()->{
            list.removeAllViews();
            if(drafts.isEmpty())addLine(list,"Sin reglas especiales. Se aplica la tarifa general.",12,MUTED,false,5);
            for(int i=0;i<drafts.size();i++){
                final int index=i;JSONObject rule=drafts.get(i);
                LinearLayout card=column();tripSurface(card,0xfff0faf7,8);
                compactLine(card,rule.optString("label")+"  ·  $ "+rule.optInt("fareUyu"),15,INK,true,3);
                compactLine(card,(rule.optBoolean("enabled")?"Activa":"Desactivada")+" · "+(rule.optBoolean("bidirectional")?"Ambos sentidos":"Solo ida"),11,MUTED,false,4);
                LinearLayout controls=row();
                Button edit=button("Editar",false,v->editRoutePricingRule(rule,draft->{drafts.set(index,draft);render[0].run();note.setText("Cambios sin guardar.");}));
                Button remove=button("Quitar",false,v->{drafts.remove(index);render[0].run();note.setText("Cambios sin guardar.");});
                controls.addView(edit,new LinearLayout.LayoutParams(0,dp(42),1));controls.addView(remove,new LinearLayout.LayoutParams(0,dp(42),1));card.addView(controls);appendCard(list,card,6);
            }
            add.setEnabled(revision[0]!=null&&!saving[0]&&drafts.size()<20);
        };
        add.setOnClickListener(v->{if(revision[0]==null||saving[0]||drafts.size()>=20)return;editRoutePricingRule(null,draft->{drafts.add(draft);render[0].run();note.setText("Cambios sin guardar.");});});
        save.setOnClickListener(v->{
            if(revision[0]==null||saving[0]||!canManageRoles||!account.equals(staffUserId))return;
            new AlertDialog.Builder(this).setTitle("Guardar reglas geográficas").setMessage("Las reglas quedarán activas según su estado para las próximas cotizaciones. No se modificarán importes ya acordados.").setNegativeButton("Volver",null).setPositiveButton("Guardar",(d,w)->{
                if(!panel.isShowing()||!canManageRoles||!account.equals(staffUserId)||saving[0])return;
                try{
                    JSONArray values=new JSONArray();for(JSONObject draft:drafts)values.put(draft);
                    JSONObject payload=new JSONObject().put("revision",revision[0]).put("rules",values);
                    saving[0]=true;save.setEnabled(false);add.setEnabled(false);
                    api("PATCH","/api/admin/pricing/route-rules",payload,(status,response,error)->{
                        if(!panel.isShowing()||!account.equals(staffUserId))return;
                        saving[0]=false;
                        if(status==200){panel.dismiss();message("Reglas especiales guardadas.");}
                        else if(status==409){revision[0]=null;note.setText("Las reglas cambiaron. Cerrá y volvé a abrir para revisar.");}
                        else{save.setEnabled(true);add.setEnabled(drafts.size()<20);note.setText(error.isEmpty()?"No se pudieron guardar las reglas.":error);}
                    });
                }catch(Exception e){saving[0]=false;save.setEnabled(true);add.setEnabled(drafts.size()<20);note.setText("No se pudo preparar el guardado.");}
            }).show();
        });
        api("GET","/api/admin/pricing/route-rules",null,(status,response,error)->{
            if(!panel.isShowing()||!account.equals(staffUserId))return;
            try{
                if(status!=200)throw new IllegalArgumentException();
                JSONObject data=new JSONObject(response);JSONArray rules=data.getJSONArray("rules");String rev=data.getString("revision");
                if(rules.length()>20)throw new IllegalArgumentException();
                for(int i=0;i<rules.length();i++)drafts.add(rules.getJSONObject(i));
                revision[0]=rev;render[0].run();save.setEnabled(true);note.setText("Los cambios requieren guardado explícito.");
            }catch(Exception e){revision[0]=null;note.setText("No se pudieron verificar las reglas. Guardado deshabilitado.");}
        });
    }
    private void editRoutePricingRule(JSONObject existing,java.util.function.Consumer<JSONObject> apply){
        if(!canManageRoles||staffToken==null)return;
        final String account=staffUserId;
        LinearLayout form=formContainer();
        EditText label=formInput(form,"Nombre de la regla",InputType.TYPE_CLASS_TEXT);
        EditText fare=formInput(form,"Tarifa especial en UYU",InputType.TYPE_CLASS_NUMBER);
        final int signed=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED;
        EditText olat=formInput(form,"Latitud de origen",signed),olon=formInput(form,"Longitud de origen",signed);
        EditText orad=formInput(form,"Radio de origen (metros)",InputType.TYPE_CLASS_NUMBER);
        EditText dlat=formInput(form,"Latitud de destino",signed),dlon=formInput(form,"Longitud de destino",signed);
        EditText drad=formInput(form,"Radio de destino (metros)",InputType.TYPE_CLASS_NUMBER);
        android.widget.Spinner type=new android.widget.Spinner(this);
        String[] codes={"airport","interdepartmental","other"};
        String[] names={"Aeropuerto","Interdepartamental","Otro"};
        android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names);type.setAdapter(adapter);form.addView(type);
        android.widget.CheckBox active=new android.widget.CheckBox(this);active.setText("Regla activa");active.setChecked(existing!=null&&existing.optBoolean("enabled"));form.addView(active);
        android.widget.CheckBox reverse=new android.widget.CheckBox(this);reverse.setText("También en sentido inverso");form.addView(reverse);
        if(existing!=null){
            label.setText(existing.optString("label"));fare.setText(String.valueOf(existing.optInt("fareUyu")));
            JSONObject o=existing.optJSONObject("origin"),d=existing.optJSONObject("destination");
            if(o!=null){olat.setText(o.optString("lat"));olon.setText(o.optString("lon"));orad.setText(o.optString("radiusM"));}
            if(d!=null){dlat.setText(d.optString("lat"));dlon.setText(d.optString("lon"));drad.setText(d.optString("radiusM"));}
            for(int i=0;i<codes.length;i++)if(codes[i].equals(existing.optString("kind")))type.setSelection(i);
            reverse.setChecked(existing.optBoolean("bidirectional"));
        }
        addLine(form,"Ingresá coordenadas de zonas comprobadas. No se aplican coincidencias por nombre de calle. Radio permitido: 25 a 50.000 m.",11,MUTED,false,5);
        ScrollView scroll=new ScrollView(this);scroll.addView(form);
        AlertDialog editor=new AlertDialog.Builder(this).setTitle(existing==null?"Nueva regla":"Editar regla").setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).create();
        editor.show();editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!canManageRoles||!account.equals(staffUserId)){editor.dismiss();return;}
            try{
                String name=label.getText().toString().trim();int amount=Integer.parseInt(fare.getText().toString());
                if(name.isEmpty()||name.length()>80||amount<1||amount>10000000)throw new IllegalArgumentException();
                JSONObject o=routePricingRegion(olat,olon,orad),d=routePricingRegion(dlat,dlon,drad);
                JSONObject draft=new JSONObject().put("id",existing==null?java.util.UUID.randomUUID().toString():existing.getString("id")).put("label",name).put("fareUyu",amount).put("origin",o).put("destination",d).put("enabled",active.isChecked()).put("bidirectional",reverse.isChecked()).put("kind",codes[type.getSelectedItemPosition()]);
                apply.accept(draft);editor.dismiss();
            }catch(Exception e){message("Verificá nombre, tarifa y coordenadas de ambas zonas.");}
        });
    }
    private JSONObject routePricingRegion(EditText latitude,EditText longitude,EditText radius)throws Exception{
        double lat=Double.parseDouble(latitude.getText().toString().replace(',','.')),lon=Double.parseDouble(longitude.getText().toString().replace(',','.'));
        int metres=Integer.parseInt(radius.getText().toString());
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||lat<-36||lat>-30||lon<-59||lon>-52||metres<25||metres>50000)throw new IllegalArgumentException();
        return new JSONObject().put("lat",lat).put("lon",lon).put("radiusM",metres);
    }

    private void confirmTeamRole(String id,String name,String role) {
        if(!canManageRoles||staffToken==null)return;
        boolean promote="admin".equals(role);
        new AlertDialog.Builder(this)
            .setTitle(promote?"Nombrar administrador":"Retirar permiso administrativo")
            .setMessage(promote?
                name+" podrá aprobar conductores y administrar el servicio. ¿Querés habilitarlo?" :
                name+" volverá a ser conductor. Deberá iniciar sesión nuevamente.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Confirmar",(d,w)->{
                JSONObject payload=new JSONObject();
                try{payload.put("role",role);}catch(Exception ignored){}
                api("PATCH","/api/admin/team/"+id+"/role",payload,(status,result,error)->{
                    if(status==200) {
                        message(promote?"Administrador habilitado.":"Permiso retirado.");
                        adminLoaded=false;
                        loadAdmin();
                    }else message(error.isEmpty()?"No fue posible cambiar el permiso":error);
                });
            }).show();
    }

    private void confirmServiceSwitch() {
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        boolean target=!siteEnabled;
        if (!target) {
            LinearLayout form=formContainer();
            EditText verification=formInput(form,"Escribí SUSPENDER para confirmar",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            new AlertDialog.Builder(this)
                .setTitle("Suspender la web pública")
                .setMessage("Este cambio impedirá solicitudes nuevas de pasajeros. Los conductores y el administrador conservarán el acceso.")
                .setView(form)
                .setNegativeButton("Volver",null)
                .setPositiveButton("Suspender",(d,w)->{
                    if (!"SUSPENDER".equals(verification.getText().toString().trim().toUpperCase(java.util.Locale.ROOT))) {
                        message("No se cambió nada: faltó la confirmación SUSPENDER.");
                        return;
                    }
                    changeSite(false);
                }).show();
        } else new AlertDialog.Builder(this).setTitle("Reactivar Vía Traslados")
            .setMessage("¿Volvés a habilitar las reservas públicas?")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Reactivar",(d,w)->changeSite(true)).show();
    }

    private void changeSite(boolean enabled) {
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        try {
            JSONObject patch=new JSONObject().put("publicEnabled",enabled);
            if(managementServiceWait!=null)return;managementServiceWait=startManagementWait(managementServiceTile);final ManagementExperience.Wait indicator=managementServiceWait;
            api("PATCH","/api/admin/settings",patch,(status,result,error)->{
                endManagementWait(indicator,status==200);if(managementServiceWait==indicator)managementServiceWait=null;
                if(status==200) {
                    siteEnabled=enabled;
                    message(enabled?"Web habilitada":"Web suspendida");
                    loadAdmin();
                }else message(error.isEmpty()?"No se pudo cambiar el estado":error);
            });
        }catch(Exception e){message("No se pudo preparar la operación");}
    }

    private boolean updateBusy(){
        if(tripWatch!=null||authFlow||(newRequestDialog!=null&&newRequestDialog.isShowing())||(acceptanceDialog!=null&&acceptanceDialog.isShowing()))return true;
        for(int i=0;i<bookings.length();i++){JSONObject b=bookings.optJSONObject(i);if(b==null)continue;String state=b.optString("status");if(("en_route".equals(state)||"arrived".equals(state)||"in_progress".equals(state))&&staffUserId.equals(b.optString("assignedDriverId")))return true;}
        return false;
    }
    private void driverLifecycleDialog(JSONObject driver){
        if(!canManageRoles)return;
        String name=driver.optString("name"),id=driver.optString("id");
        new AlertDialog.Builder(this).setTitle(name).setItems(new String[]{"Revocar autorización","Eliminar cuenta"},(dialog,which)->{
            boolean delete=which==1;String word=delete?"ELIMINAR":"REVOCAR";
            LinearLayout form=formContainer();
            addLine(form,delete?"La cuenta dejará de estar disponible. Se conservarán las referencias históricas necesarias.":"Se retirará la autorización y la aprobación del perfil. Requiere nueva habilitación.",13,INK,false,12);
            EditText reason=formInput(form,"Motivo de la operación",InputType.TYPE_CLASS_TEXT);
            EditText confirm=formInput(form,"Escribí "+word,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            AlertDialog d=new AlertDialog.Builder(this).setTitle(delete?"Eliminar conductor":"Revocar autorización").setView(form).setNegativeButton("Cancelar",null).setPositiveButton(word,null).create();
            d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{
                if(reason.getText().toString().trim().isEmpty()||!word.equals(confirm.getText().toString().trim().toUpperCase(java.util.Locale.ROOT))){message("Completá el motivo y la confirmación.");return;}
                try{JSONObject payload=new JSONObject().put("action",delete?"delete":"revoke").put("note",reason.getText().toString().trim()).put("confirmation",word);d.getButton(-1).setEnabled(false);api("PATCH","/api/admin/drivers/"+Uri.encode(id)+"/lifecycle",payload,(code,result,error)->{d.getButton(-1).setEnabled(true);if(code==200){d.dismiss();message(delete?"Cuenta eliminada":"Autorización revocada");loadAdmin();}else message(error.isEmpty()?"Operación no disponible":error);});}catch(Exception e){message("No se pudo preparar la operación.");}
            }));d.show();
        }).setNegativeButton("Cancelar",null).show();
    }
    private Runnable commercialStatusRefresh;
    private Button commercialPrimary(String label,View.OnClickListener action){
        Button b=button(label,true,action);GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.rgb(0,84,75),Color.rgb(0,128,105)});g.setCornerRadius(dp(14));
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22ffffff),g,null));
        return b;
    }
    private void openCommercialMail(){
        if(!"admin".equals(staffRole))return;
        final String session=staffToken;if(session==null)return;
        LinearLayout[] views=new LinearLayout[2];
        Dialog d=premiumPage("DESARROLLO COMERCIAL","Presentación a hoteles","Propuestas institucionales","",views);
        LinearLayout content=views[0],footer=views[1];
        content.setFocusableInTouchMode(true);content.requestFocus();
        if(d.getWindow()!=null)d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout intro=card();intro.setPadding(dp(14),dp(12),dp(14),dp(12));GradientDrawable introBg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xfff3fbf8,0xffd5eee5});introBg.setCornerRadius(dp(16));intro.setBackground(introBg);
        addLine(intro,"VÍA TRASLADOS",10,TEAL_DARK,true,5);
        addLine(intro,"Una propuesta a medida",18,INK,true,5);
        addLine(intro,"Personalizá la presentación, revisala y enviala directamente.",13,MUTED,false,8);
        TextView connection=text("Consultando disponibilidad…",12,TEAL_DARK,true);intro.addView(connection);
        appendCard(content,intro,12);
        LinearLayout form=card();
        addLine(form,"01 · DESTINATARIO",11,TEAL_DARK,true,10);
        addLine(form,"Hotel",12,INK,true,4);
        EditText hotel=formInput(form,"Nombre del hotel",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        addLine(form,"Correo electrónico",12,INK,true,4);
        EditText email=formInput(form,"Correo electrónico",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        addLine(form,"Un establecimiento por propuesta. Revisá los datos antes de enviar.",12,MUTED,false,0);
        appendCard(content,form,12);
        final Runnable clearForm=()->{hideCommercialKeyboard(d,content);hotel.setText("");email.setText("");content.requestFocus();};
        Button preview=commercialPrimary("Revisar propuesta  ›",v->{});
        footer.addView(preview,new LinearLayout.LayoutParams(-1,dp(52)));
        preview.setOnClickListener(v->{
            if(!session.equals(staffToken)||!"admin".equals(staffRole))return;
            String h=hotel.getText().toString().trim(),e=email.getText().toString().trim();
            if(h.isEmpty()||e.isEmpty()){message("Completá el nombre y correo del hotel.");return;}
            try{
                JSONObject payload=new JSONObject().put("hotel",h).put("email",e);
                hideCommercialKeyboard(d,content);
                preview.setEnabled(false);preview.setText("Preparando…");
                api("POST","/api/admin/commercial-mail/preview",payload,(code,body,error)->{
                    if(!d.isShowing()||!session.equals(staffToken))return;
                    preview.setEnabled(true);preview.setText("Revisar propuesta  ›");
                    if(code!=200){
                        // The bundled identical commercial artwork provides a real local preview
                        // while the institutional mailbox is not connected. No message is sent.
                        if(code==404||code==0||code==503){
                            try{showCommercialPreview(localCommercialPreview(h,e),d,clearForm);}catch(Exception ex){message("Comprobá el nombre y el correo del hotel.");}
                        }else message(error.isEmpty()?"Vista previa no disponible":error);
                        return;
                    }
                    try{showCommercialPreview(new JSONObject(body),d,clearForm);}catch(Exception ex){message("Respuesta de vista previa inválida.");}
                });
            }catch(Exception ex){preview.setEnabled(true);preview.setText("Revisar propuesta  ›");message("No se pudo preparar la propuesta.");}
        });

        LinearLayout included=card();included.setPadding(dp(16),dp(12),dp(16),dp(12));
        addLine(included,"02 · PRESENTACIÓN INCLUIDA",11,TEAL_DARK,true,6);
        addLine(included,"Flota eléctrica · Servicios · Código QR",13,INK,true,4);
        TextView attachmentLabel=text("Tarjeta institucional conjunta · 1 PDF",12,MUTED,false);included.addView(attachmentLabel);
        appendCard(content,included,12);
        // Technical configuration is a separate page, and requires a server-verified founder capability.
        Button tech=button("Configuración del correo institucional  ›",false,v->{if(canManageRoles&&session.equals(staffToken))openCommercialTechnical();});
        tech.setVisibility(View.GONE);if(canManageRoles&&!BuildConfig.VIA_DRIVER_PROFILE_QA)content.addView(tech,new LinearLayout.LayoutParams(-1,dp(48)));
        Runnable refresh=()->{
            if(!d.isShowing()||!session.equals(staffToken))return;
            api("GET","/api/admin/commercial-mail/status",null,(code,body,error)->{
                if(!d.isShowing()||!session.equals(staffToken))return;
                if(code!=200){connection.setText("Vista previa disponible · Envío no disponible");tech.setVisibility(View.GONE);return;}
                try{JSONObject data=new JSONObject(body);connection.setText(data.optBoolean("canSend")?"Envío configurado":"Vista previa disponible · Envíos no habilitados");tech.setVisibility(canManageRoles&&data.optBoolean("canManageGmail")?View.VISIBLE:View.GONE);}
                catch(Exception ex){connection.setText("No se pudo consultar el servicio");tech.setVisibility(View.GONE);}
            });
        };
        commercialStatusRefresh=refresh;d.setOnDismissListener(x->{if(commercialStatusRefresh==refresh)commercialStatusRefresh=null;});refresh.run();
    }
    private void openCommercialTechnical(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null||BuildConfig.VIA_DRIVER_PROFILE_QA)return;
        final String session=staffToken;final Runnable previous=commercialStatusRefresh;
        LinearLayout[] views=new LinearLayout[2];Dialog d=premiumPage("CONFIGURACIÓN TÉCNICA","Correo institucional","Configuración autorizada","",views);
        LinearLayout content=views[0],status=card();addLine(status,"GMAIL INSTITUCIONAL",11,TEAL_DARK,true,8);
        addLine(status,"Conexión segura",17,INK,true,5);TextView connection=text("Consultando conexión…",13,MUTED,false);status.addView(connection);spacer(status,12);
        Button auth=button("Conectar cuenta institucional",false,v->{
            if(!session.equals(staffToken)||!canManageRoles||BuildConfig.VIA_DRIVER_PROFILE_QA)return;
            new AlertDialog.Builder(this).setTitle("Autorizar Gmail")
                .setMessage("Google abrirá el navegador. Seleccioná únicamente la cuenta institucional de Vía Traslados. No se enviará ningún mensaje.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(x,w)->{
                    if(!session.equals(staffToken)||!canManageRoles)return;
                    api("POST","/api/admin/commercial-mail/authorize",new JSONObject(),(code,body,error)->{
                        if(!d.isShowing()||!session.equals(staffToken))return;
                        if(code!=200){message(error.isEmpty()?"Autorización no disponible":error);return;}
                        try{
                            Uri url=Uri.parse(new JSONObject(body).getString("url"));
                            if(!"https".equals(url.getScheme())||!"accounts.google.com".equals(url.getAuthority())||!"/o/oauth2/v2/auth".equals(url.getPath()))throw new Exception();
                            startActivity(new Intent(Intent.ACTION_VIEW,url));
                        }catch(Exception e){message("No se pudo abrir la autorización segura.");}
                    });
                }).show();
        });
        auth.setEnabled(false);
        status.addView(auth,new LinearLayout.LayoutParams(-1,dp(48)));
        Button refresh=button("Verificar permiso de Gmail",false,v->{});
        refresh.setOnClickListener(v->loadCommercialStatus(d,session,connection,auth,refresh,true));
        spacer(status,8);status.addView(refresh,new LinearLayout.LayoutParams(-1,dp(44)));

        appendCard(content,status,12);addLine(content,"Podés verificar el permiso de Google sin enviar correos. Si necesitás renovarlo, reconectá la cuenta institucional.",12,MUTED,false,0);
        Runnable refreshTask=()->loadCommercialStatus(d,session,connection,auth,refresh,false);
        commercialStatusRefresh=refreshTask;d.setOnDismissListener(x->{if(commercialStatusRefresh==refreshTask)commercialStatusRefresh=previous;if(previous!=null)previous.run();});
        views[1].addView(button("Volver",false,v->d.dismiss()),new LinearLayout.LayoutParams(-1,dp(48)));refreshTask.run();
    }
    private void loadCommercialStatus(Dialog d,String session,TextView connection,Button auth,Button refresh,boolean notify){
        if(!canManageRoles||!d.isShowing()||!session.equals(staffToken)||!refresh.isEnabled())return;
        refresh.setEnabled(false);refresh.setText("Consultando…");connection.setText("Consultando conexión…");
        api("GET","/api/admin/commercial-mail/status"+(notify?"?verify=1":""),null,(code,body,error)->{
            if(!d.isShowing()||!session.equals(staffToken))return;
            refresh.setEnabled(true);refresh.setText("Verificar permiso de Gmail");
            if(code!=200){connection.setText("Estado no disponible");auth.setEnabled(false);return;}
            try{JSONObject data=new JSONObject(body);boolean authorized=canManageRoles&&data.optBoolean("canManageGmail");
                if(!authorized){d.dismiss();return;}
                boolean connected=data.optBoolean("connected"),configured=data.optBoolean("configured");
                String label=connected?"Cuenta vinculada · Envío deshabilitado":configured?"Cuenta pendiente de autorización":"Autorización pendiente de habilitación";
                if(connected&&data.optBoolean("canSend")){
                    switch(data.optString("permission","unchecked")){
                        case "verified": label="Cuenta y permiso de envío verificados";break;
                        case "reconnect": label="Google requiere autorización. Reconectá la cuenta institucional.";break;
                        case "identity_only": label="Cuenta verificada · Permiso de envío sin comprobar";break;
                        case "unavailable": label="No pudimos verificar el permiso. Volvé a consultar en unos minutos.";break;
                        default: label="Cuenta vinculada · Permiso de envío sin verificar";
                    }
                }
                connection.setText(label);
                auth.setEnabled(configured&&authorized);auth.setText(connected?"Reconectar cuenta institucional":"Conectar cuenta institucional");

            }catch(Exception e){auth.setEnabled(false);connection.setText("Estado no disponible");}
        });
    }
    private JSONObject localCommercialPreview(String hotel,String email)throws Exception{
        if(hotel.length()<2||hotel.length()>120||email.length()>254||!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches())throw new Exception("Datos inválidos");
        for(int i=0;i<hotel.length();i++)if(Character.isISOControl(hotel.charAt(i)))throw new Exception("Nombre inválido");
        for(int i=0;i<email.length();i++)if(Character.isISOControl(email.charAt(i)))throw new Exception("Correo inválido");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(InputStream in=getAssets().open("commercial-preview.html")){
            byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1){bytes.write(buffer,0,n);if(bytes.size()>500000)throw new Exception("Preview limit");}
        }
        String html=new String(bytes.toByteArray(),StandardCharsets.UTF_8).replace("__VIA_HOTEL__",android.text.TextUtils.htmlEncode(hotel));
        return new JSONObject().put("html",html).put("email",email).put("subject","Vía Traslados | Propuesta para "+hotel)
            .put("notice","Vista previa local. Gmail todavía no está habilitado para enviar.").put("canSend",false);
    }
    private String commercialAttachmentLabel(int n){return n==1?"1 tarjeta institucional PDF":n>1?n+" tarjetas de contacto PDF":"Material de contacto";}
    private void hideCommercialKeyboard(Dialog d,View target){
        try{View focus=d.getCurrentFocus();if(focus!=null){android.view.inputmethod.InputMethodManager imm=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(imm!=null)imm.hideSoftInputFromWindow(focus.getWindowToken(),0);focus.clearFocus();}target.setFocusableInTouchMode(true);target.requestFocus();if(d.getWindow()!=null)d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}catch(Exception ignored){}
    }
    private void commercialDialog(boolean success,String title,String recipient,String details,String note,String action,Runnable callback){
        Dialog dialog=new Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=column();panel.setPadding(dp(18),dp(18),dp(18),dp(16));panel.setBackground(bg(Color.WHITE,20,0));
        TextView symbol=text(success?"✓":"✉",30,TEAL_DARK,true);symbol.setGravity(Gravity.CENTER);symbol.setBackground(bg(SOFT,28,0));
        LinearLayout.LayoutParams mark=new LinearLayout.LayoutParams(dp(54),dp(54));mark.gravity=Gravity.CENTER_HORIZONTAL;panel.addView(symbol,mark);spacer(panel,10);
        TextView heading=text(title,19,INK,true);heading.setGravity(Gravity.CENTER);panel.addView(heading);spacer(panel,8);
        TextView to=text(recipient,14,INK,true);to.setGravity(Gravity.CENTER);panel.addView(to);spacer(panel,10);
        LinearLayout info=column();info.setPadding(dp(12),dp(10),dp(12),dp(10));info.setBackground(bg(SOFT,12,0));addLine(info,details,13,TEAL_DARK,true,0);panel.addView(info);spacer(panel,10);
        TextView explanation=text(note,13,MUTED,false);explanation.setGravity(Gravity.CENTER);panel.addView(explanation);spacer(panel,14);
        LinearLayout actions=row();if(!success){Button cancel=button("Cancelar",false,v->dialog.dismiss());actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(46),1));View gap=new View(this);actions.addView(gap,new LinearLayout.LayoutParams(dp(8),1));}
        Button primary=commercialPrimary(action,v->{dialog.dismiss();callback.run();});actions.addView(primary,new LinearLayout.LayoutParams(0,dp(46),success?1:1.3f));panel.addView(actions);
        dialog.setContentView(panel);dialog.setCancelable(!success);dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(32),dp(420)),WindowManager.LayoutParams.WRAP_CONTENT);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);}
    }
    private void showCommercialPreview(JSONObject data,Dialog form,Runnable clearForm)throws Exception{
        String html=data.getString("html");
        if(html.length()>500000)throw new Exception("Preview exceeds limit");
        LinearLayout[] views=new LinearLayout[2];
        Dialog d=premiumPage("PROPUESTA INSTITUCIONAL","Vista previa","Propuesta para el establecimiento","",views);
        LinearLayout meta=card();
        addLine(meta,"Para: "+data.getString("email"),13,INK,true,6);
        addLine(meta,"Asunto: "+data.getString("subject"),13,MUTED,false,8);
        addLine(meta,data.optBoolean("canSend")?"Envío con confirmación manual":"Vista previa · Envío no disponible",12,data.optBoolean("canSend")?TEAL_DARK:MUTED,true,7);
        JSONArray cards=data.optJSONArray("attachments");
        if(cards!=null)addLine(meta,"Adjuntos · "+commercialAttachmentLabel(cards.length()),12,MUTED,false,0);
        appendCard(views[0],meta,10);
        android.webkit.WebView web=new android.webkit.WebView(this);
        web.getSettings().setJavaScriptEnabled(false);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);
        web.setWebViewClient(new android.webkit.WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView v,android.webkit.WebResourceRequest r){return true;}
        });
        views[0].addView(web,new LinearLayout.LayoutParams(-1,dp(1000)));
        web.loadDataWithBaseURL(null,html,"text/html","UTF-8",null);
        d.setOnDismissListener(x->{web.stopLoading();web.destroy();});
        final String session=staffToken;
        if(data.optBoolean("canSend")&&session!=null&&BuildConfig.VIA_PRODUCTION&&!BuildConfig.VIA_DRIVER_PROFILE_QA){
            Button sendButton=commercialPrimary("Enviar propuesta",v->{});
            final CommercialSendingEffect sendingEffect=new CommercialSendingEffect(sendButton,dp(14));
            views[1].addView(sendButton,new LinearLayout.LayoutParams(-1,dp(48)));spacer(views[1],8);
            final Button editButton=button("Volver a editar",false,v->d.dismiss());
            views[1].addView(editButton,new LinearLayout.LayoutParams(-1,dp(44)));
            sendButton.setOnClickListener(v->{
                if(!session.equals(staffToken)||!"admin".equals(staffRole)||!sendButton.isEnabled())return;
                commercialDialog(false,"Enviar propuesta comercial",data.optString("email"),
                    "Fotografías · Código QR · "+commercialAttachmentLabel(cards==null?0:cards.length()),
                    "Confirmá que el destinatario solicitó o aceptó recibir esta propuesta.","Enviar ahora",()->{
                        if(!session.equals(staffToken)||!"admin".equals(staffRole)||!sendButton.isEnabled())return;
                        try{
                            JSONObject p=new JSONObject().put("hotel",data.getString("hotel")).put("email",data.getString("email")).put("previewId",data.getString("previewId")).put("confirmation","ENVIAR").put("consent",true);
                            sendButton.setEnabled(false);editButton.setEnabled(false);d.setCancelable(false);sendButton.setText("Enviando propuesta…");sendingEffect.start();
                            api("POST","/api/admin/commercial-mail/send",p,(code,body,error)->{
                                sendingEffect.stop();
                                if(!session.equals(staffToken))return;
                                d.setCancelable(true);editButton.setEnabled(true);
                                if(code==200){
                                    try{
                                        JSONObject result=new JSONObject(body);
                                        if(result.optBoolean("sent")&&!result.optString("id").isEmpty()){
                                            d.dismiss();
                                            if(form.isShowing()){clearForm.run();commercialDialog(true,"Propuesta enviada",data.optString("email"),"Gmail aceptó la propuesta.","La ubicación en el buzón depende del destinatario.","Entendido",()->{clearForm.run();new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{if(form.isShowing())clearForm.run();},120);});}
                                            return;
                                        }
                                        if(result.optBoolean("drafted")){sendButton.setText("Borrador anterior detectado");message("Esta vista previa ya se utilizó. No se realizó otro envío.");return;}
                                    }catch(Exception ignored){}
                                }
                                if(!d.isShowing())return;
                                boolean expired=code==409&&error.startsWith("Gmail requiere autorización.");
                                boolean blocked=code==409||code==403||code==400;
                                String title=expired?"Correo no enviado":blocked?"Operación bloqueada":"Envío sin confirmar";
                                String detail=expired?(canManageRoles?"Google requiere autorización. En Configuración del correo institucional, elegí Reconectar cuenta institucional.":"Pedile al fundador que reconecte la cuenta institucional de Gmail."):
                                    (blocked||code==503)&&!error.isEmpty()?error:
                                    (canManageRoles?"Revisá la carpeta Enviados de Gmail antes de generar otra propuesta.":"Pedile al fundador que revise Enviados antes de generar otra propuesta.");
                                sendButton.setText(title);
                                new AlertDialog.Builder(this).setTitle(title).setMessage(detail+"\n\nLa aplicación no repetirá el envío automáticamente.").setPositiveButton("Entendido",null).show();
                            });
                        }catch(Exception ex){sendingEffect.stop();d.setCancelable(true);editButton.setEnabled(true);sendButton.setEnabled(true);sendButton.setText("Enviar propuesta");message("No se pudo preparar el envío.");}
                    });
            });
        }else views[1].addView(button("Volver a editar",false,v->d.dismiss()),new LinearLayout.LayoutParams(-1,dp(44)));
    }
    private String versionDate(long epoch){
        if(epoch<=0)return "Fecha de compilación no registrada";
        java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("dd/MM/yyyy · HH:mm",new java.util.Locale("es","UY"));
        f.setTimeZone(java.util.TimeZone.getTimeZone("America/Montevideo"));return f.format(new java.util.Date(epoch*1000L));
    }
    private boolean recoveryVersion(JSONObject r){return r.optString("version").endsWith("-rollback");}
    // Full-screen version pages must never expose the dashboard during redraw.
    private android.graphics.drawable.Drawable versionBackdrop(int start,int end,int radius,int border){
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
            dashboardGradient(start,end,radius,border),dashboardBackdrop(start,end,radius,border)});
    }
    private void closeVersionWindows(){
        versionRequestGeneration++;
        java.util.ArrayList<Dialog> windows=new java.util.ArrayList<>(versionWindows);versionWindows.clear();
        for(int i=windows.size()-1;i>=0;i--)windows.get(i).dismiss();
    }
    private void showVersionConfirmation(String title,String description,String icon,String chip,boolean warm,String action,Runnable confirm){
        if(!visible||isFinishing()||isDestroyed())return;
        PremiumUpdateDialog p=new PremiumUpdateDialog(this,title,description,icon);
        if(chip!=null&&!chip.isEmpty())p.centeredChip(chip,warm);
        p.buttons("Cancelar",null,action,confirm);trackVersionWindow(p.dialog);p.show();
    }
    private void chooseVersionDistribution(Dialog parent,JSONObject release,int code){
        if(!visible||!canManageRoles||!parent.isShowing())return;
        String version=AppUpdateFlow.displayVersion(release.optString("version"));
        PremiumUpdateDialog p=new PremiumUpdateDialog(this,"Distribuir V"+version,"Se notificará a las cuentas con una versión anterior. Elegí la modalidad de aviso.","layers");
        android.widget.RadioGroup options=new android.widget.RadioGroup(this);options.setOrientation(1);
        android.widget.RadioButton optional=new android.widget.RadioButton(this),recommended=new android.widget.RadioButton(this);
        optional.setId(View.generateViewId());recommended.setId(View.generateViewId());optional.setText("Opcional · recordatorio diario");recommended.setText("Recomendada · recordatorio cada hora");
        for(android.widget.RadioButton r:new android.widget.RadioButton[]{optional,recommended}){r.setTextColor(0xff102b31);r.setTextSize(13);r.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff009b70));r.setPadding(dp(4),dp(5),dp(4),dp(5));options.addView(r);}
        options.check(recommended.getId());p.body.addView(options);trackVersionWindow(p.dialog);
        p.buttons("Cancelar",null,"Distribuir",()->{
            boolean frequent=options.getCheckedRadioButtonId()==recommended.getId();
            showVersionConfirmation(recoveryVersion(release)?"Confirmar recuperación V"+version:"Distribuir V"+version,
                "La versión quedará disponible para actualizar. Se avisará a los conductores con una compilación anterior.","layers",
                frequent?"Aviso recomendado · cada hora":"Aviso opcional · diario",true,"Distribuir",()->versionChange(parent,"activate",code,frequent?"recommended":"optional"));
        });p.show();
    }
    private void trackVersionWindow(Dialog d){
        versionWindows.add(d);
        d.setOnDismissListener(dialog->{versionWindows.remove(d);});
    }
    private Dialog versionPage(String title,String subtitle,LinearLayout[] sections){
        if("Centro de versiones".equals(title))closeVersionWindows();
        
        Dialog d=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page=column();page.setTag("version-page-"+title);page.setBackground(versionBackdrop(0xfffcfefd,0xffe0f6ef,0,0));page.setClipChildren(false);
        LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);brand.setPadding(dp(12),dp(4),dp(8),dp(4));brand.setBackground(versionBackdrop(Color.WHITE,0xffbceee1,0,0));
        android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.driver_icon);brand.addView(logo,new LinearLayout.LayoutParams(dp(34),dp(34)));
        LinearLayout words=column();words.setPadding(dp(8),0,0,0);compactLine(words,"Vía Traslados",15,INK,true,1);compactLine(words,"Centro de operaciones",10,MUTED,false,0);brand.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        android.widget.ImageView vehicle=new android.widget.ImageView(this);vehicle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);vehicle.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        try(java.io.InputStream in=getAssets().open("trip_hero.webp.b64")){java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);byte[] raw=android.util.Base64.decode(bytes.toByteArray(),android.util.Base64.DEFAULT);vehicle.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.length));}catch(Exception ignored){}
        brand.addView(vehicle,new LinearLayout.LayoutParams(dp(88),dp(43)));page.addView(brand);
        LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.setPadding(dp(8),dp(4),dp(10),dp(4));
        TextView back=actionText("‹",TEAL_DARK,v->d.dismiss());back.setTextSize(27);back.setContentDescription("Volver");heading.addView(back,new LinearLayout.LayoutParams(dp(36),dp(42)));
        LinearLayout titleWords=column();compactLine(titleWords,title,19,INK,true,2);compactLine(titleWords,subtitle,11,MUTED,false,0);heading.addView(titleWords,new LinearLayout.LayoutParams(0,-2,1));page.addView(heading);
        ScrollView scroll=new ScrollView(this);scroll.setTag("version-scroll");scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body=column();body.setPadding(dp(11),dp(5),dp(11),dp(8));body.setClipChildren(false);body.setClipToPadding(false);scroll.addView(body);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=column();footer.setPadding(dp(12),dp(5),dp(12),dp(8));page.addView(footer);sections[0]=body;sections[1]=footer;
        d.setContentView(page);Window w=d.getWindow();if(w!=null){w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xfffcfefd));w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);}trackVersionWindow(d);d.show();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xfffcfefd);w.setNavigationBarColor(0xfff3faf7);w.getDecorView().setSystemUiVisibility(w.getDecorView().getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}return d;
    }
    private LinearLayout versionSurface(int tint){LinearLayout c=column();c.setBackground(versionBackdrop(Color.WHITE,tint,15,0xffcce5df));c.setPadding(dp(10),dp(8),dp(10),dp(8));c.setElevation(dp(2));c.setClipToOutline(true);return c;}
    private TextView versionChip(String label,int color,int background){TextView v=text(label,10,color,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(8),dp(3),dp(8),dp(3));v.setBackground(bg(background,15,0));return v;}
    private void versionMetricRow(LinearLayout parent,String[] icons,String[] values,String[] labels){
        LinearLayout line=row();for(int i=0;i<values.length;i++){LinearLayout c=versionSurface(0xffe7f9f3);c.setGravity(Gravity.CENTER);c.addView(dashboardIcon(icons[i],false,28),new LinearLayout.LayoutParams(dp(28),dp(28)));TextView v=text(values[i],19,TEAL_DARK,true);v.setGravity(Gravity.CENTER);c.addView(v);TextView label=text(labels[i],10,MUTED,false);label.setGravity(Gravity.CENTER);c.addView(label);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);if(i>0)p.leftMargin=dp(6);line.addView(c,p);}appendCard(parent,line,7);
    }
    private void versionAction(LinearLayout parent,String title,String detail,Runnable open){
        String icon=title.contains("Suspender")?"bell":title.contains("conductores")?"person":title.contains("rollback")?"refresh":"layers";
        LinearLayout line=row();line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(0,dp(3),0,dp(3));line.addView(dashboardIcon(icon,false,34),new LinearLayout.LayoutParams(dp(34),dp(34)));
        LinearLayout words=column();words.setPadding(dp(9),0,0,0);compactLine(words,title,13,INK,true,2);compactLine(words,detail,11,MUTED,false,0);
        line.addView(words,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=text("›",22,TEAL_DARK,true);arrow.setGravity(Gravity.CENTER);line.addView(arrow,new LinearLayout.LayoutParams(dp(22),dp(40)));
        line.setMinimumHeight(dp(46));line.setOnClickListener(v->open.run());line.setContentDescription(title+". "+detail);parent.addView(line);
    }
    private void versionDivider(LinearLayout parent){View line=new View(this);line.setBackgroundColor(0xffd7ebe5);parent.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void versionItem(LinearLayout parent,Dialog d,JSONObject r,JSONObject current,boolean registered,boolean allow){
        int code=r.optInt("code");boolean active=current!=null&&current.optInt("code")==code;boolean obsolete=current!=null&&code<current.optInt("code");
        boolean rollback=recoveryVersion(r);
        LinearLayout item=versionSurface(active?0xffc9f5e6:rollback?0xfffff9ed:0xfff0faf7);
        LinearLayout top=row();top.setGravity(Gravity.CENTER_VERTICAL);top.addView(dashboardIcon(rollback?"refresh":"layers",active,36),new LinearLayout.LayoutParams(dp(36),dp(36)));
        LinearLayout words=column();words.setPadding(dp(8),0,dp(4),0);compactLine(words,"V"+AppUpdateFlow.displayVersion(r.optString("version")),17,INK,true,2);compactLine(words,"Compilación "+code+" · "+versionDate(r.optLong("builtAt")),10,MUTED,false,0);top.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView flag=versionChip(active?"✓ ACTIVA":rollback?(obsolete?"ROLLBACK HIST.":"ROLLBACK"):obsolete?"HISTÓRICA":registered?"REGISTRADA":"NUEVA",active?Color.WHITE:rollback||!registered&&!obsolete?0xff79500c:TEAL_DARK,active?0xff079b6d:rollback||!registered&&!obsolete?0xffffecc4:0xffdef4eb);top.addView(flag);item.addView(top);
        if(!r.optString("notes").isEmpty())compactLine(item,r.optString("notes"),11,MUTED,false,3);
        if(allow&&!obsolete){TextView action=actionText(registered?(active?"Cambiar modalidad  ›":"Distribuir  ›"):"Registrar  ›",TEAL_DARK,v->{
            if(!canManageRoles)return;
            if(!registered){showVersionConfirmation("Registrar V"+AppUpdateFlow.displayVersion(r.optString("version")),"La compilación quedará registrada sin enviar avisos. Podrás distribuirla después.","layers","",false,"Registrar",()->versionChange(d,"register",code,""));return;}
            chooseVersionDistribution(d,r,code);
        });action.setTextColor(Color.WHITE);action.setTextSize(11);action.setGravity(Gravity.CENTER);action.setPadding(dp(12),0,dp(12),0);action.setBackground(dashboardGradient(0xff20c997,0xff00896c,18,0));LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-2,dp(34));ap.gravity=Gravity.END;ap.topMargin=dp(4);item.addView(action,ap);}
        appendCard(parent,item,6);
    }
    private void versionReports(JSONArray devices){
        LinearLayout[] sections=new LinearLayout[2];Dialog report=versionPage("Versiones informadas","Último reporte por cuenta",sections);sections[1].setVisibility(View.GONE);
        int count=0,up=0,waiting=0,unknown=0;if(devices!=null)for(int i=0;i<devices.length();i++){JSONObject u=devices.optJSONObject(i);if(u==null)continue;count++;JSONObject o=u.optJSONObject("offered");if(o==null||u.optInt("code")<=0)unknown++;else if(u.optInt("code")>=o.optInt("code"))up++;else waiting++;}
        versionMetricRow(sections[0],new String[]{"person","check","clock"},new String[]{String.valueOf(count),String.valueOf(up),String.valueOf(waiting)},new String[]{"Cuentas","Al día","Pendientes"});
        if(unknown>0)compactLine(sections[0],unknown+" sin datos de distribución o instalación",11,MUTED,false,5);
        if(devices!=null)for(int i=0;i<devices.length();i++){JSONObject u=devices.optJSONObject(i);if(u==null)continue;LinearLayout list=versionSurface(0xffebfaf4);LinearLayout top=row();top.setGravity(Gravity.CENTER_VERTICAL);top.addView(dashboardIcon("person",false,40),new LinearLayout.LayoutParams(dp(40),dp(40)));LinearLayout name=column();name.setPadding(dp(9),0,0,0);compactLine(name,u.optString("name","Usuario"),15,INK,true,2);name.addView(versionChip("admin".equals(u.optString("role"))?"Administrador":"Conductor",TEAL_DARK,0xffd8f5e8));top.addView(name,new LinearLayout.LayoutParams(0,-2,1));list.addView(top);spacer(list,7);
            int installed=u.optInt("code");JSONObject offered=u.optJSONObject("offered"),event=u.optJSONObject("update");
            addLine(list,installed>0?"Instalada: "+AppUpdateFlow.displayVersion(u.optString("version"))+" · "+installed:"Sin informe todavía",12,MUTED,false,3);
            if(offered!=null){
                int target=offered.optInt("code");boolean bridge=u.optBoolean("bridgeRequired");addLine(list,(bridge?"Paso de compatibilidad: ":"Disponible: ")+AppUpdateFlow.displayVersion(offered.optString("version"))+" · "+target,12,MUTED,false,3);
                JSONObject finalTarget=u.optJSONObject("finalTarget");if(bridge&&finalTarget!=null)addLine(list,"Después actualizará a "+AppUpdateFlow.displayVersion(finalTarget.optString("version")),11,TEAL_DARK,true,4);
                JSONObject bridgeUpdate=u.optJSONObject("bridgeUpdate");if(bridgeUpdate!=null&&bridgeUpdate.optBoolean("confirmed"))addLine(list,"✓ Compatibilidad instalada",11,TEAL_DARK,true,3);
                String state=installed<=0?"Sin informe de instalación":bridge?"Compatibilidad pendiente":"Actualización pendiente";int tone=ORANGE;
                if(installed>=target){state=event!=null&&event.optBoolean("confirmed")&&installed==target?"Instalación confirmada":"Al día";tone=TEAL_DARK;}
                else if(event!=null&&event.optInt("target")==target){
                    tone=0xff2874a6;
                    switch(event.optString("stage")){
                        case "detected": state="Actualización detectada";break;
                        case "notice_posted": state="Notificación emitida (no confirma lectura)";break;
                        case "screen_presented": state="Pantalla presentada";break;
                        case "download_started": state="Descarga iniciada";break;
                        case "download_verified": state="Descarga verificada";tone=TEAL_DARK;break;
                        case "installer_opened": state="Instalador abierto";break;
                        case "permission_blocked": state="installation".equals(event.optString("detail"))?"Permiso de instalación pendiente":"Notificaciones bloqueadas";tone=ORANGE;break;
                        case "download_error":state="Error de descarga";tone=0xffb3261e;break;
                        case "verification_error":state="Error de verificación";tone=0xffb3261e;break;
                    }
                    JSONObject hits=event.optJSONObject("hits");
                    if(hits!=null){String[][] milestones={{"detected","Detectada"},{"notice_posted","Notificación emitida"},{"screen_presented","Aviso presentado"},{"download_started","Descarga iniciada"},{"download_verified","Archivo verificado"},{"installer_opened","Instalador abierto"}};for(String[] milestone:milestones){long ts=hits.optLong(milestone[0]);if(ts>0)addLine(list,"✓ "+milestone[1]+" · "+versionDate(ts),10,TEAL_DARK,false,2);}}
                    if(event.optLong("at")>0)addLine(list,"Último evento: "+versionDate(event.optLong("at")),11,MUTED,false,3);
                }
                list.addView(versionChip(state,tone,tone==TEAL_DARK?0xffd5f5e5:tone==ORANGE?0xffffedcb:0xffe8f1f6));
            }
            if(u.optLong("at")>0){addLine(list,"Último contacto: "+versionDate(u.optLong("at")),11,MUTED,false,4);if(System.currentTimeMillis()/1000-u.optLong("at")>86400)addLine(list,"Sin reporte reciente (+24 h)",11,ORANGE,true,8);else spacer(list,4);}else spacer(list,8);appendCard(sections[0],list,8);
        }
        if(count==0)compactLine(sections[0],"No hay conductores habilitados para informar versiones.",13,MUTED,false,0);
    }
    private void openTraffic(){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final String account=staffUserId;
        TrafficOverview.Guard guard=()->canManageRoles&&"admin".equals(staffRole)&&staffToken!=null&&java.util.Objects.equals(account,staffUserId);
        new TrafficOverview(this,(path,reply)->api("GET",path,null,(code,response,error)->reply.done(code,response,error)),guard,
            period->GeoSecurityCenter.open(this,period,(method,path,payload,reply)->api(method,path,payload,(code,response,error)->reply.done(code,response,error)),guard::valid),
            this::openGroupedTraffic,period->openTrafficActivity(period,true)).show();
    }
    private String trafficTime(long epoch){
        if(epoch<=0)return "—";
        java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("dd/MM/yyyy · HH:mm:ss",new java.util.Locale("es","UY"));
        f.setTimeZone(java.util.TimeZone.getTimeZone("America/Montevideo"));return f.format(new java.util.Date(epoch*1000L));
    }
    private String trafficCountry(String cc){
        if(!cc.matches("[A-Z]{2}")||"XX".equals(cc))return "País desconocido";
        return new String(Character.toChars(0x1F1E6+cc.charAt(0)-'A'))+new String(Character.toChars(0x1F1E6+cc.charAt(1)-'A'))+"  "+new java.util.Locale("",cc).getDisplayCountry(new java.util.Locale("es","UY"));
    }
    private boolean trafficAllowed(Dialog d,String account){
        return d.isShowing()&&canManageRoles&&"admin".equals(staffRole)&&staffToken!=null&&java.util.Objects.equals(account,staffUserId);
    }
    private void openGroupedTraffic(String period){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final String account=staffUserId;LinearLayout[] sections=new LinearLayout[2];
        Dialog d=premiumPage("","Actividad por IP","Mayor a menor cantidad de accesos · UYT","",sections);
        d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);sections[1].setVisibility(View.GONE);
        LinearLayout controls=card();addLine(controls,"REGISTRO TÉCNICO · NO EXHAUSTIVO",11,TEAL_DARK,true,5);
        addLine(controls,"Tocá una IP para consultar su dirección completa e historial. La consulta de IP queda auditada.",12,MUTED,false,5);
        appendCard(sections[0],controls,10);
        LinearLayout list=column();sections[0].addView(list);
        final int[] page={0};final long[] snapshot={0};final boolean[] busy={false};final Runnable[] reload={null};
        Runnable load=()->{
            if(busy[0]||!trafficAllowed(d,account))return;busy[0]=true;
            list.removeAllViews();addLine(list,"Consultando…",13,MUTED,false,8);
            api("GET","/api/admin/traffic/groups?period="+period+"&page="+page[0]+(snapshot[0]>0?"&until="+snapshot[0]:""),null,(code,body,error)->{
                busy[0]=false;if(!trafficAllowed(d,account))return;list.removeAllViews();
                if(code!=200){addLine(list,"No se pudo consultar. Actualizá para reintentar.",13,MUTED,false,8);return;}
                try{
                    JSONObject data=new JSONObject(body);JSONArray items=data.optJSONArray("items");
                    if(items==null){addLine(list,"Telemetría todavía no habilitada",13,MUTED,false,8);return;}
                    snapshot[0]=data.optLong("until");JSONObject coverage=data.optJSONObject("coverage");
                    if(coverage!=null&&coverage.optBoolean("partial"))addLine(list,"Período parcial · solo registros conservados.",11,MUTED,false,7);
                    if(items.length()==0)addLine(list,"Sin accesos registrados en el período.",14,MUTED,false,8);
                    for(int i=0;i<items.length();i++){
                        JSONObject item=items.optJSONObject(i);if(item==null)continue;String key=item.optString("ip_key");if(!key.matches("[a-f0-9]{64}"))continue;
                        LinearLayout c=card(),line=row(),words=column(),detail=column();dashboardSurface(c,Color.WHITE,0xffedf7f3,12);
                        TextView label=text("IP · "+key.substring(0,8),16,INK,true);words.addView(label);
                        addLine(words,trafficCountry(item.optString("country","XX")),12,MUTED,false,3);
                        if(item.optInt("suspicious")==1)addLine(words,"Actividad para revisar",11,ORANGE,true,0);
                        line.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                        TextView count=text("×"+trafficValue(item,"requests"),19,TEAL_DARK,true);count.setGravity(Gravity.CENTER);count.setPadding(dp(8),dp(5),dp(8),dp(5));line.addView(count);
                        TextView arrow=text("⌄",22,TEAL_DARK,true);arrow.setGravity(Gravity.CENTER);line.addView(arrow,new LinearLayout.LayoutParams(dp(32),dp(48)));
                        line.setMinimumHeight(dp(56));line.setContentDescription("Consultar IP e historial, "+item.optLong("requests")+" accesos");
                        c.addView(line);detail.setVisibility(View.GONE);c.addView(detail);
                        final boolean[] loaded={false},pending={false};
                        line.setOnClickListener(v->{
                            if(!trafficAllowed(d,account))return;
                            if(detail.getVisibility()==View.VISIBLE){detail.setVisibility(View.GONE);arrow.setText("⌄");return;}
                            detail.setVisibility(View.VISIBLE);arrow.setText("⌃");
                            if(!loaded[0]&&!pending[0]){
                                detail.removeAllViews();versionDivider(detail);
                                addLine(detail,"Primer acceso: "+trafficTime(item.optLong("firstSeen")),12,MUTED,false,4);
                                addLine(detail,"Último acceso: "+trafficTime(item.optLong("lastSeen")),12,MUTED,false,6);
                                addLine(detail,"Páginas: "+trafficValue(item,"pages")+" · Eventos registrados: "+trafficValue(item,"requests"),12,MUTED,false,8);
                                loadGroupedHistory(d,account,period,key,snapshot[0],0,detail,label,loaded,pending);
                            }
                        });
                        appendCard(list,c,8);
                    }
                    LinearLayout nav=row();Button prev=button("Anterior",false,v->{if(page[0]>0){page[0]--;reload[0].run();}});prev.setEnabled(page[0]>0);
                    nav.addView(prev,new LinearLayout.LayoutParams(0,dp(46),1));Button next=button("Siguiente",false,v->{page[0]++;reload[0].run();});next.setEnabled(data.optBoolean("hasMore"));nav.addView(next,new LinearLayout.LayoutParams(0,dp(46),1));list.addView(nav);
                }catch(Exception ignored){addLine(list,"Respuesta no disponible.",13,MUTED,false,8);}
            });
        };
        reload[0]=load;controls.addView(button("Actualizar",false,v->{if(!busy[0]){page[0]=0;snapshot[0]=0;load.run();}}),new LinearLayout.LayoutParams(-1,dp(46)));handler.post(load);
    }
    private void loadGroupedHistory(Dialog d,String account,String period,String key,long snapshot,int page,LinearLayout target,TextView label,boolean[] loaded,boolean[] pending){
        if(pending[0]||!trafficAllowed(d,account))return;pending[0]=true;
        TextView loading=text("Consultando accesos…",12,MUTED,false);target.addView(loading);
        try{
            JSONObject p=new JSONObject().put("ipKey",key);if(page==0)p.put("reveal",true).put("reason","security_review");
            api("POST","/api/admin/traffic/history?period="+period+"&until="+snapshot+"&page="+page,p,(code,body,error)->{
                pending[0]=false;if(!trafficAllowed(d,account))return;target.removeView(loading);
                try{
                    if(code!=200)throw new Exception();
                    JSONObject data=new JSONObject(body);JSONArray items=data.optJSONArray("items");if(items==null)throw new Exception();
                    if(page==0){String ip=data.optString("ip","");if(!ip.isEmpty()&&!"null".equals(ip))label.setText(ip);loaded[0]=true;}
                    if(items.length()==0)addLine(target,"No quedan accesos en el período.",12,MUTED,false,5);
                    for(int i=0;i<items.length();i++){
                        JSONObject e=items.optJSONObject(i);if(e==null)continue;int status=e.optInt("status");LinearLayout event=row(),description=column();
                        addLine(description,trafficTime(e.optLong("ts")),13,INK,true,2);
                        String route=e.optString("route").replace('_',' ');addLine(description,route+" · "+e.optString("source").toUpperCase(java.util.Locale.ROOT)+" · "+e.optString("method"),11,MUTED,false,3);
                        event.addView(description,new LinearLayout.LayoutParams(0,-2,1));
                        TextView result=text("HTTP "+status,11,status>=400?ORANGE:TEAL_DARK,true);event.addView(result);target.addView(event);versionDivider(target);
                    }
                    if(data.optBoolean("hasMore")){
                        Button more=button("Ver más accesos",false,v->{target.removeView(v);loadGroupedHistory(d,account,period,key,snapshot,page+1,target,label,loaded,pending);});
                        target.addView(more,new LinearLayout.LayoutParams(-1,dp(44)));
                    }
                }catch(Exception ignored){
                    Button retry=button("Reintentar historial",false,v->{target.removeView(v);loadGroupedHistory(d,account,period,key,snapshot,page,target,label,loaded,pending);});target.addView(retry,new LinearLayout.LayoutParams(-1,dp(44)));
                }
            });
        }catch(Exception ignored){pending[0]=false;target.removeView(loading);addLine(target,"No disponible.",12,MUTED,false,5);}
    }
    private void openTrafficActivity(String period,boolean security){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final String account=staffUserId;LinearLayout[] sections=new LinearLayout[2];
        Dialog d=premiumPage("",security?"Alertas de seguridad":"Actividad reciente","Registro técnico seleccionado · No exhaustivo","",sections);
        sections[1].setVisibility(View.GONE);LinearLayout list=column();sections[0].addView(list);
        final int[] page={0};final boolean[] busy={false};final Runnable[] reload={null};
        Runnable load=()->{
            if(busy[0]||!d.isShowing()||!canManageRoles||!java.util.Objects.equals(account,staffUserId))return;busy[0]=true;
            list.removeAllViews();addLine(list,"Consultando…",13,MUTED,false,8);
            api("GET","/api/admin/traffic/"+(security?"security":"activity")+"?period="+period+(security?"":"&page="+page[0]),null,(code,body,error)->{
                busy[0]=false;if(!d.isShowing()||!canManageRoles||!java.util.Objects.equals(account,staffUserId))return;list.removeAllViews();
                if(code!=200){addLine(list,"No disponible",13,MUTED,false,8);return;}
                try{JSONObject data=new JSONObject(body);JSONArray items=data.optJSONArray("items");
                    if(items==null){addLine(list,"Telemetría todavía no habilitada",13,MUTED,false,8);return;}
                    if(items.length()==0)addLine(list,security?"Sin alertas observadas":"Sin actividad registrada",13,MUTED,false,8);
                    for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item==null)continue;LinearLayout c=card();String key=item.optString("ip_key");
                        addLine(c,"IP · "+key.substring(0,Math.min(8,key.length())),15,INK,true,5);
                        if(security){addLine(c,"Atención · "+("404_repeated".equals(item.optString("reason"))?"Respuestas 404 repetidas":"Respuestas de autorización o frecuencia repetidas"),13,ORANGE,true,5);addLine(c,"Solicitudes observadas: "+item.optInt("requests")+" · "+item.optString("review"),12,MUTED,false,5);}
                        else{addLine(c,item.optString("country")+" · "+item.optString("route")+" · HTTP "+item.optInt("status"),13,MUTED,false,5);addLine(c,versionDate(item.optLong("ts")),11,MUTED,false,4);}
                        versionAction(c,"Consultar detalle","Actividad asociada",()->openTrafficIp(period,key));
                        if(security){String eventKey=item.optString("eventKey");versionAction(c,"Revisar alerta","Marcar revisada, observar o descartar",()->new AlertDialog.Builder(this).setTitle("Revisión de alerta").setItems(new String[]{"Marcar revisada","Mantener en observación","Descartar falsa alarma"},(dialog,which)->{
                            if(!d.isShowing()||!canManageRoles||!java.util.Objects.equals(account,staffUserId))return;
                            try{JSONObject p=new JSONObject().put("eventKey",eventKey).put("status",new String[]{"reviewed","watch","dismissed"}[which]);api("PATCH","/api/admin/traffic/security?period="+period,p,(status,response,problem)->{if(!d.isShowing()||!canManageRoles||!java.util.Objects.equals(account,staffUserId))return;if(status==200&&reload[0]!=null)reload[0].run();else message("No se pudo actualizar la revisión");});}catch(Exception ignored){message("No disponible");}
                        }).setNegativeButton("Cancelar",null).show());}
                        appendCard(list,c,8);
                    }
                    if(!security){LinearLayout nav=row();Button prev=button("Anterior",false,v->{if(page[0]>0&&reload[0]!=null){page[0]--;reload[0].run();}});prev.setEnabled(page[0]>0);nav.addView(prev,new LinearLayout.LayoutParams(0,dp(46),1));Button next=button("Siguiente",false,v->{if(page[0]<20&&reload[0]!=null){page[0]++;reload[0].run();}});next.setEnabled(data.optBoolean("hasMore")&&page[0]<20);nav.addView(next,new LinearLayout.LayoutParams(0,dp(46),1));list.addView(nav);}
                }catch(Exception ignored){addLine(list,"Respuesta no disponible",13,MUTED,false,8);}
            });
        };reload[0]=load;sections[0].addView(button("Actualizar",false,v->load.run()),new LinearLayout.LayoutParams(-1,dp(46)));handler.post(load);
    }
    private void openTrafficIp(String period,String key){
        if(!canManageRoles||staffToken==null||!key.matches("[a-f0-9]{64}"))return;
        final String account=staffUserId;LinearLayout[] sections=new LinearLayout[2];Dialog d=premiumPage("","Detalle de IP","Actividad observada · No identifica una persona","",sections);
        d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);sections[1].setVisibility(View.GONE);LinearLayout c=card();appendCard(sections[0],c,10);
        try{JSONObject p=new JSONObject().put("ipKey",key);api("POST","/api/admin/traffic/ip-detail?period="+period,p,(code,body,error)->{
            if(!d.isShowing()||!canManageRoles||!java.util.Objects.equals(account,staffUserId))return;
            if(code!=200){addLine(c,"No disponible",13,MUTED,false,0);return;}
            try{JSONObject obj=new JSONObject(body),detail=obj.optJSONObject("detail");if(detail==null){addLine(c,"Sin datos",13,MUTED,false,0);return;}
                addLine(c,"IP · "+key.substring(0,8),18,INK,true,7);
                for(String[] metric:new String[][]{{"Solicitudes","requests"},{"Páginas","pages"},{"403","errors403"},{"404","errors404"},{"429","errors429"}})addLine(c,metric[0]+" · "+trafficValue(detail,metric[1]),14,INK,true,5);
                addLine(c,"Primera actividad: "+versionDate(detail.optLong("firstSeen")),12,MUTED,false,4);addLine(c,"Última actividad: "+versionDate(detail.optLong("lastSeen")),12,MUTED,false,8);
                c.addView(button("Revelar IP · revisión de seguridad",false,v->new AlertDialog.Builder(this).setTitle("Consultar IP completa").setMessage("La consulta quedará registrada por motivos de seguridad.").setNegativeButton("Cancelar",null).setPositiveButton("Consultar",(x,w)->{
                    try{JSONObject reveal=new JSONObject().put("ipKey",key).put("reveal",true).put("reason","security_review");api("POST","/api/admin/traffic/ip-detail?period="+period,reveal,(status,response,problem)->{if(!d.isShowing()||!canManageRoles||!java.util.Objects.equals(account,staffUserId))return;try{String ip=new JSONObject(response).optString("ip","");if(status==200&&!ip.isEmpty()&&!"null".equals(ip)){AlertDialog shown=new AlertDialog.Builder(this).setTitle("IP consultada").setMessage(ip).setPositiveButton("Cerrar",null).create();shown.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);shown.show();}else message("No disponible");}catch(Exception ignored){message("No disponible");}});}catch(Exception ignored){message("No disponible");}
                }).show()),new LinearLayout.LayoutParams(-1,dp(48)));
            }catch(Exception ignored){addLine(c,"No disponible",13,MUTED,false,0);}
        });}catch(Exception ignored){addLine(c,"No disponible",13,MUTED,false,0);}
    }
    private String trafficValue(JSONObject data,String key){
        if(data==null||data.isNull(key)||!data.has(key))return "—";
        return java.text.NumberFormat.getIntegerInstance(new java.util.Locale("es","UY")).format(data.optLong(key));
    }
    private void openAppVersions(){
        if(!visible||isFinishing()||isDestroyed()||!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        if(managementVersionWait!=null)return;managementVersionWait=startManagementWait(managementVersionTile);final ManagementExperience.Wait indicator=managementVersionWait;
        final String session=staffToken;final long request=++versionRequestGeneration;
        api("GET","/api/admin/app-versions",null,(code,body,error)->{
            endManagementWait(indicator,code==200);if(managementVersionWait==indicator)managementVersionWait=null;
            if(!visible||isFinishing()||isDestroyed()||request!=versionRequestGeneration||!session.equals(staffToken)||!"admin".equals(staffRole))return;
            if(code!=200){message(error.isEmpty()?"Centro de versiones no disponible":error);return;}
            try{
                JSONObject data=new JSONObject(body);JSONArray releases=data.optJSONArray("releases"),devices=data.optJSONArray("devices"),candidates=data.optJSONArray("candidates");JSONObject current=data.optJSONObject("active");
                final boolean allow=canManageRoles&&data.optBoolean("canDistribute",false);
                showVersionCenter(data,allow);
            }catch(Exception e){message("Respuesta de versiones inválida");}
        });
    }
    private Dialog showVersionCenter(JSONObject data,boolean allow){
        JSONArray releases=data.optJSONArray("releases"),devices=data.optJSONArray("devices"),candidates=data.optJSONArray("candidates");JSONObject current=data.optJSONObject("active");
        LinearLayout[] views=new LinearLayout[2];Dialog d=versionPage("Centro de versiones",allow?"Gestión de actualizaciones de la aplicación":"Consulta de actualizaciones",views);LinearLayout content=views[0],footer=views[1];
        LinearLayout status=versionSurface(0xffbbf1dc);LinearLayout top=row();top.setGravity(Gravity.CENTER_VERTICAL);top.addView(dashboardIcon("layers",true,48),new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout words=column();words.setPadding(dp(10),0,0,0);
        compactLine(words,"VERSIÓN INSTALADA",10,TEAL_DARK,true,2);compactLine(words,"V"+AppUpdateFlow.displayVersion(BuildConfig.VERSION_NAME),24,INK,true,2);
        compactLine(words,"Compilación "+BuildConfig.VERSION_CODE+" · "+versionDate(BuildConfig.VIA_BUILD_EPOCH),10,MUTED,false,0);top.addView(words,new LinearLayout.LayoutParams(0,-2,1));status.addView(top);
        if(allow){spacer(status,6);versionDivider(status);LinearLayout dist=row();dist.setGravity(Gravity.CENTER_VERTICAL);LinearLayout dw=column();compactLine(dw,"En distribución",11,MUTED,false,1);compactLine(dw,current==null?"Sin distribución activa":"V"+AppUpdateFlow.displayVersion(current.optString("version")),15,TEAL_DARK,true,0);dist.addView(dw,new LinearLayout.LayoutParams(0,-2,1));
        if(current!=null){TextView suspend=versionChip("Suspender avisos",0xff80530c,0xffffedc9);suspend.setMinHeight(dp(38));suspend.setOnClickListener(v->showVersionConfirmation("Suspender avisos","No modifica las APK instaladas. Podrás volver a autorizar una versión.","bell","",true,"Suspender",()->versionChange(d,"suspend",0,"")));dist.addView(suspend);}status.addView(dist);}
        appendCard(content,status,7);
        if(allow){
                    java.util.ArrayList<JSONObject> registered=new java.util.ArrayList<>(),pending=new java.util.ArrayList<>(),recovery=new java.util.ArrayList<>();
                    if(releases!=null)for(int i=0;i<releases.length();i++){JSONObject r=releases.optJSONObject(i);if(r!=null)(recoveryVersion(r)?recovery:registered).add(r);}
                    if(candidates!=null)for(int i=0;i<candidates.length();i++){JSONObject r=candidates.optJSONObject(i);if(r!=null)(recoveryVersion(r)?recovery:pending).add(r);}
                    java.util.Comparator<JSONObject> newest=(a,b)->Integer.compare(b.optInt("code"),a.optInt("code"));registered.sort(newest);pending.sort(newest);recovery.sort(newest);
                    versionMetricRow(content,new String[]{"person","layers","clock"},new String[]{String.valueOf(devices==null?0:devices.length()),String.valueOf(registered.size()+pending.size()),String.valueOf(recovery.size())},new String[]{"Cuentas reportadas","Versiones","Rollbacks"});
                    if(!data.optBoolean("catalogAvailable",true))addLine(content,"Catálogo no disponible. Volvé a consultar.",12,ORANGE,false,8);
                    addLine(content,"Versiones disponibles",16,INK,true,6);
                    JSONObject next=null;boolean nextRegistered=false;
                    for(JSONObject r:pending)if(current==null||r.optInt("code")>current.optInt("code")){next=r;break;}
                    for(JSONObject r:registered)if((current==null||r.optInt("code")>current.optInt("code"))&&(next==null||r.optInt("code")>next.optInt("code"))){next=r;nextRegistered=true;break;}
                    if(next!=null)versionItem(content,d,next,current,nextRegistered,true);
                    if(current!=null)versionItem(content,d,current,current,true,true);else if(!registered.isEmpty()&&(next==null||next.optInt("code")!=registered.get(0).optInt("code")))versionItem(content,d,registered.get(0),current,true,true);
                    if(next==null&&current==null&&registered.isEmpty())addLine(content,"No hay compilaciones normales disponibles.",12,MUTED,false,6);
                    LinearLayout links=versionSurface(0xffe9faf4);versionAction(links,"Versiones de los conductores",(devices==null?0:devices.length())+" cuentas · Último reporte",()->versionReports(devices));versionDivider(links);
                    versionAction(links,"Recuperación y rollback",recovery.size()+" compilaciones técnicas",()->{
                        LinearLayout[] s=new LinearLayout[2];Dialog detail=versionPage("Recuperación técnica","Rollbacks y restauraciones seguras",s);s[1].setVisibility(View.GONE);versionMetricRow(s[0],new String[]{"shield"},new String[]{String.valueOf(recovery.size())},new String[]{"Compilaciones técnicas"});
                        if(recovery.isEmpty())addLine(s[0],"Sin compilaciones de recuperación.",13,MUTED,false,0);
                        for(JSONObject r:recovery){boolean reg=false;if(releases!=null)for(int i=0;i<releases.length();i++){JSONObject x=releases.optJSONObject(i);if(x!=null&&x.optInt("code")==r.optInt("code"))reg=true;}versionItem(s[0],detail,r,current,reg,true);}
                    });versionDivider(links);versionAction(links,"Historial de versiones",(registered.size()+pending.size())+" compilaciones normales",()->{
                        LinearLayout[] s=new LinearLayout[2];Dialog detail=versionPage("Historial de versiones","Más recientes primero",s);s[1].setVisibility(View.GONE);
                        versionMetricRow(s[0],new String[]{"layers","check","clock"},new String[]{String.valueOf(registered.size()+pending.size()),current==null?"0":"1",registered.isEmpty()?"—":AppUpdateFlow.displayVersion(registered.get(0).optString("version"))},new String[]{"Compilaciones","Activa","Registrada reciente"});
                        java.util.ArrayList<JSONObject> all=new java.util.ArrayList<>(registered);all.addAll(pending);all.sort(newest);for(JSONObject r:all)versionItem(s[0],detail,r,current,registered.contains(r),true);
                    });appendCard(content,links,8);
                }else{LinearLayout links=versionSurface(0xffe9faf4);versionAction(links,"Versiones de los conductores","Consultar último reporte",()->versionReports(devices));appendCard(content,links,8);}
        TextView refresh=actionText("↻  Actualizar catálogo",Color.WHITE,v->{d.dismiss();openAppVersions();});refresh.setTextSize(15);refresh.setTextColor(Color.WHITE);refresh.setGravity(Gravity.CENTER);refresh.setBackground(dashboardGradient(0xff22d0a0,0xff008d72,23,0));refresh.setElevation(dp(3));footer.addView(refresh,new LinearLayout.LayoutParams(-1,dp(44)));return d;
    }
    private void versionChange(Dialog d,String action,int code,String mode){
        if(!canManageRoles||!"admin".equals(staffRole)||staffToken==null)return;
        final long request=versionRequestGeneration;final String session=staffToken;
        try{api("PATCH","/api/admin/app-versions",new JSONObject().put("action",action).put("code",code).put("mode",mode),(status,body,error)->{if(status==200){if(appUpdates!=null&&session.equals(staffToken))appUpdates.refreshRelease();if(visible&&request==versionRequestGeneration&&session.equals(staffToken)&&d.isShowing()){closeVersionWindows();openAppVersions();}}else if(visible&&request==versionRequestGeneration&&session.equals(staffToken)&&d.isShowing())message(error.isEmpty()?"No se pudo modificar la distribución":error);});}catch(Exception e){message("No se pudo preparar la operación.");}
    }
    private void confirmDriverStatus(String id,String name,String target) {
        boolean block="blocked".equals(target);
        new AlertDialog.Builder(this)
            .setTitle(block?"Bloquear conductor":"Habilitar conductor")
            .setMessage(block?"Se revocará inmediatamente el acceso de "+name+".":
                "¿Aprobás o reactivás a "+name+" para operar?")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Confirmar",(d,w)->{
                try {
                    JSONObject patch=new JSONObject().put("status",target);
                    api("PATCH","/api/admin/drivers/"+Uri.encode(id),patch,(status,result,error)->{
                        if(status==200){message("Estado actualizado");loadAdmin();}
                        else message(error.isEmpty()?"No se pudo modificar el conductor":error);
                    });
                }catch(Exception e){message("No se pudo preparar la operación");}
            }).show();
    }

    // Selector profesional: solo cuentas reales, sin simular GPS ni disponibilidad.
    private void editDriverVehicle(JSONObject driver){
        if(!"admin".equals(staffRole))return;
        JSONObject vehicle=driver.optJSONObject("vehicle");
        LinearLayout[] views=new LinearLayout[2];
        Dialog dialog=premiumPage("FICHA OPERATIVA","Vehículo del conductor",
            driver.optString("name","Conductor"),"Edición",views);
        LinearLayout body=views[0],footer=views[1];
        addLine(body,"Registrá datos verificados. La capacidad evitará asignar viajes incompatibles.",
            13,MUTED,false,18);
        EditText plate=authField(body,"MATRÍCULA","APP0061",
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,false);
        EditText make=authField(body,"MARCA","Marca del vehículo",InputType.TYPE_CLASS_TEXT,false);
        EditText model=authField(body,"MODELO","Modelo del vehículo",InputType.TYPE_CLASS_TEXT,false);
        EditText seats=authField(body,"CAPACIDAD DE PASAJEROS","Ej.: 4",
            InputType.TYPE_CLASS_NUMBER,false);
        EditText bags=authField(body,"CAPACIDAD DE EQUIPAJE (VALIJAS)","Ej.: 3",
            InputType.TYPE_CLASS_NUMBER,false);
        if(vehicle!=null){
            plate.setText(vehicle.optString("plate","").replace("null",""));
            make.setText(vehicle.optString("make","").replace("null",""));
            model.setText(vehicle.optString("model","").replace("null",""));
            if(!vehicle.isNull("passengerCapacity"))
                seats.setText(vehicle.optString("passengerCapacity",""));
            if(!vehicle.isNull("luggageCapacity"))
                bags.setText(vehicle.optString("luggageCapacity",""));
        }
        TextView error=text("",12,ORANGE,false);
        footer.addView(error);
        Button save=button("Guardar ficha  →",true,null);
        footer.addView(save,new LinearLayout.LayoutParams(-1,dp(46)));
        save.setOnClickListener(v->{
            try{
                JSONObject payload=new JSONObject()
                    .put("plate",plate.getText().toString().trim())
                    .put("make",make.getText().toString().trim())
                    .put("model",model.getText().toString().trim())
                    .put("passengerCapacity",seats.length()==0?JSONObject.NULL:
                        Integer.parseInt(seats.getText().toString()))
                    .put("luggageCapacity",bags.length()==0?JSONObject.NULL:
                        Integer.parseInt(bags.getText().toString()));
                save.setEnabled(false);
                api("PATCH","/api/admin/drivers/"+
                    Uri.encode(driver.optString("id"))+"/vehicle",payload,(status,response,reason)->{
                    if(status==200){
                        dialog.dismiss();
                        message("Ficha del vehículo actualizada.");
                        adminLoaded=false;
                        loadAdmin();
                    }else{
                        save.setEnabled(true);
                        error.setText(reason.isEmpty()?"No se pudo guardar la ficha.":reason);
                    }
                });
            }catch(Exception ex){error.setText("Revisá matrícula y capacidades numéricas.");}
        });
    }

    private void driverAssignmentDialog(JSONObject booking) {
        if(!"admin".equals(staffRole))return;
        LinearLayout[] views=new LinearLayout[2];
        Dialog selection=premiumPage("PASO 1 DE 2","Asignar conductor",
            booking.optString("id"),"Asignación",views);
        LinearLayout body=views[0];
        LinearLayout summary=card();
        addLine(summary,"TRASLADO",10,MUTED,true,8);
        addLine(summary,compactDate(booking.optString("date"))+" · "+
            booking.optString("time"),16,INK,true,8);
        addLine(summary,prettyAddress(booking.optString("origin"))+"  →  "+
            prettyAddress(booking.optString("destination")),13,INK,false,0);
        appendCard(body,summary,14);
        addLine(body,"CONDUCTORES HABILITADOS",11,TEAL_DARK,true,7);
        addLine(body,"La agenda puede detectar cruces de horarios. No hay seguimiento GPS ni presencia en línea en esta versión.",
            12,MUTED,false,13);
        LinearLayout options=column();
        body.addView(options);
        addLine(options,"Consultando conductores y agenda…",14,MUTED,false,0);
        api("GET","/api/admin/requests/"+Uri.encode(booking.optString("id"))+
            "/assignment-options",null,(status,response,error)->{
            if(!selection.isShowing())return;
            options.removeAllViews();
            if(status!=200){
                addLine(options,"No se pudieron cargar los conductores.",16,INK,true,9);
                addLine(options,error.isEmpty()?
                    "El motor de despacho V26 todavía no está activo. La asignación permanece sin cambios.":
                    error,13,ORANGE,false,12);
                options.addView(button("Volver al traslado",false,v->{
                    selection.dismiss();details(booking);
                }),new LinearLayout.LayoutParams(-1,dp(44)));
                return;
            }
            try {
                JSONObject payload=new JSONObject(response);
                if(!payload.optBoolean("assignable",false)){
                    addLine(options,"Este traslado ya no admite asignaciones.",
                        14,ORANGE,true,0);
                    return;
                }
                String currentId=payload.optString("assignedDriverId","");
                if("null".equals(currentId))currentId="";
                final String expected=currentId;
                JSONArray list=payload.getJSONArray("drivers");
                if(list.length()==0){
                    addLine(options,"Todavía no hay conductores habilitados.",
                        15,INK,true,7);
                    addLine(options,"Aprobá un conductor desde Gestión antes de asignar.",
                        12,MUTED,false,0);
                }
                for(int i=0;i<list.length();i++){
                    JSONObject driver=list.optJSONObject(i);
                    if(driver==null)continue;
                    String name=driver.optString("name","Conductor");
                    String id=driver.optString("id","");
                    boolean verified=driver.optBoolean("emailVerified",false);
                    JSONArray problems=driver.optJSONArray("conflicts");
                    boolean conflict=problems!=null&&problems.length()>0;
                    boolean capacityConflict=driver.optBoolean("capacityConflict",false);
                    boolean current=id.equals(expected);
                    LinearLayout tile=card();
                    LinearLayout header=row();
                    TextView driverName=text(name,16,INK,true);
                    header.addView(driverName,new LinearLayout.LayoutParams(0,-2,1));
                    TextView state=text(current?"ASIGNADO":conflict?"CRUCE DE AGENDA":
                        capacityConflict?"CAPACIDAD INSUFICIENTE":
                        verified?"APROBADO":"CORREO PENDIENTE",10,
                        conflict?ORANGE:TEAL_DARK,true);
                    state.setPadding(dp(7),dp(5),dp(7),dp(5));
                    state.setBackground(bg(conflict?Color.rgb(255,244,232):SOFT,12,0));
                    header.addView(state);
                    tile.addView(header);
                    spacer(tile,8);
                    JSONObject vehicle=driver.optJSONObject("vehicle");
                    String plate=vehicle==null?"":vehicle.optString("plate","");
                    String make=vehicle==null?"":vehicle.optString("make","");
                    String model=vehicle==null?"":vehicle.optString("model","");
                    String vehicleLabel=(plate.isEmpty()||"null".equals(plate))?
                        "Vehículo y matrícula: pendiente de registrar":
                        (make+" "+model+" · "+plate).trim();
                    addLine(tile,vehicleLabel,12,MUTED,false,5);
                    String contact=driver.optString("phone","");
                    if(!contact.isEmpty()&&!"null".equals(contact)){
                        addLine(tile,"Celular · "+contact,12,MUTED,false,4);
                    }
                    if(vehicle!=null){
                        int seats=vehicle.optInt("passengerCapacity",-1);
                        int bags=vehicle.optInt("luggageCapacity",-1);
                        if(seats>0&&bags>=0)addLine(tile,
                            "Capacidad: "+seats+" pasajero(s) · "+bags+" valija(s)",
                            11,MUTED,false,6);
                    }
                    addLine(tile,conflict?
                        "El conductor tiene otro servicio en este horario.":
                        capacityConflict?"Capacidad insuficiente para esta reserva.":
                        "Sin cruces conocidos · disponibilidad GPS no verificada",
                        12,(conflict||capacityConflict)?ORANGE:MUTED,false,10);
                    if(conflict){
                        for(int j=0;j<Math.min(2,problems.length());j++){
                            JSONObject clash=problems.optJSONObject(j);
                            if(clash!=null)addLine(tile,
                                "Coincide con "+clash.optString("bookingId","otro traslado")+
                                " · "+clash.optString("date")+" "+clash.optString("time"),
                                11,ORANGE,false,5);
                        }
                    }
                    Button select=button(current?"Conductor actual":
                        conflict?"Horario no disponible":
                        capacityConflict?"Capacidad insuficiente":"Seleccionar  →",
                        !current&&!conflict&&!capacityConflict,
                        v->{selection.dismiss();confirmPremiumAssignment(booking,id,name,expected);});
                    select.setEnabled(!current&&!conflict&&!capacityConflict&&verified);
                    select.setAlpha(select.isEnabled()?1f:.52f);
                    tile.addView(select,new LinearLayout.LayoutParams(-1,dp(43)));
                    appendCard(options,tile,10);
                }
                if(!expected.isEmpty()){
                    TextView unassign=actionText("Quitar conductor asignado",ORANGE,v->{
                        selection.dismiss();
                        confirmPremiumAssignment(booking,null,"Sin conductor",expected);
                    });
                    unassign.setGravity(Gravity.CENTER);
                    options.addView(unassign);
                }
            } catch(Exception ex){
                addLine(options,"Respuesta de asignaciones inválida. No se modificó nada.",
                    13,ORANGE,false,0);
            }
        });
    }

    // Confirmación separada y con control de cambio concurrente en el servidor.
    private void confirmPremiumAssignment(JSONObject booking,String driverId,
            String driverName,String expectedId) {
        LinearLayout[] views=new LinearLayout[2];
        final boolean removing=driverId==null;
        Dialog confirm=premiumPage("PASO 2 DE 2",removing?"Quitar conductor":
            "Confirmar asignación",booking.optString("id"),"Revisar",views);
        LinearLayout body=views[0],footer=views[1];
        addLine(body,removing?"El traslado quedará sin conductor asignado.":
            "Estás por asignar el siguiente conductor:",14,MUTED,false,13);
        LinearLayout card=card();
        addLine(card,"CONDUCTOR",10,TEAL_DARK,true,8);
        addLine(card,driverName,19,INK,true,13);
        View divider=new View(this);divider.setBackgroundColor(BORDER);
        card.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        spacer(card,12);
        premiumKeyValue(card,"FECHA Y HORA",compactDate(booking.optString("date"))+
            " · "+booking.optString("time"),true);
        premiumKeyValue(card,"RECORRIDO",
            prettyAddress(booking.optString("origin"))+" → "+
            prettyAddress(booking.optString("destination")),true);
        addLine(card,"Reserva: "+statusName(booking.optString("status")),
            12,MUTED,false,0);
        appendCard(body,card,14);
        addLine(body,"Asignar un conductor no confirma automáticamente el viaje al pasajero.",
            13,TEAL_DARK,true,9);
        addLine(body,"La disponibilidad en tiempo real no se conoce. El servidor volverá a validar la agenda y los permisos antes de guardar.",
            12,MUTED,false,0);
        TextView errorMsg=text("",12,ORANGE,false);
        footer.addView(errorMsg);
        Button save=button(removing?"Quitar asignación":"Confirmar asignación",true,null);
        footer.addView(save,new LinearLayout.LayoutParams(-1,dp(46)));
        save.setOnClickListener(v->{
            save.setEnabled(false);
            errorMsg.setText("Guardando la asignación…");
            try{
                JSONObject payload=new JSONObject();
                payload.put("driverId",driverId==null?JSONObject.NULL:driverId);
                payload.put("expectedDriverId",
                    expectedId==null||expectedId.isEmpty()?JSONObject.NULL:expectedId);
                api("POST","/api/admin/requests/"+
                    Uri.encode(booking.optString("id"))+"/assign",payload,
                    (status,response,error)->{
                        if(status==200){
                            confirm.dismiss();
                            try{
                                booking.put("assignedDriverId",driverId==null?JSONObject.NULL:driverId);
                                booking.put("assignedDriverName",
                                    driverId==null?JSONObject.NULL:driverName);
                            }catch(Exception ignored){}
                            refreshAfterReservationMutation();
                            premiumAssignmentResult(booking,driverName,removing);
                        }else{
                            save.setEnabled(true);
                            errorMsg.setText(error.isEmpty()?
                                "No se guardó: revisá agenda y asignación.":error);
                        }
                    });
            }catch(Exception ex){
                save.setEnabled(true);
                errorMsg.setText("No se pudo preparar la confirmación.");
            }
        });
    }

    private void premiumAssignmentResult(JSONObject booking,String name,boolean removed) {
        LinearLayout[] views=new LinearLayout[2];
        Dialog result=premiumPage("GESTIÓN DE CONDUCTORES",
            removed?"Asignación retirada":"Conductor asignado",
            booking.optString("id"),"Actualizado",views);
        LinearLayout content=views[0],footer=views[1];
        LinearLayout success=card();
        addLine(success,"✓  "+(removed?"Traslado sin conductor":name),
            19,TEAL_DARK,true,13);
        addLine(success,removed?
            "El traslado está pendiente de una nueva asignación.":
            "Asignación registrada. La confirmación del pasajero y el estado del viaje son independientes.",
            13,INK,false,9);
        addLine(success,"Estado del servicio: "+statusName(booking.optString("status")),
            12,MUTED,false,0);
        appendCard(content,success,12);
        footer.addView(button("Volver al detalle",true,v->{
            result.dismiss();details(booking);
        }),new LinearLayout.LayoutParams(-1,dp(46)));
    }

    // Local read-only diagnostics: never change hours, availability or acknowledgement history.
    private void openAlertDiagnostics(){
        if(staffToken==null||staffUserId.isEmpty())return;
        final String account=staffUserId;
        LinearLayout[] panels=new LinearLayout[2];Dialog d=premiumPage("","Diagnóstico de alertas","Comprobaciones de este teléfono","",panels);
        LinearLayout body=panels[0],footer=panels[1];
        final String[] lastCheck={"Sin comprobaciones manuales en esta pantalla."};
        final TextView resultLine=text(lastCheck[0],13,INK,true);
        resultLine.setPadding(dp(6),dp(5),dp(6),dp(5));
        Runnable render=()->{
            if(!d.isShowing()||!account.equals(staffUserId)||staffToken==null)return;
            body.removeAllViews();
            LinearLayout local=card();dashboardSurface(local,Color.WHITE,0xffedf7f3,9);
            dashboardHeading(local,"bell","Preferencias y permisos","");
            AlertHours hours=AlertHours.load(this,account);
            android.app.NotificationManager nm=getSystemService(android.app.NotificationManager.class);
            android.app.NotificationChannel ch=nm==null?null:nm.getNotificationChannel(AlertSignal.CHANNEL);
            boolean available=RequestMonitorService.desired(this,account),inHours=AlertHours.allowsNow(this,account),permission=requestNotificationPermission()&&nm!=null&&nm.areNotificationsEnabled();
            addLine(local,"Disponibilidad: "+(available?"Disponible":"No disponible"),13,available?TEAL_DARK:ORANGE,true,5);
            addLine(local,"Horario actual: "+(hours.currentStatus())+" · "+hours.summary(),13,inHours?TEAL_DARK:ORANGE,true,5);
            addLine(local,"Notificaciones Android: "+(permission?"Permitidas":"Desactivadas"),13,permission?TEAL_DARK:ORANGE,true,5);
            addLine(local,"Canal de avisos: "+(ch==null?"Aún no creado":ch.getImportance()==android.app.NotificationManager.IMPORTANCE_NONE?"Bloqueado":"Habilitado"),13,MUTED,false,5);
            addLine(local,"Emergente externo: "+(overlayAllowed()?"Autorizado":"No autorizado"),13,MUTED,false,5);
            addLine(local,"Monitoreo: "+monitorStatusText(),13,MUTED,false,5);
            addLine(local,AlertSignal.diagnostic(this),13,INK,true,5);
            appendCard(body,local,8);
            int requested=0,eligible=0,muted=0,seen=0,pending=0,invalidDate=0;
            if(bookings!=null)for(int i=0;i<bookings.length();i++){
                JSONObject r=bookings.optJSONObject(i);if(r==null||!"requested".equals(r.optString("status")))continue;
                requested++;
                if(!ReservationClock.offerActive(r,System.currentTimeMillis()/1000)){invalidDate++;continue;}
                if(!RequestAlertQueue.eligible(r.optString("status"),r.optString("id"),r.optBoolean("canQuote",false),r.optBoolean("canRelease",false)))continue;
                eligible++;
                if(!r.optBoolean("newRequestAlertAllowed",true)){muted++;continue;}
                if(newRequestPrefs().getBoolean(newRequestKey(ScheduleAlert.eventId(r)),false))seen++;else pending++;
            }
            LinearLayout queue=card();dashboardSurface(queue,Color.WHITE,0xffeaf2f7,9);
            dashboardHeading(queue,"requests","Última sincronización local","");
            addLine(queue,"Solicitudes pendientes de cotización: "+requested,13,INK,true,5);
            addLine(queue,"Elegibles para avisar: "+eligible+" · Fecha vencida o inválida: "+invalidDate,12,MUTED,false,5);
            addLine(queue,"Silenciadas por servidor: "+muted+" · Ya atendidas: "+seen,12,MUTED,false,5);
            addLine(queue,"Avisos aún no atendidos: "+pending,14,TEAL_DARK,true,5);
            addLine(queue,"Estos datos no modifican solicitudes ni vuelven a marcar avisos como nuevos.",11,MUTED,false,0);
            appendCard(body,queue,8);
            versionAction(body,"Ajustes de sonido y vibración","Abrir el canal exacto de nuevas solicitudes",()->{try{AlertSignal.ensureChannel(this);startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,AlertSignal.CHANNEL));}catch(RuntimeException e){message("Abrí los ajustes de notificaciones de Android.");}});
        };
        footer.addView(resultLine,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout buttons=row();
        buttons.addView(button("Comprobar",false,v->{
            resultLine.setText("Comprobación iniciada · consultando solicitudes…");
            long started=android.os.SystemClock.elapsedRealtime();
            fetchBookings(false);render.run();
            Runnable observe=new Runnable(){public void run(){
                if(!d.isShowing()||!account.equals(staffUserId))return;
                render.run();
                if(loading&&android.os.SystemClock.elapsedRealtime()-started<25000){handler.postDelayed(this,500);return;}
                if("ok".equals(bookingSyncState)&&bookingSyncAt>=started)resultLine.setText("Sincronización correcta · "+(bookings==null?0:bookings.length())+" registros recibidos.");
                else resultLine.setText("Resultado de sincronización: "+bookingSyncState+" · "+(bookingSyncAt>=started?"actualizado":"sin respuesta nueva"));
            }};
            handler.postDelayed(observe,500);
        }),new LinearLayout.LayoutParams(0,dp(46),1));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(46),1);p.leftMargin=dp(6);
        java.util.function.BiConsumer<Boolean,Boolean> testSignal=(sound,vibration)->{
            if(newRequestDialog!=null||acceptanceDialog!=null||tripReminderDialog!=null){resultLine.setText("Hay una alerta operativa activa; atendela antes de probar.");return;}
            resultLine.setText("Ejecutando prueba local…");
            AlertSignal.Result result=AlertSignal.play(this,sound,vibration);
            resultLine.setText(result.summary());
            handler.postDelayed(()->{if(newRequestDialog==null&&acceptanceDialog==null&&tripReminderDialog==null)AlertSignal.stop(this);},AlertSignal.REPEAT_MS);
        };
        buttons.addView(button("Probar aviso",true,v->testSignal.accept(true,true)),p);
        footer.addView(buttons);
        LinearLayout separate=row();
        separate.addView(button("Solo sonido",false,v->testSignal.accept(true,false)),new LinearLayout.LayoutParams(0,dp(46),1));
        LinearLayout.LayoutParams vp=new LinearLayout.LayoutParams(0,dp(46),1);vp.leftMargin=dp(6);
        separate.addView(button("Solo vibración",false,v->testSignal.accept(false,true)),vp);
        footer.addView(separate);render.run();
    }

    private void openAlertHours(){
        if(staffToken==null||staffUserId.isEmpty())return;
        final String account=staffUserId,session=staffToken;
        final AlertHours initial=AlertHours.load(this,account);
        final int[] from={initial.start},to={initial.end},days={initial.days};
        LinearLayout[] panels=new LinearLayout[2];Dialog panel=premiumPage("","Horario de alertas","Nuevas solicitudes · hora de Uruguay","",panels);
        LinearLayout body=panels[0],footer=panels[1];
        LinearLayout hero=row();hero.setPadding(dp(8),dp(5),dp(8),dp(5));
        hero.setBackground(dashboardGradient(0xff009d87,0xff084b65,16,0xff7bc9c0));
        hero.addView(dashboardIcon("bell",true,34),new LinearLayout.LayoutParams(dp(34),dp(34)));
        LinearLayout words=column();LinearLayout.LayoutParams wordParams=new LinearLayout.LayoutParams(0,-2,1);wordParams.leftMargin=dp(9);
        compactLine(words,"Horario personalizado",15,Color.WHITE,true,2);compactLine(words,"Solo nuevas solicitudes",11,0xffe2f5f5,false,0);hero.addView(words,wordParams);
        android.widget.Switch enabled=new android.widget.Switch(this);enabled.setContentDescription("Activar horario personalizado");enabled.setChecked(initial.enabled);hero.addView(enabled,new LinearLayout.LayoutParams(-2,dp(48)));
        appendCard(body,hero,6);
        LinearLayout times=card();dashboardSurface(times,Color.WHITE,0xffeff8f8,8);compactLine(times,"Franja horaria permitida",15,INK,true,5);
        LinearLayout timeRow=row();
        TextView[] hourFields=new TextView[2];
        for(int i=0;i<2;i++){
            final int ix=i;LinearLayout timeBox=column();dashboardSurface(timeBox,Color.WHITE,i==0?0xffd9f3e9:0xffdcecf7,5);
            compactLine(timeBox,i==0?"Desde":"Hasta",13,i==0?TEAL_DARK:0xff245d76,true,4);
            TextView value=text(AlertHours.time(i==0?from[0]:to[0])+"  ▾",20,INK,true);value.setGravity(Gravity.CENTER);value.setMinHeight(dp(48));
            value.setBackground(dashboardGradient(Color.WHITE,0xffe8f4f4,10,0xffc1dbdf));value.setContentDescription(i==0?"Cambiar hora desde":"Cambiar hora hasta");hourFields[i]=value;
            timeBox.addView(value,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout.LayoutParams t=new LinearLayout.LayoutParams(0,-2,1);if(i>0)t.leftMargin=dp(8);timeRow.addView(timeBox,t);
        }
        times.addView(timeRow);spacer(times,7);compactLine(times,"Días de inicio de la franja",14,INK,true,5);
        LinearLayout week=row();String[] names={"Lun","Mar","Mié","Jue","Vie","Sáb","Dom"};TextView[] dayButtons=new TextView[7];
        TextView status=text("",13,TEAL_DARK,true);TextView explanation=text("",12,MUTED,false);
        Runnable refresh=()->{
            for(int i=0;i<7;i++){boolean chosen=(days[0]&(1<<i))!=0;TextView v=dayButtons[i];if(v==null)continue;v.setText((chosen?"✓":"○")+"\n"+names[i]);v.setTextColor(chosen?Color.WHITE:INK);v.setBackground(dashboardGradient(chosen?0xff009b86:Color.WHITE,chosen?0xff07536a:0xffeaf3f6,10,chosen?0xff6ebfb2:0xffcbdde2));v.setEnabled(enabled.isChecked());v.setAlpha(enabled.isChecked()?1f:.55f);v.setContentDescription(names[i]+(chosen?", seleccionado":", sin seleccionar"));}
            for(TextView v:hourFields){v.setEnabled(enabled.isChecked());v.setAlpha(enabled.isChecked()?1f:.55f);}
            if(!enabled.isChecked()){status.setText("Sin restricción horaria");explanation.setText("Las solicitudes se avisan según tu disponibilidad y permisos.");}
            else if(from[0]==to[0]||days[0]==0){status.setText("Revisá la franja horaria");explanation.setText("Elegí horarios diferentes y al menos un día.");}
            else{AlertHours proposed=new AlertHours(true,from[0],to[0],days[0]);status.setText(proposed.allows(java.time.ZonedDateTime.now(AlertHours.ZONE))?"● Dentro del horario":"● Fuera del horario");explanation.setText(proposed.summary()+" · Fuera de horario, consultá pedidos manualmente.");}
        };
        for(int i=0;i<2;i++){final int ix=i;hourFields[i].setOnClickListener(v->{int current=ix==0?from[0]:to[0];new android.app.TimePickerDialog(this,(picker,h,m)->{if(ix==0)from[0]=h*60+m;else to[0]=h*60+m;hourFields[ix].setText(AlertHours.time(h*60+m)+"  ▾");refresh.run();},current/60,current%60,true).show();});}
        for(int i=0;i<7;i++){final int bit=1<<i;TextView day=text("",11,INK,true);day.setGravity(Gravity.CENTER);day.setFocusable(true);day.setOnClickListener(v->{days[0]^=bit;refresh.run();});dayButtons[i]=day;LinearLayout.LayoutParams w=new LinearLayout.LayoutParams(0,dp(48),1);if(i>0)w.leftMargin=dp(4);week.addView(day,w);}
        times.addView(week);appendCard(body,times,6);
        LinearLayout note=card();dashboardSurface(note,0xfff7fcfd,0xffdff2f2,8);compactLine(note,"Descanso sin interrupciones",14,INK,true,2);note.addView(status);note.addView(explanation);appendCard(body,note,6);
        LinearLayout important=card();dashboardSurface(important,Color.WHITE,0xffeaf5f0,8);compactLine(important,"Avisos operativos · sin restricción horaria",14,INK,true,4);
        compactLine(important,"✓ Cotizaciones aceptadas   ✓ Cambios y cancelaciones\n✓ Recordatorios de recogida",12,TEAL_DARK,true,3);
        compactLine(important,"Sujeto a permisos y monitoreo de Android · Preferencia de este teléfono.",10,MUTED,false,0);appendCard(body,important,4);
        enabled.setOnCheckedChangeListener((v,checked)->refresh.run());refresh.run();
        Button save=button("Guardar preferencias",true,v->{
            if(!account.equals(staffUserId)||!java.util.Objects.equals(session,staffToken)){panel.dismiss();return;}
            try{AlertHours next=new AlertHours(enabled.isChecked(),from[0],to[0],days[0]);if(!next.save(this,account)){message("No se pudieron guardar las preferencias.");return;}if(!next.allows(java.time.ZonedDateTime.now(AlertHours.ZONE))&&newRequestDialog!=null)newRequestDialog.dismiss();panel.dismiss();dashboard();scheduleRequestAlerts();message("Horario de alertas guardado.");}
            catch(IllegalArgumentException e){message("Elegí horarios distintos y al menos un día.");}
        });save.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x40ffffff),dashboardGradient(0xff00a58b,0xff064d65,13,0xff72c5be),null));footer.addView(save,new LinearLayout.LayoutParams(-1,dp(49)));
    }

    private LinearLayout settingsAction(String kind,String label,int tint,int ink,Runnable click){
        LinearLayout line=row();line.setMinimumHeight(dp(46));line.setPadding(dp(8),dp(5),dp(8),dp(5));line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22007872),dashboardGradient(Color.WHITE,tint,11,0xffd3e3e1),null));
        line.addView(new AlertGlyph(this,kind,ink),new LinearLayout.LayoutParams(dp(22),dp(22)));
        TextView title=text(label,12,ink,true);title.setPadding(dp(7),0,dp(3),0);line.addView(title,new LinearLayout.LayoutParams(0,-2,1));line.setContentDescription(label);line.setFocusable(true);line.setOnClickListener(v->click.run());title.setOnClickListener(v->click.run());return line;
    }

    private void settings(LinearLayout body) {
        addLine(body,"Ajustes",22,INK,true,2);
        if(BuildConfig.VIA_ONLINE_QA){
            addLine(body,BuildConfig.VIA_ONBOARD_QA?
                "Cuenta y pruebas de inscripciones en D1 QA":
                "Pruebas reales de API con usuarios ficticios",
                13,MUTED,false,14);
            LinearLayout qa=card();
            addLine(qa,"ENTORNO",10,TEAL_DARK,true,8);
            addLine(qa,"Vía QA · V37",18,INK,true,6);
            addLine(qa,"Conectado a D1 QA exclusiva. "+
                "No utiliza reservas ni usuarios productivos.",13,MUTED,false,13);
            addLine(qa,"PERFIL ACTUAL",10,MUTED,true,5);
            addLine(qa,staffName,15,INK,true,10);
            if(BuildConfig.VIA_ONBOARD_QA){
                qa.addView(button("Cerrar sesión de prueba",false,v->{
                    staffToken=null;staffRefreshToken=null;operatorKey=null;
                    qaWelcome();
                }),new LinearLayout.LayoutParams(-1,dp(46)));
                spacer(qa,8);
            }
            qa.addView(button("Cambiar perfil de prueba",false,v->chooseQaRole()),
                new LinearLayout.LayoutParams(-1,dp(46)));
            if("admin".equals(staffRole)){
                spacer(qa,9);
                qa.addView(button("Reiniciar viajes de prueba",false,v->resetQaData()),
                    new LinearLayout.LayoutParams(-1,dp(44)));
            }
            appendCard(body,qa,13);
            LinearLayout note=card();
            addLine(note,"QUÉ ES REAL EN ESTE ENSAYO",10,TEAL_DARK,true,8);
            addLine(note,"Las solicitudes, cotizaciones, permisos, asignaciones y "+
                "cambios de estado se guardan realmente en D1 QA.",
                13,INK,false,10);
            addLine(note,"El ingreso es una sesión sintética y no valida correo "+
                "ni WhatsApp. No se generan cobros ni notificaciones reales.",
                12,MUTED,false,0);
            appendCard(body,note,0);
            return;
        }
        if(BuildConfig.VIA_PREVIEW){
            addLine(body,"Entorno de demostración · sin cuentas reales",
                13,MUTED,false,15);
            LinearLayout preview=card();
            addLine(preview,"ADMINISTRADOR FICTICIO",10,TEAL_DARK,true,8);
            addLine(preview,"Centro de operaciones · Vía Traslados",
                16,INK,true,7);
            addLine(preview,"Esta versión trabaja únicamente con viajes y conductores "+
                "simulados. No existe una sesión real ni se puede crear una cuenta "+
                "o activar el acceso biométrico desde esta demo.",
                12,MUTED,false,13);
            preview.addView(button("Volver a solicitudes",true,v->{
                tab="solicitudes";dashboard();
            }),new LinearLayout.LayoutParams(-1,dp(44)));
            appendCard(body,preview,12);
            LinearLayout tip=card();
            addLine(tip,"QUÉ PROBAR",10,TEAL_DARK,true,8);
            addLine(tip,"Cotización → rango de precios → propuesta asignada.",13,INK,false,7);
            addLine(tip,"Gestión → permisos de conductores y comisiones ficticias.",
                13,INK,false,7);
            addLine(tip,"Sin llamadas, cobros, correos ni conexión al servidor.",
                12,MUTED,false,0);
            appendCard(body,tip,12);
            addLine(body,BuildConfig.VIA_OPERATION_PREVIEW?
                "Versión V31 Demo · Ficha operativa premium":
                BuildConfig.VIA_LAYOUT_PREVIEW?
                "Versión V30 Demo · Corrección de detalle y ajustes":
                "Versión de demostración · sin producción",
                11,MUTED,false,0);
            return;
        }
        addLine(body,"Cuenta, seguridad y aplicación",12,MUTED,false,5);
        if(staffToken!=null&&!staffUserId.isEmpty()){
            appendCard(body,compactTile("bell","Horario de alertas",AlertHours.load(this,staffUserId).summary()+" · "+AlertHours.load(this,staffUserId).currentStatus(),0xffe4f5ef,()->openAlertHours()),7);
            appendCard(body,compactTile("shield","Diagnóstico de alertas",monitorStatusText(),0xffe7f1f6,()->openAlertDiagnostics()),7);
        }
        if(staffToken!=null&&!staffUserId.isEmpty()){LinearLayout reminder=card();dashboardSurface(reminder,Color.WHITE,0xffe7f1f6,9);compactLine(reminder,"Traslados programados",15,INK,true,3);compactLine(reminder,"Avisos y antelación definidos para toda la flota",12,MUTED,false,0);appendCard(body,reminder,9);}
        if(appUpdates!=null)appendCard(body,settingsAction("layers","Buscar actualizaciones",0xffd2ede8,TEAL_DARK,()->appUpdates.check(true)),7);

        LinearLayout account=card();dashboardSurface(account,Color.WHITE,0xffeff8f5,9);
        dashboardHeading(account,"person","Mi cuenta","");
        addLine(account,staffName.isEmpty()?
            ("admin".equals(staffRole)?"Administrador general":"Conductor"):
            staffName,19,INK,true,5);
        addLine(account,"admin".equals(staffRole)?"Acceso: administración":"Acceso: conductor autorizado",
            13,TEAL,true,6);
        if(staffToken!=null && (BiometricVault.supported(this)||BiometricVault.belongsTo(this,staffUserId))){
            if(BiometricVault.belongsTo(this,staffUserId)){
                addLine(account,"✓ Acceso con huella habilitado",13,TEAL_DARK,true,11);
                LinearLayout bioActions=row();bioActions.addView(settingsAction("fingerprint","Renovar vinculación",0xffd9f1e8,TEAL_DARK,()->saveBiometric()),new LinearLayout.LayoutParams(0,-2,1));
                LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,-2,1);bp.leftMargin=dp(6);
                bioActions.addView(settingsAction("lock","Desactivar huella",0xffe4eff6,0xff225a76,()->{
                    BiometricVault.clear(this,"Desactivación explícita");
                    message("La huella quedó desactivada en este teléfono.");
                    dashboard();
                }),bp);account.addView(bioActions);
            }else{
                addLine(account,"Protegé tu acceso con la huella del teléfono.",13,MUTED,false,12);
                account.addView(button("Activar huella",false,v->saveBiometric()),
                    new LinearLayout.LayoutParams(-1,dp(47)));
            }
            spacer(account,12);
        }
        addLine(account,"La contraseña no se guarda en el dispositivo.",11,MUTED,false,4);
        appendCard(body,account,7);
        LinearLayout security=card();dashboardSurface(security,Color.WHITE,0xfff2f8f6,8);dashboardHeading(security,"shield","Seguridad","");
        if(staffToken!=null&&BiometricVault.belongsTo(this,staffUserId)){
            security.addView(settingsAction("lock","Bloquear acceso · conservar huella",0xffe1f2ee,TEAL_DARK,()->{
                if(tripWatch!=null){message("Finalizá el traslado activo antes de bloquear el acceso.");return;}
                StaffSession.lockUi(this);loginScreen(true);
            }),new LinearLayout.LayoutParams(-1,-2));spacer(security,4);
        }
        security.addView(settingsAction("lock","Cerrar sesión",0xfffff1d8,0xff885b1b,()->closeStaffSession(false)),new LinearLayout.LayoutParams(-1,-2));
        if(BiometricVault.belongsTo(this,staffUserId)){
            spacer(security,4);
            security.addView(settingsAction("phone","Desvincular este teléfono",0xfff9e6e4,0xff9e3936,()->new AlertDialog.Builder(this)
                .setTitle("Desvincular este teléfono")
                .setMessage("Se eliminará el acceso con huella de este dispositivo. Para volver a vincularlo necesitarás tu contraseña.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Desvincular",(d,w)->closeStaffSession(true)).show()),new LinearLayout.LayoutParams(-1,-2));
        }
        appendCard(body,security,7);

        if("admin".equals(staffRole) && operatorKey!=null){
            LinearLayout bootstrap=card();
            addLine(bootstrap,"CONFIGURAR ADMINISTRADOR",11,MUTED,true,9);
            addLine(bootstrap,"Tu acceso personal",19,INK,true,6);
            addLine(bootstrap,"Creá una cuenta con tu celular, contraseña y correo verificado. La clave maestra quedará solo para recuperación.",
                13,MUTED,false,15);
            bootstrap.addView(button("Crear cuenta personal",true,v->bootstrapAdmin()),
                new LinearLayout.LayoutParams(-1,dp(48)));
            spacer(bootstrap,9);
            bootstrap.addView(button("Ya tengo cuenta · Vincular celular",false,v->linkExistingAdmin()),
                new LinearLayout.LayoutParams(-1,dp(48)));
            appendCard(body,bootstrap,14);
        }

        LinearLayout info=card();dashboardSurface(info,Color.WHITE,0xffeff7fa,8);
        dashboardHeading(info,"document","Aplicación","");
        addLine(info,"Vía Traslados",17,INK,true,7);
        addLine(info,"Versión "+AppUpdateFlow.displayVersion(BuildConfig.VERSION_NAME)+" · "+BuildConfig.VERSION_CODE+" · "+versionDate(BuildConfig.VIA_BUILD_EPOCH),12,MUTED,false,3);
        addLine(info,"Sincronización automática · 20 s / 5 s en viaje",11,MUTED,false,6);
        info.addView(settingsAction("screen","Comprobar conexión",0xffdcefe9,TEAL_DARK,()->fetchBookings(false)),new LinearLayout.LayoutParams(-1,-2));
        appendCard(body,info,13);

        addLine(body,"Vía Traslados funciona de forma independiente de cualquier otra aplicación.",
            11,MUTED,false,5);
    }

    // Same single native drawing surface as the physically approved Lab 0.1.2.
    // No child TextView or platform text clipping in the production hardware renderer.
    private final class ReferenceNavButton extends View {
        private final String name, glyph;
        private final boolean selected;
        ReferenceNavButton(String name,String next){
            super(MainActivity.this);
            this.name=name;selected=next.equals(tab);
            glyph="administrar".equals(next)?"layers":"solicitudes".equals(next)?"requests":"viajes".equals(next)?"car":"historial".equals(next)?"clock":"settings";
            setContentDescription("Ir a "+name);setTag("management-nav-"+next);setFocusable(true);
            if(selected)ManagementExperience.surface(this,ManagementExperience.AVAILABLE,15,"active-nav");else setBackgroundColor(Color.TRANSPARENT);
            ManagementExperience.click(this,()->{tab=next;dashboard();});
        }
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);float cx=getWidth()/2f;
            android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.WHITE);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            float size=dp(24);int saved=c.save();c.translate(cx-size/2f,dp(6));c.scale(size/24f,size/24f);ManagementReferenceArt.drawGlyph(c,glyph,p);c.restoreToCount(saved);
            android.graphics.Paint label=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            label.setColor(Color.WHITE);label.setTypeface(Typeface.create("sans-serif",selected?Typeface.BOLD:Typeface.NORMAL));label.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);label.setTextAlign(android.graphics.Paint.Align.CENTER);
            float max=getWidth()-dp(4);if(max<=0)return;if(label.measureText(name)>max)label.setTextSize(label.getTextSize()*max/label.measureText(name));
            android.graphics.Paint.FontMetrics fm=label.getFontMetrics();float y=getHeight()-dp(12)-(fm.ascent+fm.descent)/2f;c.drawText(name,cx,y,label);
        }
        @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
    }
    private void referenceNavigation(){
        LinearLayout dock=row();ManagementExperience.surface(dock,ManagementExperience.DOCK,0,"dock");
        dock.setPadding(dp(8),dp(3),dp(8),dp(3));dock.setBaselineAligned(false);
        String[] names=canManageRoles?new String[]{"Gestión","Solicitudes","Viajes","Historial","Ajustes"}:new String[]{"Solicitudes","Viajes","Gestión","Historial","Ajustes"};
        String[] routes=canManageRoles?new String[]{"administrar","solicitudes","viajes","historial","ajustes"}:new String[]{"solicitudes","viajes","administrar","historial","ajustes"};
        int slotHeight=Math.max(dp(54),dp(34)+Math.round(dp(18)*getResources().getConfiguration().fontScale));
        for(int n=0;n<names.length;n++){
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,slotHeight,1);if(n>0)sp.leftMargin=dp(2);
            dock.addView(new ReferenceNavButton(names[n],routes[n]),sp);
        }
        root.addView(dock,new LinearLayout.LayoutParams(-1,slotHeight+dp(6)));
    }

    private void navigation() {
        if(managementReferenceShown){referenceNavigation();return;}
        LinearLayout dock = column();
        dock.setBackgroundColor(liveManagement()?0xff093b48:Color.WHITE);if(managementReferenceShown)ManagementExperience.surface(dock,ManagementExperience.DOCK,0,"dock");
        View line = new View(this);
        line.setBackgroundColor(managementReferenceShown?0xffc4fffa:BORDER);
        dock.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));

        LinearLayout bar=row();
        bar.setPadding(dp(8),dp(compactManagement()?3:7),dp(8),dp(compactManagement()?3:6));
        boolean admin="admin".equals(staffRole);
        // Navegación por capacidades, sin mostrar detalles del titular de la cuenta.
        String[] titles=admin&&canManageRoles?
            new String[]{"Gestión","Solicitudes","Viajes","Historial","Ajustes"}:
            admin?new String[]{"Solicitudes","Viajes","Gestión","Historial","Ajustes"}:
            new String[]{"Mis viajes","Solicitudes","Historial","Ajustes"};
        String[] icons=admin&&canManageRoles?
            new String[]{"◈","☷","▤","◷","⚙"}:
            admin?new String[]{"☷","▤","◈","◷","⚙"}:
            new String[]{"▤","☷","◷","⚙"};
        String[] values=admin&&canManageRoles?
            new String[]{"administrar","solicitudes","viajes","historial","ajustes"}:
            admin?new String[]{"solicitudes","viajes","administrar","historial","ajustes"}:
            new String[]{"viajes","solicitudes","historial","ajustes"};
        for(int i=0;i<titles.length;i++){
            final String next=values[i];
            boolean active=next.equals(tab);
            LinearLayout slot=column();
            slot.setGravity(Gravity.CENTER);
            if(managementReferenceShown){if(active){ManagementExperience.surface(slot,ManagementExperience.AVAILABLE,15,"active-nav");slot.setElevation(dp(2));}else slot.setBackgroundColor(Color.TRANSPARENT);slot.setPadding(0,dp(2),0,dp(2));}else if(liveManagement()){ManagementExperience.surface(slot,active?ManagementExperience.TEAL:ManagementExperience.DOCK,14,"");}else if(waveDashboard())new RequestsPremiumUi(this).surface(slot,active,14,active?1:0);else slot.setBackground(premiumManagement()&&active?dashboardGradient(0xff008f7b,0xff075269,14,0xff6bbdb0):ripple(active?SOFT:Color.WHITE,0,12));
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(managementReferenceShown?54:compactManagement()?50:57),1);
            if(i>0)sp.leftMargin=dp(2);

            if(managementReferenceShown){String kind="administrar".equals(next)?"layers":"solicitudes".equals(next)?"requests":"viajes".equals(next)?"car":"historial".equals(next)?"clock":"settings";slot.addView(ManagementReferenceArt.glyph(this,kind,Color.WHITE,active),new LinearLayout.LayoutParams(dp(25),dp(25)));}else if(compactManagement()||historyPremium()){
                String kind="administrar".equals(next)?"management":"solicitudes".equals(next)?"requests":"viajes".equals(next)?"trips":"historial".equals(next)?"clock":"settings";
                slot.addView(new AlertGlyph(this,kind,liveManagement()||active?Color.WHITE:MUTED),new LinearLayout.LayoutParams(dp(21),dp(21)));
            }else{
                TextView icon=text(icons[i],20,active?TEAL_DARK:MUTED,false);
                icon.setGravity(Gravity.CENTER);
                slot.addView(icon);
            }
            spacer(slot,2);
            TextView name=text(titles[i],managementReferenceShown?11:admin?10:11,managementReferenceShown||liveManagement()?Color.WHITE:active?(premiumManagement()||historyPremium()?Color.WHITE:TEAL_DARK):MUTED,active);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            if(managementReferenceShown){name.setIncludeFontPadding(false);name.setTextColor(Color.WHITE);name.setAlpha(1f);name.setVisibility(View.VISIBLE);name.setShadowLayer(dp(1),0,dp(1),0xff07313c);slot.addView(name,new LinearLayout.LayoutParams(-1,dp(18)));}else slot.addView(name);
            slot.setContentDescription("Ir a "+titles[i]);if(managementReferenceShown)slot.setTag("management-nav-"+next);
            slot.setClickable(true);
            slot.setFocusable(true);
            if(liveManagement())ManagementExperience.click(slot,()->{tab=next;dashboard();});else slot.setOnClickListener(v->{tab=next;dashboard();});
            bar.addView(slot,sp);
        }
        dock.addView(bar,new LinearLayout.LayoutParams(-1,dp(managementReferenceShown?60:compactManagement()?56:70)));
        root.addView(dock,new LinearLayout.LayoutParams(-1,-2));
    }

    private void message(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
}
