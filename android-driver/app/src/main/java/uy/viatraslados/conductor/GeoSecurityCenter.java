package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.Dialog;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.*;
import org.json.*;
import java.util.*;

final class GeoSecurityCenter {
 interface Reply {void done(int code,String body,String error);}
 interface Api {void call(String method,String path,JSONObject body,Reply reply);}
 interface Guard {boolean valid();}
 private final Activity a; private final Api api; private final Guard guard; private final String period;
 private final boolean dark; private final int ink,muted,surface,border;
 private Dialog dialog,policySheet; private LinearLayout root,metrics,rows,footer; private TextView note; private LinearLayout suggestions; private boolean busy,ready;
 private JSONObject controls=new JSONObject(); private JSONArray observed; private final List<String> countries=new ArrayList<>(); private final Map<String,JSONObject> stats=new HashMap<>();
 private static final int TEAL=0xff087f77,GREEN=0xff087b42,BLUE=0xff176ba5,RED=0xffb92136;
 private GeoSecurityCenter(Activity a,String period,Api api,Guard guard){this.a=a;this.period=period;this.api=api;this.guard=guard;dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;ink=dark?0xffedf7f6:0xff101d2a;muted=dark?0xffadbec5:0xff546069;surface=dark?0xff192d34:0xfffbfefd;border=dark?0xff345058:0xffdcebe7;}
 static void open(Activity a,String period,Api api,Guard guard){if(guard.valid())new GeoSecurityCenter(a,period,api,guard).show();}
 private int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private GradientDrawable bg(int color,int radius,int line){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(line!=0)d.setStroke(dp(1),line);return d;}
 private GradientDrawable gradient(int first,int last,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{first,last});d.setCornerRadius(dp(radius));return d;}
 private LinearLayout col(){LinearLayout x=new LinearLayout(a);x.setOrientation(LinearLayout.VERTICAL);return x;}
 private LinearLayout row(){LinearLayout x=new LinearLayout(a);x.setOrientation(LinearLayout.HORIZONTAL);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
 private TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
 private TextView button(String s,int color,int background,Runnable action){TextView v=text(s,13,color,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(10),dp(6),dp(10),dp(6));v.setBackground(bg(background,11,border));v.setMinHeight(dp(44));v.setOnClickListener(x->action.run());v.setFocusable(true);return v;}
 private void gap(LinearLayout x,int n){x.addView(new View(a),new LinearLayout.LayoutParams(1,dp(n)));}
 private void add(LinearLayout x,View v,int h,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,h<0?h:dp(h));p.topMargin=dp(margin);x.addView(v,p);}
 private boolean active(){return dialog!=null&&dialog.isShowing()&&guard.valid();}
 private String path(){return "/api/admin/traffic/geo?period="+period;}
 private LinearLayout panel(){LinearLayout v=col();v.setPadding(dp(9),dp(8),dp(9),dp(8));v.setBackground(bg(surface,13,border));v.setElevation(dp(1));return v;}
 private void heading(LinearLayout parent,String glyph,String label){LinearLayout line=row();TextView icon=text(glyph,19,dark?0xff8adfd1:TEAL,true);icon.setGravity(Gravity.CENTER);icon.setBackground(bg(dark?0xff254a49:0xffdff4ef,9,0));line.addView(icon,new LinearLayout.LayoutParams(dp(31),dp(29)));TextView t=text(label,16,ink,true);t.setPadding(dp(8),0,0,0);line.addView(t,new LinearLayout.LayoutParams(0,-2,1));parent.addView(line);}
 private void show(){
  dialog=new Dialog(a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  root=col();root.setPadding(dp(10),dp(8),dp(10),dp(8));root.setBackground(gradient(dark?0xff10242c:0xfff7fcfa,dark?0xff203a3f:0xffe5f4ef,0));
  LinearLayout brand=row();ImageView logo=new ImageView(a);logo.setImageResource(R.drawable.driver_icon);brand.addView(logo,new LinearLayout.LayoutParams(dp(35),dp(35)));TextView brandText=text("Vía Traslados",18,ink,true);brandText.setPadding(dp(9),0,0,0);brand.addView(brandText,new LinearLayout.LayoutParams(0,-2,1));TextView refresh=text("↻",20,dark?0xff8adfd1:TEAL,true);refresh.setGravity(Gravity.CENTER);refresh.setContentDescription("Actualizar accesos");refresh.setOnClickListener(v->load());brand.addView(refresh,new LinearLayout.LayoutParams(dp(36),dp(35)));root.addView(brand);
  LinearLayout header=row();TextView back=text("‹",30,dark?0xff8adfd1:TEAL,true);back.setGravity(Gravity.CENTER);back.setContentDescription("Volver");back.setOnClickListener(v->dialog.dismiss());header.addView(back,new LinearLayout.LayoutParams(dp(34),dp(48)));LinearLayout titles=col();titles.addView(text("Acceso geográfico",21,ink,true));gap(titles,3);titles.addView(text("Control por país y revisión de accesos",12,muted,false));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));header.setBackground(gradient(dark?0xff192f35:0xfff7fcfa,dark?0xff254b4a:0xffcceee4,12));add(root,header,52,4);
  metrics=col();add(root,metrics,-2,6);
  LinearLayout section=panel();heading(section,"▥","Actividad reciente por país");gap(section,5);rows=col();section.addView(rows);add(root,section,-2,7);
  LinearLayout tips=panel();heading(tips,"✦","Sugerencias automáticas");suggestions=col();add(tips,suggestions,-2,5);add(root,tips,-2,7);
  note=text("Consultando datos y reglas…",11,muted,false);note.setMaxLines(3);add(root,note,-2,6);
  footer=row();TextView all=text("Ver todos los países  ›",13,dark?0xff8adfd1:TEAL,true);all.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);all.setOnClickListener(v->showAll());footer.addView(all,new LinearLayout.LayoutParams(-1,dp(32)));add(root,footer,-2,2);
  dialog.setContentView(root);dialog.show();Window w=dialog.getWindow();if(w!=null)w.setLayout(-1,-1);load();
 }
 private String periodLabel(){switch(period){case "1h":return "Última hora";case "today":return "Hoy";case "7d":return "7 días";case "30d":return "30 días";default:return "24 horas";}}
 private void load(){if(!active()||busy)return;busy=true;note.setText("Consultando Cloudflare…");api.call("GET",path(),null,(code,body,error)->{
  busy=false;if(!active())return;
  if(code!=200){ready=false;controls=new JSONObject();observed=null;countries.clear();stats.clear();render();note.setText("Control geográfico no disponible. Actualizá cuando el servidor esté habilitado.");return;}
  try{JSONObject data=new JSONObject(body);observed=data.optJSONArray("items");controls=data.optJSONObject("controls");if(controls==null)controls=new JSONObject();ready="available".equals(controls.optString("state"));stats.clear();countries.clear();
   if(observed!=null)for(int i=0;i<observed.length();i++){JSONObject item=observed.optJSONObject(i);if(item==null)continue;String cc=item.optString("country","XX");if(!cc.matches("[A-Z]{2}")||stats.containsKey(cc))continue;stats.put(cc,item);countries.add(cc);}
   for(String k:new String[]{"blocked","challenged"}){JSONArray list=controls.optJSONArray(k);if(list!=null)for(int i=0;i<list.length();i++){String cc=list.optString(i);if(cc.matches("[A-Z]{2}")&&!countries.contains(cc))countries.add(cc);}}
   render();note.setText((observed==null?"Actividad no disponible. ":"Accesos web observados · registro parcial. ")+(ready?"Política verificada en Cloudflare.":"Control WAF no configurado o no verificable."));
  }catch(Exception e){ready=false;controls=new JSONObject();render();note.setText("Respuesta no válida. No se habilitaron cambios.");}
 });}
 private boolean contains(String key,String cc){JSONArray list=controls.optJSONArray(key);if(list!=null)for(int i=0;i<list.length();i++)if(cc.equals(list.optString(i)))return true;return false;}
 private String policy(String cc){if(!ready||"XX".equals(cc))return "unknown";return contains("blocked",cc)?"block":contains("challenged",cc)?"challenge":"allow";}
 private static String label(String p){return "block".equals(p)?"Bloqueado":"challenge".equals(p)?"En revisión":"allow".equals(p)?"Permitido":"Sin verificar";}
 private int tint(String p){return "block".equals(p)?RED:"challenge".equals(p)?BLUE:"allow".equals(p)?GREEN:muted;}
 private int fill(String p){if(dark)return "block".equals(p)?0xff522b37:"challenge".equals(p)?0xff25465d:"allow".equals(p)?0xff1a4939:0xff31464a;return "block".equals(p)?0xfffde8ec:"challenge".equals(p)?0xffe5f1fb:"allow".equals(p)?0xffdef5e7:0xffe6eeee;}
 private int chipText(String p){if(!dark)return tint(p);return "block".equals(p)?0xffffa8b1:"challenge".equals(p)?0xff9ad3ff:"allow".equals(p)?0xff9ae9b7:muted;}
 private String flag(String cc){if("XX".equals(cc)||!cc.matches("[A-Z]{2}"))return "◎";return new String(Character.toChars(0x1F1E6+cc.charAt(0)-'A'))+new String(Character.toChars(0x1F1E6+cc.charAt(1)-'A'));}
 private String name(String cc){return "XX".equals(cc)?"Desconocido":new Locale("",cc).getDisplayCountry(new Locale("es","UY"));}
 private String count(String cc){JSONObject x=stats.get(cc);return x==null?(observed==null?"—":"0"):String.valueOf(x.optLong("requests"));}
 private LinearLayout metric(String label,String n,String symbol,String p){LinearLayout tile=row();tile.setPadding(dp(8),dp(6),dp(6),dp(6));tile.setBackground(gradient(surface,fill(p),12));tile.setElevation(dp(1));TextView icon=text(symbol,21,chipText(p),true);icon.setGravity(Gravity.CENTER);icon.setBackground(bg(fill(p),8,0));tile.addView(icon,new LinearLayout.LayoutParams(dp(37),dp(34)));LinearLayout words=col();words.setPadding(dp(8),0,0,0);words.addView(text(n,22,ink,true));words.addView(text(label,12,muted,false));tile.addView(words,new LinearLayout.LayoutParams(0,-2,1));return tile;}
 private void metricPair(LinearLayout target,View x,View y){LinearLayout line=row();line.addView(x,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(7);line.addView(y,p);add(target,line,-2,5);}
 private void render(){metrics.removeAllViews();rows.removeAllViews();suggestions.removeAllViews();int allowed=0,challenge=0,blocked=0;for(String cc:countries){switch(policy(cc)){case "allow":allowed++;break;case "challenge":challenge++;break;case "block":blocked++;break;}}
  metricPair(metrics,metric("Países detectados",observed==null?"—":String.valueOf(stats.size()),"◎","unknown"),metric("Permitidos",ready?String.valueOf(allowed):"—","✓","allow"));
  metricPair(metrics,metric("En revisión",ready?String.valueOf(challenge):"—","ⓘ","challenge"),metric("Bloqueados",ready?String.valueOf(blocked):"—","⊘","block"));
  int max=a.getResources().getConfiguration().screenHeightDp>=680?5:3;if(a.getResources().getConfiguration().fontScale>1.2f)max=Math.min(max,3);
  if(countries.isEmpty()){TextView empty=text(observed==null?"Datos aún no disponibles":"Sin accesos en el período",13,muted,false);empty.setGravity(Gravity.CENTER);add(rows,empty,52,0);}else for(int i=0;i<Math.min(max,countries.size());i++)add(rows,countryRow(countries.get(i)),44,3);
  int n=0;for(String cc:countries){JSONObject x=stats.get(cc);if(x==null||n==2)continue;boolean high=x.optLong("errors429")>=10;boolean review=x.optLong("errors404")>=15;if(!high&&!review)continue;String p=high?"block":"challenge";TextView tip=text((high?"⊘  ":"ⓘ  ")+name(cc)+": "+(high?"respuestas 429 · revisar":"respuestas 404 · revisar")+"  ›",12,chipText(p),true);tip.setPadding(dp(9),dp(6),dp(8),dp(6));tip.setBackground(bg(fill(p),9,0));tip.setOnClickListener(v->detail(cc));add(suggestions,tip,-2,4);n++;}
  if(n==0){TextView tip=text(observed==null?"ⓘ  Sin datos para evaluar":"✓  Sin patrones destacados",12,muted,false);tip.setPadding(dp(8),dp(6),dp(8),dp(6));tip.setBackground(bg(surface,9,border));add(suggestions,tip,-2,0);}
 }
 private LinearLayout countryRow(String cc){LinearLayout line=row();line.setPadding(dp(5),dp(3),dp(4),dp(3));line.setBackground(bg(surface,11,border));TextView flag=text(flag(cc),25,ink,false);flag.setGravity(Gravity.CENTER);line.addView(flag,new LinearLayout.LayoutParams(dp(47),-2));LinearLayout names=col();names.setPadding(dp(3),0,dp(3),0);TextView title=text(name(cc),13,ink,true);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);names.addView(title);names.addView(text(count(cc)+" accesos",11,muted,false));line.addView(names,new LinearLayout.LayoutParams(0,-2,1));String p=policy(cc);TextView state=text(("allow".equals(p)?"✓ ":"block".equals(p)?"⊘ ":"ⓘ ")+label(p)+" ﹀",11,chipText(p),true);state.setPadding(dp(7),dp(5),dp(7),dp(5));state.setGravity(Gravity.CENTER);state.setBackground(bg(fill(p),20,0));state.setContentDescription(name(cc)+", "+label(p)+", cambiar política");state.setOnClickListener(v->{if(ready&&!"UY".equals(cc)&&!"XX".equals(cc))choose(cc);else detail(cc);});line.addView(state,new LinearLayout.LayoutParams(-2,dp(29)));TextView detail=text("Ver ›",12,dark?0xff8adfd1:TEAL,true);detail.setGravity(Gravity.CENTER);detail.setOnClickListener(v->detail(cc));detail.setContentDescription("Ver actividad de "+name(cc));line.addView(detail,new LinearLayout.LayoutParams(dp(45),-1));return line;}
 private void detail(String cc){JSONObject x=stats.get(cc);String last="—";if(x!=null&&x.optLong("lastSeen")>0)last=java.time.Instant.ofEpochSecond(x.optLong("lastSeen")).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"));new AlertDialog.Builder(a).setTitle(flag(cc)+" "+name(cc)).setMessage("Accesos web observados: "+count(cc)+"\nIPs únicas: "+(x==null?"—":x.optLong("uniqueIps"))+"\nÚltimo acceso: "+last+" UYT\nEstado: "+label(policy(cc))+"\n\nNo incluye todos los accesos ni intentos detenidos por WAF.").setPositiveButton("Cerrar",null).show();}
 private void showAll(){if(!active())return;String[] names=new String[countries.size()];for(int i=0;i<names.length;i++){String cc=countries.get(i);names[i]=flag(cc)+" "+name(cc)+" · "+count(cc)+" · "+label(policy(cc));}if(names.length==0)return;new AlertDialog.Builder(a).setTitle("Todos los países").setItems(names,(d,i)->{if(ready&&!"UY".equals(countries.get(i))&&!"XX".equals(countries.get(i)))choose(countries.get(i));else detail(countries.get(i));}).setNegativeButton("Cerrar",null).show();}
 private void choose(String cc){if(!active()||busy||!ready||"UY".equals(cc)||"XX".equals(cc))return;Dialog sheet=policySheet=new Dialog(a);LinearLayout box=col();box.setPadding(dp(14),dp(8),dp(14),dp(14));box.setBackground(bg(surface,23,border));View handle=new View(a);handle.setBackground(bg(muted,5,0));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(40),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;box.addView(handle,hp);gap(box,7);
  LinearLayout header=row();TextView f=text(flag(cc),30,ink,false);header.addView(f,new LinearLayout.LayoutParams(dp(45),-2));LinearLayout titles=col();titles.addView(text(name(cc),20,ink,true));JSONObject x=stats.get(cc);String last="—";if(x!=null&&x.optLong("lastSeen")>0)last=java.time.Instant.ofEpochSecond(x.optLong("lastSeen")).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"));titles.addView(text(count(cc)+" accesos · Último: "+last,12,muted,false));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));TextView close=text("×",24,muted,true);close.setGravity(Gravity.CENTER);close.setBackground(bg(fill("unknown"),20,0));close.setOnClickListener(v->sheet.dismiss());header.addView(close,new LinearLayout.LayoutParams(dp(30),dp(30)));box.addView(header);gap(box,10);
  String[] options={"allow","challenge","block"},titlesList={"Permitir acceso","Poner en revisión","Bloquear acceso"},symbols={"✓","ⓘ","⊘"},sub={"El país puede acceder normalmente.","Se aplicará una verificación de seguridad (Cloudflare).","Se denegará el acceso desde este país."};String[] selected={policy(cc)};RadioButton[] checks=new RadioButton[3];
  for(int i=0;i<3;i++){final int index=i;String p=options[i];LinearLayout choice=row();choice.setPadding(dp(7),dp(6),dp(6),dp(6));choice.setBackground(bg(fill(p),12,border));TextView icon=text(symbols[i],22,chipText(p),true);icon.setGravity(Gravity.CENTER);choice.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));LinearLayout desc=col();desc.addView(text(titlesList[i],15,chipText(p),true));desc.addView(text(sub[i],11,muted,false));choice.addView(desc,new LinearLayout.LayoutParams(0,-2,1));RadioButton rb=new RadioButton(a);rb.setButtonTintList(android.content.res.ColorStateList.valueOf(chipText(p)));rb.setChecked(p.equals(selected[0]));rb.setClickable(false);checks[i]=rb;choice.addView(rb,new LinearLayout.LayoutParams(dp(36),dp(40)));choice.setOnClickListener(v->{selected[0]=options[index];for(int k=0;k<3;k++)checks[k].setChecked(k==index);});add(box,choice,-2,4);}
  TextView apply=button("Aplicar cambio",Color.WHITE,TEAL,()->{if(!active()||busy||selected[0].equals(policy(cc))){sheet.dismiss();return;}sheet.dismiss();change(cc,selected[0]);});apply.setBackground(gradient(0xff16a69c,0xff075267,15));add(box,apply,44,10);sheet.setContentView(box);sheet.show();Window w=sheet.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}
 }
 private void change(String cc,String p){if(!active()||busy||!ready)return;try{JSONObject body=new JSONObject().put("country",cc).put("action",p).put("revision",controls.getString("revision")).put("confirm",true);busy=true;note.setText("Aplicando política en Cloudflare…");api.call("PATCH",path(),body,(code,result,error)->{busy=false;if(!active())return;if(code!=200)Toast.makeText(a,"Cambio no confirmado. Consultando estado real.",Toast.LENGTH_LONG).show();load();});}catch(Exception e){note.setText("No se pudo preparar la política.");}}
}
