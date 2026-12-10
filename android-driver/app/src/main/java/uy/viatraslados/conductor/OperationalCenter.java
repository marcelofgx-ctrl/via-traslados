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
 private final boolean night;
 static boolean nightMode(Activity a){return (a.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;}
 private OperationalCenter(Activity a){this(a,false);}
 private OperationalCenter(Activity a,boolean night){this.a=a;this.night=night;}
 private int surface(int c){
  if(!night)return c;
  switch(c){case Color.WHITE:return 0xff1b2d37;case 0xfff1f5f7:return 0xff101e27;case 0xffedf3f7:return 0xff243b48;case 0xffe6f6ee:return 0xff224338;case 0xffd4e1e7:case 0xffdee8ee:case 0xffcadde5:return 0xff405765;default:return c;}
 }
 private int foreground(int c){
  if(!night)return c;
  switch(c){case INK:return 0xffe8f0f4;case MUTED:return 0xffaec3cf;case PETROL:case 0xff285a73:case 0xff254f65:case 0xff476a7e:return 0xffb4dcef;case 0xffa35448:return 0xfff3b4a8;case 0xff966d25:return 0xfff1d291;case 0xff376b9b:return 0xffaacff5;case 0xff197763:return 0xff9be1ca;case 0xff536b80:return 0xffc7d9e5;case 0xff668493:return 0xffa8c4d2;default:return c;}
 }
 static Dialog page(Activity a,String title,String subtitle,LinearLayout[] sections){
  OperationalCenter ui=new OperationalCenter(a);Dialog d=new Dialog(a,ui.night?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout root=ui.column();root.setBackgroundColor(ui.surface(0xfff1f5f7));LinearLayout header=ui.row();header.setPadding(ui.dp(10),ui.dp(8),ui.dp(12),ui.dp(8));header.setBackground(ui.gradient());
  Button back=ui.button("‹",false,()->d.dismiss());back.setContentDescription("Volver al panel");header.addView(back,new LinearLayout.LayoutParams(ui.dp(48),ui.dp(48)));
  LinearLayout words=ui.column();words.setPadding(ui.dp(10),0,0,0);ui.line(words,title,19,Color.WHITE,true,2);ui.line(words,subtitle,11,0xffd4e9ed,false,0);header.addView(words,new LinearLayout.LayoutParams(0,-2,1));root.addView(header);
  ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);LinearLayout body=ui.column();body.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(12));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout footer=ui.column();footer.setPadding(ui.dp(12),ui.dp(8),ui.dp(12),ui.dp(10));footer.setBackgroundColor(ui.surface(Color.WHITE));root.addView(footer);sections[0]=body;sections[1]=footer;d.setContentView(root);d.show();if(d.getWindow()!=null)d.getWindow().setLayout(-1,-1);return d;
 }

 private int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private LinearLayout column(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
 private LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 private TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(foreground(color));if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
 private void line(LinearLayout l,String s,float size,int color,boolean bold,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(gap);l.addView(text(s,size,color,bold),p);}
 private GradientDrawable bg(int c,int radius,int border){GradientDrawable d=new GradientDrawable();d.setColor(surface(c));d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),surface(border));return d;}
 private GradientDrawable gradient(){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff00a38d,0xff077d80,0xff073c54});g.setCornerRadius(dp(13));g.setStroke(dp(1),0xff87b8c1);return g;}
 private Button button(String title,boolean primary,Runnable run){Button b=new Button(a);b.setText(title);b.setAllCaps(false);b.setTextSize(13);b.setMinWidth(0);b.setPadding(dp(8),0,dp(8),0);b.setTextColor(primary?Color.WHITE:foreground(PETROL));b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setStateListAnimator(null);b.setElevation(dp(1));b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x220b6174),primary?gradient():bg(Color.WHITE,9,BORDER),null));b.setOnClickListener(v->run.run());return b;}
 private void space(LinearLayout l,int n){l.addView(new View(a),new LinearLayout.LayoutParams(1,dp(n)));}
 private LinearLayout card(){LinearLayout l=column();l.setBackground(bg(Color.WHITE,13,BORDER));l.setPadding(dp(10),dp(9),dp(10),dp(9));l.setElevation(dp(1));return l;}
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
     EditText field=new EditText(a);field.setSingleLine(true);field.setInputType(InputType.TYPE_CLASS_NUMBER);field.setTextSize(16);field.setTextColor(foreground(INK));field.setGravity(Gravity.CENTER);field.setText(""+config.getInt(keys[i]));field.setContentDescription(labels[i]+" en minutos");field.setBackground(bg(0xffedf3f7,8,0xffcadde5));fields[i]=field;entry.addView(field,new LinearLayout.LayoutParams(dp(62),dp(48)));entry.addView(text(" min",12,MUTED,false));group.addView(entry);space(group,7);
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
 static void reservations(Activity a,LinearLayout[] sections,Dialog panel,Api api,Guard guard){reservations(a,sections,panel,api,guard,null);}
 static void reservations(Activity a,LinearLayout[] sections,Dialog panel,Api api,Guard guard,java.util.function.Consumer<JSONObject> assignment){new OperationalCenter(a).listReservations(sections,api,guard,assignment);}
 private void listReservations(LinearLayout[] sections,Api api,Guard guard,java.util.function.Consumer<JSONObject> assignment){
  LinearLayout body=sections[0];ReservationPremiumUi ui=new ReservationPremiumUi(a);body.setTag("premium-reservation-body");body.setClipChildren(false);body.setClipToPadding(false);
  String[] keys={"current","running","history","cancelled"},labels={"Vigentes","En curso","Históricas","Canceladas"},icons={"calendar","car","document","cancel"};int[] colors={0xff00684c,0xff0758a6,0xff57259a,0xffa71e36},starts={0xfff0fff9,0xffeff8ff,0xfff9f4ff,0xfffff6f7},ends={0xffc6f3e3,0xffd3eafa,0xffe9ddfc,0xfffbdbe1},edges={0xffade3d1,0xffb4d8f4,0xffd8c7f5,0xfff3c3cb};
  TextView[] counts=new TextView[4];final boolean[] reviewSupported={false};LinearLayout metrics=row();metrics.setClipChildren(false);metrics.setClipToPadding(false);ui.append(body,metrics,57,8);
  LinearLayout reviewStrip=row();reviewStrip.setPadding(dp(8),0,dp(7),0);reviewStrip.setBackground(ui.touch(0xfffffbef,0xffffefd2,12,0xfff5ce8d));reviewStrip.addView(ui.glyph("warning",0xffbf790c),new LinearLayout.LayoutParams(dp(22),dp(22)));
  Button review=button("Por revisar · —",false,()->{});review.setEnabled(false);review.setTextColor(0xff8c4a0a);review.setTextSize(12);review.setBackgroundColor(Color.TRANSPARENT);review.setPadding(dp(5),0,dp(3),0);reviewStrip.addView(review,new LinearLayout.LayoutParams(-2,dp(42)));TextView reviewInfo=ui.text("Solicitudes pendientes o datos a confirmar",10,0xff6c5946,false);reviewInfo.setMaxLines(2);reviewStrip.addView(reviewInfo,new LinearLayout.LayoutParams(0,-2,1));reviewStrip.addView(ui.glyph("right",0xff9e5409),new LinearLayout.LayoutParams(dp(15),dp(20)));reviewStrip.setOnClickListener(v->{if(review.isEnabled())review.performClick();});ui.append(body,reviewStrip,42,7);
  String[] group={"all"},searchTerm={""};int[] page={0},generation={0},sortMode={0};LinearLayout filter=row();filter.setPadding(dp(3),dp(3),dp(3),dp(3));ui.surface(filter,Color.WHITE,0xfff2faf6,22,0xffd5e4e0,1);Button all=button("Todas",false,()->{});filter.addView(all,new LinearLayout.LayoutParams(0,dp(35),1));Button archived=button("Archivadas",false,()->{});filter.addView(archived,new LinearLayout.LayoutParams(0,dp(35),1));ui.button(all,true);ui.button(archived,false);ui.append(body,filter,41,7);
  LinearLayout searchLine=row();LinearLayout field=row();field.setPadding(dp(8),0,dp(5),0);ui.surface(field,Color.WHITE,0xfffbfefd,12,ReservationPremiumUi.BORDER,1);
  View search=ui.glyph("search",0xff345b60);search.setContentDescription("Buscar");search.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);field.addView(search,new LinearLayout.LayoutParams(dp(24),dp(32)));
  EditText query=new EditText(a);query.setSingleLine(true);query.setTextSize(12);query.setTextColor(ReservationPremiumUi.INK);query.setHintTextColor(0xff55736d);query.setHint("Pasajero, conductor, reserva…");query.setPadding(dp(5),0,0,0);query.setBackgroundColor(Color.TRANSPARENT);query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);field.addView(query,new LinearLayout.LayoutParams(0,dp(40),1));searchLine.addView(field,new LinearLayout.LayoutParams(0,dp(42),1));
  View filterButton=ui.iconButton("filter","Filtrar reservas",()->{}),sortButton=ui.iconButton("sort","Ordenar esta página",()->{});for(View control:new View[]{filterButton,sortButton}){LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(40),dp(42));sp.leftMargin=dp(5);searchLine.addView(control,sp);}ui.append(body,searchLine,42,7);
  final java.util.LinkedHashMap<String,JSONObject> visibleRows=new java.util.LinkedHashMap<>(),selected=new java.util.LinkedHashMap<>();
  final java.util.Map<String,CheckBox> checks=new java.util.LinkedHashMap<>();
  final java.util.Map<String,LinearLayout> tiles=new java.util.LinkedHashMap<>();
  final boolean[] busy={false},syncing={false};
  LinearLayout toolbar=row();toolbar.setPadding(dp(5),dp(3),dp(5),dp(3));ui.surface(toolbar,0xfff0fff9,0xffdbf7ed,12,0xffaee5d4,0);
  TextView selectionCount=text("0 seleccionadas",10,0xff00685e,true);LinearLayout selectionBox=column();selectionBox.setGravity(Gravity.CENTER);selectionCount.setGravity(Gravity.CENTER);selectionBox.addView(selectionCount);toolbar.addView(selectionBox,new LinearLayout.LayoutParams(0,-2,1.05f));
  Button selectAll=button("Todas visibles",false,()->{}),remove=button("Gestionar",true,()->{});ui.button(selectAll,false);ui.button(remove,true);selectAll.setTextSize(10);remove.setTextSize(11);
  selectAll.setTextSize(9);selectionBox.addView(selectAll,new LinearLayout.LayoutParams(-1,dp(24)));
  LinearLayout assign=reservationShortcut(ui,"people","Asignar"),reprogram=reservationShortcut(ui,"calendar","Reprogramar"),cancel=reservationShortcut(ui,"cancel","Cancelar");
  for(LinearLayout shortcut:new LinearLayout[]{assign,reprogram,cancel})toolbar.addView(shortcut,new LinearLayout.LayoutParams(0,dp(44),shortcut==reprogram?.94f:.75f));
  LinearLayout.LayoutParams rm=new LinearLayout.LayoutParams(0,dp(39),1.0f);rm.leftMargin=dp(4);toolbar.addView(remove,rm);ui.append(body,toolbar,52,7);
  Runnable paint=()->{
   syncing[0]=true;
   for(String id:checks.keySet()){boolean on=selected.containsKey(id);checks.get(id).setChecked(on);checks.get(id).setEnabled(!busy[0]);ui.surface(tiles.get(id),Color.WHITE,on?0xfff3fffa:0xfffafdfc,13,on?0xff99dcc6:0xffdce9e5,2);}
   syncing[0]=false;
   selectionCount.setText(selected.size()+" seleccionadas");selectAll.setText(!visibleRows.isEmpty()&&selected.size()==visibleRows.size()?"Limpiar":"Todas visibles");
   selectAll.setEnabled(!busy[0]&&!visibleRows.isEmpty());remove.setEnabled(!busy[0]&&!selected.isEmpty());remove.setAlpha(remove.isEnabled()?1f:.50f);boolean one=!busy[0]&&selected.size()==1;for(View action:new View[]{assign,reprogram,cancel}){boolean enabled=one&&(action!=assign||assignment!=null);action.setEnabled(enabled);action.setAlpha(enabled?1f:.40f);}
  };
  selectAll.setOnClickListener(v->{if(busy[0]||!guard.valid())return;if(selected.size()==visibleRows.size())selected.clear();else{selected.clear();selected.putAll(visibleRows);}paint.run();});paint.run();
  TextView heading=ui.text("TODAS LAS RESERVAS",10,0xff52756d,true);body.addView(heading);space(body,4);LinearLayout list=column();list.setClipChildren(false);body.addView(list);Runnable[] loader={null};
  loader[0]=()->{
   if(!guard.valid()||busy[0])return;ui.button(all,!"archived".equals(group[0]));ui.button(archived,"archived".equals(group[0]));int request=++generation[0];for(TextView count:counts)if(count!=null)count.setText("—");selected.clear();visibleRows.clear();checks.clear();tiles.clear();paint.run();list.removeAllViews();line(list,"Consultando reservas…",13,MUTED,false,0);
   api.call("GET","/api/admin/reservation-center?group="+group[0]+"&page="+page[0]+"&q="+Uri.encode(searchTerm[0]),null,(code,response,error)->{
    if(!guard.valid()||request!=generation[0])return;list.removeAllViews();
    if(code!=200){line(list,error==null||error.isEmpty()?"No se pudieron consultar las reservas.":error,13,0xffa35448,false,8);Button retry=button("Reintentar",true,loader[0]);ui.button(retry,true);ui.append(list,retry,44,5);return;}
    try{
     JSONObject data=new JSONObject(response),totals=data.getJSONObject("counts");JSONArray rows=data.getJSONArray("rows");for(int i=0;i<4;i++)counts[i].setText(""+totals.optInt(keys[i]));reviewSupported[0]=totals.has("review");review.setEnabled(reviewSupported[0]);review.setText(reviewSupported[0]?"Por revisar · "+totals.optInt("review"):"Por revisar · pendiente del servidor");int total=0;for(String key:keys)total+=totals.optInt(key);total+=totals.optInt("review");all.setText("Todas ("+data.optInt("allCount",total)+")");archived.setText(data.has("archivedCount")?"Archivadas ("+data.optInt("archivedCount")+")":"Archivadas");
     java.util.ArrayList<JSONObject> ordered=new java.util.ArrayList<>();for(int i=0;i<rows.length();i++)ordered.add(rows.getJSONObject(i));if(sortMode[0]!=0)ordered.sort((x,y)->{int order=(x.optString("date")+" "+x.optString("time")).compareTo(y.optString("date")+" "+y.optString("time"));return sortMode[0]==1?order:-order;});
     for(JSONObject item:ordered){String id=item.optString("id");if(id.isEmpty())continue;visibleRows.put(id,item);
      LinearLayout tile=premiumReservationRow(item,()->{if(guard.valid()&&!busy[0])record(item,api,guard,loader[0]);});CheckBox check=new CheckBox(a);check.setButtonTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff078d79,0xff7d979e}));check.setPadding(0,0,0,0);check.setContentDescription("Seleccionar reserva "+id);tile.addView(check,1,new LinearLayout.LayoutParams(dp(35),dp(48)));checks.put(id,check);tiles.put(id,tile);
      check.setOnCheckedChangeListener((v,checked)->{if(syncing[0]||busy[0]||!guard.valid())return;if(checked)selected.put(id,item);else selected.remove(id);paint.run();});append(list,tile,5);}
     paint.run();if(rows.length()==0){LinearLayout empty=column();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(12),dp(22),dp(12),dp(22));ui.surface(empty,0xfffcfffe,0xffe6faf2,18,0xffd7ece3,1);FrameLayout illustration=new FrameLayout(a);illustration.setBackground(ui.grad(0xffe3fff2,0xffb7efdf,24,0xffc3e8db));illustration.addView(ui.glyph("calendar",ReservationPremiumUi.GREEN),new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.CENTER));empty.addView(illustration,new LinearLayout.LayoutParams(dp(74),dp(74)));space(empty,12);TextView no=ui.text("No hay reservas para este filtro",16,ReservationPremiumUi.INK,true);no.setGravity(Gravity.CENTER);empty.addView(no);space(empty,6);TextView help=ui.text("Probá con otra búsqueda o consultá las archivadas.",12,MUTED,false);help.setGravity(Gravity.CENTER);empty.addView(help);ui.append(list,empty,-2,8);}
     LinearLayout nav=row();if(page[0]>0)nav.addView(button("Anterior",false,()->{if(busy[0])return;page[0]--;loader[0].run();}),new LinearLayout.LayoutParams(0,dp(44),1));
     if(data.optBoolean("hasMore"))nav.addView(button("Siguiente",false,()->{if(busy[0])return;page[0]++;loader[0].run();}),new LinearLayout.LayoutParams(0,dp(44),1));append(list,nav,6);line(list,"Página "+(page[0]+1)+" · Datos del servidor",11,MUTED,false,0);
    }catch(Exception e){line(list,"Respuesta de reservas inválida.",13,0xffa35448,false,0);}
   });
  };
  assign.setOnClickListener(v->{if(!guard.valid()||busy[0]||selected.size()!=1||assignment==null)return;assignment.accept(selected.values().iterator().next());});
  reprogram.setOnClickListener(v->{if(guard.valid()&&!busy[0]&&selected.size()==1)record(selected.values().iterator().next(),api,guard,loader[0],"reschedule");});
  cancel.setOnClickListener(v->{if(guard.valid()&&!busy[0]&&selected.size()==1)record(selected.values().iterator().next(),api,guard,loader[0],"cancelled");});
  for(int i=0;i<4;i++){final int ix=i;LinearLayout metric=row();metric.setPadding(dp(4),0,dp(3),0);metric.setBackground(ui.touch(starts[i],ends[i],12,edges[i]));metric.setElevation(dp(1));FrameLayout badge=new FrameLayout(a);badge.setBackground(ui.grad(starts[i],ends[i],14,0));badge.addView(ui.glyph(icons[i],colors[i]),new FrameLayout.LayoutParams(dp(21),dp(21),Gravity.CENTER));metric.addView(badge,new LinearLayout.LayoutParams(dp(27),dp(32)));LinearLayout words=column();words.setGravity(Gravity.CENTER);TextView number=ui.text("—",21,colors[i],true);number.setGravity(Gravity.CENTER);counts[i]=number;words.addView(number);TextView caption=ui.text(labels[i],9.5f,colors[i],false);caption.setGravity(Gravity.CENTER);caption.setSingleLine(true);words.addView(caption);metric.addView(words,new LinearLayout.LayoutParams(0,-2,1));metric.setContentDescription(labels[i]+", filtrar reservas");metric.setFocusable(true);metric.setOnClickListener(v->{if(busy[0])return;group[0]=keys[ix];page[0]=0;heading.setText(labels[ix].toUpperCase(Locale.ROOT));loader[0].run();});LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(0,-1,1);if(i>0)mp.leftMargin=dp(4);metrics.addView(metric,mp);}
  review.setOnClickListener(v->{if(reviewSupported[0]&&!busy[0]){group[0]="review";page[0]=0;heading.setText("RESERVAS POR REVISAR");loader[0].run();}});
  remove.setOnClickListener(v->{if(!guard.valid()||busy[0]||selected.isEmpty())return;busy[0]=true;paint.run();java.util.List<JSONObject> snapshot=new java.util.ArrayList<>(selected.values());reviewSelection(snapshot,0,new java.util.ArrayList<>(),new java.util.ArrayList<>(),new java.util.ArrayList<>(),api,guard,()->{busy[0]=false;paint.run();},()->{busy[0]=false;loader[0].run();});});
  all.setOnClickListener(v->{if(busy[0])return;group[0]="all";page[0]=0;heading.setText("TODAS LAS RESERVAS");loader[0].run();});
  archived.setOnClickListener(v->{if(busy[0])return;group[0]="archived";page[0]=0;heading.setText("ARCHIVADAS");loader[0].run();});
  Runnable doSearch=()->{if(busy[0])return;String s=query.getText().toString().trim();if(s.length()>100){toast("La búsqueda admite hasta 100 caracteres.");return;}searchTerm[0]=s;page[0]=0;loader[0].run();};search.setOnClickListener(v->doSearch.run());query.setOnEditorActionListener((v,action,event)->{doSearch.run();return true;});filterButton.setOnClickListener(v->{if(busy[0]||!guard.valid())return;PopupMenu popup=new PopupMenu(a,filterButton);String[] choices={"Todas","Vigentes","En curso","Históricas","Canceladas","Por revisar","Archivadas"},groups={"all","current","running","history","cancelled","review","archived"};for(int i=0;i<choices.length;i++){final int j=i;if(i==5&&!reviewSupported[0])continue;popup.getMenu().add(choices[i]).setOnMenuItemClickListener(m->{group[0]=groups[j];page[0]=0;heading.setText(choices[j].toUpperCase(Locale.ROOT));loader[0].run();return true;});}popup.show();});sortButton.setOnClickListener(v->{if(busy[0]||!guard.valid())return;PopupMenu popup=new PopupMenu(a,sortButton);String[] choices={"Orden del servidor","Fecha ascendente (esta página)","Fecha descendente (esta página)"};for(int i=0;i<choices.length;i++){final int j=i;popup.getMenu().add(choices[i]).setOnMenuItemClickListener(m->{sortMode[0]=j;loader[0].run();return true;});}popup.show();});loader[0].run();
 }
 // Preflight uses the existing founder-only detail contract, never guesses permissions from list state.
 private void reviewSelection(java.util.List<JSONObject> rows,int index,java.util.List<JSONObject> eligible,java.util.List<JSONObject> protectedRows,java.util.List<JSONObject> archivable,Api api,Guard guard,Runnable unlock,Runnable reload){
  if(!guard.valid()){unlock.run();return;}
  if(index==rows.size()){selectionSheet(eligible,protectedRows,archivable,api,guard,unlock,reload);return;}
  JSONObject item=rows.get(index);
  api.call("GET","/api/admin/reservation-center/"+Uri.encode(item.optString("id")),null,(code,response,error)->{
   if(!guard.valid()){unlock.run();return;}
   if(code!=200){unlock.run();toast("No se pudo verificar toda la selección. No se modificó ninguna reserva.");return;}
   try{JSONObject data=new JSONObject(response),record=data.getJSONObject("reservation");if(!item.optString("id").equals(record.optString("id")))throw new Exception();
    JSONObject allowed=data.getJSONObject("allowed");if(allowed.optBoolean("delete"))eligible.add(record);else protectedRows.add(record);if(allowed.optBoolean("archive"))archivable.add(record);
   }catch(Exception e){unlock.run();toast("No se pudo validar la selección.");return;}
   reviewSelection(rows,index+1,eligible,protectedRows,archivable,api,guard,unlock,reload);
  });
 }
 private void selectionSheet(java.util.List<JSONObject> eligible,java.util.List<JSONObject> protectedRows,java.util.List<JSONObject> archivable,Api api,Guard guard,Runnable unlock,Runnable reload){
  if(!guard.valid()){unlock.run();return;}
  Dialog sheet=new Dialog(a);LinearLayout panel=column();panel.setPadding(dp(16),dp(10),dp(16),dp(18));panel.setBackground(bg(Color.WHITE,22,0xffd2e3e6));
  View handle=new View(a);handle.setBackground(bg(0xffa5b5bd,5,0));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(38),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;panel.addView(handle,hp);space(panel,12);
  line(panel,"Gestionar reservas",20,INK,true,5);line(panel,(eligible.size()+protectedRows.size())+" seleccionadas · permisos verificados",13,MUTED,false,8);
  if(!eligible.isEmpty())line(panel,eligible.size()+" habilitadas para eliminación definitiva.",14,INK,false,5);
  if(!protectedRows.isEmpty())line(panel,protectedRows.size()+" protegidas frente a eliminación definitiva.",13,0xff91621c,true,6);
  if(!archivable.isEmpty()){
   line(panel,archivable.size()+" cerradas pueden archivarse sin perder el historial ni la trazabilidad económica.",13,INK,false,5);
   Button archive=button("Archivar "+archivable.size()+" cerradas",true,()->{});
   archive.setOnClickListener(v->{if(!guard.valid())return;new AlertDialog.Builder(a).setTitle("Archivar reservas").setMessage("Se archivarán "+archivable.size()+" reservas cerradas. Las demás no cambian. Podrás restaurarlas desde Archivadas.").setNegativeButton("Volver",null).setPositiveButton("Archivar",(d,w)->{if(!guard.valid())return;sheet.setCancelable(false);archive.setEnabled(false);applyArchive(archivable,0,0,api,guard,()->{sheet.dismiss();reload.run();});}).show();});append(panel,archive,8);
  }
  if(!eligible.isEmpty()&&protectedRows.isEmpty()){
   line(panel,"Esta acción es irreversible. Solo incluye reservas autorizadas por el servidor.",12,0xffa32c34,true,6);
   Button confirm=button("Revisar eliminación · "+eligible.size(),true,()->{});
   GradientDrawable red=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xffef535b,0xffa71932});red.setCornerRadius(dp(11));red.setStroke(dp(1),0xffd34a50);confirm.setBackground(red);
   confirm.setOnClickListener(v->{if(!guard.valid())return;sheet.dismiss();reviewDeletionList(eligible,api,guard,reload);});append(panel,confirm,8);
  }else if(!eligible.isEmpty()){line(panel,"Para eliminar, seleccioná únicamente reservas habilitadas.",12,MUTED,false,6);}
  if(eligible.isEmpty()&&archivable.isEmpty())line(panel,"No hay acciones de archivo o eliminación disponibles para estas reservas.",12,MUTED,false,6);
  Button cancel=button("Cancelar",false,()->sheet.dismiss());panel.addView(cancel,new LinearLayout.LayoutParams(-1,dp(48)));
  sheet.setContentView(panel);sheet.setOnDismissListener(d->unlock.run());sheet.show();Window window=sheet.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);window.setLayout(-1,-2);window.setGravity(Gravity.BOTTOM);}
 }
 private void applyArchive(java.util.List<JSONObject> rows,int index,int done,Api api,Guard guard,Runnable finish){
  if(!guard.valid()){finish.run();return;}if(index>=rows.size()){toast(done+" reservas archivadas.");finish.run();return;}
  JSONObject r=rows.get(index);try{
   JSONObject p=new JSONObject().put("action","archive").put("reason","Archivo múltiple confirmado por administración").put("expectedStatus",r.getString("status")).put("updatedAt",r.getString("updatedAt")).put("eventRevision",r.getLong("eventRevision")).put("auditRevision",r.getLong("auditRevision"));
   api.call("PATCH","/api/admin/reservation-center/"+Uri.encode(r.getString("id")),p,(code,result,error)->{
    if(!guard.valid()){finish.run();return;}if(code!=200){toast(done+" archivadas. Operación detenida; actualizá la lista antes de continuar.");finish.run();return;}applyArchive(rows,index+1,done+1,api,guard,finish);
   });
  }catch(Exception e){toast("No se pudo preparar el archivo. "+done+" archivadas.");finish.run();}
 }
 private void reviewDeletionList(java.util.List<JSONObject> rows,Api api,Guard guard,Runnable reload){
  if(!guard.valid())return;
  LinearLayout[] sections=new LinearLayout[2];Dialog dialog=page(a,"Eliminación de reservas","Solo reservas habilitadas por el servidor",sections);
  line(sections[0],"Revisá y confirmá cada eliminación definitiva.",13,0xffa32c34,true,8);
  for(JSONObject item:rows)append(sections[0],reservationRow(item,()->{if(guard.valid())record(item,api,guard,()->{dialog.dismiss();reload.run();});}),6);
  Button close=button("Volver al centro",false,()->dialog.dismiss());sections[1].addView(close,new LinearLayout.LayoutParams(-1,dp(48)));
 }
 private static String monthLabel(String y){try{return java.time.YearMonth.parse(y).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy",new Locale("es","UY"))).toUpperCase(Locale.ROOT);}catch(Exception e){return y;}}
 static String status(String s){switch(s){case "requested":return "Pendiente";case "quoted":return "Cotizada";case "accepted":return "Aceptada";case "confirmed":return "Confirmada";case "en_route":return "En recogida";case "arrived":return "En origen";case "in_progress":return "En viaje";case "completed":return "Finalizada";case "cancelled":return "Cancelada";default:return "Estado desconocido";}}
 private static String price(JSONObject item){return item.isNull("priceUyu")?"Sin cotizar":"$ "+String.format(new Locale("es","UY"),"%,d",item.optInt("priceUyu"));}
 private LinearLayout reservationShortcut(ReservationPremiumUi ui,String icon,String label){LinearLayout c=column();c.setGravity(Gravity.CENTER);c.setFocusable(true);c.setContentDescription(label+" reserva seleccionada");c.addView(ui.glyph(icon,ReservationPremiumUi.GREEN),new LinearLayout.LayoutParams(dp(20),dp(20)));TextView t=ui.text(label,9.5f,ReservationPremiumUi.GREEN,false);t.setGravity(Gravity.CENTER);t.setSingleLine(true);c.addView(t,new LinearLayout.LayoutParams(-1,-2));return c;}
 private LinearLayout premiumReservationRow(JSONObject item,Runnable open){
  ReservationPremiumUi ui=new ReservationPremiumUi(a);String state=item.optString("status");boolean review="review".equals(item.optString("operationalBucket"))||ReservationClock.review(item,System.currentTimeMillis()/1000),running="en_route".equals(state)||"arrived".equals(state)||"in_progress".equals(state);
  int accent=review?0xffec940d:running?0xff279aef:"cancelled".equals(state)?0xffd43c52:"completed".equals(state)?0xff8752cd:0xff00ba78;
  int ink=review?0xff985109:running?0xff0759a7:"cancelled".equals(state)?0xffa71e36:"completed".equals(state)?0xff57259a:0xff006747;
  int light=review?0xfffff0d6:running?0xffe0f0ff:"cancelled".equals(state)?0xffffe5e8:"completed".equals(state)?0xfff0e5fc:0xffd9f8e9;
  LinearLayout tile=row();tile.setPadding(dp(4),dp(5),dp(6),dp(5));tile.setMinimumHeight(dp(83));ui.surface(tile,Color.WHITE,0xfffafdfc,13,0xffdce9e5,2);View stripe=new View(a);stripe.setBackground(ui.grad(accent,accent,7,0));tile.addView(stripe,new LinearLayout.LayoutParams(dp(4),-1));
  FrameLayout icon=new FrameLayout(a);icon.setBackground(ui.grad(Color.WHITE,light,13,0));String kind=item.optString("serviceType","").toLowerCase(Locale.ROOT);icon.addView(ui.glyph(kind.equals("airport")||kind.equals("aeropuerto")?"plane":"car",ink),new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER));tile.addView(icon,new LinearLayout.LayoutParams(dp(31),dp(36)));
  LinearLayout info=column();info.setPadding(dp(6),0,0,0);LinearLayout top=row();TextView id=ui.text(item.optString("id"),12,ReservationPremiumUi.INK,true);id.setSingleLine(true);id.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(id,new LinearLayout.LayoutParams(0,-2,1));
  TextView badge=ui.text(review?"Por revisar":running?"En curso":"completed".equals(state)?"Histórica":"cancelled".equals(state)?"Cancelada":"Vigente",9.5f,ink,true);badge.setPadding(dp(5),dp(3),dp(5),dp(3));badge.setBackground(ui.grad(light,light,16,0));top.addView(badge);info.addView(top);
  String schedule;try{schedule=java.time.LocalDate.parse(item.optString("date")).format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM yyyy",new Locale("es","UY")))+" · "+item.optString("time");}catch(Exception e){schedule=item.optString("date")+" · "+item.optString("time");}
  premiumInfo(ui,info,"calendar",schedule,1);
  premiumInfo(ui,info,"pin",item.optString("origin")+" → "+item.optString("destination"),2);
  LinearLayout bottom=row();String pax=item.has("passengers")&&!item.isNull("passengers")?item.optInt("passengers")+" pax":"";String bags=item.has("luggage")&&!item.isNull("luggage")?item.optInt("luggage")+" valijas":"";String metadata=(pax+"   "+bags).trim();if(metadata.isEmpty())metadata=item.optString("name","");
  TextView extra=ui.text(metadata,10,0xff4b655d,false);extra.setSingleLine(true);extra.setEllipsize(android.text.TextUtils.TruncateAt.END);bottom.addView(extra,new LinearLayout.LayoutParams(0,-2,1));
  TextView amount=ui.text(item.has("priceUyu")&&!item.isNull("priceUyu")?price(item)+" UYU":"Sin cotizar",13.5f,ReservationPremiumUi.GREEN,true);amount.setGravity(Gravity.END);bottom.addView(amount);info.addView(bottom);tile.addView(info,new LinearLayout.LayoutParams(0,-2,1));
  View menu=ui.iconButton("more","Gestionar reserva "+item.optString("id"),open);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(30),dp(34));mp.leftMargin=dp(4);tile.addView(menu,mp);tile.setFocusable(true);tile.setOnClickListener(v->open.run());return tile;
 }
 private void premiumInfo(ReservationPremiumUi ui,LinearLayout parent,String icon,String value,int maxLines){LinearLayout l=row();l.addView(ui.glyph(icon,0xff087c65),new LinearLayout.LayoutParams(dp(13),dp(13)));TextView t=ui.text(value,10.5f,ReservationPremiumUi.INK,false);t.setPadding(dp(4),dp(2),0,dp(1));t.setMaxLines(maxLines);t.setEllipsize(android.text.TextUtils.TruncateAt.END);l.addView(t,new LinearLayout.LayoutParams(0,-2,1));parent.addView(l);}
 private LinearLayout reservationRow(JSONObject item,Runnable open){
  LinearLayout card=row();card.setPadding(dp(8),dp(8),dp(8),dp(8));card.setBackground(bg(Color.WHITE,10,BORDER));
  LinearLayout date=column();date.setGravity(Gravity.CENTER);date.setPadding(dp(3),dp(4),dp(3),dp(4));date.setBackground(bg(0xffedf3f7,7,0xffdee8ee));String raw=item.optString("date");TextView day=text(raw.length()==10?raw.substring(8):"—",23,0xff285a73,true);day.setGravity(Gravity.CENTER);date.addView(day);TextView clock=text(item.optString("time"),11,PETROL,true);clock.setGravity(Gravity.CENTER);date.addView(clock);card.addView(date,new LinearLayout.LayoutParams(dp(48),-2));
  LinearLayout info=column();LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,-2,1);ip.leftMargin=dp(8);TextView name=text(item.optString("name","Pasajero"),14,INK,true);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(name);TextView route=text(item.optString("origin")+" → "+item.optString("destination"),11,MUTED,false);route.setMaxLines(2);route.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(route);space(info,4);
  String state=item.optString("status");boolean needsReview="review".equals(item.optString("operationalBucket"))||ReservationClock.review(item,System.currentTimeMillis()/1000);int tint=needsReview?0xff966d25:"cancelled".equals(state)?0xffa35448:"completed".equals(state)?0xff536b80:"requested".equals(state)?0xff966d25:"quoted".equals(state)?0xff376b9b:0xff197763;
  LinearLayout bottom=row();TextView chip=text(needsReview?ReservationClock.reviewLabel(item,System.currentTimeMillis()/1000).isEmpty()?"Por revisar":ReservationClock.reviewLabel(item,System.currentTimeMillis()/1000):status(state),10,tint,true);chip.setPadding(dp(6),dp(4),dp(6),dp(4));chip.setBackground(bg((tint&0xffffff)|0x19000000,6,0));bottom.addView(chip);TextView amount=text(price(item),12,0xff254f65,true);amount.setGravity(Gravity.END);bottom.addView(amount,new LinearLayout.LayoutParams(0,-2,1));info.addView(bottom);card.addView(info,ip);TextView arrow=text("›",23,0xff668493,false);arrow.setGravity(Gravity.CENTER);card.addView(arrow,new LinearLayout.LayoutParams(dp(20),dp(48)));card.setFocusable(true);card.setOnClickListener(v->open.run());return card;
 }
 Dialog record(JSONObject item,Api api,Guard guard,Runnable reload){return record(item,api,guard,reload,"");}
 private Dialog record(JSONObject item,Api api,Guard guard,Runnable reload,String requestedAction){
  if(!guard.valid())return null;
  final String id=item.optString("id");if(id.isEmpty())return null;
  final OperationalCenter ui=new OperationalCenter(a,nightMode(a));
  Dialog d=new Dialog(a,ui.night?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout page=ui.column();page.setBackgroundColor(ui.night?0xff14282e:0xffeef6f4);
  LinearLayout header=ui.row();header.setPadding(ui.dp(8),ui.dp(6),ui.dp(12),ui.dp(6));header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,ui.night?new int[]{0xff20383f,0xff17343c}:new int[]{0xfffbfefd,0xffdaeee9}));
  AlertGlyph back=new AlertGlyph(a,"left",ui.foreground(PETROL));back.setPadding(ui.dp(11),ui.dp(11),ui.dp(11),ui.dp(11));back.setFocusable(true);back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);back.setContentDescription("Volver");back.setOnClickListener(v->d.dismiss());header.addView(back,new LinearLayout.LayoutParams(ui.dp(48),ui.dp(48)));
  LinearLayout heading=ui.column();ui.line(heading,"Detalle administrativo",19,INK,true,2);ui.line(heading,id,11,MUTED,false,0);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));header.addView(new AlertGlyph(a,"shield",ui.night?0xff91ded1:0xff08796c),new LinearLayout.LayoutParams(ui.dp(28),ui.dp(28)));page.addView(header);
  ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);
  LinearLayout body=ui.column();body.setPadding(ui.dp(10),ui.dp(6),ui.dp(10),ui.dp(6));scroll.addView(body);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout footer=ui.row();footer.setPadding(ui.dp(10),0,ui.dp(10),ui.dp(8));page.addView(footer,new LinearLayout.LayoutParams(-1,-2));d.setContentView(page);d.show();if(d.getWindow()!=null)d.getWindow().setLayout(-1,-1);
  String path="/api/admin/reservation-center/"+Uri.encode(id);
  ui.line(body,"Consultando estado actual…",13,MUTED,false,0);
  api.call("GET",path,null,(code,response,error)->{
   if(!d.isShowing()||!guard.valid())return;body.removeAllViews();
   if(code!=200){ui.line(body,error.isEmpty()?"No se pudo consultar el detalle.":error,13,0xffa35448,true,10);return;}
   try{
    JSONObject data=new JSONObject(response),r=data.getJSONObject("reservation"),allowed=data.getJSONObject("allowed");JSONArray events=data.getJSONArray("events"),audit=data.getJSONArray("audit");
    ui.renderCompactRecord(body,footer,d,r,allowed,events,audit,path,api,guard,reload);
    if("reschedule".equals(requestedAction)){if(allowed.optBoolean("reschedule"))ui.confirmAction(d,r,"reschedule","",path,api,guard,reload);else ui.toast("Esta reserva no admite cambios de fecha y hora.");}
    else if("cancelled".equals(requestedAction)){JSONArray statuses=allowed.optJSONArray("statuses");boolean permitted=false;if(statuses!=null)for(int i=0;i<statuses.length();i++)if("cancelled".equals(statuses.optString(i)))permitted=true;if(permitted)ui.confirmAction(d,r,"status","cancelled",path,api,guard,reload);else ui.toast("Esta reserva no admite cancelación administrativa.");}
   }catch(Exception ex){body.removeAllViews();ui.line(body,"Respuesta administrativa inválida.",13,0xffa35448,true,0);}
  });
  return d;
 }
 private LinearLayout compactRecordCard(){LinearLayout p=column();p.setPadding(dp(9),dp(6),dp(9),dp(6));GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,night?new int[]{0xff20383f,0xff253e45}:new int[]{0xfffbfefd,0xfff2faf6});g.setCornerRadius(dp(14));g.setStroke(dp(1),night?0xff40575b:0xffd2e4de);p.setBackground(g);return p;}
 private TextView oneLine(String s,int size,int color,boolean bold){TextView t=text(s,size,color,bold);t.setIncludeFontPadding(false);t.setSingleLine(true);t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;}
 private void miniHeading(LinearLayout p,String glyph,String title){LinearLayout h=row();h.addView(new AlertGlyph(a,glyph,night?0xff91ded1:0xff08796c),new LinearLayout.LayoutParams(dp(20),dp(20)));TextView t=oneLine(title,14,INK,true);t.setPadding(dp(6),0,0,0);h.addView(t,new LinearLayout.LayoutParams(0,-2,1));p.addView(h);}
 private void compactPair(LinearLayout p,View x,View y){LinearLayout h=row();h.addView(x,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams q=new LinearLayout.LayoutParams(0,-2,1);q.leftMargin=dp(6);h.addView(y,q);p.addView(h);}
 private LinearLayout miniField(String label,String value,boolean date){return miniField(label,value,date,false);}
 private LinearLayout miniField(String label,String value,boolean date,boolean completed){
  LinearLayout field=column();field.setPadding(dp(6),dp(4),dp(6),dp(4));
  if(date)field.setBackground(bg(completed?0xffe6f6ee:0xffedf3f7,9,BORDER));
  int tint=completed?0xff197763:date?0xff376b9b:INK;
  field.addView(text(label,10,MUTED,false));field.addView(text(value,12,tint,true));return field;
 }
 private static String shortSchedule(JSONObject r){try{return java.time.LocalDate.parse(r.optString("date")).format(java.time.format.DateTimeFormatter.ofPattern("d MMM",new Locale("es","UY")))+" · "+r.optString("time");}catch(Exception e){return "Fecha no disponible";}}
 private static java.time.Instant eventInstant(String raw){try{String iso=raw.replace(' ','T');if(!iso.endsWith("Z")&&!iso.matches(".*[+-]\\d{2}:\\d{2}$"))iso+="Z";return java.time.OffsetDateTime.parse(iso).toInstant();}catch(Exception e){return null;}}
 private static String compactEventDate(String raw){java.time.Instant t=eventInstant(raw);return t==null?"Fecha no disponible":t.atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("d MMM · HH:mm",new Locale("es","UY")));}
 private static String eventGlyph(String state){switch(state){case "completed":return "shield";case "cancelled":return "lock";case "in_progress":return "car";case "arrived":return "route";case "en_route":return "route";case "confirmed":return "calendar";case "accepted":return "document";case "quoted":return "wallet";default:return "clock";}}
 private int eventColor(String state){return foreground("completed".equals(state)||"in_progress".equals(state)?0xff197763:"cancelled".equals(state)?0xffa35448:"arrived".equals(state)?0xff966d25:"requested".equals(state)?MUTED:0xff376b9b);}
 private Dialog premiumSheet(String title,LinearLayout content){Dialog sheet=new Dialog(a,night?android.R.style.Theme_Material_Dialog:android.R.style.Theme_Material_Light_Dialog);LinearLayout shell=compactRecordCard();shell.setPadding(dp(14),dp(10),dp(14),dp(12));View grip=new View(a);grip.setBackground(bg(0xff668493,4,0));LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(36),dp(4));gp.gravity=Gravity.CENTER; shell.addView(grip,gp);space(shell,8);line(shell,title,18,INK,true,8);ScrollView scroll=new ScrollView(a);scroll.addView(content);content.measure(View.MeasureSpec.makeMeasureSpec(Math.max(dp(100),a.getResources().getDisplayMetrics().widthPixels-dp(44)),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));shell.addView(scroll,new LinearLayout.LayoutParams(-1,Math.min(content.getMeasuredHeight(),Math.round(a.getResources().getDisplayMetrics().heightPixels*.63f))));space(shell,8);shell.addView(button("Cerrar",false,sheet::dismiss),new LinearLayout.LayoutParams(-1,dp(44)));sheet.setContentView(shell);sheet.show();Window w=sheet.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}return sheet;}
 private void auditSheet(JSONArray audit){LinearLayout log=column();if(audit.length()==0)line(log,"Sin intervenciones registradas.",13,MUTED,false,0);for(int i=0;i<audit.length();i++){JSONObject e=audit.optJSONObject(i);if(e==null)continue;line(log,auditLabel(e.optString("action")),13,INK,true,2);line(log,localAuditTime(e.optLong("createdAt")),11,MUTED,false,2);try{JSONObject n=new JSONObject(e.optString("detail"));if(n.has("oldPrice"))line(log,"$ "+n.optInt("oldPrice")+" → $ "+n.optInt("newPrice")+" UYU",13,PETROL,true,3);if(n.has("oldDate"))line(log,n.optString("oldDate")+" "+n.optString("oldTime")+" → "+n.optString("newDate")+" "+n.optString("newTime"),12,PETROL,true,3);line(log,n.optString("reason",""),12,MUTED,false,6);}catch(Exception ignored){line(log,e.optString("detail"),12,MUTED,false,6);}}premiumSheet("Auditoría administrativa",log);}
 private void renderCompactRecord(LinearLayout body,LinearLayout footer,Dialog d,JSONObject r,JSONObject allowed,JSONArray events,JSONArray audit,String path,Api api,Guard guard,Runnable reload)throws JSONException{
  String state=r.optString("status"),actual="";java.time.Instant completed=null;for(int i=0;i<events.length();i++){JSONObject e=events.optJSONObject(i);if(e!=null&&state.equals(e.optString("newStatus"))){actual=e.optString("createdAt");if("completed".equals(state))completed=eventInstant(actual);break;}}
  LinearLayout summary=compactRecordCard(),top=row();TextView tag=oneLine(status(state)+(r.optInt("archived")==1?" · Archivada":""),13,eventColor(state),true);tag.setPadding(dp(8),dp(5),dp(8),dp(5));tag.setBackground(bg("completed".equals(state)?0xffe6f6ee:0xffedf3f7,18,BORDER));top.addView(tag);top.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));LinearLayout amount=column();amount.setGravity(Gravity.END);amount.addView(oneLine("Importe del traslado",10,MUTED,false));amount.addView(oneLine(price(r)+(r.isNull("priceUyu")?"":" UYU"),18,INK,true));top.addView(amount,new LinearLayout.LayoutParams(-2,-2));summary.addView(top);space(summary,5);
  compactPair(summary,miniField("Pasajero",r.optString("name","—"),false),miniField("Conductor",r.isNull("driverName")?"Sin asignar":r.optString("driverName"),false));space(summary,4);
  compactPair(summary,miniField("Programado",shortSchedule(r),true),miniField("completed".equals(state)?"Finalizado":"Último estado",actual.isEmpty()?"Fecha no disponible":compactEventDate(actual),true,"completed".equals(state)));append(body,summary,6);
  LinearLayout route=compactRecordCard();miniHeading(route,"route","Recorrido  ›");route.addView(routeStop("Origen",r.optString("origin"),"route"));
  View connector=new View(a);connector.setBackgroundColor(surface(BORDER));
  LinearLayout.LayoutParams connectorParams=new LinearLayout.LayoutParams(dp(1),dp(5));connectorParams.leftMargin=dp(9);route.addView(connector,connectorParams);
  route.addView(routeStop("Destino",r.optString("destination"),"check"));
  JSONObject estimate=r.optJSONObject("route");String routeSummary=routeEstimate(estimate);
  if(!routeSummary.isEmpty())line(route,routeSummary,11,MUTED,false,0);route.setOnClickListener(v->{if(!guard.valid())return;LinearLayout full=column();line(full,"Origen",11,PETROL,true,3);line(full,r.optString("origin"),14,INK,true,12);line(full,"Destino",11,PETROL,true,3);line(full,r.optString("destination"),14,INK,true,0);if(!routeSummary.isEmpty())line(full,routeSummary,11,MUTED,false,0);premiumSheet("Recorrido completo",full);});append(body,route,6);
  LinearLayout history=compactRecordCard();miniHeading(history,"clock","Historial del traslado  ›");
  LinearLayout entries=column();
  history.addView(entries);
  Runnable historySheet=()->{if(!guard.valid())return;LinearLayout full=column();try{renderEvents(full,events,"newStatus");}catch(Exception ignored){}premiumSheet("Historial completo",full);};
  history.setFocusable(true);
  history.setOnClickListener(v->historySheet.run());
  int initialRows=Math.min(events.length(),2);
  if(events.length()==0)line(entries,"Sin acontecimientos registrados.",12,MUTED,false,0);
  for(int i=0;i<initialRows;i++){View row=historyEntry(events.optJSONObject(i),i>0?events.optJSONObject(i-1):null);if(row!=null)entries.addView(row);}
  if(initialRows<events.length()){
   TextView more=text("Ver historial completo · "+events.length()+" eventos  ›",11,PETROL,true);
   entries.addView(more);
   ScrollView viewport=(ScrollView)body.getParent();
   View.OnLayoutChangeListener fit=new View.OnLayoutChangeListener(){
    @Override public void onLayoutChange(View v,int left,int top,int right,int bottom,int oldLeft,int oldTop,int oldRight,int oldBottom){
     if(entries.getWidth()==0||viewport.getHeight()==0)return;
     body.removeOnLayoutChangeListener(this);
     int remaining=viewport.getHeight()-body.getHeight();
     int width=View.MeasureSpec.makeMeasureSpec(entries.getWidth(),View.MeasureSpec.EXACTLY);
     for(int i=initialRows;i<events.length();i++){
      View row=historyEntry(events.optJSONObject(i),i>0?events.optJSONObject(i-1):null);
      if(row==null)continue;
      row.measure(width,View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
      int available=remaining+(i==events.length()-1?more.getHeight():0);
      if(row.getMeasuredHeight()>available)break;
      entries.addView(row,entries.indexOfChild(more));
      remaining-=row.getMeasuredHeight();
      if(i==events.length()-1)entries.removeView(more);
     }
    }
   };
   body.addOnLayoutChangeListener(fit);
  }
  append(body,history,6);
  long scheduled=ReservationClock.scheduled(r);if((completed!=null&&scheduled!=Long.MIN_VALUE&&completed.getEpochSecond()<scheduled)||("completed".equals(state)&&completed==null)||scheduled==Long.MIN_VALUE){LinearLayout note=compactRecordCard();miniHeading(note,"clock","Observación temporal");String msg=scheduled==Long.MIN_VALUE?"Horario programado inválido":completed==null?"Finalización sin fecha de evento verificable":"Finalización anterior al horario previsto";note.addView(text(msg,11,0xff966d25,true));LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(5);body.addView(note,np);}
  Button auditButton=button("Auditoría · "+audit.length(),false,()->{if(guard.valid())auditSheet(audit);});footer.addView(auditButton,new LinearLayout.LayoutParams(0,dp(44),1));
  java.util.ArrayList<String> actions=new java.util.ArrayList<>(),labels=new java.util.ArrayList<>();JSONArray statuses=allowed.getJSONArray("statuses");
  for(int i=0;i<statuses.length();i++){String st=statuses.optString(i);actions.add("status:"+st);labels.add("Cambiar a "+status(st));}
  for(String[] spec:new String[][]{{"reschedule","Modificar fecha y hora"},{"rectifyPrice","Rectificar importe"},{"archive","Archivar reserva"},{"restore","Restaurar del archivo"},{"delete","Eliminar definitivamente"}})if(allowed.optBoolean(spec[0])){actions.add(spec[0].equals("rectifyPrice")?"rectify-price":spec[0]);labels.add(spec[1]);}
  java.util.function.IntConsumer execute=i->{if(!guard.valid()||!d.isShowing())return;String action=actions.get(i);confirmAction(d,r,action.startsWith("status:")?"status":action,action.startsWith("status:")?action.substring(7):"",path,api,guard,reload);};
  if(!actions.isEmpty()){Button action=button(actions.size()==1?labels.get(0):"Acciones  ›",false,()->{if(!guard.valid())return;if(actions.size()==1){execute.accept(0);return;}LinearLayout options=column();final Dialog[] sheet={null};for(int i=0;i<labels.size();i++){final int index=i;Button b=button(labels.get(i),false,()->{if(sheet[0]!=null)sheet[0].dismiss();execute.accept(index);});append(options,b,5);}sheet[0]=premiumSheet("Acciones administrativas",options);});action.setBackground(bg(0xffedf3f7,12,BORDER));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(44),1);p.leftMargin=dp(6);footer.addView(action,p);}
 }
 private LinearLayout routeStop(String label,String address,String glyph){
  LinearLayout stop=row();
  stop.addView(new AlertGlyph(a,glyph,foreground(PETROL)),new LinearLayout.LayoutParams(dp(19),dp(19)));
  TextView value=oneLine(label+" · "+address,12,INK,true);value.setPadding(dp(6),0,0,0);stop.addView(value);
  return stop;
 }
 private static String routeEstimate(JSONObject route){
  if(route==null)return "";
  double distance=route.optDouble("distanceKm"), duration=route.optDouble("durationMinutes");
  if(!Double.isFinite(distance)||!Double.isFinite(duration)||distance<=0||duration<=0)return "";
  return String.format(new Locale("es","UY"),"Estimado · %.1f km · %d min",distance,Math.round(duration));
 }
 private static java.time.ZonedDateTime localEventTime(JSONObject event){
  if(event==null)return null;
  java.time.Instant time=eventInstant(event.optString("createdAt"));
  return time==null?null:time.atZone(java.time.ZoneId.of("America/Montevideo"));
 }
 private View historyEntry(JSONObject event,JSONObject previous){
  if(event==null)return null;
  String status=event.optString("newStatus");
  LinearLayout entry=row();entry.setMinimumHeight(dp(26));entry.setTag("compact-trip-event");
  entry.addView(new AlertGlyph(a,eventGlyph(status),eventColor(status)),new LinearLayout.LayoutParams(dp(19),dp(19)));
  TextView label=text(status(status),12,INK,true);label.setPadding(dp(7),0,dp(5),0);
  entry.addView(label,new LinearLayout.LayoutParams(0,-2,1));
  java.time.ZonedDateTime time=localEventTime(event);
  java.time.ZonedDateTime earlierRow=localEventTime(previous);
  String timestamp=time!=null&&earlierRow!=null&&time.toLocalDate().equals(earlierRow.toLocalDate())
      ?time.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
      :compactEventDate(event.optString("createdAt"));
  entry.addView(text(timestamp,11,MUTED,false));
  return entry;
 }
 static void timeline(Activity a,LinearLayout parent,JSONObject trip,Api api,Guard guard){
  OperationalCenter ui=new OperationalCenter(a,nightMode(a));String id=trip.optString("id");LinearLayout card=ui.compactRecordCard();
  LinearLayout h=ui.row();h.addView(new AlertGlyph(a,"clock",ui.foreground(PETROL)),new LinearLayout.LayoutParams(ui.dp(22),ui.dp(22)));
  TextView title=ui.text("Historial del traslado  ›",14,INK,true);title.setPadding(ui.dp(8),0,0,0);h.addView(title,new LinearLayout.LayoutParams(0,ui.dp(44),1));title.setGravity(Gravity.CENTER_VERTICAL);card.addView(h);ui.append(parent,card,9);
  final boolean[] pending={false};
  card.setContentDescription("Abrir historial del traslado");card.setFocusable(true);
  card.setOnClickListener(v->{
   if(!guard.valid()||pending[0])return;pending[0]=true;title.setText("Consultando historial…");
   api.call("GET","/api/staff/reservation-timeline/"+Uri.encode(id),null,(code,response,error)->{
    pending[0]=false;title.setText("Historial del traslado  ›");if(!guard.valid())return;
    LinearLayout content=ui.column();
    if(code!=200){ui.line(content,"Historial no disponible. Volvé a abrirlo para reintentar.",12,MUTED,false,0);ui.premiumSheet("Historial del traslado",content);return;}
    try{JSONObject data=new JSONObject(response);JSONArray events=data.getJSONArray("events"),changes=data.getJSONArray("changes");
     boolean finished="completed".equals(trip.optString("status"));
     JSONObject completion=null;
     for(int i=0;i<events.length();i++){
      JSONObject event=events.optJSONObject(i);
      if(event!=null&&"completed".equals(event.optString("status"))){completion=event;break;}
     }
     JSONObject displayed=finished?completion:events.optJSONObject(0);
     String registered=displayed==null?"Fecha no disponible":compactEventDate(displayed.optString("createdAt"));
     ui.compactPair(content,ui.miniField("Programado",shortSchedule(trip),true),
       ui.miniField(finished?"Finalizado":"Último evento",registered,true,finished));
     if(completion!=null){
      java.time.Instant at=eventInstant(completion.optString("createdAt"));long scheduled=ReservationClock.scheduled(trip);
      if(at!=null&&scheduled!=Long.MIN_VALUE&&at.getEpochSecond()<scheduled){
       ui.space(content,6);ui.line(content,"Observación: finalización anterior al horario previsto.",12,0xff966d25,true,5);
      }
     }
     ui.space(content,7);ui.renderEvents(content,events,"status");
     if(changes.length()>0){ui.space(content,8);ui.line(content,"CAMBIOS DE HORARIO",11,PETROL,true,7);
      for(int i=0;i<changes.length();i++){JSONObject e=changes.getJSONObject(i);ui.line(content,e.optString("oldDate")+" · "+e.optString("oldTime")+" → "+e.optString("newDate")+" · "+e.optString("newTime"),12,INK,true,3);ui.line(content,eventTime(e.optString("createdAt")),11,MUTED,false,7);}}
    }catch(Exception e){content.removeAllViews();ui.line(content,"No se pudo interpretar el historial.",12,MUTED,false,0);}
    ui.premiumSheet("Historial del traslado",content);
   });
  });
 }
 private void renderEvents(LinearLayout parent,JSONArray events,String statusKey)throws JSONException{
  if(events.length()==0){line(parent,"Sin acontecimientos registrados.",13,MUTED,false,0);return;}
  for(int i=0;i<events.length();i++){
   JSONObject e=events.getJSONObject(i);String state=e.optString(statusKey);LinearLayout entry=row();
   LinearLayout icon=column();icon.setGravity(Gravity.CENTER);icon.setBackground(bg(0xffedf3f7,8,BORDER));icon.addView(new AlertGlyph(a,eventGlyph(state),eventColor(state)),new LinearLayout.LayoutParams(dp(19),dp(19)));entry.addView(icon,new LinearLayout.LayoutParams(dp(28),dp(28)));
   TextView label=text(status(state),13,INK,true);label.setPadding(dp(7),0,dp(4),0);entry.addView(label,new LinearLayout.LayoutParams(0,-2,1));entry.addView(text(eventTime(e.optString("createdAt")),11,MUTED,false));parent.addView(entry,new LinearLayout.LayoutParams(-1,dp(35)));
  }
 }
 private static String eventTime(String raw){
  try{
   String iso=raw.replace(' ','T');if(!iso.endsWith("Z")&&!iso.matches(".*[+-]\\d{2}:\\d{2}$"))iso+="Z";
   return java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm",Locale.ROOT));
  }catch(Exception e){return "Fecha no disponible";}
 }
 private static String auditLabel(String action){switch(action){case "reservation-status":return "Corrección de estado";case "reservation-archive":return "Archivada";case "reservation-restore":return "Restaurada";case "reservation-reschedule":return "Cambio de horario";case "reservation-price-correction":return "Rectificación de importe";case "reservation-delete":return "Eliminada";default:return action;}}
 private static String localAuditTime(long seconds){try{return java.time.Instant.ofEpochSecond(seconds).atZone(java.time.ZoneId.of("America/Montevideo")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));}catch(Exception e){return "Fecha no disponible";}}
 private void confirmAction(Dialog detail,JSONObject r,String action,String target,String path,Api api,Guard guard,Runnable reload){
  if(!guard.valid()||!detail.isShowing())return;
  boolean delete="delete".equals(action),schedule="reschedule".equals(action),priceChange="rectify-price".equals(action);String label="status".equals(action)?"Cambiar a "+status(target):"archive".equals(action)?"Archivar reserva":"restore".equals(action)?"Restaurar reserva":schedule?"Modificar fecha y hora":priceChange?"Rectificar importe":"Eliminar definitivamente";
  LinearLayout form=card();line(form,delete?"Esta acción es irreversible. Solo se permite sin asignaciones, cotizaciones ni movimientos económicos.":"El cambio quedará registrado con tu motivo.",13,delete?0xffa35448:MUTED,false,8);
  final String[] newDate={r.optString("date")},newTime={r.optString("time")};
  EditText amount=new EditText(a);CheckBox consent=new CheckBox(a);
  if(schedule){
   Button date=button(newDate[0],false,()->{}),time=button(newTime[0],false,()->{});form.addView(date,new LinearLayout.LayoutParams(-1,dp(48)));form.addView(time,new LinearLayout.LayoutParams(-1,dp(48)));
   date.setOnClickListener(v->{try{java.time.LocalDate day=java.time.LocalDate.parse(newDate[0]);DatePickerDialog picker=new DatePickerDialog(a,(view,y,m,dd)->{newDate[0]=String.format(Locale.ROOT,"%04d-%02d-%02d",y,m+1,dd);date.setText(newDate[0]);},day.getYear(),day.getMonthValue()-1,day.getDayOfMonth());picker.getDatePicker().setMinDate(System.currentTimeMillis()-60000);picker.show();}catch(Exception e){toast("Fecha no válida.");}});
   time.setOnClickListener(v->{try{java.time.LocalTime t=java.time.LocalTime.parse(newTime[0]);new TimePickerDialog(a,(view,h,m)->{newTime[0]=String.format(Locale.ROOT,"%02d:%02d",h,m);time.setText(newTime[0]);},t.getHour(),t.getMinute(),true).show();}catch(Exception e){toast("Hora no válida.");}});
  }
  if(priceChange){line(form,"Importe actual: "+price(r)+" UYU",13,PETROL,true,5);amount.setInputType(InputType.TYPE_CLASS_NUMBER);amount.setHint("Nuevo importe en UYU");amount.setTextColor(foreground(INK));amount.setHintTextColor(foreground(MUTED));amount.setText(""+r.optInt("priceUyu"));form.addView(amount);consent.setText("El pasajero aceptó expresamente este nuevo importe.");consent.setTextColor(foreground(INK));form.addView(consent);}
  boolean operationalAdvance="status".equals(action)&&("en_route".equals(target)||"arrived".equals(target)||"in_progress".equals(target)||"completed".equals(target));
  CheckBox exception=new CheckBox(a);if(operationalAdvance){exception.setText("Confirmo una excepción administrativa si el traslado está fuera de su franja operativa.");exception.setTextColor(foreground(INK));form.addView(exception);}
  EditText reason=new EditText(a);reason.setHint("Motivo obligatorio");reason.setHintTextColor(foreground(MUTED));reason.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);reason.setMinLines(2);reason.setTextColor(foreground(INK));form.addView(reason);
  EditText confirm=new EditText(a),confirmId=new EditText(a);
  if(delete){line(form,"Escribí ELIMINAR y el identificador de la reserva.",12,0xffa35448,true,4);confirm.setSingleLine(true);confirm.setHint("ELIMINAR");confirm.setTextColor(foreground(INK));confirm.setHintTextColor(foreground(MUTED));form.addView(confirm);confirmId.setSingleLine(true);confirmId.setHint(r.optString("id"));confirmId.setTextColor(foreground(INK));confirmId.setHintTextColor(foreground(MUTED));form.addView(confirmId);}
  AlertDialog dialog=new AlertDialog.Builder(a,night?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(label).setView(form).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",null).create();dialog.show();
  Button send=dialog.getButton(AlertDialog.BUTTON_POSITIVE);send.setTextColor(foreground(delete?0xffa35448:PETROL));send.setOnClickListener(v->{
   if(!guard.valid()||!detail.isShowing())return;
   try{
    String note=reason.getText().toString().trim();if(note.length()<5||note.length()>240){reason.setError("Entre 5 y 240 caracteres");return;}
    JSONObject p=new JSONObject().put("action",action).put("reason",note).put("expectedStatus",r.getString("status")).put("updatedAt",r.getString("updatedAt")).put("eventRevision",r.getLong("eventRevision")).put("auditRevision",r.getLong("auditRevision"));
    if("status".equals(action)){p.put("status",target);if(operationalAdvance)p.put("earlyOverride",exception.isChecked());}
    if(schedule)p.put("date",newDate[0]).put("time",newTime[0]);
    if(priceChange){if(!consent.isChecked()){toast("Confirmá la aceptación expresa del pasajero.");return;}int newPrice;try{newPrice=Integer.parseInt(amount.getText().toString());}catch(Exception e){amount.setError("Importe inválido");return;}if(newPrice<1||newPrice>10000000||newPrice==r.optInt("priceUyu")){amount.setError("Ingresá un importe distinto y válido");return;}p.put("priceUyu",newPrice).put("passengerConsent",true);}
    if(delete){if(!"ELIMINAR".equals(confirm.getText().toString())||!r.optString("id").equals(confirmId.getText().toString())){toast("Verificá ambas confirmaciones.");return;}p.put("confirmation","ELIMINAR").put("confirmationId",r.getString("id"));}
    send.setEnabled(false);dialog.setCancelable(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
    api.call("PATCH",path,p,(code,result,error)->{
     if(!guard.valid()||!detail.isShowing()||!dialog.isShowing())return;
     if(code==200){dialog.dismiss();detail.dismiss();toast("Operación registrada.");reload.run();}
     else{send.setEnabled(true);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);toast(error.isEmpty()?"No se pudo confirmar la operación.":error);if(code==409){dialog.dismiss();detail.dismiss();reload.run();}}
    });
   }catch(Exception e){toast("No se pudo preparar la operación.");}
  });
 }
}
