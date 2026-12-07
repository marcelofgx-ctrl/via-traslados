package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.Dialog;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
 private GradientDrawable outlined(int first,int last,int radius){GradientDrawable d=gradient(first,last,radius);d.setStroke(dp(1),border);return d;}
 private String glyph(String p){return "allow".equals(p)?"shield":"block".equals(p)?"block":"challenge".equals(p)?"info":"globe";}
 private LinearLayout iconTile(String kind,int color,int fill,int size){LinearLayout tile=col();tile.setGravity(Gravity.CENTER);tile.setBackground(bg(fill,9,0));tile.addView(new AlertGlyph(a,kind,color),new LinearLayout.LayoutParams(dp(size),dp(size)));return tile;}
 private LinearLayout col(){LinearLayout x=new LinearLayout(a);x.setOrientation(LinearLayout.VERTICAL);return x;}
 private LinearLayout row(){LinearLayout x=new LinearLayout(a);x.setOrientation(LinearLayout.HORIZONTAL);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
 private TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
 private TextView button(String s,int color,int background,Runnable action){TextView v=text(s,13,color,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(10),dp(6),dp(10),dp(6));v.setBackground(bg(background,11,border));v.setMinHeight(dp(44));v.setOnClickListener(x->action.run());v.setFocusable(true);return v;}
 private void gap(LinearLayout x,int n){x.addView(new View(a),new LinearLayout.LayoutParams(1,dp(n)));}
 private void add(LinearLayout x,View v,int h,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,h<0?h:dp(h));p.topMargin=dp(margin);x.addView(v,p);}
 private boolean active(){return dialog!=null&&dialog.isShowing()&&guard.valid();}
 private String path(){return "/api/admin/traffic/geo?period="+period;}
 private LinearLayout panel(){LinearLayout v=col();v.setPadding(dp(9),dp(8),dp(9),dp(8));v.setBackground(bg(surface,13,border));v.setElevation(dp(1));return v;}
 private void heading(LinearLayout parent,String glyph,String label){LinearLayout line=row();LinearLayout icon=iconTile(glyph,dark?0xff8adfd1:TEAL,dark?0xff254a49:0xffdff4ef,21);line.addView(icon,new LinearLayout.LayoutParams(dp(31),dp(29)));TextView t=text(label,16,ink,true);t.setPadding(dp(8),0,0,0);line.addView(t,new LinearLayout.LayoutParams(0,-2,1));parent.addView(line);}
 private void show(){
  dialog=new Dialog(a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  root=col();root.setPadding(dp(10),dp(8),dp(10),dp(8));root.setBackground(gradient(dark?0xff10242c:0xfff7fcfa,dark?0xff203a3f:0xffe5f4ef,0));
  LinearLayout brand=row();ImageView logo=new ImageView(a);logo.setImageResource(R.drawable.driver_icon);brand.addView(logo,new LinearLayout.LayoutParams(dp(35),dp(35)));TextView brandText=text("Vía Traslados",18,ink,true);brandText.setPadding(dp(9),0,0,0);brand.addView(brandText,new LinearLayout.LayoutParams(0,-2,1));AlertGlyph refresh=new AlertGlyph(a,"refresh",dark?0xff8adfd1:TEAL);refresh.setPadding(dp(12),dp(12),dp(12),dp(12));refresh.setFocusable(true);refresh.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);refresh.setContentDescription("Actualizar accesos");refresh.setOnClickListener(v->load());brand.addView(refresh,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(brand);
  LinearLayout header=row();
  header.setBackground(outlined(dark?0xff152d38:0xfff0faf7,dark?0xff245653:0xffc6ece3,16));
  header.setMinimumHeight(dp(76));
  AlertGlyph back=new AlertGlyph(a,"left",dark?0xff9ae6d9:TEAL);
  back.setPadding(dp(11),dp(11),dp(11),dp(11));back.setFocusable(true);
  back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
  back.setContentDescription("Volver");back.setOnClickListener(v->dialog.dismiss());
  header.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
  LinearLayout titles=col();titles.setPadding(0,dp(8),0,dp(8));
  titles.addView(text("Acceso geográfico",21,ink,true));gap(titles,3);
  titles.addView(text("Control por país y revisión de accesos",12,muted,false));
  header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
  header.addView(new GlobeIllustration(a,dark),new LinearLayout.LayoutParams(dp(80),dp(72)));
  add(root,header,-2,4);
  ScrollView scroll=new ScrollView(a);scroll.setTag("geo-dashboard-scroll");
  scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
  LinearLayout content=col();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  metrics=col();add(content,metrics,-2,6);
  LinearLayout section=panel();heading(section,"chart","Actividad reciente por país");gap(section,5);rows=col();section.addView(rows);add(content,section,-2,7);
  LinearLayout tips=panel();heading(tips,"spark","Sugerencias automáticas");suggestions=col();add(tips,suggestions,-2,5);add(content,tips,-2,7);
  note=text("Consultando datos y reglas…",11,muted,false);add(content,note,-2,6);
  footer=row();TextView all=text("Ver todos los países  ›",13,dark?0xff8adfd1:TEAL,true);all.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);all.setOnClickListener(v->showAll());TextView rules=button("Reglas geográficas",dark?0xff9ae9b7:TEAL,surface,()->showRules());rules.setTextSize(11);all.setMinHeight(dp(48));all.setFocusable(true);footer.addView(rules,new LinearLayout.LayoutParams(0,-2,1));footer.addView(all,new LinearLayout.LayoutParams(0,-2,1));add(root,footer,-2,2);
  dialog.setContentView(root);dialog.show();Window w=dialog.getWindow();if(w!=null)w.setLayout(-1,-1);load();
 }
 private String periodLabel(){switch(period){case "1h":return "Última hora";case "today":return "Hoy";case "7d":return "7 días";case "30d":return "30 días";default:return "24 horas";}}
 private void load(){if(!active()||busy)return;busy=true;note.setText("Consultando Cloudflare…");api.call("GET",path(),null,(code,body,error)->{
  busy=false;if(!active())return;
  if(code!=200){ready=false;controls=new JSONObject();observed=null;countries.clear();stats.clear();render();note.setText("Control geográfico no disponible. Actualizá cuando el servidor esté habilitado.");return;}
  try{JSONObject data=new JSONObject(body);observed=data.optJSONArray("items");controls=data.optJSONObject("controls");if(controls==null)controls=new JSONObject();ready="available".equals(controls.optString("state"));stats.clear();countries.clear();
   if(observed!=null)for(int i=0;i<observed.length();i++){JSONObject item=observed.optJSONObject(i);if(item==null)continue;String cc=item.optString("country","XX");if(!validCountry(cc))cc="XX";if(stats.containsKey(cc)){if("XX".equals(cc)){JSONObject previous=stats.get(cc);previous.put("requests",previous.optLong("requests")+item.optLong("requests"));previous.put("lastSeen",Math.max(previous.optLong("lastSeen"),item.optLong("lastSeen")));previous.remove("uniqueIps");}continue;}stats.put(cc,item);countries.add(cc);}
   for(String k:new String[]{"blocked","challenged"}){JSONArray list=controls.optJSONArray(k);if(list!=null)for(int i=0;i<list.length();i++){String cc=list.optString(i);if(validCountry(cc)&&!countries.contains(cc))countries.add(cc);}}
   render();int extra=0;for(String cc:countries)if(validCountry(cc)&&!stats.containsKey(cc))extra++;String detail=(extra>0?" · "+extra+" con política sin actividad":"")+(stats.containsKey("XX")?" · "+stats.get("XX").optLong("requests")+" accesos sin país identificado":"");note.setText((observed==null?"Actividad no disponible. ":"Países con actividad · "+periodLabel()+". ")+(ready?"WAF verificado.":"WAF no verificable.")+detail);
  }catch(Exception e){ready=false;controls=new JSONObject();render();note.setText("Respuesta no válida. No se habilitaron cambios.");}
 });}
 private boolean contains(String key,String cc){JSONArray list=controls.optJSONArray(key);if(list!=null)for(int i=0;i<list.length();i++)if(cc.equals(list.optString(i)))return true;return false;}
 private static final Set<String> ISO=new HashSet<>(Arrays.asList(Locale.getISOCountries()));
 private static boolean validCountry(String cc){return ISO.contains(cc);}
 private String policy(String cc){if(!ready||!validCountry(cc))return "unknown";return contains("blocked",cc)?"block":contains("challenged",cc)?"challenge":"allow";}
 private static String label(String p){return "block".equals(p)?"Bloqueado":"challenge".equals(p)?"En revisión":"allow".equals(p)?"Permitido":"Sin verificar";}
 private int tint(String p){return "block".equals(p)?RED:"challenge".equals(p)?BLUE:"allow".equals(p)?GREEN:muted;}
 private int fill(String p){if(dark)return "block".equals(p)?0xff522b37:"challenge".equals(p)?0xff25465d:"allow".equals(p)?0xff1a4939:0xff31464a;return "block".equals(p)?0xfffde8ec:"challenge".equals(p)?0xffe5f1fb:"allow".equals(p)?0xffdef5e7:0xffe6eeee;}
 private int chipText(String p){if(!dark)return tint(p);return "block".equals(p)?0xffffa8b1:"challenge".equals(p)?0xff9ad3ff:"allow".equals(p)?0xff9ae9b7:muted;}
 private String flag(String cc){if("XX".equals(cc)||!cc.matches("[A-Z]{2}"))return "◎";return new String(Character.toChars(0x1F1E6+cc.charAt(0)-'A'))+new String(Character.toChars(0x1F1E6+cc.charAt(1)-'A'));}
 private String name(String cc){return "XX".equals(cc)?"Desconocido":new Locale("",cc).getDisplayCountry(new Locale("es","UY"));}
 private String count(String cc){JSONObject x=stats.get(cc);return x==null?(observed==null?"—":"0"):String.valueOf(x.optLong("requests"));}
 private LinearLayout metric(String label,String n,String symbol,String p){LinearLayout tile=row();tile.setPadding(dp(8),dp(6),dp(6),dp(6));tile.setBackground(outlined(surface,fill(p),12));tile.setElevation(dp(1));LinearLayout icon=iconTile(glyph(p),chipText(p),fill(p),22);tile.addView(icon,new LinearLayout.LayoutParams(dp(37),dp(34)));LinearLayout words=col();words.setPadding(dp(8),0,0,0);words.addView(text(n,22,ink,true));words.addView(text(label,12,muted,false));tile.addView(words,new LinearLayout.LayoutParams(0,-2,1));return tile;}
 private void metricPair(LinearLayout target,View x,View y){LinearLayout line=row();line.addView(x,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(7);line.addView(y,p);add(target,line,-2,5);}
 private void render(){metrics.removeAllViews();rows.removeAllViews();suggestions.removeAllViews();int allowed=0,challenge=0,blocked=0;int detected=0,configuredOnly=0;for(String cc:countries){if(!validCountry(cc))continue;if(!stats.containsKey(cc)){configuredOnly++;continue;}detected++;switch(policy(cc)){case "allow":allowed++;break;case "challenge":challenge++;break;case "block":blocked++;break;}}
  metricPair(metrics,metric("Países detectados",observed==null?"—":String.valueOf(detected),"◎","unknown"),metric("Permitidos",ready&&observed!=null?String.valueOf(allowed):"—","✓","allow"));
  metricPair(metrics,metric("En revisión",ready&&observed!=null?String.valueOf(challenge):"—","ⓘ","challenge"),metric("Bloqueados",ready&&observed!=null?String.valueOf(blocked):"—","⊘","block"));
  int visible=0;
  for(String cc:countries){
   if(!validCountry(cc)||!stats.containsKey(cc))continue;
   if(visible==5)break;
   if(visible>0)add(rows,separator(),1,0);
   add(rows,countryRow(cc),-2,0);
   visible++;
  }
  if(visible==0){
   TextView empty=text(observed==null?"Datos aún no disponibles":"Sin países con actividad identificada",13,muted,false);
   empty.setGravity(Gravity.CENTER);add(rows,empty,52,0);
  }
  int n=0;for(String cc:countries){JSONObject x=stats.get(cc);if(x==null||n==2||!validCountry(cc)||"block".equals(policy(cc)))continue;boolean high=x.optLong("errors429")>=10;boolean review=x.optLong("errors404")>=15;if(!high&&!review)continue;String p="challenge";TextView tip=text(name(cc)+": "+(high?"respuestas 429":"respuestas 404")+("challenge".equals(policy(cc))?" · ya en revisión":" · revisar")+"  ›",12,chipText(p),true);tip.setPadding(dp(9),dp(6),dp(8),dp(6));tip.setBackground(bg(fill(p),9,0));tip.setOnClickListener(v->detail(cc));add(suggestions,tip,-2,4);n++;}
  if(n==0){TextView tip=text(observed==null?"ⓘ  Sin datos para evaluar":"✓  Sin patrones destacados",12,muted,false);tip.setPadding(dp(8),dp(6),dp(8),dp(6));tip.setBackground(bg(surface,9,border));add(suggestions,tip,-2,0);}
 }
 private View separator(){View line=new View(a);line.setBackgroundColor(border);return line;}
 private LinearLayout countryRow(String cc){LinearLayout line=row();line.setMinimumHeight(dp(44));line.setPadding(dp(5),dp(3),dp(4),dp(3));TextView flag=text(flag(cc),23,ink,false);flag.setGravity(Gravity.CENTER);flag.setBackground(bg(fill("unknown"),8,0));flag.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);line.addView(flag,new LinearLayout.LayoutParams(dp(39),dp(30)));LinearLayout names=col();names.setPadding(dp(3),0,dp(3),0);TextView title=text(name(cc),13,ink,true);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);names.addView(title);names.addView(text(!stats.containsKey(cc)?"Sin actividad en período":count(cc)+" accesos",11,muted,false));line.addView(names,new LinearLayout.LayoutParams(0,-2,1));View separator=new View(a);separator.setBackgroundColor(border);LinearLayout.LayoutParams divider=new LinearLayout.LayoutParams(dp(1),dp(23));divider.rightMargin=dp(6);line.addView(separator,divider);
 String p=policy(cc);LinearLayout state=row();state.setGravity(Gravity.CENTER);state.setPadding(dp(7),0,dp(5),0);state.setBackground(outlined(fill(p),surface,18));state.addView(new AlertGlyph(a,"allow".equals(p)?"check":glyph(p),chipText(p)),new LinearLayout.LayoutParams(dp(17),dp(17)));TextView stateLabel=text(label(p),11,chipText(p),true);stateLabel.setPadding(dp(3),0,dp(3),0);stateLabel.setSingleLine(true);state.addView(stateLabel);state.addView(new AlertGlyph(a,"down",chipText(p)),new LinearLayout.LayoutParams(dp(13),dp(13)));state.setTag("geo-policy-"+cc);state.setContentDescription(name(cc)+", "+label(p)+", cambiar política");state.setFocusable(true);state.setOnClickListener(v->{if(ready&&!"UY".equals(cc)&&validCountry(cc))choose(cc);else detail(cc);});line.addView(state,new LinearLayout.LayoutParams(-2,dp(29)));TextView detail=text("Ver ›",12,dark?0xff8adfd1:TEAL,true);detail.setGravity(Gravity.CENTER);detail.setOnClickListener(v->detail(cc));detail.setContentDescription("Ver actividad de "+name(cc));line.addView(detail,new LinearLayout.LayoutParams(dp(45),-1));return line;}
 private void detail(String cc){JSONObject x=stats.get(cc);String last="—";if(x!=null&&x.optLong("lastSeen")>0)last=java.time.Instant.ofEpochSecond(x.optLong("lastSeen")).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"));new AlertDialog.Builder(a,dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(flag(cc)+" "+name(cc)).setMessage("Accesos web observados: "+count(cc)+"\nIPs únicas: "+(x==null||!x.has("uniqueIps")?"—":x.optLong("uniqueIps"))+"\nÚltimo acceso: "+last+" UYT\nEstado: "+label(policy(cc))+"\n\nNo incluye todos los accesos ni intentos detenidos por WAF.").setPositiveButton("Cerrar",null).show();}
 private void showRules(){if(!active())return;Dialog sheet=new Dialog(a,dark?android.R.style.Theme_Material_Dialog:android.R.style.Theme_Material_Light_Dialog);LinearLayout box=col();box.setPadding(dp(16),dp(14),dp(16),dp(14));box.setBackground(bg(surface,22,border));heading(box,"shield","Reglas geográficas");add(box,text(ready?"Política vigente verificada en Cloudflare":"Política no disponible · actualizar para verificar",12,muted,false),-2,8);add(box,text("Alcance: web pública. Uruguay protegido. La revisión activa una comprobación de seguridad; el bloqueo deniega el acceso.",12,muted,false),-2,6);
  ScrollView scroll=new ScrollView(a);LinearLayout list=col();scroll.addView(list);int n=0;
  for(String key:new String[]{"blocked","challenged"}){JSONArray arr=controls.optJSONArray(key);if(arr==null||!ready)continue;for(int i=0;i<arr.length();i++){String cc=arr.optString(i);if(!validCountry(cc))continue;LinearLayout item=countryRow(cc);add(list,item,-2,3);n++;}}
  if(n==0)add(list,text(ready?"No hay restricciones geográficas configuradas.":"No se pueden comprobar las restricciones.",13,ink,false),-2,8);
  add(box,scroll,Math.min(260,Math.max(52,n*47)),8);TextView close=button("Cerrar",Color.WHITE,TEAL,()->sheet.dismiss());add(box,close,42,10);sheet.setContentView(box);sheet.show();Window w=sheet.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}
 }
 private void showAll(){if(!active())return;String[] names=new String[countries.size()];for(int i=0;i<names.length;i++){String cc=countries.get(i);names[i]=flag(cc)+" "+name(cc)+" · "+count(cc)+" · "+label(policy(cc));}if(names.length==0)return;new AlertDialog.Builder(a,dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert).setTitle("Todos los países").setItems(names,(d,i)->{if(ready&&!"UY".equals(countries.get(i))&&!"XX".equals(countries.get(i)))choose(countries.get(i));else detail(countries.get(i));}).setNegativeButton("Cerrar",null).show();}
 private void choose(String cc){if(!active()||busy||!ready||"UY".equals(cc)||!validCountry(cc))return;Dialog sheet=policySheet=new Dialog(a,dark?android.R.style.Theme_Material_Dialog:android.R.style.Theme_Material_Light_Dialog);LinearLayout box=col();box.setPadding(dp(14),dp(8),dp(14),dp(14));box.setBackground(outlined(surface,dark?0xff132932:0xffe9f6f1,23));View handle=new View(a);handle.setBackground(bg(muted,5,0));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(40),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;box.addView(handle,hp);gap(box,7);
  LinearLayout header=row();TextView f=text(flag(cc),30,ink,false);header.addView(f,new LinearLayout.LayoutParams(dp(45),-2));LinearLayout titles=col();titles.addView(text(name(cc),20,ink,true));JSONObject x=stats.get(cc);String last="—";if(x!=null&&x.optLong("lastSeen")>0)last=java.time.Instant.ofEpochSecond(x.optLong("lastSeen")).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"));titles.addView(text(count(cc)+" accesos · Último: "+last,12,muted,false));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));TextView close=text("×",24,muted,true);close.setGravity(Gravity.CENTER);close.setBackground(bg(fill("unknown"),20,0));close.setOnClickListener(v->sheet.dismiss());header.addView(close,new LinearLayout.LayoutParams(dp(30),dp(30)));box.addView(header);gap(box,10);
  String[] options={"allow","challenge","block"},titlesList={"Permitir acceso","Poner en revisión","Bloquear acceso"},symbols={"✓","ⓘ","⊘"},sub={"El país puede acceder normalmente.","Se aplicará una verificación de seguridad (Cloudflare).","Se denegará el acceso desde este país."};String[] selected={policy(cc)};RadioButton[] checks=new RadioButton[3];
  for(int i=0;i<3;i++){final int index=i;String p=options[i];LinearLayout choice=row();choice.setPadding(dp(7),dp(6),dp(6),dp(6));choice.setBackground(outlined(surface,fill(p),12));LinearLayout icon=iconTile(glyph(p),chipText(p),fill(p),25);choice.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));LinearLayout desc=col();desc.addView(text(titlesList[i],15,chipText(p),true));desc.addView(text(sub[i],11,muted,false));choice.addView(desc,new LinearLayout.LayoutParams(0,-2,1));RadioButton rb=new RadioButton(a);rb.setButtonTintList(android.content.res.ColorStateList.valueOf(chipText(p)));rb.setChecked(p.equals(selected[0]));rb.setClickable(false);checks[i]=rb;choice.addView(rb,new LinearLayout.LayoutParams(dp(36),dp(40)));choice.setOnClickListener(v->{selected[0]=options[index];for(int k=0;k<3;k++)checks[k].setChecked(k==index);});add(box,choice,-2,4);}
  TextView apply=button("Aplicar cambio",Color.WHITE,TEAL,()->{if(!active()||busy||selected[0].equals(policy(cc))){sheet.dismiss();return;}sheet.dismiss();change(cc,selected[0]);});apply.setBackground(gradient(0xff16a69c,0xff075267,15));add(box,apply,44,10);sheet.setContentView(box);sheet.show();Window w=sheet.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}
 }
 private static final class GlobeIllustration extends View {
  private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF parallels=new RectF();
  private final Path pin=new Path();
  private final boolean dark;
  GlobeIllustration(Activity activity,boolean dark){
   super(activity);this.dark=dark;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }
  @Override protected void onDraw(Canvas canvas){
   float scale=Math.min(getWidth(),getHeight())/72f;
   canvas.save();canvas.translate((getWidth()-72*scale)/2,(getHeight()-72*scale)/2);canvas.scale(scale,scale);
   paint.setStyle(Paint.Style.FILL);paint.setColor(dark?0xff23484b:0xffd8f4ec);
   canvas.drawCircle(33,36,26,paint);
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.35f);paint.setColor(dark?0xff79cabe:0xff478e87);
   canvas.drawCircle(33,36,23,paint);
   canvas.drawOval(22,13,44,59,paint);
   canvas.drawLine(10,36,56,36,paint);
   parallels.set(13,17,53,36);canvas.drawArc(parallels,21,138,false,paint);
   parallels.offset(0,18);canvas.drawArc(parallels,201,138,false,paint);
   paint.setStyle(Paint.Style.FILL);paint.setColor(dark?0xffa6ead7:0xff087f77);
   pin.reset();pin.moveTo(52,37);pin.cubicTo(48,32,44,28,44,23);pin.cubicTo(44,12,60,12,60,23);pin.cubicTo(60,28,56,32,52,37);pin.close();canvas.drawPath(pin,paint);
   paint.setColor(dark?0xff23484b:0xffe9f9f5);canvas.drawCircle(52,22,3,paint);
   canvas.restore();
  }
 }
 private void change(String cc,String p){if(!active()||busy||!ready)return;try{JSONObject body=new JSONObject().put("country",cc).put("action",p).put("revision",controls.getString("revision")).put("confirm",true);busy=true;note.setText("Aplicando política en Cloudflare…");api.call("PATCH",path(),body,(code,result,error)->{busy=false;if(!active())return;if(code!=200)Toast.makeText(a,"Cambio no confirmado. Consultando estado real.",Toast.LENGTH_LONG).show();load();});}catch(Exception e){note.setText("No se pudo preparar la política.");}}
}
