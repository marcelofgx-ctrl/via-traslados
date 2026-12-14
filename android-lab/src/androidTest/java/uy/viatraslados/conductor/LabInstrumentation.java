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
    @Override public void onStart(){Bundle result=new Bundle();LabActivity activity=null;try{
        float[] hsv=new float[3];
        for(int[] palette:new int[][]{ManagementExperience.INDIGO,ManagementExperience.VIOLET,ManagementExperience.ALERT,ManagementExperience.DANGER,ManagementExperience.METRIC}){
            Color.colorToHSV(palette[1],hsv);check(hsv[1]>=.58f,"vivid management palette");
        }
        Context c=getTargetContext();check("uy.viatraslados.lab".equals(c.getPackageName()),"isolated package");
        PackageInfo p=c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_PERMISSIONS|PackageManager.GET_SERVICES|PackageManager.GET_PROVIDERS);
        check(p.requestedPermissions==null||p.requestedPermissions.length==0,"lab must have no permissions");check(p.services==null||p.services.length==0,"no services");check(p.providers==null||p.providers.length==0,"no providers");
        activity=(LabActivity)startActivitySync(new Intent(c,LabActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();snapshot(activity,"lab-gestion.png");
        nav(activity,1);click(activity,"Nueva solicitud de ejemplo");click(activity,"Aceptar solicitud ficticia");nav(activity,2);click(activity,"Finalizar traslado de ejemplo");nav(activity,3);
        final LabActivity a=activity;runOnMainSync(()->check(find(a.getWindow().getDecorView(),"Traslados de prueba finalizados: 1")!=null,"synthetic workflow"));
        nav(activity,4);nav(activity,0);snapshot(activity,"lab-gestion-return.png");
        result.putString("stream","\nLAB_OFFLINE_OK: no permissions, equal service card widths and heights, actual navigation captions, synthetic request/trip/history workflow and return screenshot\n");
        finish(Activity.RESULT_OK,result);
    }catch(Throwable t){result.putString("stream","\nLAB_FAILED: "+android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,result);}finally{if(activity!=null){final LabActivity a=activity;runOnMainSync(a::finish);}}}
}
