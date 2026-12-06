package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

final class GeoDashboard {
 interface Done {void done(int code,String body,String error);}
 interface Api {void call(String method,String path,JSONObject data,Done done);}
 interface Guard {boolean valid();}
 final Activity a;final Api api;final Guard guard;final String period;final boolean dark;
 final int ink,muted,base,border,teal;Dialog screen;LinearLayout root,content;boolean loading;
 JSONArray items=new JSONArray();boolean verified,writeEnabled;String inventory="not_collected",revision="";int page=0;
 GeoDashboard(Activity a,Api api,Guard guard,String period){this.a=a;this.api=api;this.guard=guard;this.period=period;dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;ink=dark?0xffeaf5f6:0xff142b39;muted=dark?0xffa8c0c6:0xff526b75;base=dark?0xff13262f:0xffedf8f6;border=dark?0xff35535c:0xffcce0df;teal=dark?0xff8fded0:0xff006d70;}
 int dp(float v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
 LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 GradientDrawable bg(int from,int to,int radius,int edge){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{from,to});d.setCornerRadius(dp(radius));if(edge!=0)d.setStroke(dp(1),edge);return d;}
 void box(LinearLayout l,int tint,int pad){l.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));l.setBackground(bg(dark?0xff1b3039:Color.WHITE,dark?0xff213942:tint,13,border));}
 void add(LinearLayout p,View v,int h,int gap){LinearLayout.LayoutParams q=new LinearLayout.LayoutParams(-1,h<0?h:dp(h));q.topMargin=dp(gap);p.addView(v,q);}
 void line(LinearLayout l,String s,int size,int color,boolean bold){l.addView(text(s,size,color,bold));}
 TextView action(String s,boolean primary,Runnable f){TextView t=text(s,14,primary?Color.WHITE:teal,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(6),0,dp(6),0);t.setBackground(primary?bg(0xff169d97,0xff08485e,12,0):bg(dark?0xff1b3039:Color.WHITE,base,12,border));t.setOnClickListener(v->f.run());t.setFocusable(true);return t;}
 void show(){if(!guard.valid())return;screen=new Dialog(a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);root=col();root.setPadding(dp(12),dp(10),dp(12),dp(10));root.setBackground(bg(dark?0xff10232b:0xfffafefd,base,0,0));LinearLayout brand=row();ImageView logo=new ImageView(a);logo.setImageResource(R.drawable.driver_icon);brand.addView(logo,new LinearLayout.LayoutParams(dp(36),dp(36)));TextView name=text("  Vía Traslados",19,ink,true);brand.addView(name,new LinearLayout.LayoutParams(0,-2,1));brand.addView(action("↻",false,()->load()),new LinearLayout.LayoutParams(dp(44),dp(40)));add(root,brand,42,0);
 LinearLayout header=row();TextView back=action("‹",false,()->screen.dismiss());header.addView(back,new LinearLayout.LayoutParams(dp(35),dp(42)));LinearLayout title=col();title.setPadding(dp(8),0,0,0);line(title,"Acceso geográfico",22,ink,true);line(title,"Control por país · Últimas "+("24h".equals(period)?"24 h":period),12,muted,false);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));add(root,header,54,3);
 content=col();root.addView(content,new LinearLayout.LayoutParams(-1,0,1));screen.setContentView(root);screen.show();if(screen.getWindow()!=null)screen.getWindow().setLayout(-1,-1);load();}
 boolean live(){return screen!=null&&screen.isShowing()&&guard.valid();}
 void load(){if(!live()||loading)return;loading=true;content.removeAllViews();line(content,"Consultando actividad y reglas…",14,muted,false);api.call("GET","/api/admin/traffic/geo?period="+period,null,(code,body,error)->{loading=false;if(!live())return;try{if(code!=200)throw new Exception();JSONObject j=new JSONObject(body);items=j.optJSONArray("items");if(items==null)items=new JSONArray();verified="verified".equals(j.optString("policyState"));writeEnabled=verified&&j.optBoolean("writeEnabled");inventory=j.optString("state");revision=j.optString("revision");page=0;render();}catch(Exception e){content.removeAllViews();line(content,"Datos geográficos no disponibles",16,ink,true);line(content,"No se pudo verificar la fuente. No se modificó ninguna regla.",13,muted,false);add(content,action("Reintentar",true,()->load()),44,10);}});}
 static String policy(String p){return "allow".equals(p)?"Permitido":"review".equals(p)?"En revisión":"block".equals(p)?"Bloqueado":"Sin verificar";}
 int tint(String p){return "allow".equals(p)?(dark?0xff8ae6aa:0xff087c3a):"review".equals(p)?(dark?0xff9acfff:0xff1264ac):"block".equals(p)?(dark?0xffffa2a8:0xffb9283c):muted;}
 int fill(String p){if(dark)return "allow".equals(p)?0xff21483b:"review".equals(p)?0xff233e58:"block".equals(p)?0xff522b35:0xff33444b;return "allow".equals(p)?0xffdef5e6:"review".equals(p)?0xffe2f0fc:"block".equals(p)?0xfffce5e8:0xffe8efef;}
 String symbol(String p){return "allow".equals(p)?"✓":"review".equals(p)?"ⓘ":"block".equals(p)?"⊘":"—";}
 static String country(String c){return "XX".equals(c)?"Desconocido":new Locale("",c).getDisplayCountry(new Locale("es","UY"));}
 static String flag(String c){if(!c.matches("[A-Z]{2}")||"XX".equals(c))return "◎";return new String(Character.toChars(0x1f1e6+c.charAt(0)-65))+new String(Character.toChars(0x1f1e6+c.charAt(1)-65));}
 int count(String p){int n=0;for(int i=0;i<items.length();i++)if(p.equals(items.optJSONObject(i).optString("policy")))n++;return n;}
 LinearLayout metric(String icon,String num,String label,String p){LinearLayout v=row();box(v,fill(p),7);TextView glyph=text(icon,23,tint(p),true);glyph.setGravity(Gravity.CENTER);glyph.setBackground(bg(fill(p),fill(p),9,0));v.addView(glyph,new LinearLayout.LayoutParams(dp(36),dp(36)));LinearLayout l=col();l.setPadding(dp(7),0,0,0);line(l,num,22,ink,true);line(l,label,11,muted,false);v.addView(l,new LinearLayout.LayoutParams(0,-2,1));return v;}
 void pair(LinearLayout a,LinearLayout b){LinearLayout r=row();r.addView(a,new LinearLayout.LayoutParams(0,-1,1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.leftMargin=dp(7);r.addView(b,p);add(content,r,57,7);}
 void render(){if(!live())return;content.removeAllViews();int observed=0;for(int i=0;i<items.length();i++)if(items.optJSONObject(i).optBoolean("observed"))observed++;
 pair(metric("◎","available".equals(inventory)?""+observed:"—","Países detectados","unknown"),metric("✓",verified?""+count("allow"):"—","Permitidos","allow"));
 pair(metric("ⓘ",verified?""+count("review"):"—","En revisión","review"),metric("⊘",verified?""+count("block"):"—","Bloqueados","block"));
 LinearLayout list=col();box(list,0xfff2faf8,9);line(list,"▥  Actividad reciente por país",17,ink,true);int start=page*5;
 if(items.length()==0)line(list,"No hay países disponibles en el período.",13,muted,false);
 for(int i=start;i<Math.min(start+5,items.length());i++){JSONObject o=items.optJSONObject(i);if(o!=null){LinearLayout rr=countryRow(o);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,0,1);rp.topMargin=dp(5);list.addView(rr,rp);}}
 content.addView(list,new LinearLayout.LayoutParams(-1,0,1));
 LinearLayout suggestions=col();box(suggestions,0xfff4fbf8,9);line(suggestions,"✦  Sugerencias automáticas",16,ink,true);int shown=0;for(int i=0;i<items.length()&&shown<2;i++){JSONObject o=items.optJSONObject(i);if(o.optInt("errors429")>=10||o.optInt("errors404")>=15){line(suggestions,country(o.optString("country"))+" · errores repetidos, revisar",12,muted,false);shown++;}}if(shown==0)line(suggestions,"Sin señales suficientes para sugerir restricciones.",12,muted,false);add(content,suggestions,-2,7);
 line(content,verified?"Reglas WAF verificadas · Accesos observados, parciales":"WAF sin verificar · No se pueden aplicar cambios",11,muted,false);
 LinearLayout nav=row();nav.addView(action(page>0?"‹ Anterior":"Ver todos",false,()->{if(page>0){page--;render();}else all();}),new LinearLayout.LayoutParams(0,dp(44),1));LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,dp(44),1);np.leftMargin=dp(7);nav.addView(action((page+1)*5<items.length()?"Siguiente ›":"Actualizar",true,()->{if((page+1)*5<items.length()){page++;render();}else load();}),np);add(content,nav,44,7);
 }
 LinearLayout countryRow(JSONObject o){String c=o.optString("country"),p=o.optString("policy");LinearLayout r=row();box(r,0xfff2faf8,5);TextView f=text(flag(c),25,ink,false);f.setGravity(Gravity.CENTER);r.addView(f,new LinearLayout.LayoutParams(dp(40),-1));LinearLayout words=col();words.setGravity(Gravity.CENTER_VERTICAL);TextView n=text(country(c),13,ink,true);n.setSingleLine();n.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(n);line(words,o.optBoolean("observed")?o.optInt("accesses")+" accesos":"Sin accesos observados",11,muted,false);r.addView(words,new LinearLayout.LayoutParams(0,-1,1));TextView chip=text(symbol(p)+" "+policy(p)+" ⌄",11,tint(p),true);chip.setGravity(Gravity.CENTER);chip.setPadding(dp(5),dp(6),dp(5),dp(6));chip.setBackground(bg(fill(p),fill(p),18,0));chip.setContentDescription("Cambiar política de "+country(c));chip.setOnClickListener(v->menu(o));r.addView(chip,new LinearLayout.LayoutParams(dp(110),-2));TextView more=text("Ver ›",11,teal,true);more.setGravity(Gravity.CENTER);more.setOnClickListener(v->detail(o));r.addView(more,new LinearLayout.LayoutParams(dp(42),-1));return r;}
 void all(){if(!live())return;Dialog d=new Dialog(a);LinearLayout list=col();box(list,base,12);line(list,"Todos los países",19,ink,true);ScrollView scroll=new ScrollView(a);LinearLayout rows=col();scroll.addView(rows);for(int i=0;i<items.length();i++)add(rows,countryRow(items.optJSONObject(i)),58,5);list.addView(scroll,new LinearLayout.LayoutParams(-1,dp(340)));add(list,action("Cerrar",false,()->d.dismiss()),44,5);d.setContentView(list);d.show();if(d.getWindow()!=null)d.getWindow().setLayout(-1,-2);}
 void detail(JSONObject o){if(!live())return;String c=o.optString("country");Dialog d=new Dialog(a);LinearLayout l=col();box(l,base,15);line(l,flag(c)+"  "+country(c),20,ink,true);line(l,"Accesos observados: "+o.optInt("accesses"),14,ink,false);line(l,"IPs únicas observadas: "+o.optInt("uniqueIps"),14,muted,false);long last=o.optLong("lastSeen");String time=last>0?java.time.Instant.ofEpochSecond(last).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm")):"—";line(l,"Último acceso: "+time+" UYT",13,muted,false);line(l,"403: "+o.optInt("errors403")+" · 404: "+o.optInt("errors404")+" · 429: "+o.optInt("errors429"),13,muted,false);add(l,action("Cerrar",false,()->d.dismiss()),44,10);d.setContentView(l);d.show();}
 void menu(JSONObject o){
  if(!live())return;String c=o.optString("country"),current=o.optString("policy");Dialog d=new Dialog(a);LinearLayout l=col();box(l,base,15);
  LinearLayout head=row();LinearLayout words=col();line(words,flag(c)+"  "+country(c),23,ink,true);long last=o.optLong("lastSeen");String when=last>0?java.time.Instant.ofEpochSecond(last).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm")):"—";line(words,o.optInt("accesses")+" accesos · Último: "+when,13,muted,false);head.addView(words,new LinearLayout.LayoutParams(0,-2,1));head.addView(action("×",false,()->d.dismiss()),new LinearLayout.LayoutParams(dp(40),dp(40)));l.addView(head);
  String[] ps={"allow","review","block"},labels={"Permitir acceso","Poner en revisión","Bloquear acceso"},hints={"Mantener protecciones habituales","Verificación de seguridad de Cloudflare","Denegar acceso web de este país"};
  final boolean enabled=writeEnabled&&revision.matches("[a-f0-9]{64}")&&!"UY".equals(c)&&!"XX".equals(c)&&!"unknown".equals(current);
  final String[] selected={current};final TextView[] marks=new TextView[3];final boolean[] busy={false};
  TextView apply=action("Aplicar cambio",true,()->{});
  Runnable paint=()->{for(int i=0;i<3;i++)if(marks[i]!=null)marks[i].setText(ps[i].equals(selected[0])?"●":"○");boolean active=enabled&&!busy[0]&&!current.equals(selected[0]);apply.setEnabled(active);apply.setAlpha(active?1f:.45f);};
  for(int i=0;i<3;i++){final int ix=i;LinearLayout opt=row();opt.setPadding(dp(10),dp(8),dp(10),dp(8));opt.setBackground(bg(fill(ps[i]),fill(ps[i]),12,border));LinearLayout desc=col();line(desc,symbol(ps[i])+"  "+labels[i],15,tint(ps[i]),true);line(desc,hints[i],12,muted,false);opt.addView(desc,new LinearLayout.LayoutParams(0,-2,1));marks[i]=text("○",21,tint(ps[i]),true);opt.addView(marks[i]);opt.setOnClickListener(v->{if(enabled&&!busy[0]){selected[0]=ps[ix];paint.run();}});opt.setFocusable(true);add(l,opt,-2,7);}
  if(!enabled)line(l,"UY".equals(c)?"Uruguay protegido contra bloqueo accidental.":"Cambios no habilitados: falta verificar permisos WAF.",12,muted,false);
  apply.setOnClickListener(v->{if(!enabled||busy[0]||!live()||current.equals(selected[0]))return;busy[0]=true;paint.run();apply.setText("Aplicando…");d.setCancelable(false);
    try{JSONObject payload=new JSONObject().put("country",c).put("policy",selected[0]).put("expectedRevision",revision).put("confirmed",true);
     api.call("PATCH","/api/admin/traffic/geo?period="+period,payload,(status,body,error)->{if(!live()){d.dismiss();return;}d.dismiss();boolean ok=false;try{JSONObject reply=new JSONObject(body);ok=status==200&&reply.optBoolean("ok")&&selected[0].equals(reply.optString("policy"));}catch(Exception ignored){}Toast.makeText(a,ok?"Regla verificada en Cloudflare":"Estado no confirmado. Consultá nuevamente antes de repetir.",Toast.LENGTH_LONG).show();load();});
    }catch(Exception e){busy[0]=false;apply.setText("Aplicar cambio");d.setCancelable(true);paint.run();}
  });add(l,apply,44,8);paint.run();d.setContentView(l);d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}
 }
}
