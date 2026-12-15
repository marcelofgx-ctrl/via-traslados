package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Offline lab. All values and operations are synthetic; no account or API exists. */
public final class LabActivity extends Activity {
    private static final int WHITE=Color.WHITE, INK=0xff12343d, MUTED=0xff4e676c, GREEN=0xff075d42;
    private static final String[] TABS={"Gestión","Solicitudes","Viajes","Historial","Ajustes"};
    private static final String[] GLYPHS={"layers","requests","car","clock","settings"};
    private LinearLayout root, content;
    private FrameLayout shell;
    LabCommercial commercial;
    private TextView syncLabel;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<ManagementExperience.Wait> waits=new ArrayList<>();
    private boolean available=true, service=true, connected=true, failNext=false, sound=true;
    private int tab=0, delay=1000, pending=0, accepted=0, completed=0, generation=0;
    private String status="Simulación local · Sin conexión real";
    private int d(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(0xff082e39);getWindow().setNavigationBarColor(0xfff4f8f7);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        render();
    }
    private LinearLayout col(){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setClipChildren(false);v.setClipToPadding(false);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(0);v.setGravity(Gravity.CENTER_VERTICAL);v.setBaselineAligned(false);v.setClipChildren(false);v.setClipToPadding(false);return v;}
    private TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL);t.setIncludeFontPadding(false);return t;}
    private void line(LinearLayout v,String s,float size,int c,boolean bold){v.addView(text(s,size,c,bold),new LinearLayout.LayoutParams(-1,-2));}
    private void space(LinearLayout v,int dp){v.addView(new View(this),new LinearLayout.LayoutParams(1,d(dp)));}
    private void surface(View v,int[] colors,String art){ManagementExperience.surface(v,colors,14,art);v.setElevation(d(2));}
    private void tap(View v,Runnable action){ManagementExperience.interactive(v);v.setFocusable(true);v.setOnClickListener(w->{if(sound)ManagementExperience.sound(this);try{action.run();}finally{ManagementExperience.press(w,false);}});}
    private void add(LinearLayout host,View v,int height,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?height:d(height));p.bottomMargin=d(gap);host.addView(v,p);}
    private LinearLayout inset(){LinearLayout v=col();v.setPadding(d(10),d(3),d(10),d(3));return v;}
    private void pair(LinearLayout host,View a,View b,int height){LinearLayout r=row();r.addView(a,new LinearLayout.LayoutParams(0,d(height),1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,d(height),1);p.leftMargin=d(7);r.addView(b,p);add(host,r,-2,4);}
    private FrameLayout icon(String name,int color,int[] colors,int size,Runnable action,String description){
        FrameLayout f=new FrameLayout(this);ManagementExperience.surface(f,colors,28,"refresh");f.addView(ManagementReferenceArt.glyph(this,name,color,true),new FrameLayout.LayoutParams(d(size),d(size),Gravity.CENTER));f.setContentDescription(description);tap(f,action);return f;
    }
    android.graphics.drawable.Drawable scenicBackground(){
        return new android.graphics.drawable.Drawable(){
            @Override public void draw(Canvas c){RectF b=new RectF(getBounds());float w=b.width(),h=b.height();if(w<=0||h<=0)return;
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
                p.setShader(new LinearGradient(0,0,w*.22f,h,new int[]{0xff062e36,0xff0a3740,0xff0d444b,0xff316c75,0xff75a9b1},new float[]{0,.3f,.57f,.83f,1},Shader.TileMode.CLAMP));c.drawRect(b,p);
                p.setShader(new RadialGradient(w*.84f,h*.12f,w*.86f,new int[]{0x3265c9d4,0x0065c9d4},null,Shader.TileMode.CLAMP));c.drawRect(b,p);
                p.setShader(new RadialGradient(w*.04f,h*.82f,w*.9f,new int[]{0x355dcbc3,0x005dcbc3},null,Shader.TileMode.CLAMP));c.drawRect(b,p);
                p.setShader(new RadialGradient(w*.42f,h*.38f,w*.75f,new int[]{0x19000000,0x00000000},null,Shader.TileMode.CLAMP));c.drawRect(b,p);
            }
            @Override public void setAlpha(int a){}
            @Override public void setColorFilter(ColorFilter f){}
            @Override public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}
        };
    }
    private void render(){
        generation++;for(ManagementExperience.Wait w:waits)w.stop(false);waits.clear();
        if(root!=null)ManagementExperience.restoreTree(root);
        if(commercial!=null)commercial.close();
        if(shell==null){shell=new FrameLayout(this);commercial=new LabCommercial(this,shell);setContentView(shell);}else shell.removeAllViews();
        root=col();
        if(tab==0){root.setBackground(scenicBackground());}
        else root.setBackgroundColor(0xffdcecf2);shell.addView(root,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.setClipToPadding(false);
        content=col();scroll.addView(content,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(tab==0)management();else otherTab();
        dock();
    }
    private void management(){
        LinearLayout scenic=col();ManagementExperience.surface(scenic,ManagementExperience.DOCK,0,"hero");
        LinearLayout head=row();head.setPadding(d(10),d(4),d(10),0);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.driver_icon);head.addView(logo,new LinearLayout.LayoutParams(d(43),d(43)));
        LinearLayout title=col();title.setPadding(d(7),0,0,0);TextView brand=text("Vía Traslados",18,WHITE,true);brand.setTypeface(Typeface.DEFAULT,Typeface.BOLD_ITALIC);title.addView(brand);line(title,"Hola, Conductor Lab",11,WHITE,false);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        final FrameLayout[] refresh={null};refresh[0]=icon("refresh",WHITE,ManagementExperience.TEAL,25,()->operate(refresh[0],"Sincronización simulada",()->{}),"Simular sincronización");
        head.addView(refresh[0],new LinearLayout.LayoutParams(d(38),d(38)));
        final FrameLayout[] menuRef={null};FrameLayout menu=icon("more",WHITE,new int[]{0xff10d8c9,0xff007e7e,0xff003540},22,()->commercial.open(menuRef[0]),"Menú comercial");menuRef[0]=menu;menu.setTag("commercial-trigger");LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(d(35),d(35));mp.leftMargin=d(5);head.addView(menu,mp);
        add(scenic,head,48,0);space(scenic,10);
        syncLabel=text(status,10.5f,WHITE,true);syncLabel.setGravity(Gravity.CENTER);syncLabel.setShadowLayer(d(1),0,d(1),0xff07303a);add(scenic,syncLabel,17,2);add(content,scenic,-2,0);
        LinearLayout body=inset();content.addView(body);
        LinearLayout hero=row();hero.setPadding(d(7),d(4),d(7),d(4));surface(hero,available?ManagementExperience.AVAILABLE:ManagementExperience.ICE,available?"available":"");
        View med=ManagementReferenceArt.medallion(this,"car",available?WHITE:GREEN,available?0xff09c829:0xffe6f5ed,available?0xff006a1a:0xff8fb6b4,available);hero.addView(med,new LinearLayout.LayoutParams(d(46),d(46)));if(available)ManagementExperience.breathe(med);
        LinearLayout words=col();words.setPadding(d(7),0,0,0);TextView availabilityTitle=text(available?"● Disponible":"No disponible",19,available?WHITE:INK,true);if(available){android.text.SpannableString titleText=new android.text.SpannableString("● Disponible");titleText.setSpan(new android.text.style.ForegroundColorSpan(0xff49ff14),0,1,0);availabilityTitle.setText(titleText);}words.addView(availabilityTitle,new LinearLayout.LayoutParams(-1,-2));line(words,available?"Recibiendo solicitudes ficticias":"Avisos simulados desactivados",11,available?WHITE:MUTED,false);hero.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        Switch toggle=new Switch(this);toggle.setChecked(available);toggle.setShowText(false);toggle.setContentDescription("Disponibilidad simulada");toggle.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff09e000,0xff839ba0}));toggle.setThumbTintList(ColorStateList.valueOf(WHITE));toggle.setOnCheckedChangeListener((v,on)->{available=on;if(sound)ManagementExperience.sound(this);render();});hero.addView(toggle,new LinearLayout.LayoutParams(d(45),d(48)));add(body,hero,54,5);
        LinearLayout controls=row();surface(controls,ManagementExperience.ICE,"");controls.setPadding(d(4),0,d(4),0);
        controls.addView(statusCell("wifi","Monitoreo activo",connected?"Conectado":"Sin conexión",()->{connected=!connected;render();}),new LinearLayout.LayoutParams(0,-1,1));
        separator(controls);controls.addView(statusCell("shield","Emergente externo","Simulado",()->showDetail("Emergente externo","Solo simulación. No solicita permisos de superposición.")),new LinearLayout.LayoutParams(0,-1,1.10f));
        separator(controls);controls.addView(statusCell("leaf","Modo","Laboratorio ›",this::simulationSettings),new LinearLayout.LayoutParams(0,-1,.86f));add(body,controls,36,4);
        pair(body,profile("person","Mi perfil",ManagementExperience.IVORY,()->showDetail("Mi perfil","Conductor ficticio · Sin teléfono ni datos personales.")),profile("file","Revisar fichas",ManagementExperience.ICE,()->showDetail("Revisar fichas","Dos fichas de ejemplo, sin documentos reales.")),38);
        TextView badge=text("LAB 0.1.5 · DATOS SIMULADOS",9,WHITE,true);badge.setGravity(Gravity.CENTER);badge.setPadding(d(9),d(3),d(9),d(3));ManagementExperience.surface(badge,ManagementExperience.AVAILABLE,20,"");LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,d(16));bp.gravity=Gravity.CENTER_HORIZONTAL;bp.bottomMargin=d(3);body.addView(badge,bp);
        LinearLayout heading=row();LinearLayout hw=col();line(hw,"Gestión de traslados",20,WHITE,true);line(hw,"Servicio, conductores y autorizaciones",10.5f,0xffd7f7f4,false);heading.addView(hw,new LinearLayout.LayoutParams(0,-2,1));heading.addView(ManagementReferenceArt.ribbon(this),new LinearLayout.LayoutParams(d(80),d(25)));add(body,heading,-2,4);
        pair(body,metric("document",String.valueOf(pending),"Por aprobar",ManagementExperience.METRIC,WHITE),metric("people","2","Habilitados",ManagementExperience.GREEN,INK),42);
        LinearLayout web=row();surface(web,ManagementExperience.AVAILABLE,"laptop");web.setPadding(d(4),0,d(5),0);web.addView(new View(this),new LinearLayout.LayoutParams(d(48),d(36)));LinearLayout wt=col();line(wt,"WEB DE PASAJEROS",9.5f,WHITE,true);line(wt,service?"● Servicio activo":"● Servicio suspendido",10,0xffd6ffdc,true);web.addView(wt,new LinearLayout.LayoutParams(0,-2,1));web.addView(ManagementReferenceArt.glyph(this,"external",WHITE,false),new LinearLayout.LayoutParams(d(16),d(16)));web.setTag("lab-service-web");web.setContentDescription("Web de pasajeros");tap(web,()->showDetail("Web de pasajeros","Vista ficticia de la web. No se abre ningún sitio."));
        final LinearLayout[] stop={null};stop[0]=tile("pause",service?"Suspender solicitudes":"Reactivar servicio","",service?ManagementExperience.DANGER:ManagementExperience.AVAILABLE,WHITE,()->new AlertDialog.Builder(this).setTitle("Simulación de servicio").setMessage("No afecta solicitudes reales.").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(di,w)->operate(stop[0],"Estado simulado actualizado",()->{service=!service;})).show());
        stop[0].setTag("lab-service-stop");pair(body,web,stop[0],44);
        pair(body,module("shield","Tráfico y seguridad","Visitas y protección"),module("layers","Centro de versiones","APK y distribución"),44);
        pair(body,module("hotel","Presentación a hoteles","Propuesta institucional"),module("bell","Alertas por conductor","Nuevas solicitudes"),44);
        pair(body,module("people","Equipo y conductores","Roles y autorizaciones"),module("calculator","Despacho y tarifas","Precios y comisiones"),44);
        pair(body,module("calendar","Centro de reservas","Supervisión de traslados"),module("settings","Configuración operativa","Avisos y preparación"),44);
        LinearLayout roster=row();surface(roster,ManagementExperience.ICE,"");roster.addView(summary("shield","2","Administradores"),new LinearLayout.LayoutParams(0,-1,.96f));separator(roster);roster.addView(summary("people","2","Habilitados para conducir"),new LinearLayout.LayoutParams(0,-1,1.04f));tap(roster,()->showDetail("Equipo ficticio","2 administradores y 2 conductores habilitados de ejemplo."));add(body,roster,38,0);
    }
    private void separator(LinearLayout r){View v=new View(this);v.setBackgroundColor(0xff91c5ce);r.addView(v,new LinearLayout.LayoutParams(d(1),d(25)));}
    private LinearLayout statusCell(String glyph,String title,String detail,Runnable action){LinearLayout r=row();r.setPadding(d(3),0,d(2),0);r.addView(ManagementReferenceArt.glyph(this,glyph,GREEN,false),new LinearLayout.LayoutParams(d(22),d(24)));LinearLayout c=col();c.setPadding(d(3),0,0,0);line(c,title,9.3f,INK,true);line(c,detail,9.3f,GREEN,true);r.addView(c,new LinearLayout.LayoutParams(0,-2,1));tap(r,action);return r;}
    private LinearLayout profile(String glyph,String title,int[] colors,Runnable action){LinearLayout r=row();r.setGravity(Gravity.CENTER);surface(r,colors,"");r.addView(ManagementReferenceArt.glyph(this,glyph,GREEN,false),new LinearLayout.LayoutParams(d(26),d(26)));TextView t=text(title,13.5f,INK,true);t.setPadding(d(7),0,0,0);r.addView(t);tap(r,action);return r;}
    private LinearLayout metric(String glyph,String number,String label,int[] colors,int color){LinearLayout r=row();surface(r,colors,"metric-"+glyph);r.setPadding(d(7),0,d(6),0);boolean people=glyph.equals("people");r.addView(ManagementReferenceArt.medallion(this,glyph,WHITE,people?0xff19e629:0xff137e95,people?0xff00951d:0xff034852,true),new LinearLayout.LayoutParams(d(36),d(36)));LinearLayout c=col();c.setPadding(d(7),0,0,0);line(c,number,20,color,true);line(c,label,11,color,false);r.addView(c,new LinearLayout.LayoutParams(0,-2,1));return r;}
    private LinearLayout summary(String glyph,String number,String label){LinearLayout r=row();r.setPadding(d(6),0,d(3),0);r.addView(ManagementReferenceArt.medallion(this,glyph,GREEN,0xffeffff7,0xff8adbc2,false),new LinearLayout.LayoutParams(d(31),d(31)));TextView t=text(number,18,INK,true);t.setPadding(d(6),0,d(3),0);r.addView(t);r.addView(text(label,10.2f,INK,true),new LinearLayout.LayoutParams(0,-2,1));return r;}
    private LinearLayout module(String glyph,String title,String detail){final LinearLayout[] tile={null};tile[0]=tile(glyph,title,detail,ManagementExperience.palette(glyph),"hotel".equals(glyph)?INK:WHITE,()->operate(tile[0],title,()->showDetail(title,"Operación ficticia completada. Podés regresar a Gestión para probar el repintado.")));return tile[0];}
    private LinearLayout tile(String glyph,String title,String detail,int[] colors,int color,Runnable action){
        LinearLayout r=row();surface(r,colors,glyph);r.setPadding(d(7),d(3),d(5),d(3));int tint=glyph.equals("bell")||glyph.equals("settings")||glyph.equals("pause")?0xffffd232:glyph.equals("layers")?0xff8cf6ff:glyph.equals("calendar")?0xffffd8db:WHITE;
        View g=glyph.equals("hotel")?ManagementReferenceArt.medallion(this,glyph,WHITE,0xffefb82c,0xffa97404,true):ManagementReferenceArt.glyph(this,glyph,tint,true);r.addView(g,new LinearLayout.LayoutParams(d(34),d(34)));LinearLayout c=col();c.setPadding(d(5),0,d(2),0);TextView titleView=text(title,11.5f,color,true);titleView.setMaxLines(2);titleView.setIncludeFontPadding(false);c.addView(titleView,new LinearLayout.LayoutParams(-1,-2));if(!detail.isEmpty()){TextView subtitleView=text(detail,9.5f,color,false);subtitleView.setMaxLines(1);subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);c.addView(subtitleView,new LinearLayout.LayoutParams(-1,-2));}r.addView(c,new LinearLayout.LayoutParams(0,-2,1));if(!detail.isEmpty())r.addView(text("›",18,color,true),new LinearLayout.LayoutParams(d(10),-2));r.setContentDescription(title);tap(r,action);return r;
    }
    private void operate(View source,String description,Runnable action){
        if(!source.isEnabled())return;source.setEnabled(false);ManagementExperience.Wait w=new ManagementExperience.Wait(source);waits.add(w);w.start();
        if(syncLabel!=null)syncLabel.setText("◌ Procesando simulación…");
        final int run=generation;final boolean ok=connected&&!failNext;failNext=false;
        handler.postDelayed(()->{w.stop(ok);waits.remove(w);if(isFinishing()||run!=generation)return;source.setEnabled(true);
            if(!ok){status="Error simulado · Reintentar";if(syncLabel!=null)syncLabel.setText(status);new AlertDialog.Builder(this).setTitle("Error simulado").setMessage("No hay conexión ficticia. Activá la conexión desde Ajustes.").setPositiveButton("Aceptar",null).show();return;}
            status="● Simulación completada";if(syncLabel!=null)syncLabel.setText(status);
            action.run();if(run==generation&&description.contains("Estado simulado"))render();
        },delay);
    }
    private void showDetail(String title,String detail){new AlertDialog.Builder(this).setTitle(title+" · LAB").setMessage(detail+"\n\nSin operaciones reales.").setPositiveButton("Volver",null).show();}
    private void otherTab(){
        syncLabel=null;LinearLayout body=inset();content.addView(body);LinearLayout bar=row();bar.addView(text("Vía Traslados Lab",22,INK,true),new LinearLayout.LayoutParams(0,-2,1));final FrameLayout[] menu={null};menu[0]=icon("more",WHITE,ManagementExperience.BLUE,22,()->commercial.open(menu[0]),"Menú comercial");menu[0].setTag("commercial-trigger");bar.addView(menu[0],new LinearLayout.LayoutParams(d(40),d(40)));body.addView(bar);line(body,TABS[tab]+" · Datos simulados",14,MUTED,true);space(body,12);
        if(tab==1){line(body,"Solicitudes ficticias: "+pending,20,INK,true);space(body,6);add(body,action("Nueva solicitud de ejemplo",()->{pending++;render();}),48,8);if(pending>0)add(body,action("Aceptar solicitud ficticia",()->{pending--;accepted++;render();}),48,8);}
        else if(tab==2){line(body,"Viajes ficticios: "+accepted,20,INK,true);space(body,6);if(accepted>0)add(body,action("Finalizar traslado de ejemplo",()->{accepted--;completed++;render();}),48,8);}
        else if(tab==3){line(body,"Traslados de prueba finalizados: "+completed,20,INK,true);}
        else{add(body,action("Configurar simulación",this::simulationSettings),48,8);add(body,action("Simular rol comercial",()->new AlertDialog.Builder(this).setTitle("Roles ficticios del Lab").setItems(new String[]{"Conductor","Administrador","Fundador"},(di,i)->{commercial.role=i;Toast.makeText(this,"Rol de prueba actualizado",0).show();}).show()),48,8);add(body,action("Generar solicitud de prueba",()->{pending++;tab=1;render();}),48,8);add(body,action("Restablecer laboratorio",()->{pending=accepted=completed=0;delay=1000;connected=available=service=sound=true;failNext=false;status="Simulación local · Sin conexión real";tab=0;render();}),48,8);}
        space(body,12);line(body,"Primera versión del laboratorio. Estas pantallas son ejemplos funcionales, no diseños finales.",12,MUTED,false);
    }
    private TextView action(String label,Runnable r){TextView t=text(label,14,WHITE,true);t.setGravity(Gravity.CENTER);surface(t,ManagementExperience.TEAL,"");tap(t,r);return t;}
    private void simulationSettings(){
        final String[] choices={"Demora: 1 segundo","Demora: 3 segundos","Demora: 5 segundos","Fallar próxima operación","Conexión: "+(connected?"activa":"sin conexión"),"Sonido: "+(sound?"activo":"silenciado"),"Generar solicitud ficticia"};
        new AlertDialog.Builder(this).setTitle("Controles Lab · Sin API").setItems(choices,(di,i)->{switch(i){case 0:delay=1000;break;case 1:delay=3000;break;case 2:delay=5000;break;case 3:failNext=true;break;case 4:connected=!connected;render();break;case 5:sound=!sound;break;case 6:pending++;render();break;}Toast.makeText(this,"Ajuste de simulación aplicado",Toast.LENGTH_SHORT).show();}).setNegativeButton("Cerrar",null).show();
    }
    // Single native view paints icon AND label in one canvas, so neither can be
    // hidden by child clipping, baseline layout or an overlapping drawable.
    private final class NavButton extends View {
        final String name,glyph;final boolean selected;
        NavButton(int index){super(LabActivity.this);name=TABS[index];glyph=GLYPHS[index];selected=index==tab;setContentDescription("Ir a "+name);setTag("lab-nav-"+index);if(selected)ManagementExperience.surface(this,ManagementExperience.AVAILABLE,15,"active-nav");else setBackgroundColor(Color.TRANSPARENT);tap(this,()->{tab=index;render();});}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float cx=getWidth()/2f;
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            float size=d(24);int save=c.save();c.translate(cx-size/2f,d(6));c.scale(size/24f,size/24f);ManagementReferenceArt.drawGlyph(c,glyph,p);c.restoreToCount(save);
            Paint label=new Paint(Paint.ANTI_ALIAS_FLAG);label.setColor(WHITE);label.setTypeface(Typeface.create("sans-serif",selected?Typeface.BOLD:Typeface.NORMAL));label.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);label.setTextAlign(Paint.Align.CENTER);
            float max=getWidth()-d(4);if(label.measureText(name)>max)label.setTextSize(label.getTextSize()*max/label.measureText(name));
            Paint.FontMetrics fm=label.getFontMetrics();float y=getHeight()-d(12)-(fm.ascent+fm.descent)/2f;c.drawText(name,cx,y,label);
        }
        @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
    }
    private void dock(){LinearLayout dock=row();ManagementExperience.surface(dock,ManagementExperience.DOCK,0,"dock");dock.setPadding(d(8),d(3),d(8),d(3));for(int i=0;i<TABS.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(54),1);if(i>0)lp.leftMargin=d(2);dock.addView(new NavButton(i),lp);}root.addView(dock,new LinearLayout.LayoutParams(-1,d(60)));}
    @Override public void onBackPressed(){if(commercial!=null&&commercial.overlay!=null){commercial.dismissSoft();return;}super.onBackPressed();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(root!=null)ManagementExperience.restoreTree(root);}
    @Override protected void onDestroy(){generation++;handler.removeCallbacksAndMessages(null);for(ManagementExperience.Wait w:waits)w.stop(false);waits.clear();super.onDestroy();}
}
