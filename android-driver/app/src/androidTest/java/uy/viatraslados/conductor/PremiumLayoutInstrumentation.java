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

/** Measures actual Android views; no server, accounts or real bookings. */
public final class PremiumLayoutInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        final Throwable[] error={null};
        runOnMainSync(()->{try{
            for(String asset:new String[]{"update_confirm.b64","update_open.b64"}){
                try(java.io.InputStream in=getTargetContext().getAssets().open(asset)){
                    java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
                    byte[] image=android.util.Base64.decode(out.toByteArray(),android.util.Base64.DEFAULT);
                    android.graphics.Bitmap bmp=android.graphics.BitmapFactory.decodeByteArray(image,0,image.length);
                    require(bmp!=null&&bmp.getWidth()==300&&bmp.getHeight()>30,"Samsung guide asset "+asset);
                }
            }
            for(int width:new int[]{320,360,384,411})for(float font:new float[]{1f,1.3f})for(boolean accepted:new boolean[]{false,true})check(width,font,accepted);
        }catch(Throwable t){error[0]=t;}});
        Bundle result=new Bundle();
        if(error[0]!=null){result.putString("stream","\nLAYOUT FAILED: "+error[0]+"\n");finish(0,result);}
        else{result.putString("stream","\nPREMIUM_LAYOUT_OK: 16 real Android measurement cases and 2 Samsung guide crops\n");finish(-1,result);}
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
    private void measure(View v,PremiumAlertCard card,int width){
        v.measure(View.MeasureSpec.makeMeasureSpec(card.dp(width-28),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        v.layout(0,0,v.getMeasuredWidth(),v.getMeasuredHeight());
    }
    private TextView find(View v,String s){if(v instanceof TextView&&s.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView t=find(g.getChildAt(i),s);if(t!=null)return t;}}return null;}
    private void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
