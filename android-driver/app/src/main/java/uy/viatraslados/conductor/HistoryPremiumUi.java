package uy.viatraslados.conductor;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.time.Instant;
import java.util.Locale;

/** Native history cards share the approved Requests / Trips palette, never fabricate payments. */
final class HistoryPremiumUi {
 final MainActivity a; final RequestsPremiumUi ui;
 static final int GREEN=RequestsPremiumUi.GREEN,INK=RequestsPremiumUi.INK,MUTED=RequestsPremiumUi.MUTED,RED=0xff99564a;
 HistoryPremiumUi(MainActivity a){this.a=a;ui=new RequestsPremiumUi(a);}
 int dp(int n){return ui.dp(n);}
 LinearLayout heading(){
  LinearLayout h=ui.row();h.addView(ui.glyph("clock",GREEN),new LinearLayout.LayoutParams(dp(32),dp(32)));
  LinearLayout title=ui.col();title.setPadding(dp(8),0,0,0);ui.line(title,"Historial",21,INK,true);ui.line(title,"Registro de servicios cerrados",12,MUTED,false);h.addView(title,new LinearLayout.LayoutParams(0,-2,1));return h;
 }
 LinearLayout counters(int done,int cancelled){
  LinearLayout r=ui.row();String[] names={"Total","Finalizados","Cancelados"},icons={"layers","check","block"};int[] counts={done+cancelled,done,cancelled};
  for(int i=0;i<3;i++){LinearLayout tile=ui.col();tile.setPadding(dp(7),dp(5),dp(7),dp(6));if(i==2){tile.setBackground(ui.gradient(0xfffffdfb,0xfff6e9dc,13,0xffeddacf));tile.setElevation(dp(1));}else ui.surface(tile,false,13,1);
   LinearLayout top=ui.row();int ink=i==2?RED:GREEN;TextView n=ui.text(Integer.toString(counts[i]),23,ink,true);top.addView(n,new LinearLayout.LayoutParams(0,-2,1));top.addView(ui.glyph(icons[i],ink),new LinearLayout.LayoutParams(dp(21),dp(21)));tile.addView(top);ui.line(tile,names[i],11,INK,false);
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);if(i>0)p.leftMargin=dp(5);r.addView(tile,p);
  }return r;
 }
 LinearLayout filters(String selected,java.util.function.Consumer<String> select){
  LinearLayout r=ui.row();String[] labels={"Todos","Finalizados","Cancelados"},keys={"all","completed","cancelled"};
  for(int i=0;i<3;i++){final String key=keys[i];boolean on=key.equals(selected);LinearLayout action=ui.action("",labels[i],on,()->select.accept(key));action.setSelected(on);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(44),1);if(i>0)p.leftMargin=dp(5);r.addView(action,p);}return r;
 }
 LinearLayout month(String label,String count,boolean open,Runnable toggle){return ui.heading(label,count,true,open,toggle);}
 static final class Card {
  LinearLayout view;TextView closure,route,credit;ProgressBar spinner;
 }
 private void point(LinearLayout parent,String mark,String address,boolean first){
  LinearLayout row=ui.row();row.setGravity(Gravity.TOP);TextView badge=ui.text(mark,11,first?Color.WHITE:GREEN,true);badge.setGravity(Gravity.CENTER);badge.setBackground(ui.gradient(first?0xff00a888:0xfff0fbf8,first?0xff006653:0xffd9eee9,20,first?0:RequestsPremiumUi.LINE));row.addView(badge,new LinearLayout.LayoutParams(dp(23),dp(23)));
  TextView value=ui.text(address,12,INK,true);value.setPadding(dp(6),dp(2),dp(4),dp(2));row.addView(value,new LinearLayout.LayoutParams(0,-2,1));parent.addView(row);
 }
 private TextView fact(LinearLayout row,String glyph,String label,String value,int i){
  LinearLayout field=ui.col();field.setPadding(dp(5),dp(5),dp(5),dp(5));field.setBackground(ui.gradient(0xffeef9f6,0xffdcefeb,9,0));
  LinearLayout top=ui.row();top.addView(ui.glyph(glyph,GREEN),new LinearLayout.LayoutParams(dp(15),dp(15)));TextView title=ui.text(label,9,MUTED,false);title.setPadding(dp(3),0,0,0);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));field.addView(top);
  TextView data=ui.text(value,11,INK,true);data.setPadding(dp(2),dp(2),0,0);field.addView(data);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);if(i>0)p.leftMargin=dp(4);row.addView(field,p);return data;
 }
 Card card(JSONObject r,String date,String from,String to,Instant closed,Runnable detail,Runnable summary){
  Card out=new Card();LinearLayout tile=ui.col();out.view=tile;tile.setPadding(dp(9),dp(7),dp(9),dp(7));tile.setClipChildren(false);tile.setClipToPadding(false);ui.surface(tile,false,14,2);
  boolean cancelled="cancelled".equals(r.optString("status"));
  LinearLayout head=ui.row();head.addView(ui.glyph("calendar",GREEN),new LinearLayout.LayoutParams(dp(25),dp(25)));LinearLayout words=ui.col();words.setPadding(dp(6),0,dp(3),0);
  ui.line(words,date,15,INK,true);ui.line(words,r.optString("id"),10,MUTED,false);head.addView(words,new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout chip=ui.row();chip.setPadding(dp(6),dp(4),dp(6),dp(4));chip.setBackground(ui.gradient(cancelled?0xfffff0e9:0xffd8f8e7,cancelled?0xfff7e1d8:0xffc6eee0,15,0));chip.addView(ui.glyph(cancelled?"block":"check",cancelled?RED:GREEN),new LinearLayout.LayoutParams(dp(15),dp(15)));TextView status=ui.text(cancelled?"Cancelada":"Finalizada",10,cancelled?RED:GREEN,true);status.setPadding(dp(3),0,0,0);chip.addView(status);head.addView(chip);tile.addView(head);ui.gap(tile,5);
  LinearLayout route=ui.row();LinearLayout points=ui.col();point(points,"A",from,true);ui.gap(points,3);point(points,"B",to,false);route.addView(points,new LinearLayout.LayoutParams(0,-2,1));
  String dest=r.optString("destination").toLowerCase(Locale.ROOT);
  if(a.getResources().getConfiguration().screenWidthDp>=360&&a.getResources().getConfiguration().fontScale<=1.15f&&(dest.contains("aeropuerto")||dest.contains("airport")||dest.contains("punta del este")))route.addView(ui.art(dest.contains("aeropuerto")||dest.contains("airport")?"airport":"coast"),new LinearLayout.LayoutParams(dp(90),dp(59)));
  tile.addView(route);ui.gap(tile,4);
  LinearLayout metrics=ui.row();metrics.addView(ui.glyph("route",GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));out.spinner=new ProgressBar(a,null,android.R.attr.progressBarStyleSmall);out.spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(GREEN));metrics.addView(out.spinner,new LinearLayout.LayoutParams(dp(12),dp(12)));
  out.route=ui.text("Calculando ruta…",11,GREEN,true);out.route.setMaxLines(2);metrics.addView(out.route,new LinearLayout.LayoutParams(0,-2,1));metrics.addView(ui.glyph("person",GREEN),new LinearLayout.LayoutParams(dp(17),dp(17)));metrics.addView(ui.text(r.optInt("passengers",1)+" pax ",11,INK,true));metrics.addView(ui.glyph("bag",GREEN),new LinearLayout.LayoutParams(dp(17),dp(17)));metrics.addView(ui.text(r.optInt("bags",0)+" val.",11,INK,true));tile.addView(metrics);
  String source="Powered by Geoapify · © OpenStreetMap contributors";android.text.SpannableString license=new android.text.SpannableString(source);int geo=source.indexOf("Geoapify"),osm=source.indexOf("© OpenStreetMap");license.setSpan(new android.text.style.URLSpan("https://www.geoapify.com/"),geo,geo+8,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);license.setSpan(new android.text.style.URLSpan("https://www.openstreetmap.org/copyright"),osm,source.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  out.credit=ui.text("",9,MUTED,false);out.credit.setText(BuildConfig.VIA_PREVIEW||BuildConfig.VIA_ONLINE_QA?"Ruta de ensayo":license);out.credit.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());tile.addView(out.credit);ui.gap(tile,5);
  LinearLayout facts=ui.row();out.closure=fact(facts,"clock",cancelled?"Cancelación":"Finalización",closed==null?"Consultar":HistoryPresentation.date(closed),0);fact(facts,"coins","Importe acordado",HistoryPresentation.fare(r),1);fact(facts,"wallet","Método de pago","Sin registro",2);tile.addView(facts);
  closure(out.closure,r,closed,closed==null?"Consultar":null);
  LinearLayout actions=ui.row();actions.addView(ui.action("document","Ver detalle",false,detail),new LinearLayout.LayoutParams(0,dp(44),1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(44),1.2f);p.leftMargin=dp(6);actions.addView(ui.action("document","Ver resumen  →",true,summary),p);ui.append(tile,actions,-2,0);((LinearLayout.LayoutParams)actions.getLayoutParams()).topMargin=dp(5);
  tile.setTag("history-card:"+r.optString("id"));return out;
 }
 void closure(TextView value,JSONObject r,Instant at,String missing){
  value.setText(at==null?(missing==null?"Sin registro":missing):HistoryPresentation.date(at)+(HistoryPresentation.early(r,at)?" *":""));value.setTextColor(HistoryPresentation.early(r,at)?0xff966d25:INK);
  value.setContentDescription((at==null?"Fecha de cierre no disponible":HistoryPresentation.date(at))+(HistoryPresentation.early(r,at)?"; finalización anterior al horario previsto":""));
 }
 DialogSummary summary(JSONObject r,String date,String from,String to,Instant at,Runnable maps){
  LinearLayout body=ui.col();ui.line(body,"Horario programado",11,MUTED,false);ui.line(body,date,15,INK,true);ui.gap(body,7);
  ui.line(body,"Registro de cierre",11,MUTED,false);TextView time=ui.text("",14,INK,true);closure(time,r,at,at==null?"Consultando…":null);body.addView(time);
  TextView note=ui.text(HistoryPresentation.early(r,at)?"Finalización anterior al horario previsto.": "",11,0xff966d25,true);note.setVisibility(HistoryPresentation.early(r,at)?View.VISIBLE:View.GONE);body.addView(note);ui.gap(body,7);
  point(body,"A",from,true);point(body,"B",to,false);ui.gap(body,8);
  ui.line(body,"Importe acordado · UYU",11,MUTED,false);ui.line(body,HistoryPresentation.fare(r),17,GREEN,true);ui.gap(body,4);
  ui.line(body,"Método de pago: sin registro",12,INK,false);ui.line(body,"Resumen informativo. No acredita cobro ni constituye un comprobante fiscal.",11,MUTED,false);
  ui.append(body,ui.action("route","Repetir ruta en Google Maps",true,maps),46,0);
  return new DialogSummary(ui.sheet("Resumen del traslado",r.optString("id"),body),time,note);
 }
 static final class DialogSummary{final android.app.Dialog dialog;final TextView time,note;DialogSummary(android.app.Dialog d,TextView t,TextView n){dialog=d;time=t;note=n;}}
}
