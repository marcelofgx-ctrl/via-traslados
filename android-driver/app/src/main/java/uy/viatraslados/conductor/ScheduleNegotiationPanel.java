package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import android.text.InputType;
import org.json.JSONObject;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ScheduleNegotiationPanel {
 interface Result {void done(boolean ok,String message);}
 interface Submit {void send(JSONObject payload,Result result);}
 private final Activity activity;
 private final JSONObject booking,n;
 private final Submit submit;
 private final Runnable dismissed;
 private final int ink,muted,background,soft,edge,blue,blueBg,green,red,redBg;
 private Dialog dialog;
 private LinearLayout body;
 private boolean sending=false;
 private LocalDate date;
 private LocalTime time;
 private int price;
 private final Locale locale=new Locale("es","UY");
 ScheduleNegotiationPanel(Activity a,JSONObject booking,Submit submit,Runnable dismissed){
  activity=a;this.booking=booking;this.n=booking.optJSONObject("scheduleNegotiation");this.submit=submit;this.dismissed=dismissed;
  boolean dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
  ink=Color.parseColor(dark?"#E6F1EA":"#183A31");muted=Color.parseColor(dark?"#B5C8BD":"#60776B");background=Color.parseColor(dark?"#192821":"#FFFFFF");soft=Color.parseColor(dark?"#263C31":"#EDF5F1");edge=Color.parseColor(dark?"#466456":"#C8DCD2");blue=Color.parseColor(dark?"#B9DFF8":"#285D80");blueBg=Color.parseColor(dark?"#253D50":"#EAF2F9");green=Color.parseColor("#08664F");red=Color.parseColor(dark?"#FFB5BD":"#A62335");redBg=Color.parseColor(dark?"#40282D":"#FFF1F1");
 }
 private int dp(float x){return Math.round(x*activity.getResources().getDisplayMetrics().density);}
 private GradientDrawable bg(int color,int radius,int border){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
 private LinearLayout col(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
 private LinearLayout row(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private void line(LinearLayout p,String s,int size,int color,boolean bold,int gap){TextView t=text(s,size,color,bold);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(gap);p.addView(t,lp);}
 private TextView action(String s,int color,int fill,int border,Runnable run){TextView t=text(s,13,color,true);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));t.setPadding(dp(9),dp(8),dp(9),dp(8));t.setBackground(bg(fill,12,border));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->{if(!sending)run.run();});return t;}
 private void full(LinearLayout p,View v,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(gap);p.addView(v,lp);}
 private void pair(LinearLayout p,View left,View right){LinearLayout r=row();r.addView(left,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(8);r.addView(right,lp);full(p,r,8);}
 private JSONObject original(){return n.optJSONObject("original");}private JSONObject requested(){return n.optJSONObject("requested");}
 private String shortDate(String s){try{return LocalDate.parse(s).format(DateTimeFormatter.ofPattern("EEE d MMM",locale));}catch(Exception e){return s;}}
 private String dateText(JSONObject o){return o==null?"":shortDate(o.optString("date"))+" · "+o.optString("time");}
 private String amount(int n){return "$ "+String.format(locale,"%,d",n)+" UYU";}
 private LinearLayout slot(String label,JSONObject data,boolean proposed){LinearLayout x=col();x.setPadding(dp(10),dp(8),dp(10),dp(8));x.setBackground(bg(proposed?blueBg:soft,11,0));int c=proposed?blue:ink;line(x,label,10,proposed?blue:muted,true,3);line(x,shortDate(data.optString("date")),12,c,true,2);line(x,data.optString("time"),22,c,true,0);return x;}
 private void compare(String label,JSONObject proposed){LinearLayout r=row();r.addView(slot("VIGENTE",original(),false),new LinearLayout.LayoutParams(0,-2,1));TextView arrow=text("→",18,blue,true);arrow.setGravity(Gravity.CENTER);r.addView(arrow,new LinearLayout.LayoutParams(dp(24),-2));r.addView(slot(label,proposed,true),new LinearLayout.LayoutParams(0,-2,1));full(body,r,10);}
 private void begin(String title,String subtitle){body.removeAllViews();line(body,title,20,ink,true,4);line(body,subtitle,12,muted,false,11);}
 void show(){if(n==null||activity.isFinishing())return;dialog=new Dialog(activity);ScrollView scroll=new ScrollView(activity){@Override protected void onMeasure(int w,int h){int max=Math.max(dp(180),activity.getResources().getDisplayMetrics().heightPixels-dp(64));super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));}};body=col();body.setPadding(dp(17),dp(16),dp(17),dp(12));body.setBackground(bg(background,20,edge));scroll.setFillViewport(false);scroll.addView(body);dialog.setContentView(scroll);dialog.setCanceledOnTouchOutside(false);dialog.setOnDismissListener(d->dismissed.run());overview();dialog.show();Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);int width=Math.min(activity.getResources().getDisplayMetrics().widthPixels-dp(24),dp(440));w.setLayout(width,-2);w.setGravity(Gravity.CENTER);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams lp=w.getAttributes();lp.dimAmount=.28f;w.setAttributes(lp);}}
 private void overview(){String state=n.optString("state");JSONObject alternative=n.optJSONObject("alternative");begin("Solicitud de cambio","Traslado "+booking.optString("id"));if(original()==null||requested()==null){line(body,"No hay datos para mostrar.",13,muted,false,8);full(body,action("Cerrar",ink,soft,edge,()->dialog.dismiss()),0);return;}
  compare(alternative==null?"SOLICITADO":"ALTERNATIVA",alternative==null?requested():alternative);
  if("pending_driver".equals(state)){line(body,"El traslado original sigue vigente hasta confirmar.",12,muted,false,10);if(!n.optString("note").isEmpty())line(body,n.optString("note"),13,ink,false,8);pair(body,action("Rechazar",red,redBg,edge,()->confirm(false)),action("Aceptar",Color.WHITE,green,0,()->confirm(true)));full(body,action("Proponer otra fecha u hora  ›",blue,blueBg,edge,this::alternative),8);}
  else {line(body,"pending_passenger".equals(state)?"Esperando respuesta del pasajero":"approved".equals(state)?"Modificación confirmada":"rejected".equals(state)?"Cambio rechazado":"Solicitud cerrada",14,blue,true,8);line(body,"approved".equals(state)?"La reserva contiene la nueva fecha y condiciones.":"Se mantienen las condiciones vigentes.",12,muted,false,8);}
  full(body,action("Cerrar",ink,soft,edge,()->dialog.dismiss()),0);
 }
 private JSONObject payload(String action){JSONObject p=new JSONObject();try{p.put("action",action).put("id",n.optLong("id")).put("revision",n.optLong("revision"));}catch(Exception ignored){}return p;}
 private void confirm(boolean accept){begin(accept?"Confirmar modificación":"Rechazar modificación",accept?"La fecha solicitada será la nueva fecha del traslado.":"Se conservará la reserva original.");compare(accept?"NUEVO HORARIO":"SOLICITADO",requested());line(body,"Importe original: "+amount(original().optInt("price")),13,ink,true,8);pair(body,action("Volver",ink,soft,edge,this::overview),action(accept?"Confirmar cambio":"Rechazar",accept?Color.WHITE:red,accept?green:redBg,accept?0:edge,()->send(payload(accept?"accept":"reject"),accept?"Cambio confirmado":"Cambio rechazado")));}
 private void alternative(){try{date=LocalDate.parse(requested().optString("date"));time=LocalTime.parse(requested().optString("time"));}catch(Exception ex){date=LocalDate.now(ZoneId.of("America/Montevideo")).plusDays(1);time=LocalTime.of(12,0);}price=original().optInt("price");renderAlternative();}
 private void renderAlternative(){begin("Proponer alternativa","Elegí cuándo tenés disponibilidad.");compare("SOLICITADO",requested());
  final TextView summary=text("Tu propuesta · "+date.format(DateTimeFormatter.ofPattern("EEE d MMM",locale))+" · "+time,14,green,true);
  TextView dateButton=action("Fecha\n"+date.format(DateTimeFormatter.ofPattern("EEE d MMM",locale)),blue,blueBg,edge,()->chooseDate());
  TextView timeButton=action("Hora\n"+time,blue,blueBg,edge,()->chooseTime());
  pair(body,dateButton,timeButton);summary.setPadding(dp(10),dp(10),dp(10),dp(10));summary.setBackground(bg(soft,11,0));full(body,summary,10);
  line(body,"Importe original · "+amount(price),12,muted,true,5);EditText fare=new EditText(activity);fare.setSingleLine();fare.setTextColor(ink);fare.setInputType(InputType.TYPE_CLASS_NUMBER);fare.setText(String.valueOf(price));fare.setTextSize(16);fare.setBackground(bg(soft,10,edge));fare.setPadding(dp(10),dp(8),dp(10),dp(8));fare.setContentDescription("Importe propuesto en pesos uruguayos");full(body,fare,8);
  EditText note=new EditText(activity);note.setTextColor(ink);note.setHintTextColor(muted);note.setTextSize(13);note.setHint("Mensaje opcional al pasajero");note.setMaxLines(2);note.setBackground(bg(soft,10,edge));note.setPadding(dp(10),dp(7),dp(10),dp(7));full(body,note,8);
  line(body,"La reserva original permanece vigente hasta la aceptación del pasajero.",12,muted,false,9);
  pair(body,action("Volver",ink,soft,edge,this::overview),action("Enviar propuesta",Color.WHITE,green,0,()->{try{int p=Integer.parseInt(fare.getText().toString());if(p<1||p>10000000)throw new Exception();JSONObject x=payload("counter").put("date",date.toString()).put("time",time.format(DateTimeFormatter.ofPattern("HH:mm"))).put("price",p).put("note",note.getText().toString().trim());send(x,"Propuesta enviada");}catch(Exception e){fare.setError("Revisá el importe");}}));
 }
 private void chooseDate(){final LocalDate[] month={date.withDayOfMonth(1)},pick={date};Dialog d=new Dialog(activity);LinearLayout c=col();c.setPadding(dp(12),dp(12),dp(12),dp(12));c.setBackground(bg(background,18,edge));d.setContentView(c);Runnable[] render={null};render[0]=()->{c.removeAllViews();line(c,"Nueva fecha",18,ink,true,7);LinearLayout h=row();h.addView(action("‹",blue,soft,edge,()->{month[0]=month[0].minusMonths(1);render[0].run();}),new LinearLayout.LayoutParams(dp(44),-2));TextView m=text(month[0].format(DateTimeFormatter.ofPattern("MMMM yyyy",locale)),14,ink,true);m.setGravity(Gravity.CENTER);h.addView(m,new LinearLayout.LayoutParams(0,-2,1));h.addView(action("›",blue,soft,edge,()->{month[0]=month[0].plusMonths(1);render[0].run();}),new LinearLayout.LayoutParams(dp(44),-2));full(c,h,8);LinearLayout week=row();for(String day:new String[]{"L","M","M","J","V","S","D"}){TextView t=text(day,11,muted,true);t.setGravity(Gravity.CENTER);week.addView(t,new LinearLayout.LayoutParams(0,dp(24),1));}c.addView(week);
  int offset=month[0].getDayOfWeek().getValue()-1;LocalDate today=LocalDate.now(ZoneId.of("America/Montevideo"));for(int i=0;i<6;i++){LinearLayout r=row();for(int j=0;j<7;j++){int day=i*7+j-offset+1;TextView v=text(day<1||day>month[0].lengthOfMonth()?"":String.valueOf(day),13,ink,true);v.setGravity(Gravity.CENTER);if(day>=1&&day<=month[0].lengthOfMonth()){LocalDate x=month[0].withDayOfMonth(day);if(x.isBefore(today)){v.setTextColor(muted);v.setAlpha(.4f);}else{v.setBackground(bg(x.equals(pick[0])?green:soft,10,0));if(x.equals(pick[0]))v.setTextColor(Color.WHITE);v.setOnClickListener(z->{pick[0]=x;render[0].run();});}}LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(38),1);lp.setMargins(dp(1),dp(1),dp(1),dp(1));r.addView(v,lp);}c.addView(r);}pair(c,action("Cancelar",ink,soft,edge,d::dismiss),action("Confirmar",Color.WHITE,green,0,()->{date=pick[0];d.dismiss();renderAlternative();}));};render[0].run();d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(Math.min(dp(352),activity.getResources().getDisplayMetrics().widthPixels-dp(20)),-2);}}
 private void chooseTime(){Dialog d=new Dialog(activity);LinearLayout c=col();c.setPadding(dp(15),dp(14),dp(15),dp(10));c.setBackground(bg(background,18,edge));line(c,"Nueva hora",18,ink,true,6);line(c,"Formato 24 horas",12,muted,false,8);LinearLayout r=row();NumberPicker hours=new NumberPicker(activity),minutes=new NumberPicker(activity);hours.setMinValue(0);hours.setMaxValue(23);minutes.setMinValue(0);minutes.setMaxValue(59);hours.setFormatter(x->String.format(Locale.US,"%02d",x));minutes.setFormatter(x->String.format(Locale.US,"%02d",x));hours.setValue(time.getHour());minutes.setValue(time.getMinute());r.addView(hours,new LinearLayout.LayoutParams(0,dp(125),1));TextView colon=text(":",24,blue,true);r.addView(colon);r.addView(minutes,new LinearLayout.LayoutParams(0,dp(125),1));c.addView(r);pair(c,action("Cancelar",ink,soft,edge,d::dismiss),action("Confirmar",Color.WHITE,green,0,()->{hours.clearFocus();minutes.clearFocus();time=LocalTime.of(hours.getValue(),minutes.getValue());d.dismiss();renderAlternative();}));d.setContentView(c);d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(Math.min(dp(340),activity.getResources().getDisplayMetrics().widthPixels-dp(20)),-2);}}
 private void send(JSONObject p,String title){if(sending)return;sending=true;dialog.setCancelable(false);line(body,"Procesando…",12,muted,false,5);submit.send(p,(ok,message)->{if(!dialog.isShowing())return;sending=false;dialog.setCancelable(true);if(!ok){line(body,message==null||message.isEmpty()?"No se pudo completar. Actualizá la reserva.":message,13,red,true,5);return;}begin(title,"La modificación se registró correctamente.");line(body,"counter".equals(p.optString("action"))?"Esperando respuesta del pasajero. La reserva original continúa vigente.":"accept".equals(p.optString("action"))?"La nueva fecha y hora quedaron registradas.":"Se mantienen las condiciones originales.",13,muted,false,12);full(body,action("Entendido",Color.WHITE,green,0,()->dialog.dismiss()),0);});}
}
