package uy.viatraslados.conductor;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import org.json.JSONArray;

/** Measures actual Android views; no server, accounts or real bookings. */
public final class PremiumLayoutInstrumentation extends Instrumentation {
    private String bioPhase="";
    private boolean visualOnly,compactViewport,realSample,graphite;
    private boolean alertSignalOnly,refinedTripOnly,quoteOnly;
    @Override public void onCreate(Bundle args){super.onCreate(args);quoteOnly=args!=null&&"true".equals(args.getString("quote_v137"));refinedTripOnly=args!=null&&"true".equals(args.getString("refined_trip"));alertSignalOnly=args!=null&&"true".equals(args.getString("alert_signal"));bioPhase=args==null?"":args.getString("bio_phase","");visualOnly=args!=null&&"true".equals(args.getString("visual_only"));compactViewport=args!=null&&"true".equals(args.getString("compact_viewport"));realSample=args!=null&&"true".equals(args.getString("real_sample"));graphite=args!=null&&"true".equals(args.getString("graphite"));if(visualOnly){android.content.SharedPreferences prefs=getTargetContext().getSharedPreferences("security_dashboard_appearance",0);android.content.SharedPreferences.Editor edit=prefs.edit().clear();if(graphite)edit.putBoolean("graphite",true);edit.commit();}start();}
    @Override public void onStart(){
        if(quoteOnly){checkNativeQuote();return;}
        if(refinedTripOnly){checkRefinedTrip();return;}
        if(alertSignalOnly){checkAlertSignal();return;}
        if(!bioPhase.isEmpty()){checkBiometricLifecycle();return;}
        final Throwable[] error={null};
        try{if(!visualOnly){checkPremiumRequests();checkPremiumTrips();checkPremiumHistory();checkCommercialShare();checkCompactDashboard();checkUpdateFlow();checkVersionCenterPremium();checkAgendaPolicy();}if(!compactViewport)checkTrafficOverview();checkGeoDashboard();if(!compactViewport){checkAdminDetail();checkTripDetail();checkApprovedNewTrip();}}catch(Throwable t){error[0]=t;}
        if(error[0]==null&&!visualOnly)try{
            for(String asset:new String[]{"update_confirm.b64","update_open.b64"}){
                try(java.io.InputStream in=getTargetContext().getAssets().open(asset)){
                    java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
                    byte[] image=android.util.Base64.decode(out.toByteArray(),android.util.Base64.DEFAULT);
                    android.graphics.Bitmap bmp=android.graphics.BitmapFactory.decodeByteArray(image,0,image.length);
                    require(bmp!=null&&bmp.getWidth()==300&&bmp.getHeight()>30,"Samsung guide asset "+asset);bmp.recycle();
                }
            }
            uiStep("commercial sending",()->checkCommercialSending());
            // Keystore and synchronous preference writes are tested on the instrumentation thread.
            checkSessionVault();
            checkReservationRefreshContinuity();
            for(int width:new int[]{320,360,384,411})for(float font:new float[]{1f,1.3f}){
                uiStep("layout "+width+"/"+font,()->{for(boolean accepted:new boolean[]{false,true})check(width,font,accepted);});
                uiStep("schedule "+width+"/"+font,()->{checkSchedule(width,font,false);checkSchedule(width,font,true);});
                for(String label:new String[]{"Deslizá para ir a recoger","Deslizá para confirmar llegada","Deslizá para iniciar viaje","Deslizá para finalizar viaje"})
                    uiStep("slider "+width+"/"+font+" "+label,()->checkSlider(width,font,label));
            }
        }catch(Throwable t){error[0]=t;}
        Bundle result=new Bundle();
        if(error[0]!=null){result.putString("stream","\nLAYOUT FAILED: "+error[0]+"\n");finish(0,result);}
        else{result.putString("stream","\nPREMIUM_LAYOUT_OK: compact dashboard measurement and founder visibility checks; 16 real Android measurement cases, 16 schedule comparison cases, 32 slider gesture cases, personal agenda account/order/time checks, 2 Samsung guide crops commercial send background lifecycle, encrypted session vault and reservation refresh continuity\n");finish(-1,result);}
    }

    private void checkNativeQuote(){
        Bundle result=new Bundle();
        MainActivity activity=null;final android.app.Dialog[] dialog={null};final OperationalCenter.Reply[] pending={null};
        try{
            activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            final MainActivity a=activity;
            JSONObject item=new JSONObject().put("id","VIA-QA-QUOTE-001").put("status","requested").put("canQuote",true).put("serviceType","airport").put("origin","Cerca de CALLE DE PRUEBA 1234, Barrio de ensayo, Canelones").put("destination","Aeropuerto de prueba, Canelones").put("route",new JSONObject().put("distanceKm",2.9).put("durationMinutes",13));
            JSONObject config=new JSONObject().put("baseUyu",0).put("perKmUyu",50).put("perMinuteUyu",0).put("minTargetUyu",850).put("minFloorUyu",650).put("lowFactorBps",7500).put("highFactorBps",15500).put("returnFactorBps",5000).put("tollUyu",150).put("parkingUyu",0).put("waitPerMinuteUyu",0).put("referralUyu",500);
            JSONObject response=new JSONObject().put("canQuote",true).put("pricingVersion",137).put("extrasTraceVersion",1).put("pricing",config).put("commissionBps",0).put("guide",new JSONObject().put("minimum",650).put("suggested",850).put("maximum",1320).put("base",0).put("distance",145).put("time",0).put("minimumApplied",true));
            uiStep("open isolated quote and manually clear amount before asynchronous response",()->{
                setField(a,"staffRole","admin");setField(a,"staffUserId","qa-founder");
                dialog[0]=a.quote(item,(method,path,payload,reply)->{
                    require("GET".equals(method)&&"/api/operator/requests/VIA-QA-QUOTE-001/price-guide".equals(path),"only isolated price-guide request");
                    pending[0]=reply;
                });
                require(dialog[0]!=null&&pending[0]!=null,"native quote opened");
                android.widget.EditText amount=dialog[0].getWindow().getDecorView().findViewWithTag("quote-edit-amount");
                require(amount!=null,"manual amount present");amount.setText("920");amount.setText("");
                pending[0].call(200,response.toString(),"");
                require(amount.getText().length()==0,"late guide does not overwrite explicitly cleared amount");
                View recommended=find(dialog[0].getWindow().getDecorView(),"Oferta recomendada");
                require(recommended!=null&&((View)recommended.getParent()).performClick(),"recommended tariff selectable");
                require("850".equals(amount.getText().toString()),"recommended amount applied");
                require(find(dialog[0].getWindow().getDecorView(),"Peajes").isEnabled(),"nonzero configured toll enabled");
                require(!find(dialog[0].getWindow().getDecorView(),"Estacionamiento").isEnabled()&&!find(dialog[0].getWindow().getDecorView(),"Espera").isEnabled(),"zero extras disabled");
                android.widget.Switch returnSwitch=dialog[0].getWindow().getDecorView().findViewWithTag("quote-return-switch");
                require(returnSwitch!=null&&returnSwitch.getVisibility()==View.GONE,"return hidden without an accepted outbound");
                android.widget.CheckBox referral=dialog[0].getWindow().getDecorView().findViewWithTag("quote-referral");
                require(referral!=null&&referral.getVisibility()==View.GONE,"no derivation without actual dispatch release");
                response.put("referralCandidate",500).put("returnLinkVersion",1).put("returnCandidate",new JSONObject().put("outboundId","QA-OUT").put("outboundRevision",0).put("date","2026-12-20").put("time","10:00").put("fareUyu",500).put("outboundTotalUyu",1300));
                pending[0].call(200,response.toString(),"");
                require(referral.getVisibility()==View.VISIBLE&&referral.isEnabled(),"eligible derivation visible and enabled");
                require(!referral.isChecked(),"derivation is opt-in");
                referral.performClick(); // CompoundButton can toggle even if View.performClick reports no listener.
                require(referral.isChecked(),"independent derivation selectable");
                require("850".equals(amount.getText().toString()),"derivation does not change passenger fare");
                require(returnSwitch.getVisibility()==View.VISIBLE&&returnSwitch.performClick(),"eligible return selectable");
                require(returnSwitch.isChecked()&&"500".equals(amount.getText().toString()),"return price applied only after explicit selection");
                android.widget.TextView both=dialog[0].getWindow().getDecorView().findViewWithTag("quote-return-total");
                require(both.isShown()&&both.getText().toString().contains("1.800"),"combined amount shown without adding it to return price");
                amount.setText("700");require(!returnSwitch.isChecked()&&both.getVisibility()==View.GONE,"manual edit clears return discount");
                require(returnSwitch.performClick()&&returnSwitch.performClick()&&"700".equals(amount.getText().toString()),"deselect restores previous manual price");
                response.remove("returnCandidate");response.remove("referralCandidate");
                dialog[0].dismiss();
                dialog[0]=a.quote(item,(method,path,payload,reply)->reply.call(200,response.toString(),""));
                amount=dialog[0].getWindow().getDecorView().findViewWithTag("quote-edit-amount");
                amount.clearFocus();
            });
            waitForIdleSync();
            uiStep("measure and capture real native quote",()->{
                View root=dialog[0].getWindow().getDecorView();
                View page=root.findViewWithTag("approved-quote-page");
                android.widget.ScrollView viewport=root.findViewWithTag("approved-quote-scroll");
                require(page!=null&&viewport!=null,"dedicated native page");
                View submit=find(root,"Enviar propuesta y tomar viaje  →");
                require(submit!=null&&submit.isShown()&&submit.getWidth()>0,"fixed submit action visible");
                View amount=root.findViewWithTag("quote-edit-amount");android.graphics.Rect ar=new android.graphics.Rect();
                require(amount.getGlobalVisibleRect(ar)&&ar.height()>=amount.getHeight()-2,"editable amount fully visible even on compact viewport");
                View net=find(root,"Neto estimado");android.graphics.Rect nr=new android.graphics.Rect();require(net!=null&&net.getGlobalVisibleRect(nr)&&nr.height()>=net.getHeight()-2,"net result fully visible");
                require(find(root,"Aeropuerto")!=null&&find(root,"Regreso contratado")!=null&&find(root,"Importe al pasajero")!=null,"quote sections");
                Configuration cfg=a.getResources().getConfiguration();
                String metrics=cfg.screenWidthDp+"x"+cfg.screenHeightDp+" dp, font="+cfg.fontScale+", content="+viewport.getChildAt(0).getHeight()+", available="+viewport.getHeight();
                android.util.Log.i("ViaLayoutQA","QUOTE_GEOMETRY "+metrics);
                if(cfg.screenWidthDp>=320&&cfg.screenHeightDp>=580&&cfg.fontScale<=1.01f){
                    require(!viewport.canScrollVertically(1),"standard or compact quote without scroll: "+metrics);
                    for(String label:new String[]{"Peajes","Estacionamiento","Espera"}){View extra=find(root,label);android.graphics.Rect rect=new android.graphics.Rect();require(extra!=null&&extra.getGlobalVisibleRect(rect)&&rect.height()>=extra.getHeight()-2,"extra fully visible: "+label);}
                }
                android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(page.getWidth(),page.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);page.draw(new android.graphics.Canvas(bmp));queueImage(a,bmp,"quote-v137.png");
            });
            flushImages();
            result.putString("stream","\nQUOTE_V137_OK: native layout, selectable tariff, manual edit preservation, synthetic server only.\n");finish(-1,result);
        }catch(Throwable t){result.putString("stream","\nQUOTE_V137_FAILED: "+t+"\n");finish(0,result);}
        finally{final MainActivity cleanup=activity;if(cleanup!=null)runOnMainSync(()->{if(dialog[0]!=null)dialog[0].dismiss();cleanup.finish();});}
    }

    private void checkRefinedTrip(){
        Bundle result=new Bundle();
        MainActivity activity=null;final android.app.Dialog[] dialog={null};final int[] writes={0};
        try{
            activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            final MainActivity a=activity;
            JSONObject item=new JSONObject().put("id","VIA-QA-REFINED-001").put("status","cancelled").put("date","2030-01-20").put("time","10:00").put("origin","Cerca de CALLE DE PRUEBA 1234, Barrio de ensayo, Canelones").put("destination","Centro de negocios Torre 4 · Avenida de ejemplo 1266, Montevideo").put("name","Pasajera de prueba").put("phone","000000000").put("email","pasajera@example.invalid").put("passengers",1).put("bags",1).put("route",new JSONObject().put("distanceKm",16).put("durationMinutes",33));
            uiStep("open cancelled synthetic founder detail",()->{
                setField(a,"staffRole","admin");setField(a,"staffUserId","qa-founder");setField(a,"staffToken","synthetic-only");setField(a,"canManageRoles",true);
                dialog[0]=a.details(item,(method,path,payload,reply)->{
                    require(path.equals("/api/admin/reservation-center/VIA-QA-REFINED-001"),"isolated founder endpoint");
                    if("GET".equals(method))reply.call(200,"{\"reservation\":{\"id\":\"VIA-QA-REFINED-001\",\"status\":\"cancelled\",\"updatedAt\":\"2030-01-01 00:00:00\",\"eventRevision\":1,\"auditRevision\":1},\"allowed\":{\"softDelete\":true}}","");
                    else{require("PATCH".equals(method)&&"soft-delete".equals(payload.optString("action"))&&payload.optBoolean("testReservation"),"distinct nonphysical test action");writes[0]++;reply.call(409,"","Conflict");}
                });
            });
            uiStep("refined real Android visual and controls",()->{
                View root=dialog[0].getWindow().getDecorView();
                TextView origin=root.findViewWithTag("trip-route-address-A"),dest=root.findViewWithTag("trip-route-address-B"),label=root.findViewWithTag("trip-route-label-A");
                require(origin!=null&&dest!=null&&!origin.getTypeface().isBold()&&!dest.getTypeface().isBold(),"regular address typography");
                require(label!=null&&label.getCurrentTextColor()==0xff075b50,"high-contrast route label");
                TextView status=(TextView)find(root,"Cancelada");require(status!=null&&status.getCurrentTextColor()==0xffa12b42,"cancelled semantic red");
                require(root.findViewWithTag("trip-fare-amount")!=null&&find(root,"Sin precio")!=null,"price emphasis retained");
                View action=root.findViewWithTag("trip-logical-removal");require(action!=null,"founder permitted action");
                View yes=root.findViewWithTag("trip-hide-yes"),no=root.findViewWithTag("trip-hide-no");
                require(!yes.isShown()&&writes[0]==0,"no accidental deletion");
                View open=findDescription(root,"Confirmar baja lógica");require(open!=null&&open.performClick()&&yes.isShown(),"inline confirmation");
                require(no.performClick()&&!yes.isShown()&&writes[0]==0,"No cancels confirmation without request");
                require(open.performClick()&&yes.performClick()&&writes[0]==1&&dialog[0].isShowing(),"server conflict never hides reservation");
                require(no.performClick()&&open.performClick(),"restore inline confirmation for screenshot");
            });
            waitForIdleSync();
            uiStep("measure and capture settled inline confirmation",()->{
                View root=dialog[0].getWindow().getDecorView();
                View yes=root.findViewWithTag("trip-hide-yes"),no=root.findViewWithTag("trip-hide-no");
                View back=root.findViewWithTag("trip-back-footer");require(back!=null&&back.isShown()&&back.getWidth()>0,"fixed back action restored");
                require(yes.isShown()&&no.isShown()&&yes.getWidth()>0&&no.getWidth()>0,"confirmation controls actually laid out");
                android.widget.ScrollView viewport=root.findViewWithTag("approved-trip-scroll");
                Configuration cfg=a.getResources().getConfiguration();
                String metrics=cfg.screenWidthDp+"x"+cfg.screenHeightDp+" dp, font="+cfg.fontScale+", content="+viewport.getChildAt(0).getHeight()+", available="+viewport.getHeight();
                if(cfg.screenWidthDp>=320&&cfg.screenHeightDp>=550&&cfg.fontScale<=1.01f){require(!viewport.canScrollVertically(1),"standard and compact viewport without scroll: "+metrics);android.graphics.Rect visible=new android.graphics.Rect();require(yes.getGlobalVisibleRect(visible)&&visible.height()>=yes.getHeight()-2,"Yes fully visible");}
                android.util.Log.i("ViaLayoutQA","REFINED_TRIP_GEOMETRY "+metrics);
                View page=root.findViewWithTag("approved-trip-detail");android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(page.getWidth(),page.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);page.draw(new android.graphics.Canvas(bmp));queueImage(a,bmp,"trip-refined-cancelled.png");
            });
            flushImages();
            uiStep("ordinary admin cannot access removal",()->{
                dialog[0].dismiss();setField(a,"canManageRoles",false);
                dialog[0]=a.details(item,(method,path,payload,reply)->{throw new AssertionError("nonfounder must not request privileged endpoint");});
                require(dialog[0].getWindow().getDecorView().findViewWithTag("trip-logical-removal")==null,"nonfounder hidden");
            });
            result.putString("stream","\nREFINED_TRIP_OK: native typography, semantic status, price, inline permission and conflict checks.\n");finish(-1,result);
        }catch(Throwable t){result.putString("stream","\nREFINED_TRIP_FAILED: "+t+"\n");finish(0,result);}
        finally{final MainActivity cleanup=activity;if(cleanup!=null)runOnMainSync(()->{if(dialog[0]!=null)dialog[0].dismiss();cleanup.finish();});}
    }

