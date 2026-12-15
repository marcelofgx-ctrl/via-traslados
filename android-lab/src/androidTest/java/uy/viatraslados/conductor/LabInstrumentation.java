package uy.viatraslados.conductor;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;

public final class LabInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private View find(View v,String label){if(v instanceof TextView&&label.contentEquals(((TextView)v).getText()))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View result=find(g.getChildAt(i),label);if(result!=null)return result;}}return null;}
    private void click(LabActivity a,String label){runOnMainSync(()->{View v=find(a.getWindow().getDecorView(),label);check(v!=null,"missing "+label);check(v.performClick(),"cannot click "+label);});waitForIdleSync();}
    private void nav(LabActivity a,int index){runOnMainSync(()->{View v=a.getWindow().getDecorView().findViewWithTag("lab-nav-"+index);check(v!=null&&v.performClick(),"tab "+index);});waitForIdleSync();}
    private void snapshot(LabActivity a,String name)throws Exception{
        waitForIdleSync();SystemClock.sleep(250);
        Bitmap image=getUiAutomation().takeScreenshot();check(image!=null,"actual display screenshot unavailable");
        runOnMainSync(()->{
            View web=a.getWindow().getDecorView().findViewWithTag("lab-service-web");
            View stop=a.getWindow().getDecorView().findViewWithTag("lab-service-stop");
            check(web!=null&&stop!=null&&web.isShown()&&stop.isShown(),"service cards visible");
            check(web.getWidth()>0&&Math.abs(web.getWidth()-stop.getWidth())<=1,"equal service card widths");
            check(web.getHeight()>0&&web.getHeight()==stop.getHeight(),"equal service card heights");
            int[] w=new int[2],t=new int[2];web.getLocationOnScreen(w);stop.getLocationOnScreen(t);
            check(w[1]==t[1]&&t[0]>w[0]+web.getWidth(),"service cards aligned with gap");
        });
        final Rect[] regions=new Rect[5];
        runOnMainSync(()->{for(int i=0;i<5;i++){View v=a.getWindow().getDecorView().findViewWithTag("lab-nav-"+i);check(v!=null&&v.isShown(),"nav visible "+i);int[] pos=new int[2];v.getLocationOnScreen(pos);regions[i]=new Rect(pos[0]+v.getWidth()/8,pos[1]+(int)(v.getHeight()*.57),pos[0]+v.getWidth()*7/8,pos[1]+(int)(v.getHeight()*.93));}});
        for(int i=0;i<5;i++){Rect rr=regions[i];check(rr.left>=0&&rr.top>=0&&rr.right<=image.getWidth()&&rr.bottom<=image.getHeight(),"caption clipped "+i);int white=0;for(int y=rr.top;y<rr.bottom;y++)for(int x=rr.left;x<rr.right;x++){int color=image.getPixel(x,y);if(Color.red(color)>220&&Color.green(color)>220&&Color.blue(color)>220)white++;}check(white>30,"caption not rendered in real screenshot "+i+" "+white);}
        try(OutputStream out=new FileOutputStream(new File(a.getFilesDir(),name))){check(image.compress(Bitmap.CompressFormat.PNG,100,out),"write screenshot");}finally{image.recycle();}
    }
    private View tagged(LabActivity a,String key){return a.getWindow().getDecorView().findViewWithTag("commercial-"+key);}
    private void commercialClick(LabActivity a,String key){runOnMainSync(()->{View v=tagged(a,key);check(v!=null&&v.isShown(),"commercial missing "+key);check(v.performClick(),"commercial click "+key);});waitForIdleSync();}
    private void commercialImage(LabActivity a,String name)throws Exception{
        waitForIdleSync();SystemClock.sleep(180);Bitmap b=getUiAutomation().takeScreenshot();check(b!=null,"commercial screenshot");
        try(OutputStream out=new FileOutputStream(new File(a.getFilesDir(),name))){check(b.compress(Bitmap.CompressFormat.PNG,100,out),"commercial screenshot saved");}finally{b.recycle();}
    }
    private void testGlass(LabActivity a){
        runOnMainSync(()->{
            LabCommercial c=a.commercial;
            java.util.HashSet<Integer> colors=new java.util.HashSet<>();
            for(String key:new String[]{"contact","qr","nfc","activity","settings","tag"}){
                check(colors.add(c.optionColors(key,false)[1]),"distinct surface color "+key);
            }
            android.graphics.drawable.Drawable drawable=c.glass(1,15,c.optionColors("activity",false));drawable.setBounds(0,0,280,100);
            Bitmap first=Bitmap.createBitmap(280,100,Bitmap.Config.ARGB_8888),second=Bitmap.createBitmap(280,100,Bitmap.Config.ARGB_8888);
            drawable.draw(new Canvas(first));drawable.draw(new Canvas(second));check(first.sameAs(second),"glass must not lose opacity on redraw");check(Color.alpha(second.getPixel(140,50))==255,"opaque legible row surface");first.recycle();second.recycle();
        });
    }
    private void shellCommand(String command)throws Exception{
        try(android.os.ParcelFileDescriptor fd=getUiAutomation().executeShellCommand(command);InputStream input=new android.os.ParcelFileDescriptor.AutoCloseInputStream(android.os.ParcelFileDescriptor.dup(fd.getFileDescriptor()))){byte[] b=new byte[256];while(input.read(b)!=-1){}}
    }
    private double pixelDifference(Bitmap a,Bitmap b,Rect r){long sum=0,n=0;for(int y=r.top;y<r.bottom;y+=2)for(int x=r.left;x<r.right;x+=2){int c=a.getPixel(x,y),d=b.getPixel(x,y);sum+=Math.abs(Color.red(c)-Color.red(d))+Math.abs(Color.green(c)-Color.green(d))+Math.abs(Color.blue(c)-Color.blue(d));n+=3;}return sum/(double)Math.max(1,n);}
    private void testSoftTransitions(LabActivity a)throws Exception{
        shellCommand("settings put global animator_duration_scale 1");
        try{
            SystemClock.sleep(120);
            final Rect[] dockRegion=new Rect[1];
            runOnMainSync(()->{View v=a.getWindow().getDecorView().findViewWithTag("lab-nav-2");int[] p=new int[2];v.getLocationOnScreen(p);dockRegion[0]=new Rect(p[0]+3,p[1]+3,p[0]+v.getWidth()-3,p[1]+v.getHeight()-3);});
            Bitmap sharpBefore=getUiAutomation().takeScreenshot();check(sharpBefore!=null,"sharp baseline");
            commercialClick(a,"trigger");SystemClock.sleep(340);waitForIdleSync();
            runOnMainSync(()->{View p=tagged(a,"menu");check(p!=null&&p.getAlpha()>.99f&&Math.abs(p.getTranslationY())<1,"menu settles fully");check(a.commercial.focusAmount>.99f,"background focus applied");});
            Bitmap focused=getUiAutomation().takeScreenshot();check(focused!=null,"focused screenshot");
            check(pixelDifference(sharpBefore,focused,dockRegion[0])>1.0,"visible temporary background focus");focused.recycle();
            commercialClick(a,"NFC");SystemClock.sleep(340);waitForIdleSync();
            runOnMainSync(()->{View p=tagged(a,"submenu");check(p!=null&&p.getAlpha()>.99f&&Math.abs(p.getTranslationX())<1,"cascade settles fully");check(a.commercial.focusAmount>.99f,"cascade does not intensify focus");});
            commercialClick(a,"Etiqueta Vía Traslados");SystemClock.sleep(340);waitForIdleSync();
            commercialClick(a,"Cerrar ventana");SystemClock.sleep(350);waitForIdleSync();
            runOnMainSync(()->{check(tagged(a,"page")==null&&tagged(a,"menu")==null&&a.commercial.overlay==null,"soft dismissal leaves no overlay");check(a.commercial.focusAmount<.001f,"focus fully reset");});
            Bitmap sharpAfter=getUiAutomation().takeScreenshot();check(sharpAfter!=null,"restored screenshot");check(pixelDifference(sharpBefore,sharpAfter,dockRegion[0])<.5,"underlying static navigation restored pixel quality");sharpBefore.recycle();sharpAfter.recycle();
        }finally{shellCommand("settings put global animator_duration_scale 0");}
    }
    private void commercialTest(LabActivity a)throws Exception{
        for(int role=0;role<3;role++){
            final int r=role;runOnMainSync(()->a.commercial.role=r);
            commercialClick(a,"trigger");commercialClick(a,"Tarjetas");
            runOnMainSync(()->{
                check((tagged(a,"Mi tarjeta personalizada")!=null)==(r==2),"personal permission");
                check((tagged(a,"Tarjeta institucional")!=null)==(r>=1),"institutional permission");
                check((tagged(a,"Configuración comercial")!=null)==(r==2),"config permission");
                check(tagged(a,"Tarjeta Vía Traslados")!=null,"generic permitted");
                View p=tagged(a,"menu"),q=tagged(a,"submenu");int[] x=new int[2],y=new int[2];p.getLocationOnScreen(x);q.getLocationOnScreen(y);check(y[0]+q.getWidth()<=x[0],"cascades must fit without overlap");
            });
            commercialClick(a,"Tarjeta Vía Traslados");runOnMainSync(()->check(tagged(a,"VCF")==null,"no private contact in generic"));
            commercialClick(a,"Guardar");check(new File(a.getFilesDir(),"tarjeta-0.png").length()>1024,"actual local PNG export");
            commercialClick(a,"Cerrar ventana");
        }
        commercialClick(a,"trigger");commercialClick(a,"Tarjetas");commercialClick(a,"Mi tarjeta personalizada");
        runOnMainSync(()->check(tagged(a,"VCF")!=null&&tagged(a,"NFC")!=null,"personal actions"));
        commercialClick(a,"VCF");commercialClick(a,"Guardar VCF");check(new File(a.getFilesDir(),"lab-contact.vcf").length()>40,"actual VCF export");
        commercialClick(a,"Cerrar ventana");
        commercialClick(a,"trigger");commercialClick(a,"NFC");
        runOnMainSync(()->{
            View main=tagged(a,"menu"),sub=tagged(a,"submenu"),connector=tagged(a,"connector"),selected=tagged(a,"NFC");
            check(main!=null&&sub!=null&&connector!=null&&selected!=null,"illuminated connected cascade");
            check(main.getHeight()>0&&sub.getHeight()>0,"native sized menus");
            for(View item:new View[]{main,sub}){int[] pos=new int[2];item.getLocationOnScreen(pos);check(pos[0]>=0&&pos[0]+item.getWidth()<=a.getResources().getDisplayMetrics().widthPixels,"menu inside screen");}
        });
        commercialImage(a,"lab-commercial-premium.png");commercialClick(a,"Etiqueta Vía Traslados");commercialClick(a,"Simular lectura y escritura");
        runOnMainSync(()->check(find(a.getWindow().getDecorView(),"Etiqueta simulada · verificada")!=null,"NFC simulation state"));
        commercialClick(a,"Cerrar ventana");
        commercialClick(a,"trigger");commercialClick(a,"Código QR");commercialClick(a,"Mostrar QR");commercialClick(a,"Guardar");check(new File(a.getFilesDir(),"qr.png").length()>100,"verified QR exported");
        commercialClick(a,"Cerrar ventana");
        commercialClick(a,"trigger");commercialClick(a,"Configuración comercial");commercialClick(a,"Guardar configuración local");commercialClick(a,"Cerrar ventana");
        commercialClick(a,"trigger");commercialClick(a,"Actividad");runOnMainSync(()->check(a.commercial.history.size()>=6,"local activity recorded"));commercialClick(a,"Cerrar ventana");
        nav(a,1);commercialClick(a,"trigger");commercialClick(a,"Tarjetas");commercialClick(a,"Tarjeta Vía Traslados");commercialClick(a,"WhatsApp");commercialClick(a,"Simular apertura del selector");
        runOnMainSync(()->check(find(a.getWindow().getDecorView(),"Solicitudes ficticias: 0")!=null,"return to original tab"));
        nav(a,0);
    }
    @Override public void onStart(){Bundle result=new Bundle();LabActivity activity=null;try{
        float[] hsv=new float[3];
        for(int[] palette:new int[][]{ManagementExperience.INDIGO,ManagementExperience.VIOLET,ManagementExperience.ALERT,ManagementExperience.DANGER,ManagementExperience.METRIC}){
            Color.colorToHSV(palette[1],hsv);check(hsv[1]>=.58f,"vivid management palette");
        }
        Context c=getTargetContext();check("uy.viatraslados.lab".equals(c.getPackageName()),"isolated package");
        PackageInfo p=c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_PERMISSIONS|PackageManager.GET_SERVICES|PackageManager.GET_PROVIDERS);
        check(p.requestedPermissions==null||p.requestedPermissions.length==0,"lab must have no permissions");check(p.services==null||p.services.length==0,"no services");check(p.providers==null||p.providers.length==0,"no providers");
        activity=(LabActivity)startActivitySync(new Intent(c,LabActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();snapshot(activity,"lab-gestion.png");commercialTest(activity);testGlass(activity);testSoftTransitions(activity);
        nav(activity,1);click(activity,"Nueva solicitud de ejemplo");click(activity,"Aceptar solicitud ficticia");nav(activity,2);click(activity,"Finalizar traslado de ejemplo");nav(activity,3);
        final LabActivity a=activity;runOnMainSync(()->check(find(a.getWindow().getDecorView(),"Traslados de prueba finalizados: 1")!=null,"synthetic workflow"));
        nav(activity,4);nav(activity,0);snapshot(activity,"lab-gestion-return.png");
        result.putString("stream","\nLAB_OFFLINE_OK: no permissions, equal service card widths and heights, actual navigation captions, synthetic request/trip/history workflow, cascading commercial menu roles, PNG/VCF/QR exports, NFC simulation, stable glass redraw, independent palettes, animated transitions, reversible background focus and pixel-restored navigation\n");
        finish(Activity.RESULT_OK,result);
    }catch(Throwable t){result.putString("stream","\nLAB_FAILED: "+android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,result);}finally{if(activity!=null){final LabActivity a=activity;runOnMainSync(a::finish);}}}
}
