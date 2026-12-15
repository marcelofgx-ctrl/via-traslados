package uy.viatraslados.conductor;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.os.*;
import java.io.*;
import java.util.*;

/** Offline prototype: real navigation and local files; external deliveries explicitly simulated. */
final class LabCommercial {
    final LabActivity a;
    final FrameLayout host;
    final ArrayList<String> history=new ArrayList<>();
    FrameLayout overlay;
    LinearLayout primary,secondary;
    int role=2; // synthetic founder / admin / driver
    String first="Teléfono de prueba 1",second="Teléfono de prueba 2";
    static final int INK=0xff103b40,TEAL=0xff006b65,MUTED=0xff496d70;
    static final String WEB="https://viatraslados.com";
    LabCommercial(LabActivity a,FrameLayout host){this.a=a;this.host=host;}
    int d(float x){return Math.round(x*a.getResources().getDisplayMetrics().density);}
    LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);l.setClipChildren(false);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    TextView text(String s,float size,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(INK);t.setTypeface(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL);return t;}
    GradientDrawable bg(int color,int end,int radius){GradientDrawable b=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{color,end});b.setCornerRadius(d(radius));b.setStroke(d(1),0xffc1e3dd);return b;}
    void add(LinearLayout l,View v,int h,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,h<0?h:d(h));p.topMargin=d(margin);l.addView(v,p);}
    void click(View v,String key,Runnable r){v.setContentDescription(key);v.setTag("commercial-"+key);v.setFocusable(true);v.setOnClickListener(w->r.run());}
    View glyph(String key,int color){return new View(a){
        @Override protected void onDraw(Canvas c){super.onDraw(c);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            float s=Math.min(getWidth(),getHeight())*.76f;c.save();c.translate((getWidth()-s)/2,(getHeight()-s)/2);c.scale(s/24,s/24);
            if(key.equals("qr")){for(int[] q:new int[][]{{2,2},{15,2},{2,15}}){c.drawRect(q[0],q[1],q[0]+7,q[1]+7,p);c.drawRect(q[0]+2,q[1]+2,q[0]+5,q[1]+5,p);}c.drawLine(13,13,20,13,p);c.drawLine(17,16,17,22,p);c.drawLine(21,18,21,22,p);}
            else if(key.equals("nfc")){c.drawCircle(5,12,1,p);for(int i=0;i<3;i++){int r=4+i*4;c.drawArc(5-r,12-r,5+r,12+r,-63,126,false,p);}}
            else if(key.equals("share")){c.drawCircle(5,12,2.5f,p);c.drawCircle(19,5,2.5f,p);c.drawCircle(19,19,2.5f,p);c.drawLine(7,11,16.5f,6,p);c.drawLine(7,13,16.5f,18,p);}
            else if(key.equals("close")){c.drawLine(6,6,18,18,p);c.drawLine(18,6,6,18,p);}
            else CommercialPremiumUi.draw(c,key,p);c.restore();
        }
    };}
    LinearLayout panel(){LinearLayout p=col();p.setPadding(d(9),d(9),d(9),d(9));p.setBackground(bg(0xfffcffff,0xffc2ede5,20));p.setElevation(d(8));return p;}
    void close(){if(overlay!=null)host.removeView(overlay);overlay=null;primary=secondary=null;}
    void base(){close();overlay=new FrameLayout(a);overlay.setBackgroundColor(0x12002c30);overlay.setOnClickListener(v->close());host.addView(overlay,new FrameLayout.LayoutParams(-1,-1));}
    View option(String icon,String label,boolean selected,boolean cascade,Runnable action){
        LinearLayout r=row();r.setPadding(d(5),d(3),d(4),d(3));r.setBackground(bg(selected?0xffb1e7dc:0xfffafffe,selected?0xff7ed6ca:0xffd9f2ee,12));
        FrameLayout g=new FrameLayout(a);g.setBackground(bg(0xff24a99b,0xff005b62,9));g.addView(glyph(icon,Color.WHITE),new FrameLayout.LayoutParams(-1,-1));r.addView(g,new LinearLayout.LayoutParams(d(31),d(31)));
        TextView t=text(label,12,true);t.setPadding(d(6),0,0,0);t.setMaxLines(3);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        if(cascade)r.addView(text("‹",19,true),new LinearLayout.LayoutParams(d(12),-2));click(r,label,action);return r;
    }
    int menuWidth(){return Math.min(d(184),(host.getWidth()-d(26))/2);}
    void open(View anchor){base();int[] at=new int[2],home=new int[2];anchor.getLocationOnScreen(at);host.getLocationOnScreen(home);int top=Math.max(d(6),at[1]-home[1]+anchor.getHeight()+d(4));menu(top,"");}
    void menu(int top,String category){
        if(primary!=null)overlay.removeView(primary);if(secondary!=null)overlay.removeView(secondary);secondary=null;
        primary=panel();primary.setTag("commercial-menu");primary.setClickable(true);
        String[] labels=role==2?new String[]{"Tarjetas","Código QR","NFC","Actividad","Configuración comercial"}:new String[]{"Tarjetas","Código QR","NFC","Actividad"};
        String[] icons={"contact","qr","nfc","clock","settings"};
        for(int i=0;i<labels.length;i++){final String l=labels[i];final int index=i;add(primary,option(icons[i],l,category.equals(l),i<3,()->{
            if(index<3)menu(top,l);else if(index==3)activity();else settings();
        }),48,i==0?0:4);}
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(menuWidth(),-2,Gravity.TOP|Gravity.RIGHT);p.rightMargin=d(9);p.topMargin=top;overlay.addView(primary,p);
        View pointer=new View(a){@Override protected void onDraw(Canvas c){Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xfff8fffd);Path q=new Path();q.moveTo(0,getHeight());q.lineTo(getWidth()/2f,0);q.lineTo(getWidth(),getHeight());q.close();c.drawPath(q,paint);}};
        View old=overlay.findViewWithTag("commercial-pointer");if(old!=null)overlay.removeView(old);pointer.setTag("commercial-pointer");FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(d(22),d(11),Gravity.TOP|Gravity.RIGHT);pp.topMargin=top-d(10);pp.rightMargin=d(20);overlay.addView(pointer,pp);
        if(category.isEmpty())return;
        secondary=panel();secondary.setClickable(true);secondary.setTag("commercial-submenu");
        int offset=category.equals("Tarjetas")?0:category.equals("Código QR")?52:104;
        if(category.equals("Tarjetas")){
            if(role==2)add(secondary,option("contact","Mi tarjeta personalizada",false,false,()->card(2)),50,0);
            if(role>=1)add(secondary,option("contact","Tarjeta institucional",false,false,()->card(1)),50,3);
            add(secondary,option("send","Tarjeta Vía Traslados",false,false,()->card(0)),50,3);
        }else if(category.equals("Código QR")){
            add(secondary,option("qr","Mostrar QR",false,false,this::qr),48,0);
            add(secondary,option("share","Compartir QR",false,false,()->sharePreview("QR institucional",qrImage())),48,3);
        }else{
            add(secondary,option("nfc","Etiqueta Vía Traslados",false,false,()->nfc(false)),50,0);
            add(secondary,option("message","Cómo funciona",false,false,()->message("NFC","Requiere una etiqueta física compatible. La lectura y escritura aquí son simuladas.")),50,3);
        }
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(menuWidth(),-2,Gravity.TOP|Gravity.RIGHT);sp.rightMargin=menuWidth()+d(13);sp.topMargin=top+d(offset);overlay.addView(secondary,sp);
    }
    LinearLayout page(String title,String detail){base();LinearLayout p=panel();p.setClickable(true);p.setTag("commercial-page");
        LinearLayout head=row();TextView t=text(title,19,true);head.addView(t,new LinearLayout.LayoutParams(0,-2,1));View x=glyph("close",TEAL);head.addView(x,new LinearLayout.LayoutParams(d(44),d(44)));click(x,"Cerrar ventana",this::close);add(p,head,-2,0);
        TextView sub=text(detail,12,false);sub.setTextColor(MUTED);add(p,sub,-2,0);
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);LinearLayout body=col();scroll.addView(body,new ScrollView.LayoutParams(-1,-2));add(p,scroll,-2,6);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(host.getWidth()-d(24),d(405)),-2,Gravity.CENTER);overlay.addView(p,lp);return body;
    }
    Bitmap qrImage(){
        try(InputStream in=a.getAssets().open("commercial-preview.html");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("<img\\b[^>]*src=\"data:image/png;base64,([A-Za-z0-9+/=]+)\"[^>]*alt=\"Escaneá para cotizar\"[^>]*>").matcher(out.toString("UTF-8"));
            if(!m.find())throw new IOException("QR no disponible");byte[] bytes=android.util.Base64.decode(m.group(1),android.util.Base64.DEFAULT);
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);StringBuilder hash=new StringBuilder();for(byte v:digest)hash.append(String.format(Locale.ROOT,"%02x",v&255));
            if(!"7f1676b9dd70c4726b14c6c22ade5f5add4b32a1a8439923d0efd865deb0d0f2".equals(hash.toString()))throw new IOException("QR diferente");
            Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(b==null)throw new IOException();return b;
        }catch(Exception e){return null;}
    }
    void words(Canvas c,String s,float x,float y,float size,int color,boolean bold,float max){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(color);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));if(p.measureText(s)>max)p.setTextSize(size*max/p.measureText(s));c.drawText(s,x,y,p);}
    Bitmap artwork(int kind){
        Bitmap b=Bitmap.createBitmap(1200,690,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setShader(new LinearGradient(0,0,1200,690,new int[]{0xffe7fff7,0xffc2e8df},null,Shader.TileMode.CLAMP));c.drawRect(0,0,1200,690,p);p.setShader(new LinearGradient(0,0,1200,240,new int[]{0xff003f3d,0xff00766b},null,Shader.TileMode.CLAMP));c.drawRect(0,0,1200,242,p);p.setShader(null);
        try(InputStream in=a.getAssets().open("commercial_suv.webp.b64");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);byte[] raw=android.util.Base64.decode(out.toString("UTF-8"),android.util.Base64.DEFAULT);Bitmap suv=BitmapFactory.decodeByteArray(raw,0,raw.length);if(suv!=null){c.drawBitmap(suv,null,new RectF(715,0,1200,242),p);suv.recycle();}}catch(Exception ignored){}
        android.graphics.drawable.Drawable logo=a.getDrawable(R.drawable.driver_icon);if(logo!=null){logo.setBounds(44,32,185,173);logo.draw(c);}
        words(c,"Vía Traslados",215,95,60,Color.WHITE,true,490);words(c,"Traslados privados",215,146,33,Color.WHITE,false,475);words(c,"con reserva previa",215,190,33,Color.WHITE,false,475);
        words(c,kind==2?"Conductor Lab":"Reservá tu viaje",44,319,57,INK,true,735);
        words(c,kind==2?"Tu contacto en Vía Traslados":kind==1?"Escaneá el QR o contactá con nuestro equipo":"Escaneá el QR y solicitá tu traslado",46,365,28,INK,false,735);
        float y=413;
        if(kind!=0){for(String phone:kind==1?new String[]{first,second}:new String[]{"Contacto ficticio"}){p.setColor(TEAL);c.drawRoundRect(45,y-30,430,y+9,20,20,p);words(c,phone,65,y,27,Color.WHITE,true,345);y+=47;}}
        float x=kind==0?46:455;y=410;
        for(String s:new String[]{"Aeropuerto · Hoteles","Eventos y empresas","Viajes nacionales","Traslados ejecutivos"}){words(c,s,x,y,kind==0?32:25,INK,false,790-x);y+=40;}
        Bitmap qr=qrImage();p.setColor(Color.WHITE);c.drawRoundRect(820,276,1168,605,22,22,p);if(qr!=null){p.setFilterBitmap(false);c.drawBitmap(qr,null,new RectF(862,309,1126,573),p);qr.recycle();}else words(c,"QR no disponible",845,435,28,INK,true,300);
        words(c,"viatraslados.com",847,595,27,INK,true,300);
        p.setColor(0xff004c48);c.drawRect(0,625,1200,690,p);words(c,"Reservá con anticipación",45,669,37,Color.WHITE,true,800);words(c,"LAB · MUESTRA",923,666,24,Color.WHITE,true,250);return b;
    }
    void image(LinearLayout body,Bitmap b,int height){ImageView v=new ImageView(a);v.setImageBitmap(b);v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setContentDescription("Vista previa");add(body,v,height,8);}
    View tile(String key,String label,Runnable action){LinearLayout l=col();l.setGravity(Gravity.CENTER);FrameLayout g=new FrameLayout(a);g.setBackground(bg(key.equals("whatsapp")?0xff27b776:0xff36aaa4,key.equals("whatsapp")?0xff007c50:0xff006066,13));g.setElevation(d(2));g.addView(glyph(key,Color.WHITE),new FrameLayout.LayoutParams(-1,-1));l.addView(g,new LinearLayout.LayoutParams(d(43),d(43)));TextView t=text(label,11,true);t.setGravity(Gravity.CENTER);add(l,t,-2,4);click(l,label,action);return l;}
    void tiles(LinearLayout body,View... items){for(int i=0;i<items.length;i+=3){LinearLayout r=row();r.setGravity(Gravity.CENTER);for(int j=i;j<Math.min(i+3,items.length);j++)r.addView(items[j],new LinearLayout.LayoutParams(0,d(72),1));add(body,r,-2,3);}}
    void card(int kind){if(kind>role)return;String title=kind==2?"Mi tarjeta personalizada":kind==1?"Tarjeta institucional":"Tarjeta Vía Traslados";Bitmap b=artwork(kind);LinearLayout body=page(title,"Vista previa · datos ficticios");image(body,b,185);
        ArrayList<View> t=new ArrayList<>();t.add(tile("whatsapp","WhatsApp",()->sharePreview(title,b)));t.add(tile("download","Guardar",()->save("tarjeta-"+kind,b)));t.add(tile("qr","QR",this::qr));t.add(tile("share","Compartir",()->sharePreview(title,b)));
        if(kind!=1)t.add(tile("nfc","NFC",()->nfc(kind==2)));if(kind==2)t.add(tile("contact","VCF",this::vcf));tiles(body,t.toArray(new View[0]));
    }
    void qr(){Bitmap b=qrImage();LinearLayout body=page("Reservá tu viaje","QR institucional original");if(b==null){add(body,text("No se pudo verificar el QR.",14,true),-2,8);return;}image(body,b,238);TextView url=text("viatraslados.com",15,true);url.setGravity(Gravity.CENTER);add(body,url,-2,5);tiles(body,tile("share","Compartir",()->sharePreview("QR institucional",b)),tile("download","Guardar",()->save("qr",b)));}
    void save(String name,Bitmap b){if(b==null){message("Error","Archivo no disponible.");return;}try(FileOutputStream out=a.openFileOutput(name+".png",0)){if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();log("PNG guardado localmente: "+name);Toast.makeText(a,"PNG guardado en el Lab",Toast.LENGTH_SHORT).show();}catch(Exception e){message("Error","No se pudo guardar.");}}
    void sharePreview(String title,Bitmap b){LinearLayout body=page("Compartir · LAB","Simulación: no abre WhatsApp ni envía a terceros.");if(b!=null)image(body,b,160);EditText msg=new EditText(a);msg.setText("Hola, te comparto Vía Traslados.");msg.setTextSize(13);add(body,msg,-2,6);add(body,option("send","Simular apertura del selector",false,false,()->{log("Selector simulado: "+title);close();}),48,8);}
    void nfc(boolean personal){if(personal&&role!=2)return;LinearLayout body=page(personal?"NFC · Mi contacto":"NFC · Vía Traslados","Ensayo local, sin escritura física");View icon=glyph("nfc",TEAL);add(body,icon,92,0);TextView status=text("Acercá una etiqueta compatible (simulación)",14,true);add(body,status,-2,4);add(body,option("nfc","Simular lectura y escritura",false,false,()->{status.setText("Etiqueta simulada · verificada");log(personal?"NFC personal simulado":"NFC web simulado");}),50,8);add(body,text(personal?"Datos ficticios de contacto":"Destino: "+WEB,12,false),-2,6);}
    void vcf(){if(role!=2)return;LinearLayout body=page("Contacto VCF","Conductor Lab · contacto ficticio");add(body,text("Vía Traslados\nSin teléfono personal real",14,true),-2,12);tiles(body,tile("download","Guardar VCF",()->{try(FileOutputStream out=a.openFileOutput("lab-contact.vcf",0)){out.write("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Conductor Lab\r\nORG:Vía Traslados\r\nEND:VCARD\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));log("VCF guardado localmente");Toast.makeText(a,"VCF guardado en el Lab",0).show();}catch(Exception e){message("Error","No se pudo guardar.");}}),tile("share","Compartir",()->sharePreview("Contacto VCF ficticio",null)));}
    void log(String s){history.add(0,s+" · "+new java.text.SimpleDateFormat("HH:mm",Locale.ROOT).format(new Date()));}
    void activity(){LinearLayout body=page("Actividad comercial","Acciones locales del laboratorio");if(history.isEmpty())add(body,text("Todavía no hay actividad.",14,false),-2,10);for(String s:history.subList(0,Math.min(6,history.size())))add(body,text(s,13,false),-2,9);}
    void settings(){if(role!=2)return;LinearLayout body=page("Configuración comercial","Datos ficticios · no modifica cuentas reales");EditText a1=new EditText(a),a2=new EditText(a);a1.setText(first);a2.setText(second);a1.setContentDescription("Primer contacto de prueba");a2.setContentDescription("Segundo contacto de prueba");add(body,a1,-2,4);add(body,a2,-2,4);add(body,option("contact","Guardar configuración local",false,false,()->{String x=a1.getText().toString().trim(),y=a2.getText().toString().trim();if(x.isEmpty()||y.isEmpty()||x.equals(y)){Toast.makeText(a,"Ingresá dos contactos distintos",0).show();return;}first=x;second=y;log("Contactos de prueba actualizados");card(1);}),50,8);}
    void message(String title,String detail){LinearLayout body=page(title,detail);add(body,option("close","Volver",false,false,this::close),48,8);}
}