    /** Fresh emulator package, synthetic local tests only. Never touches a booking or account. */
    private void checkAlertSignal(){
        Bundle result=new Bundle();final Throwable[] failed={null};
        runOnMainSync(()->{
            Context c=getTargetContext();
            try{
                android.app.NotificationManager nm=c.getSystemService(android.app.NotificationManager.class);
                AlertSignal.ensureChannel(c);
                android.app.NotificationChannel ch=nm.getNotificationChannel(AlertSignal.CHANNEL);
                require(ch!=null&&ch.getImportance()==android.app.NotificationManager.IMPORTANCE_HIGH,"operational channel importance");
                require(ch.getSound()!=null&&ch.shouldVibrate(),"fresh channel configured for sound and vibration");
                android.media.MediaPlayer test=android.media.MediaPlayer.create(c,R.raw.via_alert);
                require(test!=null&&test.getDuration()>1000,"embedded sound decodes and has duration");
                test.release();
                String key="qa-local-alert-event";
                c.getSharedPreferences("via_alert_signal_v2",0).edit().remove(key).commit();
                c.getSharedPreferences("via_alert_posted_v1",0).edit().putBoolean(key,true).commit();
                require(!AlertSignal.wasSounded(c,key),"posting is not playback evidence");
                AlertSignal.markSounded(c,key);require(AlertSignal.wasSounded(c,key),"playback evidence persisted separately");
                c.getSharedPreferences("via_alert_signal_v2",0).edit().remove(key).commit();
                c.getSharedPreferences("via_alert_posted_v1",0).edit().remove(key).commit();
                String state=AlertSignal.diagnostic(c);
                require(state.contains("Sonido:")&&state.contains("Vibración:"),"independent diagnostic");
                android.util.Log.i("ViaAlertQA",state.replace('\n',' '));
                AlertSignal.Result sound=AlertSignal.play(c,true,false);
                require(sound.sound&&!sound.vibration,"isolated audio start "+sound.summary());
                AlertSignal.stop(c);
                AlertSignal.Result vibration=AlertSignal.play(c,false,true);
                require(!vibration.sound,"vibration test never plays sound");
                android.os.Vibrator motor;
                if(android.os.Build.VERSION.SDK_INT>=31){
                    android.os.VibratorManager vm=c.getSystemService(android.os.VibratorManager.class);
                    motor=vm==null?null:vm.getDefaultVibrator();
                }else motor=c.getSystemService(android.os.Vibrator.class);
                if(motor!=null&&motor.hasVibrator())require(vibration.vibration,"vibration command "+vibration.summary());
                else require(vibration.vibrationDetail.contains("motor no disponible"),"report missing emulator vibrator");
                AlertSignal.stop(c);
                AlertSignal.Result both=AlertSignal.play(c,true,true);
                require(both.sound,"combined audio start "+both.summary());
                if(motor!=null&&motor.hasVibrator())require(both.vibration,"combined motor command");
                AlertSignal.stop(c);
                android.util.Log.i("ViaAlertQA","ALERT_SIGNAL_OK audio started, vibrator "+(motor!=null&&motor.hasVibrator()?"command sent":"not exposed by emulator")+", posted vs sounded independent");
            }catch(Throwable t){failed[0]=t;}finally{AlertSignal.stop(c);}
        });
        if(failed[0]!=null){result.putString("stream","\nALERT_SIGNAL_FAILED: "+failed[0]+"\n");finish(0,result);}
        else{result.putString("stream","\nALERT_SIGNAL_OK: packaged audio start, separate outputs, combined output, channel and independent delivery tracking. Physical audibility not measured.\n");finish(-1,result);}
    }

    interface UiCheck{void run()throws Throwable;}
    private void uiStep(String name,UiCheck check)throws Throwable{
        final Throwable[] failure={null};
        android.util.Log.i("ViaLayoutQA","START "+name);
        runOnMainSync(()->{try{check.run();}catch(Throwable t){failure[0]=t;}});
        if(failure[0]!=null)throw failure[0];
        waitForIdleSync();
        android.util.Log.i("ViaLayoutQA","PASS "+name);
    }
    private final java.util.ArrayList<android.graphics.Bitmap> pendingImages=new java.util.ArrayList<>();
    private final java.util.ArrayList<java.io.File> pendingFiles=new java.util.ArrayList<>();
    private void queueImage(MainActivity activity,android.graphics.Bitmap image,String name){
        pendingImages.add(image);pendingFiles.add(new java.io.File(activity.getFilesDir(),name));
    }
    private void flushImages()throws Exception{
        try{for(int i=0;i<pendingImages.size();i++)try(java.io.OutputStream out=new java.io.FileOutputStream(pendingFiles.get(i))){
            require(pendingImages.get(i).compress(android.graphics.Bitmap.CompressFormat.PNG,100,out),"PNG compression");
        }}finally{for(android.graphics.Bitmap image:pendingImages)image.recycle();pendingImages.clear();pendingFiles.clear();}
    }

