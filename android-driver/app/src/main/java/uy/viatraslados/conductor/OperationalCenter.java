package uy.viatraslados.conductor;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.Locale;

/** Compact administrative screens; authorization is enforced independently by the API. */
final class OperationalCenter {
 interface Reply{void call(int code,String body,String error);}
 interface Api{void call(String method,String path,JSONObject payload,Reply reply);}
 interface Guard{boolean valid();}
 private static final int INK=0xff243d49,MUTED=0xff557382,PETROL=0xff245d76,BORDER=0xffd4e1e7;
 private final Activity a;
 private OperationalCenter(Activity a){this.a=a;}
 private int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private LinearLayout column(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
 private LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 private TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private void line(LinearLayout l,String s,float size,int color,boolean bold,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(gap);l.addView(text(s,size,color,bold),p);}
 private GradientDrawable bg(int c,int radius,int border){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
 private GradientDrawable gradient(){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff319c9f,0xff176d80,0xff173e59});g.setCornerRadius(dp(10));g.setStroke(dp(1),0xff87b8c1);return g;}
 private Button button(String title,boolean primary,Runnable run){Button b=new Button(a);b.setText(title);b.setAllCaps(false);b.setTextSize(13);b.setMinWidth(0);b.setPadding(dp(8),0,dp(8),0);b.setTextColor(primary?Color.WHITE:PETROL);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setStateListAnimator(null);b.setElevation(0);b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x220b6174),primary?gradient():bg(Color.WHITE,9,BORDER),null));b.setOnClickListener(v->run.run());return b;}
 private void space(LinearLayout l,int n){l.addView(new View(a),new LinearLayout.LayoutParams(1,dp(n)));}
 private LinearLayout card(){LinearLayout l=column();l.setBackground(bg(Color.WHITE,10,BORDER));l.setPadding(dp(12),dp(12),dp(12),dp(12));return l;}
 private void append(LinearLayout parent,View view,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(gap);parent.addView(view,p);}
 private void toast(String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
 static void preparation(Activity a,LinearLayout[] sections,Dialog panel,Api api,Guard guard){new OperationalCenter(a).prepare(sections,panel,api,guard);}
 private void prepare(LinearLayout[] sections,Dialog panel,Api api,Guard guard){
  LinearLayout body=sections[0],footer=sections[1];line(body,"Consultando configuración general…",13,MUTED,false,0);
  api.call("GET","/api/staff/trip-preparation",null,(code,response,error)->{
   if(!guard.valid())return;body.removeAllViews();footer.removeAllViews();
   if(code!=200){line(body,"No se pudo consultar la configuración general.",14,0xffa35448,true,8);return;}
   try{
    JSONObject config=new JSONObject(response).getJSONObject("config");TripReminderNotice.applyGlobal(a,config);long revision=config.getLong("revision");
    line(body,"Preparación de traslados",19,INK,true,4);line(body,"Los avisos no inician el traslado. La aproximación es estimada, sin tráfico en vivo.",12,MUTED,false,12);
    String[] keys={"first","second","travel","margin"},labels={"Primer aviso","Segundo aviso","Aproximación estimada","Margen de seguridad"},hints={"Recordatorio inicial","Recordatorio próximo","Tiempo de referencia manual","Antelación adicional"};
    EditText[] fields=new EditText[4];LinearLayout group=null;
    for(int i=0;i<4;i++){
     if(i%2==0){group=card();line(group,i==0?"Avisos anticipados":"Planificación de salida",15,PETROL,true,10);append(body,group,9);}
     LinearLayout entry=row(),words=column();line(words,labels[i],14,INK,true,2);line(words,hints[i],11,MUTED,false,0);entry.addView(words,new LinearLayout.LayoutParams(0,-2,1));
     EditText field=new EditText(a);field.setSingleLine(true);field.setInputType(InputType.TYPE_CLASS_NUMBER);field.setTextSize(16);field.setTextColor(INK);field.setGravity(Gravity.CENTER);field.setText(""+config.getInt(keys[i]));field.setContentDescription(labels[i]+" en minutos");field.setBackground(bg(0xffedf3f7,8,0xffcadde5));fields[i]=field;entry.addView(field,new LinearLayout.LayoutParams(dp(62),dp(48)));entry.addView(text(" min",12,MUTED,false));group.addView(entry);space(group,7);
    }
    TextView total=text("",15,PETROL,true);body.addView(total);Runnable recalc=()->{try{total.setText("Antelación total sugerida: "+(Integer.parseInt(fields[2].getText().toString())+Integer.parseInt(fields[3].getText().toString()))+" min");}catch(Exception e){total.setText("Antelación total sugerida: —");}};
    android.text.TextWatcher watcher=new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){recalc.run();}public void afterTextChanged(android.text.Editable s){}};
    fields[2].addTextChangedListener(watcher);fields[3].addTextChangedListener(watcher);recalc.run();space(body,10);line(body,"Configuración global · Aplicable a todos los conductores",13,PETROL,true,10);
    Button save=button("Guardar configuración",true,()->{});footer.addView(save,new LinearLayout.LayoutParams(-1,dp(49)));
    save.setOnClickListener(v->{try{
     if(!guard.valid())return;JSONObject payload=new JSONObject().put("revision",revision);for(int i=0;i<4;i++)payload.put(keys[i],Integer.parseInt(fields[i].getText().toString()));
     int f=payload.getInt("first"),s=payload.getInt("second"),t=payload.getInt("travel"),m=payload.getInt("margin");
     if(f<=s||s<1||f>1440||t<0||t>720||m<0||m>120)throw new IllegalArgumentException();
     save.setEnabled(false);api.call("PATCH","/api/staff/trip-preparation",payload,(status,result,reason)->{
      if(!guard.valid())return;if(status==200){try{if(!TripReminderNotice.applyGlobal(a,new JSONObject(result).getJSONObject("config")))throw new Exception();panel.dismiss();toast("Configuración general guardada.");}catch(Exception e){save.setEnabled(true);toast("No se pudo confirmar la configuración.");}}
      else{save.setEnabled(true);toast(reason.isEmpty()?"No se pudo guardar la configuración.":reason);}
     });
    }catch(Exception e){toast("Revisá los minutos: el primer aviso debe ser mayor al segundo.");}});
   }catch(Exception e){line(body,"Configuración inválida.",14,0xffa35448,true,0);}
  });
 }
 static void reservations(Activity a,LinearLayout[] sections,Dialog panel,Api api,Guard guard){new OperationalCenter(a).listReservations(sections,api,guard);}
 private void listReservations(LinearLayout[] sections,Api api,Guard guard){
  LinearLayout body=sections[0];sections[1].setVisibility(View.GONE);
  String[] keys={"current","running","history","cancelled"},labels={"Vigentes","En curso","Históricas","Canceladas"};int[] colors={0xffb4dfef,0xff8fe5c4,0xffd4e3ec,0xffedb7a7};
  TextView[] counts=new TextView[4];LinearLayout metrics=row();metrics.setPadding(dp(4),dp(13),dp(4),dp(13));metrics.setBackground(gradient());append(body,metrics,9);
  String[] group={"all"},searchTerm={""};int[] page={0},generation={0};LinearLayout filter=row();Button all=button("Todas",false,()->{});filter.addView(all,new LinearLayout.LayoutParams(-1,dp(44)));append(body,filter,7);
  LinearLayout searchLine=row();EditText query=new EditText(a);query.setSingleLine(true);query.setTextSize(13);query.setTextColor(INK);query.setHintTextColor(MUTED);query.setHint("Pasajero, conductor, reserva…");query.setPadding(dp(10),0,dp(8),0);query.setBackground(bg(Color.WHITE,9,BORDER));searchLine.addView(query,new LinearLayout.LayoutParams(0,dp(48),1));Button search=button("Buscar",true,()->{});LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(84),dp(48));sp.leftMargin=dp(5);searchLine.addView(search,sp);append(body,searchLine,10);
  TextView heading=text("TODAS LAS RESERVAS",12,0xff476a7e,true);body.addView(heading);space(body,7);LinearLayout list=column();body.addView(list);Runnable[] loader={null};
  loader[0]=()->{
   if(!guard.valid())return;int request=++generation[0];list.removeAllViews();line(list,"Consultando reservas…",13,MUTED,false,0);
   api.call("GET","/api/admin/reservation-center?group="+group[0]+"&page="+page[0]+"&q="+Uri.encode(searchTerm[0]),null,(code,response,error)->{
    if(!guard.valid()||request!=generation[0])return;list.removeAllViews();
    if(code!=200){line(list,error.isEmpty()?"No se pudieron consultar las reservas.":error,13,0xffa35448,false,8);return;}
    try{
     JSONObject data=new JSONObject(response),totals=data.getJSONObject("counts");JSONArray rows=data.getJSONArray("rows");for(int i=0;i<4;i++)counts[i].setText(""+totals.optInt(keys[i]));String month="";
     for(int i=0;i<rows.length();i++){JSONObject item=rows.getJSONObject(i);String date=item.optString("date"),next=date.length()>=7?date.substring(0,7):"";if(!next.equals(month)){month=next;line(list,monthLabel(month),12,0xff476a7e,true,6);}append(list,reservationRow(item,()->{if(guard.valid())record(item);}),7);}
     if(rows.length()==0)line(list,"No hay reservas para este filtro.",14,MUTED,false,9);
     LinearLayout nav=row();if(page[0]>0)nav.addView(button("Anterior",false,()->{page[0]--;loader[0].run();}),new LinearLayout.LayoutParams(0,dp(44),1));
     if(data.optBoolean("hasMore"))nav.addView(button("Siguiente",false,()->{page[0]++;loader[0].run();}),new LinearLayout.LayoutParams(0,dp(44),1));append(list,nav,6);line(list,"Página "+(page[0]+1)+" · Datos del servidor",11,MUTED,false,0);
    }catch(Exception e){line(list,"Respuesta de reservas inválida.",13,0xffa35448,false,0);}
   });
  };
  for(int i=0;i<4;i++){final int ix=i;LinearLayout metric=column();metric.setGravity(Gravity.CENTER);TextView number=text("—",23,Color.WHITE,true);number.setGravity(Gravity.CENTER);counts[i]=number;metric.addView(number);TextView caption=text(labels[i],10,colors[i],false);caption.setGravity(Gravity.CENTER);metric.addView(caption);metric.setContentDescription(labels[i]+", filtrar reservas");metric.setFocusable(true);metric.setOnClickListener(v->{group[0]=keys[ix];page[0]=0;heading.setText(labels[ix].toUpperCase(Locale.ROOT));loader[0].run();});metrics.addView(metric,new LinearLayout.LayoutParams(0,-2,1));}
  all.setOnClickListener(v->{group[0]="all";page[0]=0;heading.setText("TODAS LAS RESERVAS");loader[0].run();});
  Runnable doSearch=()->{String s=query.getText().toString().trim();if(s.length()>100){toast("La búsqueda admite hasta 100 caracteres.");return;}searchTerm[0]=s;page[0]=0;loader[0].run();};search.setOnClickListener(v->doSearch.run());query.setOnEditorActionListener((v,action,event)->{doSearch.run();return true;});loader[0].run();
 }
 private static String monthLabel(String y){try{return java.time.YearMonth.parse(y).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",new Locale("es","UY"))).toUpperCase(Locale.ROOT);}catch(Exception e){return y;}}
 static String status(String s){switch(s){case "requested":return "Pendiente";case "quoted":return "Cotizada";case "accepted":return "Aceptada";case "confirmed":return "Confirmada";case "en_route":return "En recogida";case "arrived":return "En origen";case "in_progress":return "En viaje";case "completed":return "Finalizada";case "cancelled":return "Cancelada";default:return "Estado desconocido";}}
 private static String price(JSONObject item){return item.isNull("priceUyu")?"Sin cotizar":"$ "+String.format(new Locale("es","UY"),"%,d",item.optInt("priceUyu"));}
 private LinearLayout reservationRow(JSONObject item,Runnable open){
  LinearLayout card=row();card.setPadding(dp(8),dp(8),dp(8),dp(8));card.setBackground(bg(Color.WHITE,10,BORDER));
  LinearLayout date=column();date.setGravity(Gravity.CENTER);date.setPadding(dp(3),dp(4),dp(3),dp(4));date.setBackground(bg(0xffedf3f7,7,0xffdee8ee));String raw=item.optString("date");TextView day=text(raw.length()==10?raw.substring(8):"—",23,0xff285a73,true);day.setGravity(Gravity.CENTER);date.addView(day);TextView clock=text(item.optString("time"),11,PETROL,true);clock.setGravity(Gravity.CENTER);date.addView(clock);card.addView(date,new LinearLayout.LayoutParams(dp(48),-2));
  LinearLayout info=column();LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,-2,1);ip.leftMargin=dp(8);TextView name=text(item.optString("name","Pasajero"),14,INK,true);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(name);TextView route=text(item.optString("origin")+" → "+item.optString("destination"),11,MUTED,false);route.setMaxLines(2);route.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(route);space(info,4);
  String state=item.optString("status");int tint="cancelled".equals(state)?0xffa35448:"completed".equals(state)?0xff536b80:"requested".equals(state)?0xff966d25:"quoted".equals(state)?0xff376b9b:0xff197763;
  LinearLayout bottom=row();TextView chip=text(status(state),10,tint,true);chip.setPadding(dp(6),dp(4),dp(6),dp(4));chip.setBackground(bg((tint&0xffffff)|0x19000000,6,0));bottom.addView(chip);TextView amount=text(price(item),12,0xff254f65,true);amount.setGravity(Gravity.END);bottom.addView(amount,new LinearLayout.LayoutParams(0,-2,1));info.addView(bottom);card.addView(info,ip);TextView arrow=text("›",23,0xff668493,false);arrow.setGravity(Gravity.CENTER);card.addView(arrow,new LinearLayout.LayoutParams(dp(20),dp(48)));card.setFocusable(true);card.setOnClickListener(v->open.run());return card;
 }
 private void record(JSONObject item){
  LinearLayout detail=card();line(detail,item.optString("id"),11,MUTED,false,5);line(detail,item.optString("name"),18,INK,true,8);line(detail,item.optString("date")+" · "+item.optString("time"),14,PETROL,true,8);line(detail,item.optString("origin")+" → "+item.optString("destination"),13,INK,false,8);line(detail,"Conductor: "+(item.isNull("driverName")?"Sin asignar":item.optString("driverName")),13,MUTED,false,5);line(detail,price(item)+" UYU",13,INK,true,8);line(detail,"Consulta administrativa · Correcciones y eliminaciones aún no habilitadas.",12,MUTED,false,0);
  new AlertDialog.Builder(a).setTitle(status(item.optString("status"))).setView(detail).setPositiveButton("Cerrar",null).show();
 }
}
