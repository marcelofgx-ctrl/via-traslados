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
 private Dialog dialog; private LinearLayout root,metrics,rows,footer; private TextView note,suggestions; private boolean busy,ready;
 private JSONObject controls=new JSONObject(); private JSONArray observed; private final List<String> countries=new ArrayList<>(); private final Map<String,JSONObject> stats=new HashMap<>();
 private static final int TEAL=0xff087f77,GREEN=0xff087b42,BLUE=0xff176ba5,RED=0xffb92136;
 private GeoSecurityCenter(Activity a,String period,Api api,Guard guard){this.a=a;this.period=period;this.api=api;this.guard=guard;dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;ink=dark?0xffedf7f6:0xff142f39;muted=dark?0xffa8c1c4:0xff536c74;surface=dark?0xff193339:0xfff6fcfa;border=dark?0xff35545a:0xffd3e6e3;}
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
 private void show(){
  dialog=new Dialog(a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  root=col();root.setPadding(dp(12),dp(12),dp(12),dp(10));root.setBackgroundColor(dark?0xff10292e:0xffedf7f5);
  LinearLayout header=row();TextView back=button("‹",ink,surface,()->dialog.dismiss());header.addView(back,new LinearLayout.LayoutParams(dp(44),dp(44)));LinearLayout titles=col();titles.setPadding(dp(10),0,0,0);titles.addView(text("Vía Traslados",12,TEAL,true));gap(titles,5);titles.addView(text("Acceso geográfico",21,ink,true));gap(titles,4);titles.addView(text("Control por país · "+periodLabel(),11,muted,false));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));TextView refresh=button("↻",ink,surface,()->load());refresh.setContentDescription("Actualizar accesos");header.addView(refresh,new LinearLayout.LayoutParams(dp(44),dp(44)));root.addView(header);
  metrics=col();add(root,metrics,-2,10);
  LinearLayout section=col();section.setPadding(dp(8),dp(10),dp(8),dp(6));section.setBackground(bg(surface,14,border));section.addView(text("Actividad reciente por país",16,ink,true));gap(section,8);
  rows=col();section.addView(rows,new LinearLayout.LayoutParams(-1,0,1));root.addView(section,new LinearLayout.LayoutParams(-1,0,1));((LinearLayout.LayoutParams)section.getLayoutParams()).topMargin=dp(8);
  suggestions=text("ⓘ  Sugerencias · sin datos verificados",12,muted,false);suggestions.setPadding(dp(10),dp(8),dp(10),dp(8));suggestions.setBackground(bg(surface,11,border));suggestions.setMaxLines(2);add(root,suggestions,-2,6);
  note=text("Consultando datos y reglas…",11,muted,false);note.setMaxLines(3);add(root,note,-2,8);
  footer=row();TextView all=button("Ver todos",ink,surface,()->showAll());footer.addView(all,new LinearLayout.LayoutParams(0,dp(44),1));TextView reload=button("Actualizar",Color.WHITE,TEAL,()->load());reload.setBackground(gradient(0xff139b90,0xff07495b,11));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(44),1);rp.leftMargin=dp(8);footer.addView(reload,rp);add(root,footer,-2,8);
  // Keep the primary dashboard fixed. On unusually small screens or enlarged fonts,
  // reduce the number of rows; the full list is available separately.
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
 private LinearLayout metric(String label,String n,String symbol,String p){LinearLayout tile=row();tile.setPadding(dp(8),dp(7),dp(6),dp(7));tile.setBackground(bg(fill(p),12,border));TextView icon=text(symbol,20,chipText(p),true);icon.setGravity(Gravity.CENTER);tile.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(38)));LinearLayout words=col();words.addView(text(n,23,ink,true));gap(words,2);words.addView(text(label,11,muted,false));tile.addView(words,new LinearLayout.LayoutParams(0,-2,1));return tile;}
 private void metricPair(LinearLayout target,View x,View y){LinearLayout line=row();line.addView(x,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(7);line.addView(y,p);add(target,line,-2,5);}
 private void render(){metrics.removeAllViews();rows.removeAllViews();int allowed=0,challenge=0,blocked=0;for(String cc:countries){switch(policy(cc)){case "allow":allowed++;break;case "challenge":challenge++;break;case "block":blocked++;break;}}
  metricPair(metrics,metric("Países detectados",observed==null?"—":String.valueOf(stats.size()),"◎","unknown"),metric("Permitidos",ready?String.valueOf(allowed):"—","✓","allow"));
  metricPair(metrics,metric("En revisión",ready?String.valueOf(challenge):"—","ⓘ","challenge"),metric("Bloqueados",ready?String.valueOf(blocked):"—","⊘","block"));
  String suggestion=observed==null?"Sin datos para evaluar":"Sin patrones destacados en los datos observados";for(String cc:countries){JSONObject x=stats.get(cc);if(x!=null&&(x.optLong("errors404")>=15||x.optLong("errors429")>=10)){suggestion=name(cc)+" · revisar respuestas 404/429";break;}}suggestions.setText("✧  Sugerencias · "+suggestion);
  int screen=a.getResources().getConfiguration().screenHeightDp;int max=screen>=760?5:screen>=680?4:3;if(a.getResources().getConfiguration().fontScale>1.2f)max=Math.min(max,3);
  if(countries.isEmpty()){TextView empty=text(observed==null?"No hay datos disponibles":"Sin accesos registrados",14,muted,false);empty.setGravity(Gravity.CENTER);rows.addView(empty,new LinearLayout.LayoutParams(-1,0,1));return;}
  int n=Math.min(max,countries.size());for(int i=0;i<n;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);lp.bottomMargin=dp(5);rows.addView(countryRow(countries.get(i)),lp);}
 }
 private LinearLayout countryRow(String cc){LinearLayout line=row();line.setPadding(dp(7),dp(4),dp(5),dp(4));line.setBackground(bg(surface,11,border));TextView flag=text(flag(cc),23,ink,false);flag.setGravity(Gravity.CENTER);line.addView(flag,new LinearLayout.LayoutParams(dp(40),-2));LinearLayout names=col();names.setPadding(dp(4),0,dp(2),0);TextView title=text(name(cc),13,ink,true);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);names.addView(title);gap(names,3);names.addView(text(count(cc)+" accesos",11,muted,false));line.addView(names,new LinearLayout.LayoutParams(0,-2,1));String p=policy(cc);TextView state=button(("allow".equals(p)?"✓ ":"block".equals(p)?"⊘ ":"ⓘ ")+label(p)+" ﹀",chipText(p),fill(p),()->choose(cc));state.setTextSize(11);state.setPadding(dp(6),dp(4),dp(6),dp(4));state.setContentDescription(name(cc)+", "+label(p)+", cambiar política");state.setEnabled(ready&&!busy&&!"XX".equals(cc)&&!"UY".equals(cc));line.addView(state,new LinearLayout.LayoutParams(-2,dp(44)));TextView detail=button("›",ink,surface,()->detail(cc));detail.setContentDescription("Ver actividad de "+name(cc));line.addView(detail,new LinearLayout.LayoutParams(dp(44),dp(44)));return line;}
 private void detail(String cc){JSONObject x=stats.get(cc);String last="—";if(x!=null&&x.optLong("lastSeen")>0)last=java.time.Instant.ofEpochSecond(x.optLong("lastSeen")).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"));new AlertDialog.Builder(a).setTitle(flag(cc)+" "+name(cc)).setMessage("Accesos web observados: "+count(cc)+"\nIPs únicas: "+(x==null?"—":x.optLong("uniqueIps"))+"\nÚltimo acceso: "+last+" UYT\nEstado: "+label(policy(cc))+"\n\nNo incluye todos los accesos ni intentos detenidos por WAF.").setPositiveButton("Cerrar",null).show();}
 private void showAll(){if(!active())return;String[] names=new String[countries.size()];for(int i=0;i<names.length;i++){String cc=countries.get(i);names[i]=flag(cc)+" "+name(cc)+" · "+count(cc)+" · "+label(policy(cc));}if(names.length==0)return;new AlertDialog.Builder(a).setTitle("Todos los países").setItems(names,(d,i)->{if(ready&&!"UY".equals(countries.get(i))&&!"XX".equals(countries.get(i)))choose(countries.get(i));else detail(countries.get(i));}).setNegativeButton("Cerrar",null).show();}
 private void choose(String cc){if(!active()||busy||!ready||"UY".equals(cc)||"XX".equals(cc))return;Dialog sheet=new Dialog(a);LinearLayout box=col();box.setPadding(dp(16),dp(14),dp(16),dp(18));box.setBackground(bg(surface,22,border));box.addView(text(flag(cc)+"  "+name(cc),22,ink,true));gap(box,5);box.addView(text(count(cc)+" accesos observados · "+label(policy(cc)),12,muted,false));gap(box,10);
  String[] options={"allow","challenge","block"},titles={"✓  Permitir acceso","ⓘ  Poner en revisión","⊘  Bloquear acceso"},sub={"Mantiene las protecciones habituales.","Aplica Managed Challenge de Cloudflare.","Rechaza solicitudes al dominio web."};String[] selected={policy(cc)};RadioGroup radios=new RadioGroup(a);
  for(int i=0;i<3;i++){String p=options[i];RadioButton rb=new RadioButton(a);rb.setId(View.generateViewId());rb.setText(titles[i]+"\n"+sub[i]);rb.setTextColor(chipText(p));rb.setTextSize(14);rb.setPadding(dp(10),dp(8),dp(8),dp(8));rb.setMinHeight(dp(54));rb.setBackground(bg(fill(p),11,border));RadioGroup.LayoutParams lp=new RadioGroup.LayoutParams(-1,-2);lp.bottomMargin=dp(5);radios.addView(rb,lp);if(p.equals(selected[0]))radios.check(rb.getId());rb.setOnClickListener(v->selected[0]=p);}
  box.addView(radios);gap(box,8);TextView apply=button("Aplicar cambio",Color.WHITE,TEAL,()->{if(!active()||busy||selected[0].equals(policy(cc))){sheet.dismiss();return;}sheet.dismiss();change(cc,selected[0]);});apply.setBackground(gradient(0xff16a69c,0xff075267,12));add(box,apply,48,0);add(box,button("Cancelar",ink,surface,()->sheet.dismiss()),44,5);sheet.setContentView(box);sheet.show();Window w=sheet.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}
 }
 private void change(String cc,String p){if(!active()||busy||!ready)return;try{JSONObject body=new JSONObject().put("country",cc).put("action",p).put("revision",controls.getString("revision")).put("confirm",true);busy=true;note.setText("Aplicando política en Cloudflare…");api.call("PATCH",path(),body,(code,result,error)->{busy=false;if(!active())return;if(code!=200)Toast.makeText(a,"Cambio no confirmado. Consultando estado real.",Toast.LENGTH_LONG).show();load();});}catch(Exception e){note.setText("No se pudo preparar la política.");}}
}
