package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.*;
import org.json.*;
import java.util.Locale;

/** Founder-only overview. A fixed viewport; detailed history stays on separate pages. */
final class TrafficOverview {
 interface Reply {void done(int code,String body,String error);}
 interface Api {void call(String path,Reply reply);}
 interface Guard {boolean valid();}
 interface Open {void open(String period);}
 private final Activity a;private final Api api;private final Guard guard;private final Open geo,ips,alerts;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final boolean dark;private final int ink,muted,teal,surface,line,soft;private final boolean compact;
 private static final String[] PERIODS={"1h","today","24h","7d","30d"};
 private static final String[] LABELS={"Última hora","Hoy","Últimas 24 horas","Últimos 7 días","Últimos 30 días"};
 private int period=2,sequence;private boolean busy;
 private Dialog dialog;private LinearLayout root,metrics,infra,countries,security;private TextView filter,status,updated,refresh;
 TrafficOverview(Activity a,Api api,Guard guard,Open geo,Open ips,Open alerts){this.a=a;this.api=api;this.guard=guard;this.geo=geo;this.ips=ips;this.alerts=alerts;
  Configuration c=a.getResources().getConfiguration();dark=(c.uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;compact=c.screenHeightDp<700||c.fontScale>1.2f;
  ink=dark?0xffecf7f5:0xff14282e;muted=dark?0xffa9bdc3:0xff556d72;teal=dark?0xff91ded1:0xff006b62;surface=dark?0xff20383f:0xfffcfefd;line=dark?0xff3b575d:0xffd8e9e4;soft=dark?0xff25494a:0xffe2f4ed;}
 private int dp(float v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
 private LinearLayout col(){LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.VERTICAL);return v;}
 private LinearLayout row(){LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
 private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private GradientDrawable bg(int first,int last,int radius,int border){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{first,last});d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
 private LinearLayout panel(){LinearLayout v=col();v.setPadding(dp(10),dp(compact?6:8),dp(10),dp(compact?6:8));v.setBackground(bg(surface,dark?0xff263f45:0xffedf8f4,14,line));v.setElevation(dp(1));return v;}
 private void add(LinearLayout v,View child,int height,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?height:dp(height));p.topMargin=dp(top);v.addView(child,p);}
 private void weight(LinearLayout v,View child,float w){v.addView(child,new LinearLayout.LayoutParams(0,-1,w));}
 private View icon(String kind,int size){FrameLayout v=new FrameLayout(a);v.setBackground(bg(soft,soft,9,0));v.addView(new AlertGlyph(a,kind,teal),new FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER));return v;}
 private void title(LinearLayout panel,String symbol,String label){LinearLayout r=row();r.addView(icon(symbol,17),new LinearLayout.LayoutParams(dp(26),dp(26)));TextView t=text(label,15,ink,true);t.setPadding(dp(7),0,0,0);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));panel.addView(r);}
 private TextView action(String title,Runnable run){TextView t=text(title,13,teal,true);t.setGravity(Gravity.CENTER_VERTICAL);t.setOnClickListener(v->{if(active())run.run();});t.setFocusable(true);t.setContentDescription(title);return t;}
 private boolean active(){return dialog!=null&&dialog.isShowing()&&guard.valid();}
 private final Runnable tick=new Runnable(){public void run(){if(!active())return;load();handler.postDelayed(this,60000);}};
 void show(){if(!guard.valid())return;dialog=new Dialog(a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  root=col();root.setPadding(dp(10),dp(8),dp(10),dp(8));root.setBackground(bg(dark?0xff10272e:0xfff8fcfb,dark?0xff1b343a:0xffe7f4ef,0,0));
  LinearLayout header=row();TextView back=action("‹",()->dialog.dismiss());back.setTextSize(28);back.setGravity(Gravity.CENTER);back.setContentDescription("Volver");header.addView(back,new LinearLayout.LayoutParams(dp(34),dp(44)));LinearLayout words=col();words.addView(text("Tráfico y seguridad",20,ink,true));words.addView(text("Centro de control · Vía Traslados",11,muted,false));header.addView(words,new LinearLayout.LayoutParams(0,-2,1));ImageView logo=new ImageView(a);logo.setImageResource(R.drawable.driver_icon);header.addView(logo,new LinearLayout.LayoutParams(dp(33),dp(33)));add(root,header,-2,0);
  LinearLayout controls=row();controls.setBackground(bg(surface,soft,12,line));controls.setPadding(dp(9),0,dp(7),0);filter=action(LABELS[period]+"  ▾",this::selectPeriod);controls.addView(filter,new LinearLayout.LayoutParams(0,dp(42),1));refresh=action("↻",this::load);refresh.setTextSize(22);refresh.setGravity(Gravity.CENTER);refresh.setContentDescription("Actualizar estadísticas");controls.addView(refresh,new LinearLayout.LayoutParams(dp(44),dp(42)));add(root,controls,44,6);
  metrics=col();add(root,metrics,-2,6);
  infra=panel();add(root,infra,-2,6);
  countries=panel();add(root,countries,-2,6);
  security=panel();add(root,security,-2,6);
  status=text("Consultando estadísticas…",11,muted,false);status.setMaxLines(2);add(root,status,-2,6);
  updated=text("Última consulta: —",10,muted,false);add(root,updated,-2,3);
  dialog.setContentView(root);dialog.setOnDismissListener(v->{sequence++;handler.removeCallbacks(tick);});dialog.show();Window w=dialog.getWindow();if(w!=null)w.setLayout(-1,-1);
  render(null);handler.post(tick);
 }
 private void selectPeriod(){PopupMenu menu=new PopupMenu(a,filter);for(int i=0;i<LABELS.length;i++)menu.getMenu().add(0,i,i,LABELS[i]);menu.setOnMenuItemClickListener(item->{period=item.getItemId();filter.setText(LABELS[period]+"  ▾");sequence++;busy=false;render(null);updated.setText("Última consulta: —");load();return true;});menu.show();}
 private void load(){if(!active()||busy)return;busy=true;int request=++sequence;String p=PERIODS[period];status.setText("Actualizando…");api.call("/api/admin/traffic/summary?period="+p,(code,body,error)->{
  if(!active()||request!=sequence)return;busy=false;
  if(code!=200){status.setText("No se pudo actualizar · tocá ↻ para reintentar");return;}
  try{JSONObject data=new JSONObject(body);render(data);String date=data.optString("updatedAt");try{date=java.time.Instant.parse(date).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm:ss"));}catch(Exception e){date="—";}updated.setText("Última consulta: "+date+" UYT");status.setText(data.optJSONObject("ip")!=null&&data.optJSONObject("ip").optBoolean("budgetReached")?"Límite diario alcanzado · registro parcial":"RUM estimado · registro técnico parcial");}
  catch(Exception e){status.setText("Respuesta no disponible · tocá ↻");}
 });}
 private String val(JSONObject o,String k){return o==null||o.isNull(k)||!o.has(k)?"—":java.text.NumberFormat.getIntegerInstance(new Locale("es","UY")).format(o.optLong(k));}
 private JSONObject obj(JSONObject o,String k){return o==null?null:o.optJSONObject(k);}
 private LinearLayout metric(String glyph,String value,String label){LinearLayout p=row();p.setPadding(dp(7),dp(5),dp(7),dp(5));p.setBackground(bg(surface,soft,12,line));p.addView(icon(glyph,20),new LinearLayout.LayoutParams(dp(32),dp(32)));LinearLayout words=col();words.setPadding(dp(7),0,0,0);words.addView(text(value,22,ink,true));TextView l=text(label,11,muted,false);l.setMaxLines(2);words.addView(l);p.addView(words,new LinearLayout.LayoutParams(0,-2,1));return p;}
 private void pair(View x,View y){LinearLayout r=row();weight(r,x,1);View gap=new View(a);r.addView(gap,new LinearLayout.LayoutParams(dp(6),1));weight(r,y,1);add(metrics,r,compact?51:57,5);}
 private void render(JSONObject data){metrics.removeAllViews();infra.removeAllViews();countries.removeAllViews();security.removeAllViews();JSONObject c=obj(data,"commercial"),tech=obj(data,"technical"),ip=obj(data,"ip"),loc=obj(data,"countries");JSONArray list=loc==null?null:loc.optJSONArray("items");
  pair(metric("screen",val(c,"visits"),"Visitas estimadas"),metric("people",val(ip,"unique"),"IPs únicas observadas"));pair(metric("globe",list==null?"—":String.valueOf(list.length()),"Países RUM"),metric("layers",val(c,"pageviews"),"Páginas vistas"));
  title(infra,"layers","Infraestructura");LinearLayout h=row();TextView l=text("Worker",11,muted,false);h.addView(l,new LinearLayout.LayoutParams(0,-2,1));TextView q=text("Solicitudes",11,muted,false);q.setGravity(Gravity.END);h.addView(q,new LinearLayout.LayoutParams(dp(94),-2));TextView e=text("Errores",11,muted,false);e.setGravity(Gravity.END);h.addView(e,new LinearLayout.LayoutParams(dp(64),-2));add(infra,h,-2,4);infraLine("Web",obj(tech,"web"));infraLine("API",obj(tech,"api"));
  title(countries,"globe","Países");StringBuilder preview=new StringBuilder();if(list!=null)for(int i=0;i<Math.min(2,list.length());i++){JSONObject o=list.optJSONObject(i);if(o==null)continue;if(preview.length()>0)preview.append("   ·   ");String cc=o.optString("country","XX");preview.append("XX".equals(cc)?"Desconocido":new Locale("",cc).getDisplayCountry(new Locale("es","UY"))).append(" ").append(val(o,"visits"));}
  TextView countryText=text(preview.length()==0?(list==null?"Datos RUM no disponibles":"Sin visitas RUM registradas"):preview.toString(),12,muted,false);countryText.setMaxLines(1);countryText.setEllipsize(android.text.TextUtils.TruncateAt.END);add(countries,countryText,-2,4);TextView ge=action("Acceso geográfico   ›",()->geo.open(PERIODS[period]));ge.setGravity(Gravity.CENTER);ge.setBackground(bg(soft,soft,10,0));add(countries,ge,40,6);
  title(security,"shield","Seguridad");add(security,text("IPs recurrentes: "+val(ip,"recurrentIps"),13,ink,true),-2,4);LinearLayout actions=row();TextView ia=action("Actividad por IP  ›",()->ips.open(PERIODS[period]));ia.setGravity(Gravity.CENTER);ia.setBackground(bg(soft,soft,10,0));weight(actions,ia,1);actions.addView(new View(a),new LinearLayout.LayoutParams(dp(6),1));TextView al=action("Alertas  ›",()->alerts.open(PERIODS[period]));al.setGravity(Gravity.CENTER);al.setBackground(bg(soft,soft,10,0));weight(actions,al,1);add(security,actions,42,6);
 }
 private void infraLine(String name,JSONObject o){LinearLayout r=row();r.addView(text(name,13,ink,true),new LinearLayout.LayoutParams(0,-2,1));TextView count=text(val(o,"requests"),14,ink,true);count.setGravity(Gravity.END);r.addView(count,new LinearLayout.LayoutParams(dp(94),-2));TextView err=text(val(o,"errors"),13,o!=null&&o.optLong("errors")>0?(dark?0xffffb5a9:0xffb63b2f):teal,true);err.setGravity(Gravity.END);r.addView(err,new LinearLayout.LayoutParams(dp(64),-2));add(infra,r,24,1);}
}
