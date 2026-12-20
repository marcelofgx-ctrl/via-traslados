package uy.viatraslados.conductor;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;

import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.FutureTask;

/** Only the initial session and server are fixtures. Every action starts with DOWN + UP through Android. */
final class CommercialTouchTest {
    private static final String NORMAL="com.whatsapp", BUSINESS="com.whatsapp.w4b";
    private static final String MENU="Herramientas comerciales", PERSONAL="Mi tarjeta personalizada",
        TEAM="Tarjeta institucional", PUBLIC="Tarjeta Vía Traslados", PREVIEW="Tarjeta Vía Traslados con QR institucional";
    private static final String PAIR="{\"phones\":[\"+59893000000\",\"+59894000000\"]}";
    private final Instrumentation test;
    private MainActivity a;
    private UiAutomation device;
    private int taps;
    private volatile String destination=NORMAL;
    private volatile Intent intercepted;
    private final java.util.concurrent.BlockingQueue<Bundle> confirmations=new java.util.concurrent.LinkedBlockingQueue<>();
    private final ResultReceiver reply=new ResultReceiver(null){
        @Override protected void onReceiveResult(int resultCode,Bundle details){confirmations.offer(details);}
    };
    private volatile int attempts,receipts,reads,writes,policyWrites,policyReads;
    private volatile String policyMode="registered";
    private volatile boolean policyReady=false,policyFail=false;
    private volatile boolean fail,delay,onlyVcard,rejectChooser;
    private volatile OperationalCenter.Reply pending;
    private final Instrumentation.ActivityMonitor monitor=new Instrumentation.ActivityMonitor(){
        @Override public Instrumentation.ActivityResult onStartActivity(Intent intent){
            String action=intent.getAction();
            if(Intent.ACTION_CHOOSER.equals(action)&&rejectChooser)throw new ActivityNotFoundException("QA selector unavailable");
            if(Intent.ACTION_SEND.equals(action)){
                attempts++;
                if((onlyVcard&&!"text/x-vcard".equals(intent.getType()))||!destination.equals(intent.getPackage()))throw new ActivityNotFoundException("QA package not installed");
            }else if(!Intent.ACTION_CHOOSER.equals(action)&&!Intent.ACTION_VIEW.equals(action)&&!Intent.ACTION_CREATE_DOCUMENT.equals(action))return null;
            intercepted=new Intent(intent);receipts++;
            // Route only the OS boundary to our second UID. Android performs the actual URI grant.
            intent.putExtra("qaResult",reply);
            intent.setPackage(null).setClassName(test.getContext().getPackageName(),CommercialReceiptActivity.class.getName());
            return null;
        }
    };
    CommercialTouchTest(Instrumentation test){this.test=test;}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError("Commercial touch: "+message);}
    private static Field field(Object o,String name)throws Exception{
        Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f;
    }
    private void set(String name,Object value)throws Exception{field(a,name).set(a,value);}
    private Object get(String name)throws Exception{return field(a,name).get(a);}
    private <T> T ui(java.util.concurrent.Callable<T> action)throws Exception{
        FutureTask<T> task=new FutureTask<>(action);test.runOnMainSync(task);return task.get();
    }
    private void setup()throws Exception{
        a=(MainActivity)test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ui(()->{
            check(!BuildConfig.VIA_PRODUCTION&&a.getPackageName().endsWith(".autoprecalcqa"),"debug-only fixture");
            set("staffUserId","synthetic-touch");set("staffRole","admin");set("staffName","Álvaro Ensayo");
            set("staffToken","synthetic-layout-only");set("canManageRoles",true);
            set("commercialActor","synthetic-touch");set("commercialPhone","+59891000000");
            set("loading",true);set("adminLoaded",true);set("tab","administrar");set("authFlow",false);
            set("driverProfile",new DriverProfileFlow(a,(m,p,b,r)->{}));
            a.getSharedPreferences("commercial_contact_v1",0).edit().clear().commit();
            a.getSharedPreferences("commercial_share_history_v1",0).edit().clear().commit();
            set("commercialApi",(OperationalCenter.Api)(method,path,body,reply)->{
                if("/api/admin/passenger-access".equals(path)){
                    if("GET".equals(method)){
                        check(body==null,"policy GET has no payload");policyReads++;
                        reply.call(policyFail?503:200,policyFail?"{}":policyJson(),"");
                    }else{
                        check("PATCH".equals(method)&&body!=null&&body.length()==1&&policyReady,"policy PATCH shape and readiness");
                        String mode=body.optString("mode");check("registered".equals(mode)||"guest_uy".equals(mode),"policy enum");
                        policyMode=mode;policyWrites++;reply.call(200,policyJson(),"");
                    }
                    return;
                }
                check("/api/admin/commercial-contacts".equals(path),"endpoint");
                if("GET".equals(method)){
                    reads++;check(body==null,"GET payload");
                    if(delay){pending=reply;return;}
                    reply.call(fail?503:200,fail?"{}":PAIR,"");
                }else{
                    check("PATCH".equals(method)&&PAIR.equals(body.toString()),"normalized team payload");writes++;
                    reply.call(200,PAIR,"");
                }
            });
            // Mount the actual production dashboard once. No commercial method is called here.
            ((ViewGroup)get("root")).removeAllViews();
            java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("renderManagementReference");
            render.setAccessible(true);render.invoke(a);
            return null;
        });
        test.waitForIdleSync();
        device=test.getUiAutomation();
        test.addMonitor(monitor);
    }
    private String policyJson(){return "{\"mode\":\""+policyMode+"\",\"guestReady\":"+policyReady+"}";}
    private View top()throws Exception{
        Dialog d=(Dialog)get("commercialPrompt");
        if(d!=null&&d.isShowing())return d.getWindow().getDecorView();
        Object c=get("activeCommercial");
        if(c!=null){d=(Dialog)field(c,"window").get(c);if(d!=null&&d.isShowing())return d.getWindow().getDecorView();}
        return a.getWindow().getDecorView();
    }
    private View find(View v,String label){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(label.equals(String.valueOf(v.getContentDescription()))||
            v instanceof TextView&&label.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),label);if(found!=null)return found;}
        }
        return null;
    }
    private View waitView(String label)throws Exception{
        long end=SystemClock.uptimeMillis()+6500;
        do{
            View v=ui(()->{View root=top(),item=find(root,label);
                return root.hasWindowFocus()&&item!=null&&item.isShown()&&item.getWidth()>0&&item.getHeight()>0?item:null;});
            if(v!=null)return v;
            SystemClock.sleep(60);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Missing "+label+" after "+taps+" touches");
    }
    private void touch(int x,int y){
        long down=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{check(device.injectInputEvent(event,true),"event delivery "+action+" at "+x+","+y+" after "+taps);}finally{event.recycle();}
            if(action==MotionEvent.ACTION_DOWN)SystemClock.sleep(45);
        }
        taps++;test.waitForIdleSync();
    }
    private void tap(String label)throws Exception{
        View target=waitView(label);
        int[] xy=ui(()->{
            int[] at=new int[2];target.getLocationOnScreen(at);
            Rect shown=new Rect();check(target.getLocalVisibleRect(shown),"visible "+label);
            at[0]+=shown.centerX();at[1]+=shown.centerY();
            return at;
        });
        android.util.Log.i("ViaLayoutQA","TOUCH "+taps+" "+label);
        touch(xy[0],xy[1]);
    }
    private void hold(String label)throws Exception{
        View target=waitView(label);
        int[] xy=ui(()->{int[] at=new int[2];target.getLocationOnScreen(at);Rect shown=new Rect();check(target.getLocalVisibleRect(shown),"visible hold");at[0]+=shown.centerX();at[1]+=shown.centerY();return at;});
        long down=SystemClock.uptimeMillis();
        MotionEvent start=MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,xy[0],xy[1],0);start.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{check(device.injectInputEvent(start,true),"long press down");}finally{start.recycle();}
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+200);
        MotionEvent end=MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,xy[0],xy[1],0);end.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{check(device.injectInputEvent(end,true),"long press up");}finally{end.recycle();}
        test.waitForIdleSync();
    }
    private void edit(String label,String text)throws Exception{
        EditText edit=(EditText)waitView(label);
        ui(()->{edit.setText(text);return null;});
    }
    private int lastTrim=-10;
    private void checkpoint(String stage){
        Bundle out=new Bundle();
        out.putString("stream","\nCOMMERCIAL_PROGRESS "+stage+" taps="+taps+" receipts="+receipts+
            " nativeKiB="+Debug.getNativeHeapAllocatedSize()/1024+"\n");
        test.sendStatus(1,out);
    }
    private void management()throws Exception{
        waitView(MENU);SystemClock.sleep(125);
        check(ui(()->{
            ViewGroup root=(ViewGroup)get("root");
            View nav=root.findViewWithTag("management-nav-administrar");
            return root.hasWindowFocus()&&"administrar".equals(get("tab"))&&root.findViewWithTag("reference-management-scroll")!=null
                &&nav!=null&&nav.isShown()&&find(root,"Actualizar solicitudes")!=null&&find(root,"Mi perfil")!=null
                &&find(root,"Gestión de traslados")!=null&&root.getAlpha()==1&&root.getScaleX()==1
                &&root.getScaleY()==1&&root.getTranslationX()==0&&root.getTranslationY()==0;
        }),"restored dashboard");
        // The stress test repeatedly creates full-sized card previews and dialogs.
        // Release unreachable UI and bitmap wrappers between groups on the test thread.
        if(taps-lastTrim>=10){
            lastTrim=taps;
            test.waitForIdleSync();
            Runtime.getRuntime().gc();
            System.runFinalization();
            checkpoint("dashboard");
        }
    }
    private void open(String... path)throws Exception{management();tap(MENU);for(String label:path)tap(label);}
    private void card(String type)throws Exception{open("Tarjetas",type);waitView(PREVIEW);}
    private void close()throws Exception{tap("Cerrar ventana");management();}
    private void backFromReceiver(String expected)throws Exception{
        Bundle result=confirmations.poll(15,java.util.concurrent.TimeUnit.SECONDS);
        check(result!=null,"no receiver response after "+taps+" touches, app focused="+a.hasWindowFocus());
        check(expected.equals(result.getString("status")),"second UID read: "+result.getString("status"));
        check(result.getInt("uid")!=android.os.Process.myUid(),"independent receiver identity");
        SystemClock.sleep(300);
        touch(result.getInt("x"),result.getInt("y"));
        management();SystemClock.sleep(480);test.waitForIdleSync();
    }
    private static void decodeQr(Bitmap b)throws Exception{
        int w=b.getWidth(),h=b.getHeight();int[] pixels=new int[w*h];b.getPixels(pixels,0,w,0,0,w,h);
        String url=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w,h,pixels)))).getText();
        check("https://viatraslados.com".equals(url)||"https://viatraslados.com/".equals(url),"QR destination "+url);
    }
    private void receive(String app,String message,boolean vcf,boolean qr)throws Exception{
        Intent launch=intercepted;
        check(launch!=null,"launch occurred");
        boolean chooser=app==null;
        check(chooser==Intent.ACTION_CHOOSER.equals(launch.getAction()),"separate Compartir and WhatsApp");
        Intent payload=chooser?launch.getParcelableExtra(Intent.EXTRA_INTENT):launch;
        check(Intent.ACTION_SEND.equals(payload.getAction())&&Objects.equals(app,payload.getPackage()),"package "+app);
        check(Objects.equals(message,payload.getStringExtra(Intent.EXTRA_TEXT)),"caption");
        check((vcf?(onlyVcard?"text/x-vcard":"application/octet-stream"):"image/png").equals(payload.getType()),"MIME");
        check(payload.getClipData().getDescription().hasMimeType(payload.getType()),"ClipData MIME");
        Uri uri=payload.getParcelableExtra(Intent.EXTRA_STREAM);
        check("content".equals(uri.getScheme())&&uri.getLastPathSegment().endsWith(vcf?".vcf":".png"),"URI filename");
        for(Intent i:new Intent[]{launch,payload})check(i.getClipData().getItemCount()==1&&uri.equals(i.getClipData().getItemAt(0).getUri())
            &&(i.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION))==Intent.FLAG_GRANT_READ_URI_PERMISSION,"read-only clip");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=a.getContentResolver().openInputStream(uri)){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
        byte[] bytes=out.toByteArray();
        if(vcf){
            String data=new String(bytes,StandardCharsets.UTF_8).replace("\r\n ","");
            check(data.contains("FN:Álvaro Ensayo\r\n")&&data.contains("TEL;TYPE=CELL:+59899000000\r\n")&&data.contains("ORG:Vía Traslados\r\n")
                &&data.contains("URL:https://viatraslados.com\r\n")&&!data.contains("+59891000000"),"configured VCF identity");
            byte[] logo=android.util.Base64.decode(data.split("PHOTO;ENCODING=b;TYPE=JPEG:",2)[1].split("\r\n",2)[0],0);
            Bitmap photo=BitmapFactory.decodeByteArray(logo,0,logo.length);
            check(photo.getWidth()==360&&photo.getHeight()==360&&photo.getPixel(180,180)!=photo.getPixel(0,0),"corporate JPEG");
            CommercialShareFlow f=new CommercialShareFlow(a,"Álvaro Ensayo","+59899000000",()->true);
            Bitmap corporate=f.photo(null);
            try{check(Arrays.equals(logo,CommercialShareFlow.optimizedPhoto(corporate)),"exact corporate logo");}
            finally{corporate.recycle();photo.recycle();}
        }else{
            Bitmap image=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
            check(bytes[0]==(byte)137&&bytes[1]==80&&image!=null,"real PNG");
            if(!qr)check(image.getWidth()==1200&&image.getHeight()==690,"card dimensions");
            Bitmap region=qr?image:Bitmap.createBitmap(image,874,333,239,239);
            try{decodeQr(region);}finally{if(region!=image)region.recycle();image.recycle();}
        }
        String digest=android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes),2);
        backFromReceiver("READ "+digest);intercepted=null;
    }
    private void save()throws Exception{
        intercepted=null;
        tap("Guardar");
        if(Build.VERSION.SDK_INT<29){
            check(intercepted!=null&&Intent.ACTION_CREATE_DOCUMENT.equals(intercepted.getAction())&&"image/png".equals(intercepted.getType()),"SAF PNG");
            backFromReceiver("CANCEL");
            check(ui(()->get("commercialPendingBytes")==null),"SAF cancellation clears bytes");
        }else{
            Uri images=android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            try(android.database.Cursor c=a.getContentResolver().query(images,new String[]{"_id"},"_display_name LIKE ? AND is_pending=0",new String[]{"Via_Traslados_%.png"},"_id DESC")){
                check(c!=null&&c.moveToFirst(),"MediaStore published");
                Uri uri=ContentUris.withAppendedId(images,c.getLong(0));
                try(InputStream in=a.getContentResolver().openInputStream(uri)){check(in.read()==137&&in.read()==80,"saved PNG");}
                a.getContentResolver().delete(uri,null,null);
            }
            close();
        }
        intercepted=null;
    }
    private void nfc()throws Exception{
        waitView("NFC no disponible");
        tap("Entendido");management();
    }
    // The real OS resolver can use a collapsed bottom sheet, a scrolling grid, or
    // a full screen on different SDK versions. Inspect all interactive windows.
    private android.view.accessibility.AccessibilityNodeInfo findNode(android.view.accessibility.AccessibilityNodeInfo node,String value){
        if(node==null)return null;
        String key=value.toLowerCase(Locale.ROOT);
        String text=String.valueOf(node.getText()).toLowerCase(Locale.ROOT);
        String desc=String.valueOf(node.getContentDescription()).toLowerCase(Locale.ROOT);
        // Match the individual label, never an aggregate accessibility description of the entire app grid.
        if(node.isVisibleToUser()&&(text.trim().equals(key)||desc.trim().equals(key)))return node;
        for(int k=0;k<node.getChildCount();k++){
            android.view.accessibility.AccessibilityNodeInfo found=findNode(node.getChild(k),value);if(found!=null)return found;
        }
        return null;
    }
    private android.view.accessibility.AccessibilityNodeInfo nativeNode(String label){
        for(android.view.accessibility.AccessibilityWindowInfo window:device.getWindows()){
            android.view.accessibility.AccessibilityNodeInfo n=findNode(window.getRoot(),label);
            if(n!=null)return n;
        }
        return findNode(device.getRootInActiveWindow(),label);
    }
    private void nativeClick(android.view.accessibility.AccessibilityNodeInfo node){
        Rect b=new Rect();node.getBoundsInScreen(b);
        check(!b.isEmpty(),"native target bounds");
        android.util.Log.i("ViaLayoutQA","NATIVE_TARGET "+node.getText()+" "+node.getContentDescription()+" "+b);
        // Tap the exact label bounds. A clickable ancestor may be the entire chooser row.
        touch(b.centerX(),b.centerY());
    }
    private void expandNativeChooser()throws Exception{
        android.util.DisplayMetrics m=a.getResources().getDisplayMetrics();
        int x=m.widthPixels/2,from=(int)(m.heightPixels*.83),to=(int)(m.heightPixels*.30);
        long down=SystemClock.uptimeMillis();
        for(int k=0;k<=12;k++){
            int action=k==0?MotionEvent.ACTION_DOWN:k==12?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE;
            MotionEvent ev=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,from+(to-from)*k/12,0);
            ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{check(device.injectInputEvent(ev,true),"chooser expansion gesture");}finally{ev.recycle();}
            SystemClock.sleep(25);
        }
        test.waitForIdleSync();
    }
    private String shell(String command)throws Exception{
        try(android.os.ParcelFileDescriptor fd=device.executeShellCommand(command);
            java.io.InputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(fd)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
            return out.toString("UTF-8");
        }
    }
    private void nativeResolverSmoke()throws Exception{
        test.removeMonitor(monitor);
        android.accessibilityservice.AccessibilityServiceInfo info=device.getServiceInfo();
        int oldFlags=info.flags;
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        device.setServiceInfo(info);
        try{
            card(PUBLIC);
            tap("WhatsApp");
            long until=SystemClock.uptimeMillis()+20000;
            int selections=0,expanded=0;
            long nextSelection=SystemClock.uptimeMillis()+1800;
            Rect stable=new Rect();
            long since=0;
            checkpoint("resolver");
            while(SystemClock.uptimeMillis()<until){
                android.view.accessibility.AccessibilityNodeInfo receipt=nativeNode("QA receipt");
                if(receipt!=null&&test.getContext().getPackageName().equals(String.valueOf(receipt.getPackageName()))){
                    check(String.valueOf(receipt.getText()).startsWith("READ "),"native receiver read granted PNG: "+receipt.getText());
                    nativeClick(receipt);management();
                    android.util.Log.i("ViaLayoutQA","COMMERCIAL_NATIVE_RESOLVER_OK actual Android chooser delivered read-only PNG to independent receiver");
                    return;
                }
                android.view.accessibility.AccessibilityNodeInfo target=nativeNode("Via QA receptor");
                long now=SystemClock.uptimeMillis();
                if(target!=null){
                    Rect bounds=new Rect();target.getBoundsInScreen(bounds);
                    if(!stable.equals(bounds)){stable.set(bounds);since=now;}
                    // Wait for ranking, sheet motion and the initial tap guard. Android 9
                    // can expose a label while the row is still covered by the collapsed sheet.
                    if((selections==0||expanded>=selections)&&now>=nextSelection&&now-since>=650&&selections<3&&!bounds.isEmpty()){
                        android.view.accessibility.AccessibilityNodeInfo root=device.getRootInActiveWindow();
                        if(root!=null&&Objects.equals(String.valueOf(root.getPackageName()),String.valueOf(target.getPackageName()))){
                            nativeClick(target);selections++;nextSelection=now+2800;
                            stable.setEmpty();SystemClock.sleep(450);continue;
                        }
                    }
                }else stable.setEmpty();
                // Some system sharesheets hide the app grid in the collapsed panel.
                if(expanded<3&&now>until-16000+expanded*3500&&(target==null||selections>0&&now>=nextSelection)){
                    String activities=shell("dumpsys activity activities");
                    if(activities.matches("(?s).*ResumedActivity[^\\n]*(ChooserActivity|ResolverActivity).*")){
                        expandNativeChooser();expanded++;stable.setEmpty();nextSelection=now+1100;
                    }
                }
                SystemClock.sleep(180);
            }
            String activities=shell("dumpsys activity activities");
            for(String line:activities.split("\\n"))if(line.contains("ResumedActivity")||line.contains("mResumedActivity")||line.contains("ChooserActivity")||line.contains("CommercialReceiptActivity"))
                android.util.Log.i("ViaLayoutQA","NATIVE_RESOLVER_STATE "+line.trim());
            String receivers=shell("cmd package query-activities --brief -a android.intent.action.SEND -t image/png");
            android.util.Log.i("ViaLayoutQA","NATIVE_RESOLVER_TARGETS "+receivers.replace((char)10,' '));
            throw new AssertionError("Native resolver did not confirm independent receipt; selections="+selections+" expanded="+expanded);
        }finally{
            info.flags=oldFlags;device.setServiceInfo(info);test.addMonitor(monitor);
        }
    }
    void runNativeOnly()throws Exception{
        try{
            setup();
            nativeResolverSmoke();
        }finally{
            test.removeMonitor(monitor);
            if(a!=null)ui(()->{set("staffToken",null);set("staffUserId","");a.finish();return null;});
        }
    }
    private void quoteCardSynthetic()throws Exception{
        ui(()->{
            org.json.JSONObject b=new org.json.JSONObject().put("id","VIA-QUOTE-QA").put("guest",true).put("status","quoted")
                .put("name","Sofía Ensayo").put("phone","+59899000000").put("origin","Shangrilá, Canelones").put("destination","Aeropuerto de Carrasco")
                .put("date","2027-01-20").put("time","18:00").put("passengers",1).put("bags",1).put("price",850)
                .put("route",new org.json.JSONObject().put("distanceKm",2.9).put("durationMinutes",13));
            String link="https://viatraslados.com/reserva.html?id=VIA-QUOTE-QA#gq=gq1.1893456000."+new String(new char[64]).replace('\0','a');
            check(QuoteShareCard.eligible(b)&&QuoteShareCard.validLink(b,link),"eligible secure synthetic quote");
            check(!QuoteShareCard.validLink(b,link.replace("VIA-QUOTE-QA","VIA-OTHER-QA")),"reject different booking link");
            check(QuoteShareCard.routeMetric(b.optJSONObject("route"),true).equals("2,9 km")&&QuoteShareCard.routeMetric(b.optJSONObject("route"),false).equals("13 min"),"real route labels");
            check(QuoteShareCard.routeMetric(null,true).equals("Sin estimar"),"missing route cannot fabricate data");
            Bitmap card=QuoteShareCard.render(b);check(card.getWidth()==1080&&card.getHeight()==1440,"portrait card");
            CommercialShareFlow flow=new CommercialShareFlow(a,"QA Staff","+59899000000",()->true);
            File file=flow.write("synthetic-quote.jpg",CommercialShareFlow.image(card,Bitmap.CompressFormat.JPEG));
            Intent intent=flow.attachment(file,"image/jpeg",QuoteShareCard.caption(b,link));
            check("image/jpeg".equals(intent.getType())&&intent.getClipData()!=null&&intent.getStringExtra(Intent.EXTRA_TEXT).contains(link),"image and exact link attachment");
            check((intent.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0,"scoped file grant");
            check(file.length()>5000,"nonempty real image");file.delete();card.recycle();
            b.put("status","confirmed");check(QuoteShareCard.title(b).equals("Tu viaje está confirmado"),"confirmation card");
            for(String state:new String[]{"requested","quoted","accepted","confirmed","en_route","arrived","in_progress","completed","cancelled"}){
                b.put("status",state);
                if("requested".equals(state))b.put("price",org.json.JSONObject.NULL);else b.put("price",850);
                String share="requested".equals(state)?"":link;
                check(QuoteShareCard.shareable(b,share),"state card "+state);
                check(!QuoteShareCard.statusLabel(state).isEmpty()&&!QuoteShareCard.stateMessage(state).isEmpty(),"state copy "+state);
                check(QuoteShareCard.caption(b,share).contains(QuoteShareCard.stateMessage(state)),"message follows saved status");
                Bitmap sample=QuoteShareCard.render(b,!share.isEmpty());check(sample.getWidth()==1080&&sample.getHeight()==1440,"state card size");sample.recycle();
            }
            b.put("status","requested").put("price",org.json.JSONObject.NULL);
            check(!QuoteShareCard.hasPrice(b)&&!QuoteShareCard.caption(b,"").contains("https://"),"request receipt does not invent quote or acceptance link");
            b.put("status","quoted").put("price",850);check(!QuoteShareCard.shareable(b,""),"quoted requires secure link");
            b.put("guest",false).put("email","registered@example.invalid");
            check(!QuoteShareCard.eligible(b)&&QuoteShareCard.registeredEligible(b),"registered card, not a guest token path");
            check(!QuoteShareCard.shareable(b,link),"registered passenger cannot reuse guest bearer token");
            for(String language:new String[]{"es","en","pt"}){
                b.put("language",language);
                for(String state:new String[]{"quoted","confirmed","en_route","arrived","in_progress","completed","cancelled"}){
                    b.put("status",state);
                    check(QuoteShareCard.shareable(b,"")&&QuoteShareCard.linkAvailable(b,""),"registered "+language+" "+state);
                    String caption=QuoteShareCard.caption(b,"");
                    check(caption.contains("https://viatraslados.com/mis-reservas?lang="+language)&&!caption.contains("#gq="),"authenticated language link");
                }
                b.put("status","quoted");
                Bitmap sample=QuoteShareCard.render(b,true);check(sample.getWidth()==1080&&sample.getHeight()==1440,"registered image "+language);sample.recycle();
            }
            b.put("status","quoted").put("price",0);check(!QuoteShareCard.shareable(b,""),"missing registered quotation price");
            b.put("price",850).put("phone","bad");check(!QuoteShareCard.shareable(b,""),"missing registered contact");
            return null;
        });
    }
    private void tapNotice(Dialog dialog,String label)throws Exception{
        long end=SystemClock.uptimeMillis()+6500;
        do{
            int[] at=ui(()->{
                if(dialog==null||!dialog.isShowing())return null;
                View root=dialog.getWindow().getDecorView(),v=find(root,label);
                if(!root.hasWindowFocus()||v==null||!v.isShown())return null;
                Rect visible=new Rect();if(!v.getLocalVisibleRect(visible))return null;
                int[] xy=new int[2];v.getLocationOnScreen(xy);xy[0]+=visible.centerX();xy[1]+=visible.centerY();return xy;
            });
            if(at!=null){touch(at[0],at[1]);return;}
            SystemClock.sleep(60);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Passenger notice button not visible: "+label);
    }
    private void passengerNoticeTouch()throws Exception{
        java.util.concurrent.atomic.AtomicInteger prepared=new java.util.concurrent.atomic.AtomicInteger();
        Dialog dismissed=ui(()->PassengerNoticeUi.offer(a,true,prepared::incrementAndGet));
        tapNotice(dismissed,"Ahora no");
        check(prepared.get()==0&&!ui(dismissed::isShowing),"optional dismissal never prepares or sends");
        for(boolean guest:new boolean[]{false,true}){
            org.json.JSONObject b=new org.json.JSONObject().put("id","VIA-NOTICE-QA").put("guest",guest)
                .put("status","quoted").put("language",guest?"pt":"en").put("name","Sofía Ensayo")
                .put("phone","+59899000000").put("email","registered@example.invalid")
                .put("origin","Shangrilá, Canelones").put("destination","Aeropuerto de Carrasco")
                .put("date","2027-01-20").put("time","18:00").put("passengers",1).put("bags",1).put("price",1320);
            String link=guest?"https://viatraslados.com/reserva.html?id=VIA-NOTICE-QA#gq=gq1.1893456000."+new String(new char[64]).replace((char)0,'a'):"";
            final Dialog[] preview={null};
            Dialog prompt=ui(()->PassengerNoticeUi.offer(a,true,()->{
                prepared.incrementAndGet();
                preview[0]=QuoteShareCard.show(a,b,link,new CommercialShareFlow(a,"QA Staff","+59899000000",()->true));
            }));
            int before=receipts;
            tapNotice(prompt,"Ver tarjeta");
            check(preview[0]!=null&&ui(preview[0]::isShowing)&&receipts==before,"preview before external handoff");
            intercepted=null;
            tapNotice(preview[0],"Compartir tarjeta + enlace");
            Intent launch=intercepted;
            check(launch!=null&&Intent.ACTION_CHOOSER.equals(launch.getAction()),"real premium share button launches selector");
            Intent payload=launch.getParcelableExtra(Intent.EXTRA_INTENT);
            check(payload!=null&&Intent.ACTION_SEND.equals(payload.getAction())&&"image/jpeg".equals(payload.getType()),"image not text-only");
            check(QuoteShareCard.caption(b,link).equals(payload.getStringExtra(Intent.EXTRA_TEXT)),"localized exact caption");
            Uri uri=payload.getParcelableExtra(Intent.EXTRA_STREAM);
            check(uri!=null&&"content".equals(uri.getScheme())&&payload.getClipData()!=null&&uri.equals(payload.getClipData().getItemAt(0).getUri()),"attached scoped image");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream in=a.getContentResolver().openInputStream(uri)){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
            }
            byte[] data=bytes.toByteArray();
            Bitmap image=BitmapFactory.decodeByteArray(data,0,data.length);
            check(image!=null&&image.getWidth()==1080&&image.getHeight()==1440,"full-resolution card");image.recycle();
            String sha=android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(data),android.util.Base64.NO_WRAP);
            backFromReceiver("READ "+sha);
        }
        check(prepared.get()==2,"one preview per explicit choice");
        checkpoint("passenger-notice-card-and-link");
    }
    // Artificially hold one real background executor task. Foreground confirmation must
    // remain runnable and show/advance/close the real animated wait on the UI thread.
    private void reservationWaitRegression()throws Exception{
        java.util.concurrent.ExecutorService background=(java.util.concurrent.ExecutorService)get("backgroundExecutor");
        java.util.concurrent.ExecutorService foreground=(java.util.concurrent.ExecutorService)get("executor");
        java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1), release=new java.util.concurrent.CountDownLatch(1), priority=new java.util.concurrent.CountDownLatch(1);
        background.execute(()->{entered.countDown();try{release.await(5,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}});
        OperationWait wait=null;
        try{
            check(entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"background task held");
            wait=ui(()->new OperationWait(a,"Verificando estado de la reserva…"));
            final OperationWait active=wait;
            ui(()->{check(active.isShowing()&&active.spinner.isIndeterminate()&&active.spinner.isShown(),"visible animated confirmation feedback");
                check(active.status.getText().toString().contains("Verificando"),"verification phase");
                active.phase("Guardando cambio de estado…");
                check(active.status.getText().toString().contains("Guardando"),"saving phase");return null;});
            foreground.execute(priority::countDown);
            check(priority.await(2,java.util.concurrent.TimeUnit.SECONDS),"foreground not blocked by background fetch");
            check(release.getCount()==1,"foreground completed while background still held");
        }finally{
            release.countDown();
            if(wait!=null){final OperationWait active=wait;ui(()->{active.close();check(!active.isShowing(),"wait closes after result");return null;});}
        }
    }
    void run()throws Exception{
        try{
            setup();
            quoteCardSynthetic();
            passengerNoticeTouch();
            reservationWaitRegression();
            open("Tarjetas",PERSONAL);
            edit("Número comercial","099 000 000");tap("Confirmar teléfono");
            waitView(PREVIEW);hold("WhatsApp");tap("Volver");hold("WhatsApp");
            edit("Mensaje de la tarjeta","Hola, prueba con á y &");
            tap("WhatsApp");receive(null,"Hola, prueba con á y &",false,false);
            card(PERSONAL);tap("WhatsApp");receive(null,"¡Hola! Soy Álvaro, de Vía Traslados.",false,false);
            card(PERSONAL);tap("VCF");receive(null,null,true,false);
            rejectChooser=true;
            card(PERSONAL);tap("WhatsApp");receive(NORMAL,"¡Hola! Soy Álvaro, de Vía Traslados.",false,false);
            destination=BUSINESS;
            int before=attempts;
            card(PUBLIC);tap("WhatsApp");
            check(attempts==before+2,"Business fallback from one tap");
            receive(BUSINESS,CommercialShareFlow.MESSAGE,false,false);
            card(PERSONAL);tap("VCF");receive(BUSINESS,null,true,false);
            onlyVcard=true;
            card(PERSONAL);tap("VCF");receive(BUSINESS,null,true,false);
            onlyVcard=false;
            rejectChooser=false;destination="neither";before=receipts;
            card(PUBLIC);tap("WhatsApp");
            check(before+1==receipts,"native chooser first, independent of package availability");
            receive(null,CommercialShareFlow.MESSAGE,false,false);
            card(PUBLIC);tap("Compartir");receive(null,CommercialShareFlow.MESSAGE,false,false);
            card(PERSONAL);tap(PREVIEW);tap("Compartir");receive(null,CommercialShareFlow.WEB,false,true);
            open("Código QR","Compartir QR");receive(null,CommercialShareFlow.WEB,false,true);
            card(PUBLIC);tap("QR");tap("Abrir web");
            check(Intent.ACTION_VIEW.equals(intercepted.getAction())&&CommercialShareFlow.WEB.equals(intercepted.getDataString()),"web URL");
            backFromReceiver("CANCEL");intercepted=null;
            card(PUBLIC);save();
            open("Código QR","Mostrar QR");save();
            card(PERSONAL);tap("NFC");nfc();
            card(PUBLIC);tap("NFC");nfc();
            open("NFC","Etiqueta Vía Traslados");nfc();
            open("NFC","Cómo funciona");tap("Preparar etiqueta");nfc();
            open("NFC","Cómo funciona");tap("Mostrar QR");waitView("QR oficial a viatraslados.com");close();
            open("Actividad");waitView("WhatsApp · VCF con logo");close();
            open("Configuración comercial","Acceso de pasajeros");
            waitView("Activo: registro obligatorio");
            waitView("El modo invitado aún no está disponible en el servidor.");
            check(ui(()->find(top(),"Permitir invitados de Uruguay")==null),"unready server cannot be activated");close();
            policyReady=true;open("Configuración comercial","Acceso de pasajeros");
            tap("Permitir invitados de Uruguay");tap("Cancelar cambio");
            waitView("Activo: registro obligatorio");check(policyWrites==0,"cancel never writes");
            int verifyReads=policyReads;
            tap("Permitir invitados de Uruguay");tap("Confirmar cambio");
            waitView("Activo: acceso flexible · Uruguay");check(policyWrites==1,"activate writes once");check(policyReads==verifyReads+1,"activate verifies independent server GET");close();
            open("Configuración comercial","Acceso de pasajeros");
            waitView("Activo: acceso flexible · Uruguay");verifyReads=policyReads;tap("Exigir registro");tap("Confirmar cambio");
            waitView("Activo: registro obligatorio");check(policyWrites==2,"restore secure policy writes once");check(policyReads==verifyReads+1,"restore verifies independent server GET");close();
            policyFail=true;open("Configuración comercial","Acceso de pasajeros");
            waitView("No se pudo verificar la política. No se aplicaron cambios.");
            policyFail=false;tap("Reintentar");waitView("Activo: registro obligatorio");close();
            android.util.Log.i("ViaLayoutQA","PASSENGER_ACCESS_TOUCH_OK writes="+policyWrites);
            fail=true;open("Configuración comercial","Contactos comerciales");tap("Cerrar");management();
            open("Configuración comercial","Contactos comerciales");fail=false;tap("Reintentar");
            edit("Primer teléfono comercial","093 000 000");edit("Segundo teléfono comercial","093000000");
            tap("Guardar teléfonos comerciales");check(writes==0,"reject normalized duplicates");
            edit("Segundo teléfono comercial","094000000");tap("Guardar teléfonos comerciales");
            waitView(PREVIEW);check(writes==1,"one save");close();
            fail=true;open("Tarjetas",TEAM);tap("Tarjeta Vía");waitView(PREVIEW);close();
            open("Tarjetas",TEAM);fail=false;tap("Reintentar");waitView(PREVIEW);
            tap("Compartir");receive(null,CommercialShareFlow.MESSAGE,false,false);
            delay=true;open("Tarjetas",TEAM);check(pending!=null,"pending GET");tap("Actividad");
            ui(()->{pending.call(200,PAIR,"");return null;});waitView("Actividad comercial");close();
            delay=false;card(PERSONAL);
            ui(()->{set("canManageRoles",false);return null;});management();
            open("Tarjetas");check(ui(()->find(top(),PERSONAL)==null&&find(top(),"Configuración comercial")==null),"owner-only routes removed");
            tap(TEAM);waitView(PREVIEW);close();
            ui(()->{set("staffRole","driver");return null;});
            open("Tarjetas");check(ui(()->find(top(),TEAM)==null&&find(top(),PERSONAL)==null),"driver has public card only");
            tap(PUBLIC);waitView(PREVIEW);
            ui(()->{set("sessionGeneration",((Long)get("sessionGeneration"))+1L);return null;});management();
            checkpoint("complete");
            android.util.Log.i("ViaLayoutQA","COMMERCIAL_TOUCH_OK taps="+taps+" receipts="+receipts+" reads="+reads+" writes="+writes);
        }finally{
            test.removeMonitor(monitor);
            if(a!=null)ui(()->{set("staffToken",null);set("staffUserId","");a.finish();return null;});
        }
    }
}
