package uy.viatraslados.conductor;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;

/** Private, verified APK downloads. Android always owns the final installation consent. */
final class AppUpdateFlow {
 interface Reply{void call(int code,String body,String error);}
 interface Api{void call(String method,String path,JSONObject payload,Reply reply);}
 interface Busy{boolean busy();}
 private final Activity a; private final Api api; private final Busy busy; private final java.util.function.Supplier<String> sessionToken;
 private final Handler ui=new Handler(Looper.getMainLooper());
 private final ExecutorService io=Executors.newSingleThreadExecutor();
 private final android.content.SharedPreferences prefs;
 private boolean checking,downloading,visible,closed;private Dialog dialog;private PremiumUpdateDialog.Steps downloadSteps;
 static final long FOREGROUND_PULSE_INTERVAL=300000L;
 private TextView updatePill; private boolean headerPill; private android.animation.ValueAnimator colorPulse; private float pulseFraction; private long lastPulse=-1; private int pulseCode; private boolean pulseOnResume=true;
 private JSONObject active,ready; private File verified;private String account="";
 private long lastReport, checkGeneration, installGeneration;
 private volatile long accountGeneration;
 private boolean manualPending, installing, ticketPending; private long ticketGeneration;
 private Runnable checkTimeout;
 private final Runnable tick=()->{check(false);schedule();};
 AppUpdateFlow(Activity a,Api api,Busy busy){this(a,api,busy,()->null);}
 AppUpdateFlow(Activity a,Api api,Busy busy,java.util.function.Supplier<String> sessionToken){this.a=a;this.api=api;this.busy=busy;this.sessionToken=sessionToken;prefs=a.getSharedPreferences("via_updates_v38",0);}
 private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private int installed(){try{return a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionCode;}catch(Exception e){return Integer.MAX_VALUE;}}
 static String displayVersion(String version){if("0.39.11".equals(version)||"0.39.12".equals(version))return "1.0.0";return version.startsWith("0.")?version.substring(2):version;}
 private String installedName(){try{return a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;}catch(Exception e){return "";}}
 void resume(){if(!visible)pulseOnResume=true;visible=true;if(downloadSteps!=null&&(downloading||ticketPending||installing)&&!downloadSteps.p.dialog.isShowing()){dialog=downloadSteps.p.dialog;downloadSteps.p.show();}check(false);schedule();int attempted=prefs.getInt("install_attempt",0);if(attempted>0&&installed()>=attempted){prefs.edit().remove("install_attempt").apply();notice("¡Estás al día!","Vía Traslados "+displayVersion(installedName())+" se actualizó correctamente.");io.execute(()->{File dir=new File(a.getCacheDir(),"updates");File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();});}}
 void pause(){visible=false;ui.removeCallbacks(tick);invalidateCheck();stopPulse();if(dialog!=null){dialog.dismiss();if(downloadSteps==null)dialog=null;}}
 void close(){closed=true;pause();io.shutdownNow();if(dialog!=null)dialog.dismiss();}
 private void invalidateCheck(){checkGeneration++;checking=false;manualPending=false;if(checkTimeout!=null)ui.removeCallbacks(checkTimeout);checkTimeout=null;}
 private boolean sameAccount(long generation){return !closed&&!account.isEmpty()&&generation==accountGeneration;}
 void account(String id){String next=id==null?"":id;if(!next.equals(account)){
  accountGeneration++;invalidateCheck();account=next;lastReport=0;active=null;lastPulse=-1;pulseCode=0;pulseOnResume=true;renderIndicator(false);ready=null;verified=null;installing=false;installGeneration++;ticketPending=false;ticketGeneration++;
  dismissUpdateDialog();downloadSteps=null;if(visible&&!account.isEmpty())check(false);
 }report();}
 private TextView commercialPill;
 void bindCommercialIndicator(TextView pill,Runnable close){
  commercialPill=pill;
  if(pill!=null){pill.setOnClickListener(v->{if(commercialPill==pill&&valid(active)&&!account.isEmpty()){close.run();check(true);}});renderCommercialIndicator();}
 }
 void clearCommercialIndicator(TextView pill){if(commercialPill==pill){commercialPill=null;pill.setVisibility(View.GONE);}}
 private void renderCommercialIndicator(){
  if(commercialPill==null)return;
  boolean offered=!account.isEmpty()&&valid(active);
  commercialPill.setVisibility(offered?View.VISIBLE:View.GONE);
  if(offered){commercialPill.setText("↑ Actualizar");commercialPill.setContentDescription("Nueva versión disponible "+displayVersion(active.optString("version"))+". Actualizar Vía Traslados");}
 }
 void bindIndicator(TextView pill){bindIndicator(pill,false);}
 void bindIndicator(TextView pill,boolean inHeader){
  if(updatePill!=pill&&updatePill!=null){updatePill.clearAnimation();updatePill.setAlpha(1f);updatePill.setScaleX(1f);updatePill.setScaleY(1f);}
  updatePill=pill;headerPill=inHeader;
  if(pill!=null){pill.setOnClickListener(v->check(true));renderIndicator(false);paintPill(pulseFraction);}
  else stopPulse();
 }
 // Refresh directly after the founder changes distribution or presses refresh.
 void refreshRelease(){if(closed||!visible||account.isEmpty())return;invalidateCheck();check(false);schedule();}
 static int palette(int green,int amber,float f){
  f=Math.max(0f,Math.min(1f,f));
  return android.graphics.Color.argb(255,Math.round(android.graphics.Color.red(green)+(android.graphics.Color.red(amber)-android.graphics.Color.red(green))*f),Math.round(android.graphics.Color.green(green)+(android.graphics.Color.green(amber)-android.graphics.Color.green(green))*f),Math.round(android.graphics.Color.blue(green)+(android.graphics.Color.blue(amber)-android.graphics.Color.blue(green))*f));
 }
 private void paintPill(float f){
  pulseFraction=f;if(updatePill==null)return;
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{palette(0xff008554,0xffa85800,f),palette(0xff006047,0xff773800,f)});
  bg.setCornerRadius(dp(18));bg.setStroke(dp(1),palette(0xff41d6a0,0xffffc66f,f));updatePill.setBackground(bg);
  updatePill.setTextColor(android.graphics.Color.WHITE);updatePill.setAlpha(1f);updatePill.setElevation(dp(3));updatePill.setScaleX(1f+0.025f*f);updatePill.setScaleY(1f+0.025f*f);
 }
 private void stopPulse(){if(colorPulse!=null){colorPulse.cancel();colorPulse=null;}if(updatePill!=null){updatePill.clearAnimation();updatePill.setAlpha(1f);}paintPill(0f);}
 static boolean headerFits(int widthDp,float fontScale){return widthDp>=360&&fontScale<=1.1f;}
 static boolean pulseDue(boolean resumed,int oldCode,int code,long last,long now){return resumed||oldCode!=code||last<0||now-last>=FOREGROUND_PULSE_INTERVAL;}
 private void renderIndicator(boolean confirmed){
  renderCommercialIndicator();
  if(updatePill==null)return;
  if(account.isEmpty()||!valid(active)){stopPulse();updatePill.setVisibility(View.GONE);return;}
  int code=active.optInt("code");
  updatePill.setText(headerPill?(updatePill.getMaxLines()==1?"↑ Actualizar":"¡Actualizá!\n↓ V"+displayVersion(active.optString("version"))):"↓ ¡Actualizá a V"+displayVersion(active.optString("version"))+"!");
  updatePill.setContentDescription("Nueva versión disponible "+displayVersion(active.optString("version"))+". Actualizar Vía Traslados");
  updatePill.setVisibility(View.VISIBLE);
  long now=SystemClock.elapsedRealtime();
  if(confirmed&&visible&&pulseDue(pulseOnResume,pulseCode,code,lastPulse,now)){
   pulseOnResume=false;pulseCode=code;lastPulse=now;
   stopPulse();
   if(android.animation.ValueAnimator.areAnimatorsEnabled()){
    colorPulse=android.animation.ValueAnimator.ofFloat(0f,1f);
    colorPulse.setDuration(1000);colorPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);colorPulse.setRepeatCount(7);
    colorPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
    colorPulse.addUpdateListener(v->paintPill((Float)v.getAnimatedValue()));colorPulse.start();
   }
  }
 }
 private void stage(JSONObject release,String stage,String detail){
  if(account.isEmpty()||release==null)return;
  try{api.call("POST","/api/app/version/report",new JSONObject().put("code",installed()).put("version",installedName()).put("target",release.optInt("code")).put("stage",stage).put("detail",detail),(c,b,e)->{});}catch(Exception ignored){}
 }
 private void schedule(){ui.removeCallbacks(tick);if(visible&&!closed)ui.postDelayed(tick,300000);}
 private void report(){if(account.isEmpty()||System.currentTimeMillis()-lastReport<300000)return;lastReport=System.currentTimeMillis();final long generation=accountGeneration;try{api.call("POST","/api/app/version/report",new JSONObject().put("code",installed()).put("version",installedName()),(c,b,e)->{if(sameAccount(generation)&&c!=200)lastReport=0;});}catch(Exception ignored){}}
 static String preferenceKey(String account,String purpose,int code){
  try{return purpose+"_"+hex(MessageDigest.getInstance("SHA-256").digest(account.getBytes(java.nio.charset.StandardCharsets.UTF_8)))+"_"+code;}
  catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
 }
 boolean hasAuthorizedOffer(){return !account.isEmpty()&&valid(active);}
 private boolean valid(JSONObject r){return validRelease(r,installed());}
 static boolean validRelease(JSONObject r,int installedCode){return r!=null&&r.optInt("code")>installedCode&&r.optString("sha256").matches("(?i)[a-f0-9]{64}")&&r.optString("version").matches("0\\.\\d+\\.\\d+(\\.\\d+)?(-rollback)?")&&validUrl(r.optString("url"))&&(r.optInt("code")<4166||r.optBoolean("privateDownload",false));}
 private static boolean validUrl(String url){return url.matches("https://github\\.com/marcelofgx-ctrl/via-traslados/releases/download/[a-zA-Z0-9._-]+/via-traslados-conductor-v[0-9]+(-rollback|-recovery\\d+)?\\.apk")||url.matches("https://via-traslados-apk-v\\d+\\.marcelof-gx\\.workers\\.dev/via-traslados-conductor-v\\d+(-rollback|-recovery\\d+)?\\.apk");}
 void check(boolean manual){
  if(closed||!visible||account.isEmpty())return;
  if(checking){manualPending|=manual;return;}checking=true;report();
  final long generation=accountGeneration, request=++checkGeneration;
  checkTimeout=()->{if(request!=checkGeneration||!sameAccount(generation))return;boolean again=manualPending;invalidateCheck();if(again)check(true);else if(manual)notice("No se pudo comprobar","Intentá nuevamente cuando tengas conexión.");};
  ui.postDelayed(checkTimeout,30000);
  api.call("GET","/api/app/version",null,(code,body,error)->{
   if(request!=checkGeneration||!sameAccount(generation))return;
   boolean requested=manual||manualPending;invalidateCheck();if(!visible)return;
   if(code!=200){if(code==401||code==403){active=null;renderIndicator(false);UpdateCheckJob.cancelNotice(a);}if(requested)notice("No se pudo comprobar","Intentá nuevamente cuando tengas conexión.");return;}
   try{JSONObject r=new JSONObject(body).optJSONObject("release");active=valid(r)?r:null;renderIndicator(true);if(active==null){UpdateCheckJob.cancelNotice(a);ready=null;verified=null;if(requested)notice("Estás al día","No hay una actualización autorizada para tu versión.");return;}
    stage(r,"detected","");if(downloading||installing||ticketPending||busy.busy()||(dialog!=null&&dialog.isShowing())){if(requested&&busy.busy())notice("Traslado en curso","Podrás actualizar cuando termines el traslado.");return;}
    int v=r.optInt("code");long next=prefs.getLong(preferenceKey(account,"remind",v),0);
    if(requested||(updatePill==null&&System.currentTimeMillis()>=next)){if(ready!=null&&verified!=null&&verified.isFile()&&ready.optInt("code")==v&&ready.optString("sha256").equalsIgnoreCase(r.optString("sha256")))guide();else offer(r);}
   }catch(Exception e){if(requested)notice("No se pudo comprobar","Respuesta de versión inválida.");}
  });
 }
 private void notice(String title,String text){if(visible&&!closed&&!a.isFinishing()&&!a.isDestroyed()){dismissUpdateDialog();PremiumUpdateDialog p=new PremiumUpdateDialog(a,title,text,title.contains("día")?"check":"info");p.buttons(null,null,"Entendido",null);dialog=p.dialog;p.show();}}
 private void dismissUpdateDialog(){if(dialog!=null){dialog.dismiss();dialog=null;}}
 private void progress(int step,int percent,String message){if(downloadSteps!=null)downloadSteps.set(step,percent,message);}
 private void showProgress(){dismissUpdateDialog();downloadSteps=new PremiumUpdateDialog.Steps(a);dialog=downloadSteps.p.dialog;if(visible)downloadSteps.p.show();}
 private void endProgress(){if(downloadSteps!=null){downloadSteps.p.dialog.dismiss();downloadSteps=null;}dismissUpdateDialog();}
 private void snooze(JSONObject r){if(account.isEmpty()||r==null)return;prefs.edit().putLong(preferenceKey(account,"remind",r.optInt("code")),System.currentTimeMillis()+("recommended".equals(r.optString("mode"))?3600000:86400000)).apply();}
 private void offer(JSONObject r){
  dismissUpdateDialog();PremiumUpdateDialog p=new PremiumUpdateDialog(a,"Nueva versión disponible","Vía Traslados "+displayVersion(installedName())+" → "+displayVersion(r.optString("version")),"layers");
  p.centeredChip("Actualización autorizada",false);
  if(!r.optString("notes").isEmpty()){p.gap(p.body,8);p.body.addView(p.label(r.optString("notes"),13,PremiumUpdateDialog.MUTED,false));}
  p.gap(p.body,8);p.body.addView(p.label("Tus datos y tu sesión se mantienen.",13,PremiumUpdateDialog.GREEN,true));
  p.buttons("Más tarde",()->snooze(r),"Actualizar ahora",()->download(r));dialog=p.dialog;dialog.setOnCancelListener(x->snooze(r));p.show();stage(r,"screen_presented","");
 }
 private static String hex(byte[] d){StringBuilder s=new StringBuilder();for(byte b:d)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
 private static boolean allowedHost(HttpUrl u){return u.isHttps()&&(u.host().equals("github.com")||u.host().equals("release-assets.githubusercontent.com")||u.host().equals("objects.githubusercontent.com")||u.host().matches("via-traslados-apk-v\\d+\\.marcelof-gx\\.workers\\.dev"));}
 private static String digest(File f)throws Exception{MessageDigest m=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)m.update(b,0,n);}return hex(m.digest());}
 private void verify(File f,JSONObject r)throws Exception{
  if(!digest(f).equalsIgnoreCase(r.getString("sha256")))throw new IOException("SHA-256 incorrecto");
  PackageManager pm=a.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
  PackageInfo candidate=pm.getPackageArchiveInfo(f.getPath(),flags),local=pm.getPackageInfo(a.getPackageName(),flags);
  if(candidate==null||!a.getPackageName().equals(candidate.packageName)||candidate.versionCode!=r.getInt("code")||!r.getString("version").equals(candidate.versionName)||candidate.versionCode<=local.versionCode)throw new IOException("Identidad o versión incorrecta");
  Signature[] one=Build.VERSION.SDK_INT>=28?candidate.signingInfo.getApkContentsSigners():candidate.signatures;
  Signature[] two=Build.VERSION.SDK_INT>=28?local.signingInfo.getApkContentsSigners():local.signatures;
  if(one==null||two==null||one.length!=1||two.length!=1)throw new IOException("Firma incorrecta");
  String next=hex(MessageDigest.getInstance("SHA-256").digest(one[0].toByteArray()));
  if(BuildConfig.VIA_PRODUCTION&&!next.equals("08f89cc2cb1352a1f04a5024d72a98cfc067840c9117591d8998ec11ba975994"))throw new IOException("Certificado productivo no autorizado");
  if(!one[0].equals(two[0])){
   if(Build.VERSION.SDK_INT<28||!BuildConfig.VIA_PRODUCTION)throw new IOException("Firma incorrecta");
   String before=hex(MessageDigest.getInstance("SHA-256").digest(two[0].toByteArray()));
   Signature[] history=candidate.signingInfo.getSigningCertificateHistory();
   if(!before.equals("bfe8351c4304725482551fafa1eef7257a1e6565bd316c59b0ee51c1b24c485d")||history==null||!Arrays.asList(history).contains(two[0]))throw new IOException("Rotación de firma no autorizada");
  }
 }
 private static final String PRIVATE_DOWNLOAD_URL="https://via-traslados-api.marcelof-gx.workers.dev/api/app/version/download";
 private void download(JSONObject r){
  if(ticketPending||downloading||installing||account.isEmpty()||!valid(r)||busy.busy())return;
  if(!r.optBoolean("privateDownload",false)){downloadAuthorized(r,null,null);return;}
  if(!BuildConfig.VIA_PRODUCTION){notice("Canal privado","La descarga real no está habilitada en QA.");return;}
  String session=sessionToken.get();if(session==null||session.isEmpty()){notice("Sesión no disponible","Volvé a iniciar sesión.");return;}
  ticketPending=true;showProgress();long generation=accountGeneration,request=++ticketGeneration;
  Runnable timeout=()->{if(sameAccount(generation)&&ticketPending&&request==ticketGeneration){ticketPending=false;ticketGeneration++;endProgress();notice("Descarga no disponible","Volvé a intentarlo.");}};
  ui.postDelayed(timeout,30000);
  try{api.call("POST","/api/app/version/download-token",new JSONObject().put("code",r.getInt("code")).put("sha256",r.getString("sha256")),(status,body,error)->{
   if(!sameAccount(generation)||request!=ticketGeneration||!ticketPending)return;
   ui.removeCallbacks(timeout);ticketPending=false;
   try{
    JSONObject ticket=new JSONObject(body);String token=ticket.optString("token");
    if(status!=200||!session.equals(sessionToken.get())||ticket.optInt("code")!=r.getInt("code")||!ticket.optString("sha256").equalsIgnoreCase(r.getString("sha256"))||!"/api/app/version/download".equals(ticket.optString("downloadPath"))||!token.matches("[a-f0-9]{64}")||ticket.optLong("expiresAt")<=System.currentTimeMillis()/1000||busy.busy())throw new IOException("Autorización inválida");
    downloadAuthorized(r,session,token);
   }catch(Exception e){endProgress();notice("Descarga no autorizada","Comprobá la versión y volvé a intentarlo.");}
  });}catch(Exception e){ui.removeCallbacks(timeout);ticketPending=false;endProgress();notice("Descarga no disponible","Volvé a intentarlo.");}
 }
 private void downloadAuthorized(JSONObject r,String session,String ticket){
  if(downloading||installing||account.isEmpty()||!valid(r)||busy.busy()||(r.optBoolean("privateDownload",false)&&(session==null||ticket==null)))return;downloading=true;final long generation=accountGeneration;final String owner=account;stage(r,"download_started","");
  if(downloadSteps==null)showProgress();progress(1,-1,"Descargando la APK…");
  io.execute(()->{File tmp=null;try{
   File dir=new File(a.getCacheDir(),"updates");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Sin espacio de almacenamiento");
   File out=new File(dir,"via-"+hex(MessageDigest.getInstance("SHA-256").digest(owner.getBytes(java.nio.charset.StandardCharsets.UTF_8)))+"-"+r.getInt("code")+".apk");tmp=new File(dir,out.getName()+".part");
   if(out.isFile()){ui.post(()->{if(sameAccount(generation))progress(2,-1,"Comprobando archivo existente…");});try{verify(out,r);}catch(Exception bad){out.delete();}}
   if(!out.isFile()){
    ui.post(()->{if(sameAccount(generation))progress(1,-1,"Descargando la APK…");});
    OkHttpClient client=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).connectTimeout(20,TimeUnit.SECONDS).readTimeout(45,TimeUnit.SECONDS).build();
    boolean secure=ticket!=null;HttpUrl url=HttpUrl.get(secure?PRIVATE_DOWNLOAD_URL:r.getString("url"));boolean done=false;
    for(int hop=0;hop<6&&!done;hop++){if(secure?!PRIVATE_DOWNLOAD_URL.equals(url.toString()):!allowedHost(url))throw new IOException("Origen no autorizado");
     Request.Builder request=new Request.Builder().url(url).get();if(secure)request.header("Authorization","Bearer "+session).header("X-Via-Download-Token",ticket).header("Cache-Control","no-store");
     try(Response response=client.newCall(request.build()).execute()){
      if(response.isRedirect()){if(secure)throw new IOException("Redirección privada no autorizada");String location=response.header("Location");url=location==null?null:url.resolve(location);if(url==null)throw new IOException("Redirección inválida");continue;}
      ResponseBody body=response.body();if(!response.isSuccessful()||body==null)throw new IOException("Descarga no disponible");
      long size=body.contentLength(),read=0;int lastPercent=-1;if(size>300000000L)throw new IOException("Archivo demasiado grande");
      try(InputStream in=body.byteStream();FileOutputStream stream=new FileOutputStream(tmp)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||generation!=accountGeneration)throw new InterruptedIOException();read+=n;if(read>300000000L)throw new IOException("Archivo demasiado grande");stream.write(b,0,n);if(size>0){int percent=(int)Math.min(100,read*100/size);if(percent!=lastPercent){lastPercent=percent;ui.post(()->{if(sameAccount(generation))progress(1,percent,"Descargando la APK…");});}}}}
      done=true;
     }
    }
    if(!done)throw new IOException("Demasiadas redirecciones");ui.post(()->{if(sameAccount(generation))progress(2,-1,"Comprobando firma e integridad…");});verify(tmp,r);if(!tmp.renameTo(out))throw new IOException("No se pudo guardar la actualización");
   }
   verify(out,r);ui.post(()->{downloading=false;if(!sameAccount(generation))return;endProgress();ready=r;verified=out;stage(r,"download_verified","");if(visible)check(true);});
  }catch(Exception e){if(tmp!=null)tmp.delete();ui.post(()->{downloading=false;if(!sameAccount(generation))return;endProgress();stage(r,"download_error","");notice("No se pudo actualizar","La descarga no pudo completarse o verificarse. No se modificó tu app. Volvé a intentarlo.");});}});
 }
 private void guide(){
  if(ready==null||verified==null||account.isEmpty()||!visible||busy.busy())return;
  dismissUpdateDialog();PremiumUpdateDialog p=new PremiumUpdateDialog(a,"Instalar actualización","Si Android muestra «Abrir con», elegí:","layers");
  TextView choice=p.label("Instalador de paquetes",18,PremiumUpdateDialog.GREEN,true);choice.setGravity(Gravity.CENTER);p.body.addView(choice);p.gap(p.body,10);
  p.example(p.body,"update_chooser.webp.b64","Ejemplo Samsung: seleccioná Instalador de paquetes, la opción resaltada.",165);
  p.gap(p.body,5);p.centeredChip("✓ Opción recomendada",false);p.gap(p.body,9);
  p.body.addView(p.label("1. Tocá Actualizar o Instalar.",13,PremiumUpdateDialog.INK,true));
  p.example(p.body,"update_confirm.b64","Ejemplo de confirmación: Actualizar",36);
  p.gap(p.body,5);p.body.addView(p.label("2. Cuando termine, tocá Abrir.",13,PremiumUpdateDialog.INK,true));
  p.example(p.body,"update_open.b64","Ejemplo de instalación terminada: Abrir",36);
  p.gap(p.body,6);p.body.addView(p.label("Si Android pide permiso, revisá la solicitud y permití instalar desde Vía Traslados si corresponde.",11,PremiumUpdateDialog.MUTED,false));
  p.buttons("Cancelar",()->snooze(ready),"Continuar",()->authorizeInstall());dialog=p.dialog;p.show();
 }
 private void authorizeInstall(){
  if(ready==null||verified==null||account.isEmpty()||installing||busy.busy())return;
  if(!a.getPackageManager().canRequestPackageInstalls()){
   stage(ready,"permission_blocked","installation");
   dismissUpdateDialog();PremiumUpdateDialog p=new PremiumUpdateDialog(a,"Permiso de Android","Activá «Permitir desde esta fuente» para Vía Traslados. Volvé a la app y tocá Instalar actualización nuevamente.","shield");p.buttons("Cancelar",null,"Configurar",()->{try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}catch(Exception e){notice("Permiso no disponible","Revisá los ajustes de instalación de Android.");}});dialog=p.dialog;p.show();return;
  }
  // Re-check authorization, file and signature immediately before launching the installer.
  JSONObject target=ready;File file=verified;final long generation=accountGeneration, request=++installGeneration;installing=true;showProgress();progress(2,-1,"Comprobando autorización y firma…");
  final Runnable timeout=()->{if(sameAccount(generation)&&request==installGeneration){installGeneration++;installing=false;endProgress();notice("No se pudo verificar","Volvé a intentarlo.");}};ui.postDelayed(timeout,30000);
  api.call("GET","/api/app/version",null,(code,body,error)->{
   if(!sameAccount(generation)||request!=installGeneration||!installing)return;ui.removeCallbacks(timeout);
   try{JSONObject current=new JSONObject(body).optJSONObject("release");if(code!=200||!valid(current)||current.getInt("code")!=target.getInt("code")||!current.getString("sha256").equalsIgnoreCase(target.getString("sha256"))||busy.busy()){installing=false;endProgress();notice("Actualización no disponible","La autorización cambió. Volvé a comprobar la versión.");return;}
    io.execute(()->{try{verify(file,target);ui.post(()->{if(!sameAccount(generation)||request!=installGeneration)return;installing=false;if(!visible||busy.busy()){endProgress();return;}progress(3,-1,"Abriendo instalador de Android…");try{Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".profilephotos",file);Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);prefs.edit().putInt("install_attempt",target.optInt("code")).apply();a.startActivity(i);endProgress();stage(target,"installer_opened","");}catch(Exception e){endProgress();notice("No se pudo abrir el instalador","Revisá los permisos y volvé a intentar.");}});}catch(Exception e){ui.post(()->{if(sameAccount(generation)&&request==installGeneration){installing=false;endProgress();stage(target,"verification_error","");notice("Archivo no válido","Descargá nuevamente la actualización.");}});}});
   }catch(Exception e){installing=false;endProgress();notice("No se pudo verificar","Volvé a comprobar la versión.");}
  });
 }
}