    private void checkAdminDetail() throws Throwable {
        MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        final android.app.Dialog[] dialog={null};
        Configuration original=new Configuration(a.getResources().getConfiguration());
        JSONObject r=new JSONObject().put("id","QA-ADMIN-DETAIL").put("status","completed").put("name","Pasajero de prueba").put("driverName","Conductor de prueba").put("date","2026-12-29").put("time","10:00").put("origin","Shangrilá, Canelones").put("destination","Aeropuerto de Carrasco").put("priceUyu",850);
        JSONObject allowed=new JSONObject().put("statuses",new org.json.JSONArray()).put("archive",true);
        org.json.JSONArray events=new org.json.JSONArray();for(String st:new String[]{"completed","in_progress","arrived","en_route","confirmed","accepted","quoted","requested"})events.put(new JSONObject().put("newStatus",st).put("createdAt","2026-12-03 10:27:00"));
        try{
            for(boolean night:new boolean[]{false,true}){
                uiStep("admin detail "+night,()->{
                    Configuration theme=new Configuration(original);
                    theme.uiMode=(theme.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|(night?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
                    a.getResources().updateConfiguration(theme,a.getResources().getDisplayMetrics());
                    java.lang.reflect.Constructor<OperationalCenter> constructor=OperationalCenter.class.getDeclaredConstructor(android.app.Activity.class,boolean.class);
                    constructor.setAccessible(true);
                    OperationalCenter ui=constructor.newInstance(a,night);
                    String response=new JSONObject().put("reservation",r).put("allowed",allowed).put("events",events).put("audit",new org.json.JSONArray()).toString();
                    dialog[0]=ui.record(r,(method,path,payload,reply)->{
                        require("GET".equals(method)&&"/api/admin/reservation-center/QA-ADMIN-DETAIL".equals(path),"actual detail route");
                        reply.call(200,response,"");
                    },()->true,()->{});
                    require(dialog[0]!=null&&dialog[0].isShowing(),"detail visible");
                });
                uiStep("admin detail viewport "+night,()->{
                    View root=dialog[0].getWindow().getDecorView();
                    require(find(root,"Detalle administrativo")!=null,"detail title visible");
                    if(visualOnly)require(countTagged(root,"compact-trip-event")>=5,"available history space used");
                    require(find(root,"Finalización anterior al horario previsto")!=null,"early diagnostic visible");
                    require(find(root,"3 dic · 07:27")!=null||find(root,"Finalizado")!=null,"recorded completion shown");
                    android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(root.getWidth(),root.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                    root.draw(new android.graphics.Canvas(bmp));queueImage(a,bmp,night?"admin-detail-dark-synthetic.png":"admin-detail-light-synthetic.png");
                    View back=findDescription(root,"Volver");
                    require(back!=null&&back.performClick()&&!dialog[0].isShowing(),"detail back returns");
                });
            }
            flushImages();
        }finally{uiStep("close admin detail QA",()->{if(dialog[0]!=null)dialog[0].dismiss();a.getResources().updateConfiguration(original,a.getResources().getDisplayMetrics());a.finish();});}
    }

    private int countTagged(View node,String tag){
        int total=tag.equals(node.getTag())?1:0;
        if(node instanceof ViewGroup){
            ViewGroup group=(ViewGroup)node;
            for(int i=0;i<group.getChildCount();i++)total+=countTagged(group.getChildAt(i),tag);
        }
        return total;
    }

    private void checkTripDetail() throws Throwable{
        MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        android.app.Dialog[] detail={null};
        int[] reads={0};
        JSONObject trip=new JSONObject().put("id","VIA-QA-TRIP").put("status","completed")
            .put("date","2026-12-03").put("time","10:00").put("origin","Shangrilá")
            .put("destination","Aeropuerto de Carrasco").put("name","Pasajera de prueba")
            .put("assignedDriverId","qa-driver").put("assignedDriverName","Conductor de prueba").put("price",850);
        try{
            uiStep("open real trip detail",()->{
                java.lang.reflect.Field account=MainActivity.class.getDeclaredField("staffUserId");
                java.lang.reflect.Field token=MainActivity.class.getDeclaredField("staffToken");
                account.setAccessible(true);token.setAccessible(true);
                account.set(activity,"qa-driver");token.set(activity,"synthetic-only");
                detail[0]=activity.details(trip,(method,path,payload,reply)->{
                    if("/api/operator/requests/VIA-QA-TRIP/quote-breakdown".equals(path)){
                        require("GET".equals(method)&&payload==null,"read-only assigned commercial detail endpoint");
                        reply.call(200,"{\"breakdown\":{\"extraTotalUyu\":150,\"outboundUyu\":700,\"tollUyu\":150,\"tollCount\":1},\"returnTrip\":null}","");
                        return;
                    }
                    require("GET".equals(method)&&"/api/staff/reservation-timeline/VIA-QA-TRIP".equals(path),"assigned driver timeline endpoint");
                    reads[0]++;
                    reply.call(200,"{\"events\":[{\"status\":\"completed\",\"createdAt\":\"2026-12-03 13:27:00\"}],\"changes\":[]}", "");
                });
            });
            uiStep("capture real trip detail and open timeline",()->{
                View root=detail[0].getWindow().getDecorView();
                require(find(root,"Detalle del traslado")!=null,"real detail title");
                require(find(root,"Aeropuerto de Carrasco")!=null,"destination visible in detail");
                require(find(root,"DESGLOSE COMERCIAL")!=null&&find(root,"Peajes (1): $ 150")!=null,"persisted extra shown in native detail");
                android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(root.getWidth(),root.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                root.draw(new android.graphics.Canvas(image));queueImage(activity,image,"trip-detail-synthetic.png");
                View timeline=findDescription(root,"Abrir historial del traslado");
                require(timeline!=null&&timeline.performClick()&&reads[0]==1,"driver opens assigned history");
            });
            sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
            uiStep("return from trip detail",()->{
                View back=findDescription(detail[0].getWindow().getDecorView(),"Volver al panel");
                require(detail[0].isShowing()&&back!=null&&back.performClick()&&!detail[0].isShowing(),"return to panel");
            });
            flushImages();
        }finally{uiStep("close trip detail QA",()->{if(detail[0]!=null)detail[0].dismiss();activity.finish();});}
    }

    private void checkApprovedNewTrip() throws Throwable{
        MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        android.app.Dialog[] detail={null};
        JSONObject trip=new JSONObject().put("id","VIA-QA-NEW-001").put("status","requested")
            .put("date","2030-12-20").put("time","18:00").put("origin","Cerca de CALLE DE PRUEBA 1234, Barrio de ensayo, Canelones")
            .put("destination","Aeropuerto de ejemplo, Localidad de ensayo, Canelones").put("name","Pasajera de prueba")
            .put("phone","000000000").put("email","pasajera@example.invalid").put("passengers",1).put("bags",1)
            .put("canQuote",true).put("canRelease",true).put("route",new JSONObject().put("distanceKm",2.9).put("durationMinutes",13));
        try{
            uiStep("open real new trip detail",()->{
                setField(activity,"staffRole","admin");
                detail[0]=activity.details(trip,(method,path,payload,reply)->{throw new AssertionError("No live calls from synthetic unassigned trip");});
            });
            uiStep("approved detail fits and contains working controls",()->{
                View root=detail[0].getWindow().getDecorView();View page=root.findViewWithTag("approved-trip-detail");
                require(page!=null,"approved route selected");
                android.widget.ImageView car=root.findViewWithTag("approved-trip-vehicle");require(car!=null&&car.getDrawable()!=null,"actual approved SUV crop decoded");
                android.widget.ScrollView scroll=root.findViewWithTag("approved-trip-scroll");require(scroll!=null,"accessible overflow fallback");
                if(visualOnly)require(!scroll.canScrollVertically(1),"new trip complete without scrolling: viewport="+scroll.getHeight()+", content="+scroll.getChildAt(0).getHeight());
                require(find(root,"Nueva")!=null&&find(root,"Sin precio")!=null&&find(root,"Sin asignar")!=null,"correct new trip state");
                View call=find(root,"Llamar"),quote=find(root,"Cotizar y tomar viaje   →"),manage=findDescription(root,"Mostrar opciones administrativas del traslado");
                require(call!=null&&call.isEnabled()&&quote!=null&&quote.isEnabled()&&manage!=null,"original actions preserved");
                android.graphics.Rect visible=new android.graphics.Rect();
                if(visualOnly)require(manage.getGlobalVisibleRect(visible)&&visible.height()>=manage.getHeight()-2,"manage action entirely visible");
                android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(page.getWidth(),page.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                page.draw(new android.graphics.Canvas(bmp));int pixel=bmp.getPixel(1,1);require(android.graphics.Color.red(pixel)>235&&android.graphics.Color.green(pixel)>235&&android.graphics.Color.blue(pixel)>235,"light palette regardless of Android theme");
                queueImage(activity,bmp,"trip-detail-new-synthetic.png");
                require(manage.performClick()&&find(root,"Asignar conductor manualmente   ›")!=null&&find(root,"Cancelar solicitud")!=null,"management expansion retains actions");
            });
            flushImages();
        }finally{uiStep("close new trip QA",()->{if(detail[0]!=null)detail[0].dismiss();activity.finish();});}
    }

    private void checkTrafficOverview() throws Throwable {
        MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        final TrafficOverview[] center={null};final android.app.Dialog[] main={null};
        final String data=new JSONObject().put("commercial",new JSONObject().put("visits",5).put("pageviews",17)).put("ip",new JSONObject().put("unique",39).put("recurrentIps",6)).put("technical",new JSONObject().put("web",new JSONObject().put("requests",181).put("errors",0)).put("api",new JSONObject().put("requests",5222).put("errors",0))).put("countries",new JSONObject().put("items",new org.json.JSONArray().put(new JSONObject().put("country","UY").put("visits",3)).put(new JSONObject().put("country","US").put("visits",2)))).put("updatedAt","2026-12-06T22:47:04Z").toString();
        try{
            uiStep("traffic overview show",()->{
                center[0]=new TrafficOverview(a,(path,reply)->reply.done(200,data,""),()->true,p->{},p->{},p->{});
                center[0].show();
                java.lang.reflect.Field f=TrafficOverview.class.getDeclaredField("dialog");f.setAccessible(true);main[0]=(android.app.Dialog)f.get(center[0]);
            });
            uiStep("traffic overview fits viewport",()->{
                java.lang.reflect.Field f=TrafficOverview.class.getDeclaredField("root");f.setAccessible(true);ViewGroup root=(ViewGroup)f.get(center[0]);
                require(root.getHeight()>0&&root.getWidth()>0,"traffic overview measured");android.widget.ScrollView viewport=root.findViewWithTag("traffic-dashboard-scroll");require(viewport!=null,"shared traffic scroll fallback");if(visualOnly)require(!viewport.canScrollVertically(1),"traffic overview fits normal viewport; root="+root.getHeight()+", viewport="+viewport.getHeight()+", content="+viewport.getChildAt(0).getHeight());
                for(int i=0;i<root.getChildCount();i++){View v=root.getChildAt(i);require(v.getBottom()<=root.getHeight()-root.getPaddingBottom(),"traffic overview child fits "+i);}
                android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(root.getWidth(),root.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);root.draw(new android.graphics.Canvas(bmp));if(visualOnly){int pixel=bmp.getPixel(1,1);int red=android.graphics.Color.red(pixel),green=android.graphics.Color.green(pixel),blue=android.graphics.Color.blue(pixel);require(graphite?(Math.max(red,Math.max(green,blue))<45&&Math.abs(red-blue)<12):(Math.min(red,Math.min(green,blue))>235),"approved dashboard palette, graphite="+graphite+", RGB="+red+","+green+","+blue);android.util.Log.i("ViaLayoutQA","APPROVED_PALETTE "+graphite+" "+red+","+green+","+blue);}queueImage(a,bmp,"traffic-overview-synthetic.png");
            });
            flushImages();
        }finally{uiStep("close traffic overview QA",()->{if(main[0]!=null)main[0].dismiss();a.finish();});}
    }

    private void checkGeoDashboard() throws Throwable {
        MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        final GeoSecurityCenter[] center={null};final android.app.Dialog[] main={null},sheet={null};
        final org.json.JSONArray items=new org.json.JSONArray();
        String[] cc=realSample?new String[]{"NL","BE","UY","US","RU","BR","SG"}:new String[]{"UY","AR","BR","RU","SG"};int[] counts=realSample?new int[]{62,36,32,14,4,3,2}:new int[]{132,24,11,6,3};
        for(int i=0;i<cc.length;i++)items.put(new JSONObject().put("country",cc[i]).put("requests",counts[i]).put("lastSeen",1796583600L).put("errors404",(realSample?i==1:i==4)?15:0).put("errors429","RU".equals(cc[i])?10:0));
        items.put(new JSONObject().put("country","XX").put("requests",7));
        final String sample=new JSONObject().put("items",items).put("controls",new JSONObject().put("state","available").put("revision","qa").put("blocked",realSample?new org.json.JSONArray().put("NL").put("RU").put("CN").put("AR"):new org.json.JSONArray().put("RU").put("CN")).put("challenged",realSample?new org.json.JSONArray():new org.json.JSONArray().put("SG"))).toString();
        uiStep("geographic real Android view",()->{
            java.lang.reflect.Constructor<GeoSecurityCenter> c=GeoSecurityCenter.class.getDeclaredConstructor(android.app.Activity.class,String.class,GeoSecurityCenter.Api.class,GeoSecurityCenter.Guard.class);c.setAccessible(true);
            center[0]=c.newInstance(a,"24h",(GeoSecurityCenter.Api)(method,path,payload,reply)->{require("GET".equals(method)&&"/api/admin/traffic/geo?period=24h".equals(path),"actual geography route");reply.done(200,sample,"");},(GeoSecurityCenter.Guard)()->true);
            java.lang.reflect.Method show=GeoSecurityCenter.class.getDeclaredMethod("show");show.setAccessible(true);show.invoke(center[0]);
            java.lang.reflect.Field f=GeoSecurityCenter.class.getDeclaredField("dialog");f.setAccessible(true);main[0]=(android.app.Dialog)f.get(center[0]);
        });
        try{
            uiStep("capture geographic dashboard",()->{
                java.lang.reflect.Field f=GeoSecurityCenter.class.getDeclaredField("root");f.setAccessible(true);View root=(View)f.get(center[0]);
                require(root.getWidth()>0&&root.getHeight()>0,"geographic view measured");
                java.lang.reflect.Field mf=GeoSecurityCenter.class.getDeclaredField("metrics");mf.setAccessible(true);ViewGroup metrics=(ViewGroup)mf.get(center[0]);
                String[] expected=realSample?new String[]{"7","5","0","2"}:new String[]{"5","3","1","1"};int ix=0;
                for(int rr=0;rr<metrics.getChildCount();rr++){ViewGroup pair=(ViewGroup)metrics.getChildAt(rr);for(int ccx=0;ccx<pair.getChildCount();ccx++){ViewGroup tile=(ViewGroup)pair.getChildAt(ccx);ViewGroup words=(ViewGroup)tile.getChildAt(1);require(expected[ix].equals(((TextView)words.getChildAt(0)).getText().toString()),"observed-country counts "+ix);ix++;}}
                require(ix==4,"four geographic indicators");
                java.lang.reflect.Field nf=GeoSecurityCenter.class.getDeclaredField("note");nf.setAccessible(true);String note=((TextView)nf.get(center[0])).getText().toString();require(note.contains((realSample?"2":"1")+" con política sin actividad")&&note.contains("7 accesos sin país identificado"),"configured-only and unknown traffic disclosed");
                for(int rowIndex=0;rowIndex<5;rowIndex++){require(root.findViewWithTag("geo-policy-"+cc[rowIndex])!=null,"observed country visible: "+cc[rowIndex]);require(root.findViewWithTag("geo-flat-flag-"+cc[rowIndex])!=null,"uniform flag asset: "+cc[rowIndex]);}
                android.widget.ScrollView viewport=root.findViewWithTag("geo-dashboard-scroll");
                if(visualOnly){
                    Configuration device=a.getResources().getConfiguration();
                    String measurement=device.screenWidthDp+"x"+device.screenHeightDp+"dp, font="+device.fontScale+
                        ", dashboard="+root.getHeight()+", viewport="+viewport.getHeight()+", content="+viewport.getChildAt(0).getHeight();
                    require(compactViewport?device.screenHeightDp<620:device.screenWidthDp>=375&&device.screenHeightDp>=760,"expected emulated viewport: "+measurement);
                    require(viewport.canScrollVertically(1)==compactViewport,"scroll reserved for compact viewport: "+measurement);
                    if(!compactViewport){
                        java.lang.reflect.Field rf=GeoSecurityCenter.class.getDeclaredField("footer");rf.setAccessible(true);
                        View footer=(View)rf.get(center[0]);int[] fxy=new int[2],nxy=new int[2];footer.getLocationOnScreen(fxy);((View)nf.get(center[0])).getLocationOnScreen(nxy);
                        require(fxy[1]-nxy[1]-((View)nf.get(center[0])).getHeight()<=Math.round(8*a.getResources().getDisplayMetrics().density),"footer immediately after activity note");
                        int left=-1;
                        for(int ri=0;ri<5;ri++){View chip=root.findViewWithTag("geo-policy-"+cc[ri]);int[] xy=new int[2];chip.getLocationOnScreen(xy);if(left<0)left=xy[0];require(Math.abs(xy[0]-left)<=2,"consistent policy chip column");}
                    }
                }
                ViewGroup vg=(ViewGroup)root;View last=vg.getChildAt(vg.getChildCount()-1);require(last.getBottom()<=root.getHeight(),"geographic dashboard fits viewport");
                android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(root.getWidth(),root.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);root.draw(new android.graphics.Canvas(bmp));if(visualOnly){int pixel=bmp.getPixel(1,1);int red=android.graphics.Color.red(pixel),green=android.graphics.Color.green(pixel),blue=android.graphics.Color.blue(pixel);require(graphite?(Math.max(red,Math.max(green,blue))<45&&Math.abs(red-blue)<12):(Math.min(red,Math.min(green,blue))>235),"approved dashboard palette, graphite="+graphite+", RGB="+red+","+green+","+blue);android.util.Log.i("ViaLayoutQA","APPROVED_PALETTE "+graphite+" "+red+","+green+","+blue);}queueImage(a,bmp,"geo-dashboard-synthetic.png");
                require(find(root,"Rusia: respuestas 429 · revisar")==null,"no recommendation to review an already blocked country");
                View russia=root.findViewWithTag("geo-policy-RU");
                require(russia!=null&&russia.performClick(),"country policy navigation from the visible Russia row");
                java.lang.reflect.Field sf=GeoSecurityCenter.class.getDeclaredField("policySheet");sf.setAccessible(true);sheet[0]=(android.app.Dialog)sf.get(center[0]);require(sheet[0]!=null&&sheet[0].isShowing(),"policy sheet visible");
            });
            uiStep("capture geographic policy sheet",()->{
                View v=sheet[0].getWindow().getDecorView();require(v.getWidth()>0&&v.getHeight()>0,"sheet measured");
                require(find(v,"Rusia")!=null,"policy title uses selected country");
                android.widget.RadioButton blocked=v.findViewWithTag("geo-option-block");
                android.widget.RadioButton allowed=v.findViewWithTag("geo-option-allow");
                require(blocked!=null&&blocked.isChecked()&&allowed!=null&&!allowed.isChecked(),"sheet reflects the active blocked policy");
                android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(v.getWidth(),v.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);v.draw(new android.graphics.Canvas(bmp));queueImage(a,bmp,"geo-policy-synthetic.png");
            });
            if(visualOnly&&!compactViewport){
                android.graphics.Bitmap composition=getUiAutomation().takeScreenshot();
                require(composition!=null,"dashboard and overlay screenshot");
                queueImage(a,composition,"geo-policy-overlay-synthetic.png");
            }
            flushImages();
        }finally{uiStep("close geographic QA",()->{if(sheet[0]!=null)sheet[0].dismiss();if(main[0]!=null)main[0].dismiss();a.finish();});}
    }

    private void checkAgendaPolicy() throws Exception {
        org.json.JSONArray source=new org.json.JSONArray();
        String actor="driver-qa";
        long now=TripReminderPolicy.departure("2026-12-09","12:00");
        String[] ids={"later","earlier","active","overdue","closed","foreign","unassigned","unknown"};
        String[] dates={"2026-12-10","2026-12-09","2026-12-09","2026-12-08","2026-12-09","2026-12-09","2026-12-09","bad"};
        String[] times={"14:00","18:00","12:00","12:00","10:00","10:00","10:00","12:00"};
        String[] states={"confirmed","accepted","in_progress","confirmed","completed","confirmed","confirmed","confirmed"};
        for(int i=0;i<ids.length;i++)source.put(new JSONObject().put("id",ids[i]).put("date",dates[i]).put("time",times[i]).put("status",states[i]).put("assignedDriverId",i==5?"other":i==6?"":actor));
        java.util.List<JSONObject> rows=DriverAgenda.rows(source,actor,now);
        require(rows.size()==5,"agenda excludes other driver, unassigned and completed");
        String[] order={"active","overdue","earlier","later","unknown"};
        for(int i=0;i<order.length;i++)require(order[i].equals(rows.get(i).getString("id")),"agenda order "+i);
        require(DriverAgenda.rows(source,"",now).isEmpty(),"agenda account scope");
        require(ReservationClock.review(rows.get(1),now),"overdue confirmed must require review");
        require(!ReservationClock.review(rows.get(0),now),"in-progress trip must remain active");
        require(ReservationClock.offerActive(rows.get(2),now),"future accepted remains eligible");
        require(!ReservationClock.offerActive(rows.get(4),now),"invalid schedule never actionable");
        JSONObject past= new JSONObject().put("status","accepted").put("date","2026-12-09").put("time","12:00");
        require(!ReservationClock.offerActive(past,now),"acceptance expires at scheduled minute");
        require("Vencida · Sin confirmar".equals(ReservationClock.reviewLabel(past,now)),"accepted expiry reason");
        require(!ReservationClock.review(new JSONObject().put("status","completed").put("date","2026-12-08").put("time","12:00"),now),"completed history remains closed");
        require("09/12 · 17:30".equals(DriverAgenda.suggested(rows.get(2),30)),"agenda local suggested time");
        require("—".equals(DriverAgenda.suggested(rows.get(4),30)),"agenda invalid date");
        require("08/12 · 23:45".equals(DriverAgenda.suggested(new JSONObject().put("date","2026-12-09").put("time","00:15"),30)),"agenda previous day");
    }

    private void checkUpdateFlow() throws Throwable {
        require(!BuildConfig.VIA_PRODUCTION&&!BuildConfig.VIA_ONLINE_QA,"offline update test only");
        MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        final Throwable[] failure={null};
        final AppUpdateFlow[] holder={null};
        final java.util.ArrayList<AppUpdateFlow.Reply> requests=new java.util.ArrayList<>();
        final int target=BuildConfig.VERSION_CODE+1;
        final String[] responseHolder={null};
        runOnMainSync(()->{try{
            final java.util.ArrayList<JSONObject> reports=new java.util.ArrayList<>();
            final boolean[] busy={false};
            AppUpdateFlow flow=holder[0]=new AppUpdateFlow(a,(method,path,payload,reply)->{
                if("GET".equals(method))requests.add(reply);
                else{reports.add(payload);reply.call(200,"{}","");}
            },()->busy[0]);
            int installed=BuildConfig.VERSION_CODE;
            JSONObject release=new JSONObject().put("code",target).put("version","0.1.2.0").put("sha256",new String(new char[64]).replace('\0','a'))
                .put("url","https://via-traslados-apk-v120.marcelof-gx.workers.dev/via-traslados-conductor-v120.apk").put("mode","recommended").put("notes","Synthetic QA");
            String response=new JSONObject().put("release",release).toString();responseHolder[0]=response;
            require(AppUpdateFlow.validRelease(release,installed),"higher release");
            require(!AppUpdateFlow.validRelease(release,target),"equal installed code");
            require(!AppUpdateFlow.validRelease(release,target+1),"lower release");
            require(!AppUpdateFlow.validRelease(null,installed),"no active release");
            require(!AppUpdateFlow.validRelease(new JSONObject(release.toString()).put("sha256","bad"),installed),"bad digest");
            require(!AppUpdateFlow.validRelease(new JSONObject(release.toString()).put("url","https://evil.invalid/a.apk"),installed),"bad host");
            TextView pill=new TextView(a);flow.bindIndicator(pill);
            require(pill.getVisibility()==View.GONE,"no pill without authorization");
            require(AppUpdateFlow.palette(0xffe9fbf3,0xfffff5de,0f)==0xffe9fbf3,"green pulse start");
            require(AppUpdateFlow.palette(0xffe9fbf3,0xfffff5de,1f)==0xfffff5de,"amber pulse peak");
            require(AppUpdateFlow.palette(0xffe9fbf3,0xfffff5de,.5f)!=0xffe9fbf3&&AppUpdateFlow.palette(0xffe9fbf3,0xfffff5de,.5f)!=0xfffff5de,"interpolated color");
            require(AppUpdateFlow.headerFits(393,1f)&&!AppUpdateFlow.headerFits(320,1f)&&!AppUpdateFlow.headerFits(393,1.3f),"responsive header placement");
            require(AppUpdateFlow.pulseDue(true,target,target,5000,5001),"pulse on opening");
            require(!AppUpdateFlow.pulseDue(false,target,target,5000,304999),"no early five-minute pulse");
            require(AppUpdateFlow.pulseDue(false,target,target,5000,305000),"five-minute foreground pulse");
            require(AppUpdateFlow.pulseDue(false,target,target+1,5000,5001),"new promoted version pulses");
            flow.resume();require(requests.isEmpty(),"unauthenticated UI must not check");
            flow.account("synthetic-A");require(requests.size()==1,"first authenticated check");
            flow.check(true);require(requests.size()==1,"manual request coalesces");
            flow.account("synthetic-B");require(requests.size()==2,"account switch must restart check");
            int before=reports.size();
            requests.get(0).call(200,response,"");
            require(reports.size()==before,"old account callback must be ignored");
            busy[0]=true;requests.get(1).call(200,response,"");
            require(getField(flow,"dialog")==null,"no update screen during trip");
            require(pill.getVisibility()==View.VISIBLE&&pill.getText().toString().contains("1.2.0"),"authorized release visible during trip without interruption");
            busy[0]=false;require(pill.performClick(),"update pill action");require(requests.size()==3,"manual check after trip");
            requests.get(2).call(200,response,"");
            android.app.Dialog offer=(android.app.Dialog)getField(flow,"dialog");
            require(offer!=null&&offer.isShowing(),"authorized release shows offer");
            require(offer.getWindow().getDecorView().findViewWithTag("premium-update-dialog")!=null,"premium update offer card");
            require(find(offer.getWindow().getDecorView(),"Actualizar ahora")!=null,"primary update action");
            require(find(offer.getWindow().getDecorView(),"Más tarde").performClick(),"snooze button click");
            PremiumUpdateDialog.Steps steps=new PremiumUpdateDialog.Steps(a);steps.p.show();
            steps.set(1,37,"Descargando la APK…");require(steps.bar.getProgress()==37&&!steps.bar.isIndeterminate(),"real byte percentage");
            require("✓ Completado".contentEquals(steps.states[0].getText())&&"En progreso".contentEquals(steps.states[1].getText()),"preparation complete and download active");
            steps.set(2,-1,"Comprobando firma e integridad…");require(steps.bar.isIndeterminate()&&"✓ Completado".contentEquals(steps.states[1].getText()),"verification is indeterminate, never fake percentages");
            steps.p.dialog.dismiss();
            PremiumUpdateDialog guide=new PremiumUpdateDialog(a,"Instalar actualización","Si Android muestra «Abrir con», elegí:","layers");
            guide.example(guide.body,"update_chooser.webp.b64","Instalador de paquetes",165);
            require(guide.body.getChildAt(0) instanceof android.widget.ImageView,"real chooser image must decode");
            guide.buttons("Cancelar",null,"Continuar",null);guide.show();
            require(find(guide.dialog.getWindow().getDecorView(),"Continuar")!=null,"guide primary action");
            guide.dialog.dismiss();android.util.Log.i("ViaUpdateQA","PREMIUM_UPDATE_DIALOGS_OK");
        }catch(Throwable t){failure[0]=t;}});
        // AlertDialog posts its button callback to the main Looper. Drain it before checking preferences.
        waitForIdleSync();
        runOnMainSync(()->{AppUpdateFlow flow=holder[0];try{
            if(failure[0]!=null)return;
            android.content.SharedPreferences prefs=a.getSharedPreferences("via_updates_v38",0);
            String keyA=AppUpdateFlow.preferenceKey("synthetic-A","remind",target),keyB=AppUpdateFlow.preferenceKey("synthetic-B","remind",target);
            require(!keyA.equals(keyB)&&prefs.getLong(keyA,0)==0&&prefs.getLong(keyB,0)>System.currentTimeMillis(),"snooze is scoped to user");
            flow.account("");flow.check(true);require(requests.size()==3,"logout prevents checks");
            flow.account("synthetic-C");require(requests.size()==4,"login recovers");
            requests.get(3).call(200,"{\"release\":null}","");
            require(getField(flow,"active")==null,"suspended release cleared");
            TextView headerPill=new TextView(a);flow.bindIndicator(headerPill,true);
            flow.refreshRelease();require(requests.size()==5,"manual refresh checks immediately");
            flow.refreshRelease();require(requests.size()==6,"promotion invalidates older check");
            requests.get(4).call(200,responseHolder[0],"");require(headerPill.getVisibility()==View.GONE,"stale response ignored");
            requests.get(5).call(200,responseHolder[0],"");require(headerPill.getVisibility()==View.VISIBLE&&headerPill.getText().toString().contains("¡Actualizá!\n"),"header CTA fits two lines");
            flow.pause();require((Float)getField(flow,"pulseFraction")==0f,"pause restores green");
            flow.resume();require(requests.size()==7,"resume refreshes authorization");
            requests.get(6).call(200,"{\"release\":null}","");require(headerPill.getVisibility()==View.GONE,"hide after distribution suspended");
            require(UpdateCheckJob.openIntent(new android.content.Intent().setAction(UpdateCheckJob.OPEN)),"update intent recognized");
            require(!UpdateCheckJob.openIntent(new android.content.Intent()),"other intents rejected");
            UpdateCheckJob.ensureChannel(a);
            android.app.NotificationManager nm=a.getSystemService(android.app.NotificationManager.class);
            require(nm.getNotificationChannel(UpdateCheckJob.CHANNEL)!=null,"independent Android notification channel");
            UpdateCheckJob.schedule(a);
            android.app.job.JobScheduler js=a.getSystemService(android.app.job.JobScheduler.class);
            require(js.getPendingJob(UpdateCheckJob.JOB)==null,"QA never schedules production polling");
            android.util.Log.i("ViaUpdateQA","UPDATE_FLOW_ISOLATED_OK");
        }catch(Throwable t){failure[0]=t;}finally{if(flow!=null)flow.close();a.finish();}});
        if(failure[0]!=null)throw failure[0];
    }

    /** Native emulator sensor + actual Android Keystore. All credentials are synthetic and local. */
    private void checkBiometricLifecycle(){
        Bundle result=new Bundle();MainActivity activity=null;
        try {
            require(!BuildConfig.VIA_PRODUCTION&&!BuildConfig.VIA_ONLINE_QA,"isolated offline QA only");
            android.content.Intent launch=new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            activity=(MainActivity)startActivitySync(launch);
            final MainActivity a=activity;
            final String account="synthetic-biometric-account",token=new String(new char[64]).replace('\0','b');
            final boolean[] ready={false};
            for(int i=0;i<100;i++){
                runOnMainSync(()->ready[0]=a.hasWindowFocus());
                if(ready[0])break;Thread.sleep(200);
            }
            require(ready[0],"QA activity failed to obtain window focus");
            require(BiometricVault.supported(a),"emulator strong fingerprint must be enrolled");
            if("probe".equals(bioPhase)){result.putString("stream","\nBIO_PROBE_OK\n");}
            else if("logout".equals(bioPhase)){
                require(BiometricVault.hasSavedFor(a,account),"binding missing before ordinary logout");
                final Throwable[] failure={null};
                runOnMainSync(()->{try{
                    setField(a,"staffUserId",account);setField(a,"staffToken","synthetic-offline-access");setField(a,"staffRefreshToken",token);
                    LinearLayout body=new LinearLayout(a);
                    java.lang.reflect.Method settings=MainActivity.class.getDeclaredMethod("settings",LinearLayout.class);settings.setAccessible(true);settings.invoke(a,body);
                    TextView leave=find(body,"Cerrar sesión");require(leave!=null,"ordinary logout button missing");require(leave.performClick(),"ordinary logout button did not run");
                    require(BiometricVault.hasSavedFor(a,account),"ordinary logout erased saved biometric binding");
                    require(getField(a,"staffToken")==null,"ordinary logout left active access");
                    View tile=findDescription(a.getWindow().getDecorView(),"Ingresar con huella · Acceso rápido y seguro");
                    require(tile!=null,"actual login fingerprint tile missing");require(tile.performClick(),"fingerprint tile did not run");
                    require(Boolean.TRUE.equals(getField(a,"biometricLoginPending")),"fingerprint tile did not request native authentication");
                }catch(Throwable e){failure[0]=e;}});
                if(failure[0]!=null)throw failure[0];
                android.util.Log.i("ViaBioQA","BIO_PROMPT_REQUESTED "+bioPhase);
                final boolean[] pending={true};
                for(int i=0;i<120;i++){
                    runOnMainSync(()->{try{pending[0]=Boolean.TRUE.equals(getField(a,"biometricLoginPending"));}catch(Exception e){failure[0]=e;}});
                    if(failure[0]!=null)throw failure[0];
                    if(!pending[0])break;Thread.sleep(250);
                }
                require(!pending[0],"native login cancellation did not return");
                require(BiometricVault.hasSavedFor(a,account),"cancel after ordinary logout erased binding");
                require(getField(a,"staffToken")==null,"cancel unexpectedly authenticated");
                result.putString("stream","\nBIO_LOGOUT_OK\n");
            }
            else if("forget".equals(bioPhase)){
                runOnMainSync(()->BiometricVault.clear(a));
                require(!BiometricVault.hasSaved(a),"explicit forget did not clear stored binding");
                result.putString("stream","\nBIO_FORGET_OK\n");
            }else{
                final java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);
                final boolean[] ok={false};final String[] detail={""};
                if("enroll".equals(bioPhase)){
                    runOnMainSync(()->{
                        BiometricVault.clear(a);
                        BiometricVault.save(a,account,token,()->true,(saved,msg)->{
                            ok[0]=saved&&BiometricVault.hasSavedFor(a,account);
                            detail[0]=msg;done.countDown();
                        });
                    });
                }else{
                    require(BiometricVault.hasSavedFor(a,account),"binding missing after process restart");
                    require(!BiometricVault.hasSavedFor(a,"different-account"),"other account must not match");
                    runOnMainSync(()->BiometricVault.unlock(a,(opened,error)->{
                        ok[0]="cancel".equals(bioPhase)?opened==null&&BiometricVault.hasSavedFor(a,account):token.equals(opened);
                        detail[0]=error==null?"":error;done.countDown();
                    }));
                }
                android.util.Log.i("ViaBioQA","BIO_PROMPT_REQUESTED "+bioPhase);
                require(done.await(65,java.util.concurrent.TimeUnit.SECONDS),"native biometric callback timeout "+bioPhase);
                require(ok[0],"native biometric phase failed "+bioPhase+": "+detail[0]);
                require(!a.getSharedPreferences("via_staff_biometric",Context.MODE_PRIVATE).getAll().toString().contains(token),"plaintext token persisted");
                result.putString("stream","\nBIO_"+bioPhase.toUpperCase(java.util.Locale.ROOT)+"_OK\n");
            }
            if(activity!=null){final MainActivity close=activity;runOnMainSync(close::finish);}
            finish(-1,result);
        }catch(Throwable e){result.putString("stream","\nBIO_LIFECYCLE_FAILED: "+e.getMessage()+"\n");if(activity!=null){final MainActivity close=activity;runOnMainSync(close::finish);}finish(0,result);}
    }
    private static Object getField(Object activity,String name)throws Exception{
        java.lang.reflect.Field field=activity.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(activity);
    }
    private View findDescription(View view,String description){
        if(description.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++){View found=findDescription(g.getChildAt(i),description);if(found!=null)return found;}}
        return null;
    }
    private static void setField(MainActivity activity,String name,Object value)throws Exception{
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);field.set(activity,value);
    }
    private void checkVersionCenterPremium()throws Throwable{
        MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        final Throwable[] failure={null};final android.app.Dialog[] opened={null};
        runOnMainSync(()->{try{
            JSONObject active=new JSONObject().put("code",4166).put("version","0.1.3.9").put("builtAt",1796870000).put("notes","Actualización por canal privado.");
            JSONObject candidate=new JSONObject().put("code",4168).put("version","0.1.4.0").put("notes","Centro de versiones premium.");
            JSONObject old=new JSONObject().put("code",4160).put("version","0.1.3.6").put("notes","Histórica");
            JSONObject recovery=new JSONObject().put("code",4167).put("version","0.1.3.8-rollback").put("notes","Recuperación privada");
            JSONObject offered=new JSONObject().put("code",4166).put("version","0.1.3.9");
            org.json.JSONArray devices=new org.json.JSONArray().put(new JSONObject().put("name","Cuenta QA A").put("role","admin").put("code",4162).put("version","0.1.3.7").put("offered",offered)).put(new JSONObject().put("name","Cuenta QA B").put("role","admin").put("code",4166).put("version","0.1.3.9").put("offered",offered));
            JSONObject data=new JSONObject().put("active",active).put("releases",new org.json.JSONArray().put(active)).put("candidates",new org.json.JSONArray().put(old).put(candidate).put(recovery)).put("devices",devices);
            java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("showVersionCenter",JSONObject.class,boolean.class);method.setAccessible(true);
            opened[0]=(android.app.Dialog)method.invoke(a,data,true);View root=opened[0].getWindow().getDecorView();
            require(find(root,"VERSIÓN INSTALADA")!=null&&find(root,"V1.4.0")!=null,"version center current and candidate");
            require(find(root,"V1.3.6")==null,"obsolete candidate must not appear as new");
            require(find(root,"↻  Actualizar catálogo")!=null,"fixed catalog refresh action");
            require(find(root,"Versiones de los conductores")!=null&&find(root,"Recuperación y rollback")!=null&&find(root,"Historial de versiones")!=null,"all three subpages accessible");
            View page=root.findViewWithTag("version-page-Centro de versiones");require(page!=null,"full screen version page");
            android.graphics.drawable.Drawable background=page.getBackground();
            android.graphics.Bitmap probe=android.graphics.Bitmap.createBitmap(200,300,android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas=new android.graphics.Canvas(probe);android.graphics.Rect oldBounds=new android.graphics.Rect(background.getBounds());background.setBounds(0,0,200,300);
            for(int i=0;i<4;i++){probe.eraseColor(android.graphics.Color.TRANSPARENT);background.draw(canvas);
                for(int x:new int[]{1,100,198})for(int y:new int[]{1,150,298})require(android.graphics.Color.alpha(probe.getPixel(x,y))==255,"opaque page on repeated redraw "+i);}
            background.setBounds(oldBounds);probe.recycle();
            java.util.ArrayList<?> windows=(java.util.ArrayList<?>)getField(a,"versionWindows");require(windows.size()==1,"one center window");
            for(String title:new String[]{"Versiones de los conductores","Recuperación y rollback","Historial de versiones"}){
                View link=find(root,title);while(link!=null&&!link.isClickable()&&link.getParent() instanceof View)link=(View)link.getParent();
                require(link!=null&&link.performClick(),"open "+title);
                require(windows.size()==2,"single child window "+title);
                android.app.Dialog child=(android.app.Dialog)windows.get(1);require(child.isShowing(),"child visible");
                child.dismiss();windows.remove(child);
            }
            View link=find(root,"Historial de versiones");while(link!=null&&!link.isClickable()&&link.getParent() instanceof View)link=(View)link.getParent();require(link!=null&&link.performClick(),"reopen child");
            android.app.Dialog child=(android.app.Dialog)windows.get(1);
            java.lang.reflect.Method stop=MainActivity.class.getDeclaredMethod("closeVersionWindows");stop.setAccessible(true);stop.invoke(a);
            require(windows.isEmpty()&&!opened[0].isShowing()&&!child.isShowing(),"background cleanup clears every layer");
            opened[0]=null;
            opened[0]=(android.app.Dialog)method.invoke(a,data,false);root=opened[0].getWindow().getDecorView();
            require(find(root,"Suspender avisos")==null&&find(root,"V1.4.0")==null,"non-founder cannot distribute");
            android.util.Log.i("ViaLayoutQA","VERSION_CENTER_PREMIUM_OK; VERSION_WINDOW_REDRAW_AND_CLEANUP_OK");
        }catch(Throwable t){failure[0]=t;}finally{if(opened[0]!=null)opened[0].dismiss();a.finish();}});
        if(failure[0]!=null)throw failure[0];
    }

    private void checkPremiumRequests()throws Throwable{
        final MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            uiStep("request presentation dates and real observed events",()->{
                long now=java.time.Instant.parse("2026-12-11T10:05:00Z").getEpochSecond();
                JSONObject a=new JSONObject().put("id","QA-A").put("status","requested").put("date","2026-12-12").put("time","10:00").put("created_at","2026-12-11 10:03:00").put("updated_at","2026-12-11T10:03:00Z");
                JSONObject b=new JSONObject(a.toString()).put("id","QA-B").put("date","2026-12-15").put("created_at",now-3600);
                require(RequestPresentation.receipt(a).contains("07:03"),"UTC receipt converted to Uruguay");require("Hace 2 min".equals(RequestPresentation.age(a,now)),"real receipt age");
                require(RequestPresentation.urgency(a,now)==0&&RequestPresentation.urgency(b,now)==2,"age thresholds");require(RequestPresentation.epoch(null)==-1&&RequestPresentation.received(new JSONObject())==-1,"unknown receipt stays unknown");
                require("2026-12-11".equals(RequestPresentation.day(a,true))&&"2026-12-12".equals(RequestPresentation.day(a,false)),"distinct date grouping");
                require("Mañana".equals(RequestPresentation.relativeDay("2026-12-12",now)),"relative day Uruguay");
                java.util.List<JSONObject> list=java.util.Arrays.asList(b,a);require(RequestPresentation.sorted(list,false,false).get(0)==a,"trip ascending");require(RequestPresentation.sorted(list,true,false).get(0)==b,"receipt ascending");require(RequestPresentation.sorted(list,true,true).get(0)==a,"receipt descending");
                RequestPresentation.Fold fold=new RequestPresentation.Fold();fold.everything(false);require(!fold.open("x",true),"collapse all");fold.set("x",true);require(fold.open("x",false),"independent expansion");fold.everything(true);require(fold.open("y",false),"expand all");
                RequestPresentation.Feed feed=new RequestPresentation.Feed();feed.account("qa");org.json.JSONArray rows=new org.json.JSONArray().put(a).put(b);feed.update(rows,now);require(feed.unread()==2,"two real observed notices");feed.update(rows,now+20);require(feed.unread()==2,"no repeated notices");feed.markAll();require(feed.unread()==0,"mark all");
                JSONObject cancelled=new JSONObject(a.toString()).put("status","cancelled").put("updated_at",now+20);feed.update(new org.json.JSONArray().put(cancelled),now+20);require(feed.unread()==1&&feed.rows().size()==3,"explicit cancellation only, no disappearance event");feed.account("other");require(feed.unread()==0&&feed.rows().isEmpty(),"account isolated");
            });
            uiStep("native month day and independent card folds",()->{
                setField(activity,"staffRole","admin");setField(activity,"staffToken","synthetic-layout-only");setField(activity,"staffUserId","qa-requests");setField(activity,"tab","solicitudes");setField(activity,"subtab","nuevas");
                JSONObject one=new JSONObject().put("id","VIA-QA-REQ-1").put("status","requested").put("canQuote",true).put("date","2026-12-12").put("time","10:00").put("created_at","2026-12-11T10:03:00Z").put("origin","Calle de ensayo, Canelones").put("destination","Aeropuerto de ensayo").put("passengers",1).put("bags",2).put("route",new JSONObject().put("distanceKm",2.9).put("durationMinutes",13));
                JSONObject two=new JSONObject(one.toString()).put("id","VIA-QA-REQ-2").put("time","15:30").put("destination","Punta del Este");
                JSONObject three=new JSONObject(one.toString()).put("id","VIA-QA-REQ-3").put("date","2026-12-15").put("canQuote",false);
                setField(activity,"bookings",new org.json.JSONArray().put(one).put(two).put(three));
                LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
                java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("premiumRequests",LinearLayout.class);method.setAccessible(true);method.invoke(activity,body);
                require(find(body,"Diciembre 2026")!=null&&find(body,RequestPresentation.dayLabel("2026-12-12"))!=null&&find(body,RequestPresentation.dayLabel("2026-12-15"))!=null,"calendar groups");
                require(find(body,"VIA-QA-REQ-1")!=null&&find(body,"VIA-QA-REQ-2")!=null&&find(body,"VIA-QA-REQ-3")==null,"first day only");
                View collapse=findDescription(body,"Contraer todo");require(collapse!=null&&collapse.performClick()&&find(body,RequestPresentation.dayLabel("2026-12-12"))==null,"collapse month");
                View expand=findDescription(body,"Expandir todo");require(expand!=null&&expand.performClick()&&find(body,"VIA-QA-REQ-3")!=null,"expand all");
                require(find(body,"Sugerir precio  →")!=null,"authorized quote action");
                LinearLayout results=(LinearLayout)getField(activity,"premiumRequestResults");require(results!=null,"live results");
                java.lang.reflect.Method refresh=MainActivity.class.getDeclaredMethod("showBookings",LinearLayout.class,String.class);refresh.setAccessible(true);refresh.invoke(activity,results,"solicitudes");require(find(body,"VIA-QA-REQ-3")!=null,"fold survives refresh");
                require(findDescription(body,"Opciones de VIA-QA-REQ-1")!=null,"contextual menu");
                View foldCard=findDescription(body,"Contraer solicitud VIA-QA-REQ-1");require(foldCard!=null&&foldCard.performClick()&&findDescription(body,"Expandir solicitud VIA-QA-REQ-1")!=null,"individual card collapse");
                require(findDescription(body,"Expandir solicitud VIA-QA-REQ-1").performClick(),"individual card expand");
                require(findDescription(body,"Opciones de VIA-QA-REQ-1").performClick(),"open actual contextual menu");
                android.app.Dialog opts=(android.app.Dialog)getField(activity,"requestOptionsDialog");require(opts!=null&&opts.isShowing()&&find(opts.getWindow().getDecorView(),"Sugerir precio")!=null,"authorized contextual action");opts.dismiss();
                require(findDescription(body,"Opciones de VIA-QA-REQ-3").performClick(),"open restricted request menu");
                opts=(android.app.Dialog)getField(activity,"requestOptionsDialog");require(find(opts.getWindow().getDecorView(),"Sugerir precio")==null,"no quote without permission");opts.dismiss();

                for(int width:new int[]{320,360,384,411}){
                    float den=activity.getResources().getDisplayMetrics().density;int px=Math.round((width-24)*den);body.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));body.layout(0,0,px,body.getMeasuredHeight());
                    require(find(body,"Solicitudes").getWidth()>0,"title width");
                    require(find(body,"Nuevas (3)").getWidth()>0,"segmented count");
                    if(width==384){android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(px,body.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas c=new android.graphics.Canvas(bmp);c.drawColor(0xfff0faf8);body.draw(c);queueImage(activity,bmp,"requests-v145-native.png");}
                }
                android.util.Log.i("ViaLayoutQA","REQUESTS_V145_NATIVE_OK");
            });
            flushImages();
        }finally{runOnMainSync(()->{try{setField(activity,"staffToken",null);setField(activity,"staffUserId","");}catch(Exception ignored){}activity.finish();});}
    }
    private void checkPremiumTrips()throws Throwable{
        final MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            uiStep("premium trip agenda scope, native cards and search",()->{
                long now=System.currentTimeMillis()/1000;
                String today=java.time.Instant.ofEpochSecond(now).atZone(RequestPresentation.UY).toLocalDate().toString();
                String tomorrow=java.time.LocalDate.parse(today).plusDays(1).toString();
                String later=java.time.LocalDate.parse(today).plusDays(3).toString();
                JSONObject a=new JSONObject().put("id","VIA-QA-TRIP-A").put("status","confirmed").put("assignedDriverId","qa-trips").put("date",tomorrow).put("time","10:00").put("origin","Shangrilá").put("destination","Aeropuerto de ensayo").put("passengers",1).put("bags",1).put("route",new JSONObject().put("distanceKm",2.9).put("durationMinutes",13));
                JSONObject b=new JSONObject(a.toString()).put("id","VIA-QA-TRIP-B").put("date",later).put("status","accepted").put("destination","Montevideo");
                JSONObject c=new JSONObject(a.toString()).put("id","VIA-QA-TRIP-C").put("assignedDriverId","other");
                JSONObject d=new JSONObject(a.toString()).put("id","VIA-QA-TRIP-D").put("assignedDriverId",JSONObject.NULL);
                JSONObject e=new JSONObject(a.toString()).put("id","VIA-QA-TRIP-E").put("status","completed");
                JSONArray data=new JSONArray().put(a).put(b).put(c).put(d).put(e);
                require(TripAgendaPresentation.scope(data,"qa-trips",false,false,now).size()==2,"driver cannot view fleet");
                require(TripAgendaPresentation.scope(data,"qa-trips",true,false,now).size()==4,"admin fleet excludes closed trips");
                require(TripAgendaPresentation.matches(a,"scheduled","tomorrow","shangrila",false,now),"accent-insensitive search and Uruguay tomorrow");
                require(!TripAgendaPresentation.matches(a,"running","all","",false,now),"state filter");
                require(TripAgendaPresentation.matches(d,"all","all","",true,now)&&!TripAgendaPresentation.matches(a,"all","all","",true,now),"unassigned filter");
                setField(activity,"staffRole","admin");setField(activity,"staffToken","synthetic-layout-only");setField(activity,"staffUserId","qa-trips");setField(activity,"tab","viajes");setField(activity,"personalAgenda",true);setField(activity,"bookings",data);
                LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
                java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("premiumTrips",LinearLayout.class);render.setAccessible(true);render.invoke(activity,body);
                require(find(body,"Mi agenda")!=null&&find(body,"Todos los viajes")!=null,"agenda tabs");
                require(find(body,"VIA-QA-TRIP-A")!=null&&find(body,"VIA-QA-TRIP-C")==null&&find(body,"VIA-QA-TRIP-E")==null,"native visible scope");
                require(findDescription(body,"Abrir ruta")!=null&&findDescription(body,"Gestionar")!=null,"native actions");
                RequestPresentation.Fold fold=(RequestPresentation.Fold)getField(activity,"tripFold");fold.everything(true);
                java.lang.reflect.Method refresh=MainActivity.class.getDeclaredMethod("renderTripAgenda");refresh.setAccessible(true);refresh.invoke(activity);
                require(find(body,"VIA-QA-TRIP-B")!=null,"expand groups persists in refresh");
                for(int width:new int[]{320,360,384,411}){float den=activity.getResources().getDisplayMetrics().density;int px=Math.round((width-24)*den);body.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));body.layout(0,0,px,body.getMeasuredHeight());require(find(body,"Mi agenda").getWidth()>0,"agenda visible");if(width==384){android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(px,body.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas canvas=new android.graphics.Canvas(bmp);canvas.drawColor(0xfff0faf8);body.draw(canvas);queueImage(activity,bmp,"trips-v146-native.png");}}
                setField(activity,"tripSearch","montevideo");refresh.invoke(activity);require(find(body,"VIA-QA-TRIP-B")!=null&&find(body,"VIA-QA-TRIP-A")==null,"search updates results in place");
                android.util.Log.i("ViaLayoutQA","TRIPS_V146_NATIVE_OK");
            });
            flushImages();
        }finally{runOnMainSync(()->{try{setField(activity,"staffToken",null);setField(activity,"staffUserId","");}catch(Exception ignored){}activity.finish();});}
    }

    private void checkPremiumHistory()throws Throwable{
        final MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            uiStep("premium history real states, truthful figures and adaptive layout",()->{
                JSONObject a=new JSONObject().put("id","VIA-QA-HISTORY-A").put("status","completed").put("date","2026-12-29").put("time","10:00").put("origin","Shangrilá, Canelones").put("destination","Aeropuerto de ensayo, Ciudad de la Costa").put("passengers",1).put("bags",1).put("price",850).put("completedAt","2026-12-03T10:27:00Z").put("route",new JSONObject().put("distanceKm",2.9).put("durationMinutes",13));
                JSONObject b=new JSONObject(a.toString()).put("id","VIA-QA-HISTORY-B").put("status","cancelled").put("date","2026-11-20").put("completedAt",JSONObject.NULL).put("price",JSONObject.NULL);
                JSONObject c=new JSONObject(a.toString()).put("id","VIA-QA-HISTORY-C").put("status","confirmed");
                JSONArray data=new JSONArray().put(b).put(c).put(a);
                require(HistoryPresentation.rows(data,"all").size()==2&&HistoryPresentation.rows(data,"all").get(0)==a,"closed scope and order");
                require(HistoryPresentation.rows(data,"cancelled").get(0)==b&&HistoryPresentation.rows(data,"completed").get(0)==a,"history status filters");
                require(HistoryPresentation.early(a,HistoryPresentation.closure(a))&&HistoryPresentation.date(HistoryPresentation.closure(a)).contains("07:27"),"real UTC closure converted to Uruguay; never schedule plus estimate");
                require(HistoryPresentation.closure(b)==null&&HistoryPresentation.fare(b).equals("Sin importe"),"missing closure and fare remain missing");
                require(HistoryPresentation.fromEvents(b,new JSONArray().put(new JSONObject().put("newStatus","cancelled").put("createdAt","2026-11-19 17:40:00"))).equals(java.time.Instant.parse("2026-11-19T17:40:00Z")),"cancelled event read");
                setField(activity,"staffRole","admin");setField(activity,"staffToken","synthetic-layout-only");setField(activity,"staffUserId","qa-history");setField(activity,"tab","historial");setField(activity,"bookings",data);
                LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
                java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("premiumHistory",LinearLayout.class);render.setAccessible(true);render.invoke(activity,body);
                require(find(body,"VIA-QA-HISTORY-A")!=null&&find(body,"VIA-QA-HISTORY-B")!=null&&find(body,"VIA-QA-HISTORY-C")==null,"native history scope");
                require(find(body,"Importe acordado")!=null&&find(body,"Método de pago")!=null&&find(body,"Sin registro")!=null&&find(body,"Importe cobrado")==null,"do not claim collection");
                require(findDescription(body,"Ver detalle")!=null&&findDescription(body,"Ver resumen  →")!=null,"native history actions");
                String month=HistoryPresentation.monthTitle("2026-12");View fold=findDescription(body,month+", 1, contraer");require(fold!=null&&fold.performClick(),"native month collapse");
                require(find(body,"VIA-QA-HISTORY-A")==null&&find(body,"VIA-QA-HISTORY-B")!=null,"collapse only selected month");
                View open=findDescription(body,month+", 1, expandir");require(open!=null&&open.performClick(),"native month expand");require(find(body,"VIA-QA-HISTORY-A")!=null,"expanded history");
                for(int width:new int[]{320,360,384,411}){float den=activity.getResources().getDisplayMetrics().density;int px=Math.round((width-24)*den);body.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));body.layout(0,0,px,body.getMeasuredHeight());require(find(body,"Importe acordado").getWidth()>0&&findDescription(body,"Ver resumen  →").getWidth()>0,"history labels and actions fit");if(width==384){android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(px,body.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas canvas=new android.graphics.Canvas(bmp);canvas.drawColor(0xfff0faf8);body.draw(canvas);queueImage(activity,bmp,"historial-v148-native.png");}}
                body.removeAllViews();setField(activity,"historyFilter","cancelled");render.invoke(activity,body);require(find(body,"VIA-QA-HISTORY-A")==null&&find(body,"VIA-QA-HISTORY-B")!=null,"cancelled native filter");
                android.util.Log.i("ViaLayoutQA","HISTORY_V148_NATIVE_OK");
            });
            flushImages();
        }finally{runOnMainSync(()->{try{setField(activity,"staffToken",null);setField(activity,"staffUserId","");}catch(Exception ignored){}activity.finish();});}
    }
    private void checkCommercialShare()throws Throwable{
        final MainActivity a=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            uiStep("official QR and commercial exports without sharing externally",()->{
                CommercialShareFlow flow=new CommercialShareFlow(a,"Álvaro Ensayo","+59899000000",()->true);
                android.graphics.Bitmap qr=flow.officialQr(),card=flow.card(qr,false),personal=flow.card(qr,true),photo=flow.photo(qr);
                require(qr.getWidth()==396&&qr.getHeight()==396,"original pinned institutional QR");
                require(card.getWidth()==1200&&card.getHeight()==690&&personal.getWidth()==1200&&photo.getWidth()==360&&photo.getHeight()==360,"export proportions and standalone corporate avatar");
                android.graphics.Bitmap expectedQr=android.graphics.Bitmap.createBitmap(307,307,android.graphics.Bitmap.Config.ARGB_8888);CommercialShareFlow.qr(new android.graphics.Canvas(expectedQr),qr,0,0,307);
                for(android.graphics.Bitmap export:new android.graphics.Bitmap[]{card,personal})require(android.graphics.Bitmap.createBitmap(export,832,309,307,307).sameAs(expectedQr),"official QR unchanged in each premium card");
                CommercialShareFlow other=new CommercialShareFlow(a,"Otro Conductor","+59891111111",()->true);
                android.graphics.Bitmap otherCard=other.card(qr,false),otherPersonal=other.card(qr,true);
                require(!card.sameAs(otherCard)&&!personal.sameAs(otherPersonal),"both cards display account-specific identity");
                // Compare actual ARGB pixels, not bitmap object metadata. Enforce
                // equality across ALL invariant artwork, and report first differing pixel.
                int[] left=new int[1200*690],right=new int[1200*690];
                card.getPixels(left,0,1200,0,0,1200,690);
                otherCard.getPixels(right,0,1200,0,0,1200,690);
                int nameChanged=0,phoneChanged=0;
                for(int y=0;y<690;y++)for(int x=0;x<1200;x++){
                    if(left[y*1200+x]==right[y*1200+x])continue;
                    require(x>=54&&x<766&&y>=304&&y<422,"unexpected institutional pixel difference at "+x+","+y);
                    if(y<372)nameChanged++;else phoneChanged++;
                }
                require(nameChanged>100&&phoneChanged>100,"both name and telephone render visibly; exact identity-only differences");
                // Role-specific commercial center: generic artwork is independent of identity.
                String[] team={"+59899123456","+59896123456"};
                android.graphics.Bitmap generic=CommercialCards.make(flow,qr,CommercialCards.GENERIC,null);
                android.graphics.Bitmap genericOther=CommercialCards.make(other,qr,CommercialCards.GENERIC,null);
                android.graphics.Bitmap teamCard=CommercialCards.make(flow,qr,CommercialCards.TEAM,team);
                android.graphics.Bitmap teamOther=CommercialCards.make(other,qr,CommercialCards.TEAM,team);
                require(android.graphics.Bitmap.createBitmap(generic,40,300,755,295).sameAs(android.graphics.Bitmap.createBitmap(genericOther,40,300,755,295))&&android.graphics.Bitmap.createBitmap(teamCard,40,300,755,295).sameAs(android.graphics.Bitmap.createBitmap(teamOther,40,300,755,295)),"generic and team identity regions do not reveal account identity");
                require(!generic.sameAs(teamCard),"team contacts are absent from generic card");
                require(!CommercialCards.make(flow,qr,CommercialCards.PERSONAL,null).sameAs(CommercialCards.make(other,qr,CommercialCards.PERSONAL,null)),"personal card displays configured identity");
                boolean rejected=false;try{CommercialCards.make(flow,qr,CommercialCards.TEAM,new String[]{"+59899123456","099****"});}catch(java.io.IOException expected){rejected=true;}
                require(rejected,"never render unverified or masked team number");
                for(int role=0;role<3;role++){
                    final boolean admin=role>0,owner=role==2;
                    CommercialCenter center=new CommercialCenter(a,flow,()->admin,()->owner,()->team);
                    require(center.allowed(CommercialCards.GENERIC)&&center.allowed(CommercialCards.TEAM)==admin&&center.allowed(CommercialCards.PERSONAL)==owner,"role action gate "+role);
                    android.app.Dialog commercial=center.open();
                    View menu=commercial.getWindow().getDecorView();
                    require(findDescription(menu,"Tarjetas")!=null&&findDescription(menu,"NFC")!=null,"common commercial tools");
                    require((findDescription(menu,"Configuración comercial")!=null)==owner,"contact configuration invisible to other roles");
                    require(findDescription(menu,"Mi tarjeta personalizada")==null,"no private labels outside card cascade");
                    center.menu("Tarjetas");
                    require((findDescription(menu,"Mi tarjeta personalizada")!=null)==owner,"personal option rendered only for authorized owner");
                    require((findDescription(menu,"Tarjeta institucional")!=null)==admin,"team option rendered only for administrators");
                    require(findDescription(menu,"Tarjeta Vía Traslados")!=null,"generic card visible");
                    center.menu("NFC");
                    require(findDescription(menu,"Etiqueta Vía Traslados")!=null&&findDescription(menu,"Cómo funciona")!=null,"real NFC actions");
                    require(findDescription(menu,"Mi tarjeta personalizada")==null,"previous submenu removed");
                    center.menu("Código QR");
                    require(findDescription(menu,"Mostrar QR")!=null&&findDescription(menu,"Compartir QR")!=null,"QR cascade"); 
                    commercial.dismiss();
                }
                android.nfc.NdefMessage publicNfc=CommercialNfc.publicMessage(),personalNfc=CommercialNfc.personalMessage(flow);
                require(publicNfc.getRecords().length==1&&CommercialShareFlow.WEB.equals(publicNfc.getRecords()[0].toUri().toString()),"public NFC carries only official web URL");
                require(personalNfc.getRecords().length==2&&"https://wa.me/59899000000".equals(personalNfc.getRecords()[0].toUri().toString()),"personal NFC points to configured contact");
                String nfcVcf=new String(personalNfc.getRecords()[1].getPayload(),java.nio.charset.StandardCharsets.UTF_8);
                require(nfcVcf.contains("FN:Álvaro Ensayo")&&nfcVcf.contains("TEL;TYPE=CELL:+59899000000"),"personal NFC optional basic vCard");
                queueImage(a,generic,"commercial-generic-v1422.png");queueImage(a,teamCard,"commercial-team-v1422.png");
                android.util.Log.i("ViaLayoutQA","COMMERCIAL_ROLE_NFC_PAYLOAD_OK");

                byte[] jpg=CommercialShareFlow.optimizedPhoto(photo);
                CommercialShareFlow localNumber=new CommercialShareFlow(a,"Álvaro Ensayo","099 000 000",()->true);
                require(localNumber.phone.equals("+59899000000"),"one normalized number for the card and vCard");
                require(java.util.Arrays.equals(flow.fullVcfBytes(photo),localNumber.fullVcfBytes(photo)),"all full contact paths use the same normalized number");
                String v=CommercialShareFlow.vcf("Álvaro Ensayo","+59899000000",jpg),unfolded=v.replace("\r\n ","");
                require(unfolded.contains("FN:Álvaro Ensayo\r\n")&&unfolded.contains("TEL;TYPE=CELL:+59899000000\r\n")&&unfolded.contains("N:Ensayo;Álvaro;;;\r\n")&&unfolded.contains("URL:https://viatraslados.com\r\n")&&unfolded.contains("ORG:Vía Traslados\r\n"),"contact name phone website and organization");
                String encoded=unfolded.split("PHOTO;ENCODING=b;TYPE=JPEG:",2)[1].split("\r\n",2)[0];
                require(java.util.Arrays.equals(jpg,android.util.Base64.decode(encoded,android.util.Base64.DEFAULT)),"embedded standalone corporate JPEG bytes");
                for(String line:v.split("\r\n"))require(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=75,"vCard UTF-8 line folding");
                require(!CommercialShareFlow.validContact("Álvaro","099000000")&&!CommercialShareFlow.validContact("", "+59899000000"),"reject missing or noncanonical contact");
                java.io.File file=flow.write("qa-contact.vcf",v.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(a,a.getPackageName()+".profilephotos",file);
                require("content".equals(uri.getScheme())&&file.isFile(),"private cache attachment URI");
                require(CommercialShareFlow.recipient("099 123 456").equals("+59899123456"),"normalize domestic number");
                require(CommercialShareFlow.recipient("0059899123456").equals("+59899123456")&&CommercialShareFlow.recipient("+34 612 345 678").equals("+34612345678"),"normalize international number");
                require(CommercialShareFlow.recipient("099").isEmpty()&&CommercialShareFlow.recipient("099123456<script>").isEmpty(),"reject invalid recipient");
                android.net.Uri chat=CommercialShareFlow.chatUri("099123456","Hola, Álvaro & Vía");
                require("wa.me".equals(chat.getHost())&&"/59899123456".equals(chat.getPath())&&"Hola, Álvaro & Vía".equals(chat.getQueryParameter("text")),"official encoded chat link");
                android.content.Intent doc=flow.attachment(file,"application/octet-stream",null);
                require(android.content.Intent.ACTION_SEND.equals(doc.getAction())&&"application/octet-stream".equals(doc.getType())&&doc.getClipData()!=null&&(doc.getFlags()&android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0,"full vCard document handoff");
                require(uri.equals(doc.getParcelableExtra(android.content.Intent.EXTRA_STREAM))&&uri.equals(doc.getClipData().getItemAt(0).getUri()),"matching attachment and granted URI");
                try(java.io.InputStream in=a.getContentResolver().openInputStream(uri)){require(in!=null&&in.read()=='B',"read exported VCF using granted provider");}
                String simple=CommercialShareFlow.compactVcf("Álvaro Ensayo","+59899000000");
                require(simple.equals("BEGIN:VCARD\r\nVERSION:3.0\r\nN:Ensayo;Álvaro;;;\r\nFN:Álvaro Ensayo\r\nTEL;TYPE=CELL:+59899000000\r\nEND:VCARD\r\n"),"minimal structured native contact, no photo or extras");
                android.content.Intent basic=flow.contactAttachment();require("text/x-vcard".equals(basic.getType()),"known working minimal fallback MIME");
                try(java.io.InputStream in=a.getContentResolver().openInputStream(basic.getParcelableExtra(android.content.Intent.EXTRA_STREAM));java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){byte[] bytes=new byte[1024];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);require(simple.equals(new String(out.toByteArray(),java.nio.charset.StandardCharsets.UTF_8)),"known working minimal fallback unchanged");}
                java.io.File jpgFile=flow.write("qa-card.jpg",CommercialShareFlow.image(card,android.graphics.Bitmap.CompressFormat.JPEG));
                android.content.Intent media=flow.attachment(jpgFile,"image/jpeg","Mensaje QA");
                require("image/jpeg".equals(media.getType())&&"Mensaje QA".equals(media.getStringExtra(android.content.Intent.EXTRA_TEXT))&&media.getClipData()!=null,"image handoff through native chooser");
                android.net.Uri imageUri=media.getClipData().getItemAt(0).getUri();
                try(java.io.InputStream in=a.getContentResolver().openInputStream(imageUri)){android.graphics.Bitmap read=android.graphics.BitmapFactory.decodeStream(in);require(read!=null&&read.getWidth()==1200&&read.getHeight()==690,"JPEG readable through content provider");}
                require(jpgFile.delete(),"remove synthetic image");
                for(android.graphics.Bitmap bitmap:new android.graphics.Bitmap[]{card,personal}){
                    android.content.Intent png=flow.cardAttachment(bitmap,"Mensaje breve QA");
                    require(android.content.Intent.ACTION_SEND.equals(png.getAction())&&"image/png".equals(png.getType()),"actual card action uses PNG");
                    require("Mensaje breve QA".equals(png.getStringExtra(android.content.Intent.EXTRA_TEXT)),"brief caption attached");
                    android.net.Uri stream=png.getParcelableExtra(android.content.Intent.EXTRA_STREAM);
                    require(stream!=null&&"content".equals(stream.getScheme())&&stream.equals(png.getClipData().getItemAt(0).getUri())&&(png.getFlags()&android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0,"private readable PNG attachment");
                    try(java.io.InputStream in=a.getContentResolver().openInputStream(stream)){android.graphics.Bitmap decoded=android.graphics.BitmapFactory.decodeStream(in);require(decoded!=null&&decoded.getWidth()==1200&&decoded.getHeight()==690&&decoded.sameAs(bitmap),"lossless full-size PNG");}
                    try(java.io.InputStream in=a.getContentResolver().openInputStream(stream)){require(in.read()==137&&in.read()==80&&in.read()==78&&in.read()==71,"PNG signature");}
                }
                try(java.util.zip.ZipInputStream z=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(CommercialShareFlow.vcfArchive(v.getBytes(java.nio.charset.StandardCharsets.UTF_8))))){
                    require("Via_Traslados.vcf".equals(z.getNextEntry().getName()),"ZIP fallback contains vCard");
                    java.io.ByteArrayOutputStream extracted=new java.io.ByteArrayOutputStream();byte[] buf=new byte[2048];int count;while((count=z.read(buf))!=-1)extracted.write(buf,0,count);
                    require(java.util.Arrays.equals(extracted.toByteArray(),v.getBytes(java.nio.charset.StandardCharsets.UTF_8)),"ZIP preserves full vCard bytes");
                }
                require(file.delete(),"remove synthetic vCard");
                queueImage(a,card,"commercial-card-v149.png");queueImage(a,personal,"commercial-contact-v149.png");
                android.util.Log.i("ViaLayoutQA","COMMERCIAL_SHARE_V1411_EXPORT_OK");
            });
            for(boolean contact:new boolean[]{false,true}){
                final android.app.Dialog[] dialog={null};
                final java.util.ArrayList<android.content.Intent> outgoing=new java.util.ArrayList<>();
                android.content.IntentFilter filter=new android.content.IntentFilter(android.content.Intent.ACTION_CHOOSER);
                android.app.Instrumentation.ActivityMonitor monitor=addMonitor(filter,new android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED,null),true);
                try{
                    uiStep("open commercial native screen "+contact,()->{dialog[0]=new CommercialShareFlow(a,"Álvaro Ensayo","+59899000000",()->true,intent->{a.startActivity(intent);outgoing.add(intent);}).open(contact);require(dialog[0]!=null&&dialog[0].isShowing(),"native commercial dialog opens");});
                    waitForIdleSync();
                    uiStep("click actual commercial send control "+contact,()->{
                        View root=dialog[0].getWindow().getDecorView();
                        View send=findDescription(root,"Enviar por WhatsApp");
                        View download=findDescription(root,contact?"Descargar archivos":"Descargar tarjeta");
                        View preview=findDescription(root,"Tarjeta Vía Traslados con QR institucional");
                        require(send!=null&&download!=null&&preview!=null&&send.isClickable()&&download.isClickable()&&preview.isClickable(),"distinct native send download and preview");
                        require(send.getWidth()>0&&send.getHeight()>0&&download.getWidth()>0&&download.getHeight()>0,"visible measured send/download actions");
                        View message=findDescription(root,"Mensaje de la tarjeta");
                        require(message instanceof android.widget.EditText,"editable brief caption in both tools");
                        require(findDescription(root,"Teléfono del destinatario")==null&&findDescription(root,"Ver tarjeta")==null,"no redundant controls");
                        require(findDescription(root,"Enviar contacto VCF")==null,"one primary send action per screen");
                        require(findDescription(root,"Herramientas comerciales")!=null&&findDescription(root,"Actualizar solicitudes")!=null,"separate menu and synchronization in upper bar");
                        for(String tile:new String[]{"Contacto","Envíos","Historial","Configuración"})require(findDescription(root,tile)!=null,"approved tool "+tile);
                        require(findDescription(root,"Opciones de contacto")==null,"no redundant contact menu");
                        require(findDescription(root,"Enviar VCF por WhatsApp")==null&&findDescription(root,"Descargar VCF")==null,"no duplicate contact buttons");
                        ((android.widget.EditText)message).setText("Tarjeta adjunta QA");
                        require(send.performClick(),"actual send button invokes callback");
                        require(outgoing.size()==1,"exactly one successful external launch");
                        android.content.Intent launched=outgoing.get(0);
                        boolean chooserUsed=android.content.Intent.ACTION_CHOOSER.equals(launched.getAction());
                        require((launched.getFlags()&android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&launched.getClipData()!=null,"handoff carries read grant");
                        android.content.Intent payload=chooserUsed?launched.getParcelableExtra(android.content.Intent.EXTRA_INTENT):launched;
                        require(payload!=null&&android.content.Intent.ACTION_SEND.equals(payload.getAction())&&(chooserUsed?payload.getPackage()==null:java.util.Arrays.asList("com.whatsapp","com.whatsapp.w4b").contains(payload.getPackage()))&&(contact?"text/x-vcard":"image/png").equals(payload.getType()),"correct native attachment for direct WhatsApp or fallback");
                        android.net.Uri stream=payload.getParcelableExtra(android.content.Intent.EXTRA_STREAM);
                        require(stream!=null&&stream.equals(launched.getClipData().getItemAt(0).getUri())&&stream.equals(payload.getClipData().getItemAt(0).getUri()),"same granted URI on handoff and payload");
                        if(!contact){
                            require("Tarjeta adjunta QA".equals(payload.getStringExtra(android.content.Intent.EXTRA_TEXT)),"caption sent by institutional button");
                            try(java.io.InputStream in=a.getContentResolver().openInputStream(stream)){android.graphics.Bitmap decoded=android.graphics.BitmapFactory.decodeStream(in);require(decoded!=null&&decoded.getWidth()==1200&&decoded.getHeight()==690,"actual button supplies full card image");}
                        }else{
                            try(java.io.InputStream in=a.getContentResolver().openInputStream(stream);java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream()){
                                byte[] buf=new byte[1024];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
                                String contactData=new String(bytes.toByteArray(),java.nio.charset.StandardCharsets.UTF_8),logical=contactData.replace("\r\n ","");
                                require(logical.contains("N:Ensayo;Álvaro;;;\r\n")&&logical.contains("FN:Álvaro Ensayo\r\n")&&logical.contains("TEL;TYPE=CELL:+59899000000\r\n")&&logical.contains("ORG:Vía Traslados\r\n")&&logical.contains("URL:https://viatraslados.com\r\n"),"native button sends full contact fields");
                                String encoded=logical.split("PHOTO;ENCODING=b;TYPE=JPEG:",2)[1].split("\r\n",2)[0];
                                byte[] image=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);android.graphics.Bitmap decoded=android.graphics.BitmapFactory.decodeByteArray(image,0,image.length);
                                require(decoded!=null&&decoded.getWidth()==360&&decoded.getHeight()==360&&image.length<=512000,"standalone corporate logo JPEG");
                                CommercialShareFlow reference=new CommercialShareFlow(a,"Álvaro Ensayo","+59899000000",()->true);
                                android.graphics.Bitmap original=reference.photo(reference.officialQr());
                                require(java.util.Arrays.equals(reference.fullVcfBytes(original),bytes.toByteArray()),"native action embeds exact corporate contact payload");
                                android.content.Intent nativeContact=reference.richContactAttachment(original,true);
                                require("application/octet-stream".equals(nativeContact.getType()),"original document fallback retained");
                                try(java.io.InputStream nativeStream=a.getContentResolver().openInputStream(nativeContact.getParcelableExtra(android.content.Intent.EXTRA_STREAM));java.io.ByteArrayOutputStream nativeBytes=new java.io.ByteArrayOutputStream()){byte[] nativeBuf=new byte[2048];int count;while((count=nativeStream.read(nativeBuf))!=-1)nativeBytes.write(nativeBuf,0,count);require(java.util.Arrays.equals(nativeBytes.toByteArray(),bytes.toByteArray()),"native and document paths use identical VCF");}
                                for(String row:contactData.split("\r\n"))require(row.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=75,"Qt folding valid");
                            }
                        }
                        android.graphics.Bitmap screenshot=android.graphics.Bitmap.createBitmap(root.getWidth(),root.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);root.draw(new android.graphics.Canvas(screenshot));queueImage(a,screenshot,contact?"commercial-vcf-v1410.png":"commercial-whatsapp-v1410.png");
                        dialog[0].dismiss();
                    });
                    require(monitor.getHits()==1,"Android intercepted exactly one native send per screen");
                }finally{removeMonitor(monitor);}
            }
            android.util.Log.i("ViaLayoutQA","COMMERCIAL_SHARE_V1416_NATIVE_LOGO_OK");
            flushImages();
        }finally{runOnMainSync(a::finish);}
    }

    private void checkCompactDashboard()throws Throwable{
        // The default debug package starts at login and never connects to production.
        android.content.Intent launch=new android.content.Intent(getTargetContext(),MainActivity.class);
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity activity=(MainActivity)startActivitySync(launch);
        try{
            checkAuthVisuals(activity);
            uiStep("dashboard setup",()->{
            setField(activity,"staffRole","admin");setField(activity,"staffToken","synthetic-layout-only");
            setField(activity,"canManageRoles",true);setField(activity,"adminLoaded",true);setField(activity,"siteEnabled",true);
            setField(activity,"managedAdmins",new org.json.JSONArray().put(new JSONObject().put("name","Administrador QA")).put(new JSONObject().put("name","Administrador QA 2")));
            setField(activity,"managedDrivers",new org.json.JSONArray());
            setField(activity,"managedOperationalRoster",new org.json.JSONArray().put(new JSONObject().put("role","admin").put("eligible",true)).put(new JSONObject().put("role","admin").put("eligible",true)).put(new JSONObject().put("role","driver").put("eligible",false)));
            setField(activity,"appUpdates",new AppUpdateFlow(activity,(method,path,payload,done)->{},()->false));
            });
            uiStep("reference decorative asset integrity",()->{
                for(String key:new String[]{"hero","hotel","laptop"})require(ManagementReferenceArt.bitmap(activity,key)!=null,"exact reference-derived image hash/dimensions: "+key);
            });
            uiStep("management premium colors and native interaction states",()->{
                require(!java.util.Arrays.equals(ManagementExperience.palette("shield"),ManagementExperience.palette("layers"))&&!java.util.Arrays.equals(ManagementExperience.palette("hotel"),ManagementExperience.palette("bell"))&&!java.util.Arrays.equals(ManagementExperience.palette("people"),ManagementExperience.palette("settings")),"distinct muted module palettes");
                android.widget.FrameLayout button=new android.widget.FrameLayout(activity);
                ManagementExperience.Surface surface=ManagementExperience.surface(button,ManagementExperience.BLUE,13,"");
                int[] clicks={0};ManagementExperience.click(button,()->clicks[0]++);
                require(button.isClickable()&&button.performClick()&&clicks[0]==1,"native action remains callable exactly once");
                ManagementExperience.press(button,true);require(surface.pressed==1,"visible pressed state");
                ManagementExperience.Wait wait=new ManagementExperience.Wait(button);
                wait.start();require(surface.busy>=0,"gold pending operation indicator");
                wait.stop(true);require(surface.busy<0&&surface.success==1,"success clears wait and confirms");
                wait.start();wait.stop(false);require(surface.busy<0&&surface.success==0,"failure clears wait without success flash");
                button.animate().cancel();
                // Repaint a single Drawable instance many times after real interaction
                // state transitions. A transparent last Paint must not contaminate
                // the following base gradient (reported on Samsung on dialog return).
                for(String art:new String[]{"","hero","hotel","laptop","available","layers","active-nav"}){
                    android.widget.FrameLayout target=new android.widget.FrameLayout(activity);
                    ManagementExperience.Surface bg=ManagementExperience.surface(target,ManagementExperience.BLUE,13,art);
                    bg.setBounds(0,0,320,110);
                    android.graphics.Bitmap first=android.graphics.Bitmap.createBitmap(320,110,android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Bitmap next=android.graphics.Bitmap.createBitmap(320,110,android.graphics.Bitmap.Config.ARGB_8888);
                    bg.draw(new android.graphics.Canvas(first));
                    require(android.graphics.Color.alpha(first.getPixel(160,55))==255,"opaque base gradient "+art);
                    for(int n=0;n<12;n++){
                        next.eraseColor(android.graphics.Color.TRANSPARENT);
                        bg.draw(new android.graphics.Canvas(next));
                        require(first.sameAs(next),"identical repeated normal draw "+art+" "+n);
                        bg.pressed=1;bg.busy=.37f;bg.success=1;
                        next.eraseColor(android.graphics.Color.TRANSPARENT);bg.draw(new android.graphics.Canvas(next));
                        require(!first.sameAs(next)&&android.graphics.Color.alpha(next.getPixel(160,55))==255,"visible interaction, opaque base "+art);
                        ManagementExperience.restoreTree(target);bg.busy=-1;
                        next.eraseColor(android.graphics.Color.TRANSPARENT);bg.draw(new android.graphics.Canvas(next));
                        require(first.sameAs(next),"normal palette restored after focus/state cycle "+art+" "+n);
                    }
                    first.recycle();next.recycle();
                }
                android.util.Log.i("ViaLayoutQA","MANAGEMENT_PREMIUM_V1417_OK");
                android.util.Log.i("ViaLayoutQA","MANAGEMENT_REPAINT_V1418_OK");
            });
            uiStep("reservation multi-selection synthetic",()->{
                LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
                LinearLayout footer=new LinearLayout(activity);footer.setOrientation(LinearLayout.VERTICAL);
                final int[] gets={0},writes={0};
                final JSONObject one=new JSONObject().put("id","QA-SELECT-1").put("name","Pasajero QA").put("date","2026-12-04").put("time","09:30").put("status","cancelled").put("origin","Origen ficticio").put("destination","Destino ficticio");
                final JSONObject two=new JSONObject(one.toString()).put("id","QA-SELECT-2").put("status","confirmed");
                final JSONObject response=new JSONObject().put("counts",new JSONObject().put("current",0).put("review",1).put("running",0).put("history",0).put("cancelled",1)).put("rows",new org.json.JSONArray().put(one).put(two)).put("hasMore",false);
                OperationalCenter.reservations(activity,new LinearLayout[]{body,footer},null,(method,path,payload,reply)->{
                    if(!"GET".equals(method)){writes[0]++;reply.call(403,"{}","No writes in layout QA");return;}
                    gets[0]++;reply.call(200,response.toString(),"");
                },()->true);
                require("premium-reservation-body".equals(body.getTag()),"approved premium reservations body");
                require(find(body,"QA-SELECT-1")!=null&&find(body,"QA-SELECT-2")!=null,"full reservation identifiers");
                require(findDescription(body,"Filtrar reservas")!=null&&findDescription(body,"Ordenar esta página")!=null,"real filter and page sort controls");
                for(String label:new String[]{"Vigentes","En curso","Históricas","Canceladas"})require(find(body,label)!=null,"metric missing "+label);
                require(find(body,"0 seleccionadas")!=null,"selection toolbar absent");
                require(find(body,"Todas visibles").performClick(),"select all visible action");
                require(find(body,"2 seleccionadas")!=null,"selection count incorrect");
                android.widget.CheckBox first=(android.widget.CheckBox)findDescription(body,"Seleccionar reserva QA-SELECT-1");
                require(first!=null&&first.isChecked(),"first reservation not selected");first.performClick();
                require(find(body,"1 seleccionadas")!=null,"individual deselection not reflected");
                require(find(body,"Todas visibles").performClick(),"reselect all");
                require(find(body,"Limpiar").performClick(),"clear selection");
                require(find(body,"0 seleccionadas")!=null,"clear failed");
                require(!find(body,"Gestionar").isEnabled(),"empty action must be disabled");
                require(writes[0]==0&&gets[0]==1,"selection must never modify records");
                float den=activity.getResources().getDisplayMetrics().density;int px=Math.round(360*den);
                body.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));body.layout(0,0,px,body.getMeasuredHeight());
                android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(px,body.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas=new android.graphics.Canvas(image);canvas.drawColor(0xfff2f8f6);body.draw(canvas);queueImage(activity,image,"reservation-selection-synthetic.png");
                final int[] navHits={0};ReservationPremiumUi ui=new ReservationPremiumUi(activity);LinearLayout nav=ui.nav(new String[]{"Reservas","Conductores","Vehículos","Configuración"},new String[]{"calendar","people","car","settings"},new Runnable[]{()->navHits[0]++,()->navHits[0]++,()->navHits[0]++,()->navHits[0]++});
                nav.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));nav.layout(0,0,px,nav.getMeasuredHeight());
                require(nav.getChildCount()==4&&nav.getChildAt(0).isSelected(),"reservation bottom navigation selected");
                for(String label:new String[]{"Reservas","Conductores","Vehículos","Configuración"}){View target=findDescription(nav,label);require(target!=null&&target.getHeight()>=Math.round(48*den)&&target.performClick(),"working native navigation item "+label);TextView title=find(nav,label);require(title!=null&&title.getLayout()!=null&&title.getLayout().getEllipsisCount(0)==0&&title.getLayout().getLineEnd(0)==label.length(),"complete navigation label "+label);}
                require(navHits[0]==4,"four navigation actions");
                android.graphics.Bitmap navImage=android.graphics.Bitmap.createBitmap(px,nav.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);nav.draw(new android.graphics.Canvas(navImage));queueImage(activity,navImage,"reservation-nav-synthetic.png");
                android.util.Log.i("ViaLayoutQA","RESERVATION_PREMIUM_NATIVE_OK");
            });
            uiStep("full native reference dashboard on Samsung-like viewport",()->{
                setField(activity,"visible",false);setField(activity,"tab","administrar");setField(activity,"staffName","Marcelo QA");setField(activity,"staffUserId","synthetic-reference-layout");setField(activity,"bookingSyncState","loading");
                setField(activity,"driverProfile",new DriverProfileFlow(activity,(method,path,payload,done)->{}));
                RequestMonitorService.setDesired(activity,"synthetic-reference-layout",true);
                ViewGroup root=(ViewGroup)getField(activity,"root");root.removeAllViews();
                java.lang.reflect.Method ref=MainActivity.class.getDeclaredMethod("renderManagementReference");ref.setAccessible(true);ref.invoke(activity);
                float den=activity.getResources().getDisplayMetrics().density;int w=Math.round(384*den),h=Math.round(744*den);
                root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);
                for(String label:new String[]{"Disponible","Mi perfil","Revisar fichas","Gestión de traslados","Por aprobar","Habilitados","WEB DE PASAJEROS","Suspender solicitudes","Tráfico y seguridad","Centro de versiones","Presentación a hoteles","Alertas por conductor","Equipo y conductores","Despacho y tarifas","Centro de reservas","Configuración operativa","Administradores","Habilitados para conducir"}){
                    TextView view=find(root,label);require(view!=null&&view.getWidth()>0&&view.getHeight()>0,"reference dashboard native label "+label);
                    android.text.Layout l=view.getLayout();require(l!=null&&l.getLineCount()>0,"measured reference label "+label);
                    int last=l.getLineCount()-1;require(l.getEllipsisCount(last)==0&&l.getLineEnd(last)==view.getText().length(),"full reference label "+label);
                }
                View webCard=root.findViewWithTag("management-service-web"),stopCard=root.findViewWithTag("management-service-stop");
                require(webCard!=null&&stopCard!=null,"native service controls retained");
                require(webCard.getWidth()>0&&Math.abs(webCard.getWidth()-stopCard.getWidth())<=1,"equal service card widths");
                require(webCard.getHeight()>0&&webCard.getHeight()==stopCard.getHeight()&&webCard.getTop()==stopCard.getTop(),"equal aligned service card heights");
                float[] hsv=new float[3];
                for(int[] palette:new int[][]{ManagementExperience.INDIGO,ManagementExperience.VIOLET,ManagementExperience.ALERT,ManagementExperience.DANGER,ManagementExperience.METRIC}){
                    android.graphics.Color.colorToHSV(palette[1],hsv);require(hsv[1]>=.58f,"approved vivid management palette");
                }
                View scroll=root.findViewWithTag("reference-management-scroll");
                require(scroll instanceof android.widget.ScrollView,"native reference body");
                android.util.Log.i("ViaManagementReference","VIEWPORT content="+((android.widget.ScrollView)scroll).getChildAt(0).getHeight()+" height="+scroll.getHeight()+" density="+den);
                require(!scroll.canScrollVertically(1),"normal Samsung-like viewport must not scroll: content="+((android.widget.ScrollView)scroll).getChildAt(0).getHeight()+" viewport="+scroll.getHeight());
                require(findDescription(root,"Actualizar solicitudes")!=null&&findDescription(root,"Disponibilidad para recibir solicitudes") instanceof android.widget.Switch,"native real availability and sync");
                require(findDescription(root,"Herramientas comerciales")!=null,"commercial menu preserved");
                require(findDescription(root,"Ir a Gestión")!=null&&findDescription(root,"Ir a Ajustes")!=null,"real navigation preserved");
                android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas c=new android.graphics.Canvas(image);c.drawColor(0xffdce9ea);root.draw(c);
                // Measuring a label is insufficient: verify bright text is actually painted
                // inside each navigation caption, not clipped or hidden by a drawable.
                for(String tab:new String[]{"administrar","solicitudes","viajes","historial","ajustes"}){
                    View slot=root.findViewWithTag("management-nav-"+tab);
                    require(slot!=null&&!(slot instanceof ViewGroup),"single-surface navigation slot "+tab);
                    android.graphics.Rect region=new android.graphics.Rect(Math.round(7*den),slot.getHeight()-Math.round(21*den),slot.getWidth()-Math.round(7*den),slot.getHeight()-Math.round(3*den));
                    root.offsetDescendantRectToMyCoords(slot,region);
                    require(region.top>=0&&region.bottom<=h&&region.left>=0&&region.right<=w,"navigation caption inside viewport "+tab);
                    int bright=0;for(int y=region.top;y<region.bottom;y++)for(int x=region.left;x<region.right;x++){int pixel=image.getPixel(x,y);if(android.graphics.Color.red(pixel)>225&&android.graphics.Color.green(pixel)>225&&android.graphics.Color.blue(pixel)>225)bright++;}
                    android.util.Log.i("ViaManagementReference","CAPTION "+tab+" pixels="+bright+" bounds="+region);
                    require(bright>Math.round(8*den*den),"painted white navigation caption "+tab+" pixels="+bright);
                }
                queueImage(activity,image,"management-reference-full-384x744.png");
                // Compare ordered landmarks to the approved composition, with allowances
                // for Android insets, real account/version data and native touch targets.
                String[] landmarks={"Disponible","Mi perfil","Gestión de traslados","Por aprobar","WEB DE PASAJEROS","Tráfico y seguridad","Presentación a hoteles","Equipo y conductores","Centro de reservas","Administradores","Gestión"};
                float[] expected={.15f,.30f,.39f,.45f,.52f,.60f,.67f,.74f,.81f,.88f,.96f};
                for(int n=0;n<landmarks.length;n++){View v="Gestión".equals(landmarks[n])?root.findViewWithTag("management-nav-administrar"):find(root,landmarks[n]);require(v!=null,"landmark "+landmarks[n]);android.graphics.Rect bounds=new android.graphics.Rect(0,0,v.getWidth(),v.getHeight());root.offsetDescendantRectToMyCoords(v,bounds);float actual=bounds.exactCenterY()/h;require(Math.abs(actual-expected[n])<.075f,"reference landmark "+landmarks[n]+" at "+actual+" expected "+expected[n]);android.util.Log.i("ViaManagementReference","LANDMARK "+landmarks[n]+" "+actual);}
                // Verify the actual management hierarchy, in addition to individual Surface instances.
                View activeTab=root.findViewWithTag("management-nav-administrar");
                ManagementExperience.press(activeTab,true);
                activity.onWindowFocusChanged(false);
                activity.onWindowFocusChanged(true);
                android.graphics.Bitmap restored=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas restoredCanvas=new android.graphics.Canvas(restored);
                restoredCanvas.drawColor(0xffdce9ea);root.draw(restoredCanvas);
                require(restored.sameAs(image),"management pixels after focus return");
                View settingsTab=root.findViewWithTag("management-nav-ajustes");
                require(settingsTab.performClick()&&"ajustes".equals(getField(activity,"tab")),"leave management for settings");
                require(root.findViewWithTag("reference-management-scroll")==null&&root.getClipChildren()&&root.getClipToPadding(),"management detached cleanly");
                View back=findDescription(root,"Ir a Gestión");
                require(back!=null&&back.performClick()&&"administrar".equals(getField(activity,"tab")),"use native management return action");
                // The isolated debug flavor normally uses a demo dashboard. Exercise the production renderer explicitly.
                if(!BuildConfig.VIA_PRODUCTION){root.removeAllViews();ref.invoke(activity);}
                root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);
                restored.eraseColor(0xffdce9ea);root.draw(restoredCanvas);
                require(restored.sameAs(image),"management pixels after settings and return");
                queueImage(activity,restored,"management-after-return.png");
                android.util.Log.i("ViaManagementReference","FOCUS_AND_TAB_RETURN_OK");

                // Both optional badges must fit the same height as the normal sync line.
                Object originalBookings=getField(activity,"bookings");
                Object syncState=getField(activity,"bookingSyncState");
                try{
                    setField(activity,"bookings",new JSONArray().put(new JSONObject().put("status","accepted")));
                    setField(activity,"bookingSyncState","loading");
                    root.removeAllViews();ref.invoke(activity);
                    TextView update=root.findViewWithTag("update-release-pill");
                    require(update!=null&&update.hasOnClickListeners(),"wired native update action");
                    update.setText("↓ ¡Actualizá a V1.4.19!");update.setVisibility(View.VISIBLE);
                    root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);
                    View badge=find(root,"1 aceptada");
                    TextView status=(TextView)getField(activity,"bookingSyncLabel");
                    View bodyWithBadges=root.findViewWithTag("reference-management-scroll");
                    require(badge!=null&&badge.getWidth()>0&&update.getWidth()>0&&status.getWidth()>0,"all operational labels available");
                    require(!bodyWithBadges.canScrollVertically(1),"management overflow with both badges");
                    android.util.Log.i("ViaManagementReference","BOTH_BADGES_FIT height="+bodyWithBadges.getHeight());
                }finally{setField(activity,"bookings",originalBookings);setField(activity,"bookingSyncState",syncState);}
                root.removeAllViews();ref.invoke(activity);
                ManagementExperience.restoreTree(root);root.requestLayout();root.invalidate();
            });
            // The offscreen Canvas assertions above are not a substitute for the
            // attached, hardware-composited window (the defect seen on the S23).
            waitForIdleSync();
            android.os.SystemClock.sleep(350);
            final android.graphics.Bitmap actualScreen=getUiAutomation().takeScreenshot();
            require(actualScreen!=null,"hardware-composited dashboard capture");
            uiStep("attached dashboard dock captions",()->{
                ViewGroup root=(ViewGroup)getField(activity,"root");
                float den=activity.getResources().getDisplayMetrics().density;
                for(String route:new String[]{"administrar","solicitudes","viajes","historial","ajustes"}){
                    View slot=root.findViewWithTag("management-nav-"+route);
                    require(slot!=null&&slot.isShown()&&slot.isAttachedToWindow(),"attached dock "+route);
                    int[] loc=new int[2];slot.getLocationOnScreen(loc);
                    int left=loc[0]+Math.round(7*den),right=loc[0]+slot.getWidth()-Math.round(7*den);
                    int top=loc[1]+slot.getHeight()-Math.round(21*den),bottom=loc[1]+slot.getHeight()-Math.round(3*den);
                    require(left>=0&&right<=actualScreen.getWidth()&&top>=0&&bottom<=actualScreen.getHeight()&&left<right&&top<bottom,"composited caption bounds "+route);
                    int bright=0;for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){int pixel=actualScreen.getPixel(x,y);if(android.graphics.Color.red(pixel)>225&&android.graphics.Color.green(pixel)>225&&android.graphics.Color.blue(pixel)>225)bright++;}
                    require(bright>Math.round(8*den*den),"visible hardware-rendered caption "+route+" pixels="+bright);
                }
                queueImage(activity,actualScreen,"management-hardware-dock.png");
                ManagementExperience.restoreTree(root);
                RequestMonitorService.setDesired(activity,"synthetic-reference-layout",false);
                root.removeAllViews();setField(activity,"managementReferenceShown",false);setField(activity,"staffUserId","");setField(activity,"driverProfile",null);
                android.util.Log.i("ViaLayoutQA","MANAGEMENT_REFERENCE_V1419_OK");
            });
            flushImages();
            java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("compactManage",LinearLayout.class);render.setAccessible(true);
            float density=activity.getResources().getDisplayMetrics().density;
            for(int width:new int[]{360,384,411}){
                uiStep("dashboard width "+width,()->{
                LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
                render.invoke(activity,body);
                int px=Math.round((width-24)*density);
                body.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));body.layout(0,0,px,body.getMeasuredHeight());
                for(String label:new String[]{"Tráfico y seguridad","Centro de versiones","Presentación a hoteles","Alertas por conductor","Equipo y conductores","Despacho y tarifas","Centro de reservas","Configuración operativa","Administradores","Habilitados para conducir","Por aprobar","Habilitados","Suspender solicitudes"}){
                    TextView t=find(body,label);require(t!=null&&t.getHeight()>0&&t.getWidth()>0,"missing compact element: "+label);
                    require(t.getLayout()!=null&&t.getLayout().getLineCount()>0,"unmeasured text: "+label);
                    android.text.Layout layout=t.getLayout();int last=layout.getLineCount()-1;
                    require(layout.getLineEnd(last)==t.getText().length()&&layout.getEllipsisCount(last)==0,"clipped compact label: "+label);
                    if(label.equals("Suspender solicitudes"))require(t.getHeight()>=Math.round(48*density),"service action below 48dp");
                    else if(label.equals("Despacho y tarifas")||label.equals("Equipo y conductores")||label.equals("Tráfico y seguridad")||label.equals("Centro de versiones")||label.equals("Presentación a hoteles")||label.equals("Alertas por conductor")||label.equals("Centro de reservas")||label.equals("Configuración operativa")){
                        View target=(View)t.getParent().getParent();require(target.isClickable()&&target.getHeight()>=Math.round(48*density),"module touch target below 48dp: "+label);
                    }
                }
                for(String label:new String[]{"Habilitados","Habilitados para conducir"}){
                    TextView metric=find(body,label);
                    LinearLayout metricWords=(LinearLayout)metric.getParent();
                    require("2".contentEquals(((TextView)metricWords.getChildAt(0)).getText()),"operational roster must count two eligible admins and exclude inactive driver");
                }
                require(find(body,"ACTIVA")==null&&find(body,"● Servicio activo")!=null,"redundant web status or missing integrated state");
                require(body.getHeight()<=Math.round(520*density),"compact dashboard exceeds 520dp with two additional modules at "+width+": "+body.getHeight()/density);
                android.util.Log.i("ViaCompactQA","COMPACT_BODY_DP width="+width+" height="+body.getHeight()/density);
                if(width==384){
                    android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(px,body.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas canvas=new android.graphics.Canvas(image);canvas.drawColor(0xfff2f8f6);body.draw(canvas);
                    queueImage(activity,image,"compact-dashboard-384.png");
                }
                for(String label:new String[]{"Tráfico y seguridad","Centro de versiones","Presentación a hoteles","Alertas por conductor","Equipo y conductores","Despacho y tarifas","Centro de reservas","Configuración operativa"}){
                    View target=(View)find(body,label).getParent().getParent();
                    require(target.getBackground() instanceof ManagementExperience.Surface,"premium native module surface "+label);
                }
                // A delegated admin must not see founder-only controls.
                setField(activity,"canManageRoles",false);
                LinearLayout restricted=new LinearLayout(activity);restricted.setOrientation(LinearLayout.VERTICAL);render.invoke(activity,restricted);
                for(String label:new String[]{"Tráfico y seguridad","Despacho y tarifas","Suspender solicitudes","Administradores","Alertas por conductor","Centro de versiones","Centro de reservas","Configuración operativa"})require(find(restricted,label)==null,"founder control leaked: "+label);
                setField(activity,"canManageRoles",true);
                });
                flushImages();
            }
        }finally{
            uiStep("dashboard cleanup",()->{setField(activity,"staffToken",null);setField(activity,"staffRole","driver");setField(activity,"canManageRoles",false);activity.finish();});
            flushImages();
        }
    }
    private void capture(MainActivity activity,View view,String name)throws Exception{
        int w=view.getWidth(),h=view.getHeight();if(w<=0||h<=0){w=activity.getResources().getDisplayMetrics().widthPixels;h=activity.getResources().getDisplayMetrics().heightPixels;}
        // The authentication view is replaced in this same UI callback. Existing
        // root dimensions do not imply its new children have been laid out.
        view.forceLayout();view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);
        android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas canvas=new android.graphics.Canvas(bmp);canvas.drawColor(0xfff6fafb);view.draw(canvas);
        java.util.HashSet<Integer> colors=new java.util.HashSet<>();for(int y=0;y<h;y+=Math.max(1,h/40))for(int x=0;x<w;x+=Math.max(1,w/40))colors.add(bmp.getPixel(x,y));require(colors.size()>50,"blank or incomplete visual capture: "+name);
        queueImage(activity,bmp,name);
    }
    private void checkAuthVisuals(MainActivity activity)throws Throwable{
        require(AuthArt.hero(activity)!=null&&AuthArt.hero(activity).getWidth()==768,"high-resolution hero reference image decode");
        require(AuthArt.car(activity)!=null&&AuthArt.car(activity).getWidth()==768,"high-resolution vehicle reference image decode");
        java.lang.reflect.Method login=MainActivity.class.getDeclaredMethod("loginScreen");login.setAccessible(true);
        uiStep("login and password masking",()->{
            login.invoke(activity);
            View root=(View)getField(activity,"root");
            require(find(root,"Bienvenido")!=null&&find(root,"Ingresar")!=null&&find(root,"Mostrar")!=null,"login controls absent");
            java.util.Map<?,?> map=(java.util.Map<?,?>)getField(activity,"passwordControls");require(map.size()==1,"password not registered");
            android.widget.EditText field=(android.widget.EditText)map.keySet().iterator().next();
            TextView eye=(TextView)((java.lang.ref.WeakReference<?>)map.get(field)).get();
            field.setText("qa-synthetic-mask");require(field.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod,"password exposed initially");
            eye.performClick();require(field.getTransformationMethod()==null&&"Ocultar".contentEquals(eye.getText()),"explicit reveal failed");
            java.lang.reflect.Method hide=MainActivity.class.getDeclaredMethod("hidePasswordControls");hide.setAccessible(true);hide.invoke(activity);
            require(field.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod&&"Mostrar".contentEquals(eye.getText()),"password did not remask");
            field.setText("");capture(activity,root,"premium-login-synthetic.png");
        });
        flushImages();
        uiStep("loading view",()->{
            java.lang.reflect.Method loading=MainActivity.class.getDeclaredMethod("signInPending");loading.setAccessible(true);loading.invoke(activity);
            View root=(View)getField(activity,"root");
            require(find(root,"Preparando tu espacio…")!=null,"loading title missing");capture(activity,root,"premium-loading-synthetic.png");
        });
        flushImages();
        uiStep("return to login",()->login.invoke(activity));
        final android.app.Dialog[] modal={null};
        try{
            uiStep("open biometric offer",()->{
                java.lang.reflect.Method offer=MainActivity.class.getDeclaredMethod("showBiometricOffer");offer.setAccessible(true);
                modal[0]=(android.app.Dialog)offer.invoke(activity);
            });
            uiStep("capture biometric offer",()->{
                View dialogRoot=modal[0].getWindow().getDecorView();
                require(find(dialogRoot,"Ingresar con huella")!=null&&find(dialogRoot,"Ahora no")!=null&&find(dialogRoot,"Activar huella")!=null,"biometric modal incomplete");
                capture(activity,dialogRoot,"premium-biometric-synthetic.png");
            });
            flushImages();
            uiStep("dismiss biometric offer",()->{
                find(modal[0].getWindow().getDecorView(),"Ahora no").performClick();
                require(!modal[0].isShowing(),"dismiss biometric offer");
            });
        }finally{uiStep("biometric offer cleanup",()->{if(modal[0]!=null&&modal[0].isShowing())modal[0].dismiss();});}
        android.util.Log.i("ViaAuthQA","AUTH_MASKING_AND_ART_OK");
    }
    private void checkReservationRefreshContinuity() throws Throwable{
        MainActivity activity=(MainActivity)startActivitySync(new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            uiStep("reservation refresh: transient failures retain the active session and screen",()->{
                setField(activity,"staffToken","synthetic-layout-only");
                setField(activity,"staffUserId","qa-session-continuity");
                setField(activity,"staffRole","admin");
                setField(activity,"tab","viajes");
                setField(activity,"tripSearch","Montevideo");
                setField(activity,"authFlow",false);
                Object generation=getField(activity,"sessionGeneration");
                ViewGroup root=(ViewGroup)getField(activity,"root");
                View marker=new View(activity);root.removeAllViews();root.addView(marker);
                java.lang.reflect.Method reply=MainActivity.class.getDeclaredMethod("handleBookingsReply",boolean.class,int.class,String.class,String.class);
                reply.setAccessible(true);
                for(int status:new int[]{0,429,500,503,200}){
                    setField(activity,"loading",true);
                    reply.invoke(activity,false,status,status==200?"not-json":"","synthetic transient failure");
                    require("synthetic-layout-only".equals(getField(activity,"staffToken")),"refresh must not log out");
                    require(generation.equals(getField(activity,"sessionGeneration")),"no new login generation");
                    require("viajes".equals(getField(activity,"tab"))&&"Montevideo".equals(getField(activity,"tripSearch")),"preserve agenda and search");
                    require(!Boolean.TRUE.equals(getField(activity,"authFlow"))&&root.getChildAt(0)==marker,"no authentication screen replacement");
                    require(Boolean.FALSE.equals(getField(activity,"loading")),"release refresh loading guard");
                }
                require(new StaffSession.Result(401,"","",null).denied(),"explicit unauthorized renewal still denied");
                require(new StaffSession.Result(403,"","",null).denied(),"explicit forbidden renewal still denied");
            });
        }finally{runOnMainSync(()->{try{setField(activity,"staffToken",null);setField(activity,"staffUserId","");}catch(Exception ignored){}activity.finish();});}
    }

    private void checkSessionVault(){
        Context c=getTargetContext();
        String refresh=new String(new char[64]).replace('\0','a');
        StaffSession.clear(c);
        try{
            require(StaffSession.read(c)==null,"empty vault");
            require(!StaffSession.save(c,"qa-actor","invalid"),"reject malformed token");
            require(StaffSession.save(c,"qa-actor",refresh),"encrypted session saved");
            StaffSession.Saved saved=StaffSession.read(c);
            require(saved!=null&&saved.actor.equals("qa-actor")&&saved.refresh.equals(refresh),"session restored");
            require(!c.getSharedPreferences("via_active_staff_session_v1",Context.MODE_PRIVATE).getAll().toString().contains(refresh),"no plaintext refresh credential");
            require(new StaffSession.Result(0,"","",null).denied()==false,"network failure must not revoke");
            require(new StaffSession.Result(503,"","",null).denied()==false,"server failure must not revoke");
            require(new StaffSession.Result(401,"","",null).denied(),"expired credential denied");
            require(new StaffSession.Result(403,"","",null).denied(),"revoked credential denied");
        }finally{StaffSession.clear(c);}
        require(StaffSession.read(c)==null,"explicit logout erases credential");
    }
    private void checkCommercialSending(){
        android.widget.Button b=new android.widget.Button(getTargetContext());
        b.setBackground(new android.graphics.drawable.ColorDrawable(0xff00544b));
        b.setPadding(12,6,12,6);b.setEnabled(false);b.setText("Enviando propuesta…");
        android.graphics.drawable.Drawable original=b.getBackground();
        CommercialSendingEffect effect=new CommercialSendingEffect(b,14);
        effect.start();android.graphics.drawable.Drawable animated=b.getBackground();
        require(animated!=original&&!b.isEnabled(),"send gradient must not enable duplicate tap");
        effect.start();require(b.getBackground()==animated,"repeated start must be idempotent");
        animated.setBounds(0,0,300,48);
        android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(300,48,android.graphics.Bitmap.Config.ARGB_8888);
        animated.draw(new android.graphics.Canvas(bmp));
        require(bmp.getPixel(40,24)!=bmp.getPixel(260,24),"gradient is visible");
        bmp.recycle();
        effect.stop();effect.stop();
        require(b.getBackground()==original&&b.getPaddingLeft()==12&&!b.isEnabled(),"restore visual only, not send state");
        effect.start();effect.onViewDetachedFromWindow(b);
        require(b.getBackground()==original,"detach cleanup");
    }
    private void check(int width,float font,boolean accepted)throws Exception{
        Configuration cfg=new Configuration(getTargetContext().getResources().getConfiguration());
        cfg.screenWidthDp=width;cfg.fontScale=font;
        Context c=getTargetContext().createConfigurationContext(cfg);
        PremiumAlertCard card=new PremiumAlertCard(c);
        JSONObject r=new JSONObject().put("name","Nombre de prueba muy largo").put("date","2026-12-20").put("time","10:00").put("origin","Cerca de Calle de prueba 1234, Localidad, Departamento").put("destination","Aeropuerto de prueba internacional, Localidad, Departamento").put("passengers",1).put("bags",1).put("price",1320);
        JSONObject route=new JSONObject().put("distanceKm",19.6).put("durationMinutes",22);
        require(card.peekSubtitle("Marcelo Fernández",accepted,2).toString().startsWith("Marcelo"),"personalized first name");
        require(!card.peekSubtitle("",accepted,1).toString().contains("Marcelo"),"missing name fallback");
        TextView hint=card.peekHint(accepted);measure(hint,card,width);
        require(hint.getHeight()>0&&hint.getHeight()<card.dp(60),"compact swipe hint");
        LinearLayout peek=card.column();peek.setBackground(card.peekSheet());peek.addView(card.grip(),new LinearLayout.LayoutParams(-1,card.dp(12)));
        LinearLayout header=card.row();header.addView(card.peekBell(),new LinearLayout.LayoutParams(card.dp(40),card.dp(40)));
        LinearLayout words=card.column();words.addView(card.text(accepted?"Cotización aceptada":"Nuevo traslado",18,PremiumAlertCard.INK,true));TextView sub=card.text("",12,PremiumAlertCard.MUTED,false);sub.setText(card.peekSubtitle("Marcelo Fernández",accepted,2));words.addView(sub);header.addView(words,new LinearLayout.LayoutParams(0,-2,1));peek.addView(header);peek.addView(hint,new LinearLayout.LayoutParams(-1,-2));measure(peek,card,width);
        require(peek.getHeight()<card.dp(155),"collapsed header overflow");
        LinearLayout summary=card.column();card.summary(summary,r,accepted,null);measure(summary,card,width);
        TextView name=find(summary,"Nombre de prueba muy largo"),date=find(summary,PremiumAlertCard.date(r));
        require(name!=null&&name.getWidth()>=card.dp(70)&&name.getHeight()>0,"name lost at "+width+" / "+font);
        require(date!=null&&date.getWidth()>0&&date.getHeight()>0,"date lost");
        require(summary.getHeight()<card.dp(font>1.2f?450:340),"summary overflow "+summary.getHeight()+" at "+width+" / "+font);
        View panel=summary.getChildAt(summary.getChildCount()-1);
        require(panel.getHeight()>card.dp(70)&&panel.getHeight()<card.dp(270),"route frame overflow");
        LinearLayout full=card.column();card.metrics(full,r,route);measure(full,card,width);
        require(find(full,"Distancia")!=null&&find(full,"Duración")!=null&&find(full,"Pasajero")!=null&&find(full,"Valija")!=null,"four metrics");
        require(full.getHeight()<card.dp(160),"metrics overflow");
    }
    private void checkSchedule(int width,float font,boolean differentDate)throws Exception{
        Configuration cfg=new Configuration(getTargetContext().getResources().getConfiguration());
        cfg.screenWidthDp=width;cfg.fontScale=font;
        PremiumAlertCard card=new PremiumAlertCard(getTargetContext().createConfigurationContext(cfg));
        String oldDate=differentDate?"2026-12-14":"2026-12-15";
        JSONObject r=new JSONObject().put("name","Pasajero de prueba").put("date","2026-12-15").put("time","09:00").put("origin","Origen de prueba, Localidad").put("destination","Destino de prueba, Localidad").put("scheduleRevision",19).put("scheduleChange",new JSONObject().put("oldDate",oldDate).put("oldTime","09:30"));
        LinearLayout summary=card.column();card.summary(summary,r,false,null);measure(summary,card,width);
        TextView time=find(summary,"09:00 h");require(time!=null&&time.getCurrentTextColor()==PremiumAlertCard.SCHEDULE_BLUE,"modified main time blue");
        require(find(summary,"Horario modificado")!=null,"modified label");
        View box=summary.getChildAt(summary.getChildCount()-1);
        TextView old=find(box,"09:30 h"),next=find(box,"09:00 h"),arrow=find(box,"→");
        require(old!=null&&next!=null&&arrow!=null,"comparison row");
        require(old.getWidth()>0&&next.getWidth()>0&&old.getHeight()>0&&next.getHeight()>0,"both times fit");
        require(next.getCurrentTextColor()==PremiumAlertCard.SCHEDULE_BLUE,"new time blue");
        require(box.getHeight()<card.dp(differentDate?180:145),"schedule card compact");
        if(differentDate)require(find(box,"14 dic. 2026")!=null&&find(box,"15 dic. 2026")!=null,"both dates displayed");
        require(find(box,differentDate?"Cambio de fecha y horario":"Cambio de horario")!=null,"schedule label");
        LinearLayout accepted=card.column();card.summary(accepted,r,true,null);measure(accepted,card,width);
        require(find(accepted,"Horario modificado")==null,"acceptance presentation unchanged");
    }
    private void checkSlider(int width,float font,String title){
        Configuration cfg=new Configuration(getTargetContext().getResources().getConfiguration());
        cfg.screenWidthDp=width;cfg.fontScale=font;
        Context c=getTargetContext().createConfigurationContext(cfg);
        float density=c.getResources().getDisplayMetrics().density;
        int w=Math.round((width-28)*density),h=Math.round(62*density);
        int[] count={0};SlideConfirmButton[] control={null};
        SlideConfirmButton b=new SlideConfirmButton(c,title,()->{count[0]++;control[0].setEnabled(false);});
        control[0]=b;LinearLayout parent=new LinearLayout(c);parent.addView(b,new LinearLayout.LayoutParams(w,h));
        b.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));b.layout(0,0,w,h);
        android.graphics.Bitmap bmp=android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888);
        b.draw(new android.graphics.Canvas(bmp));bmp.recycle();
        require(b.getContentDescription().toString().contains(title),"accessible action label");
        require(!touch(b,android.view.MotionEvent.ACTION_DOWN,w*.7f,h*.5f),"tap outside thumb");
        touch(b,0,h*.5f,h*.5f);touch(b,1,h*.5f,h*.5f);require(count[0]==0,"tap must not commit");
        touch(b,0,h*.5f,h*.5f);touch(b,2,w*.5f,h*.5f);touch(b,1,w*.5f,h*.5f);require(count[0]==0,"partial slide must not commit");
        touch(b,0,h*.5f,h*.5f);touch(b,2,w-h*.5f,h*.5f);touch(b,3,w-h*.5f,h*.5f);require(count[0]==0,"cancelled slide must not commit");
        touch(b,0,h*.5f,h*.5f);touch(b,2,w-h*.5f,h*.5f);touch(b,1,w-h*.5f,h*.5f);require(count[0]==1,"full slide commits once");
        require(!touch(b,0,h*.5f,h*.5f),"disabled slider blocks another action");
    }
    private boolean touch(View v,int action,float x,float y){
        long now=android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent event=android.view.MotionEvent.obtain(now,now,action,x,y,0);
        try{return v.onTouchEvent(event);}finally{event.recycle();}
    }
    private void measure(View v,PremiumAlertCard card,int width){
        v.measure(View.MeasureSpec.makeMeasureSpec(card.dp(width-28),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        v.layout(0,0,v.getMeasuredWidth(),v.getMeasuredHeight());
    }
    private TextView find(View v,String s){if(v instanceof TextView&&s.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView t=find(g.getChildAt(i),s);if(t!=null)return t;}}return null;}
    private void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
