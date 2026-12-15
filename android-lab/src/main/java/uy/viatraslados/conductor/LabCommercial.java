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
    private android.animation.ValueAnimator focusAnimation;
    private View focusedBackground;
    private FrameLayout retiring;
    float focusAmount=0f;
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
    void click(View v,String key,Runnable r){
        v.setContentDescription(key);v.setTag("commercial-"+key);v.setFocusable(true);v.setSoundEffectsEnabled(false);
        v.setOnTouchListener((w,e)->{int action=e.getActionMasked();if(ManagementExperience.animations(a)){
            if(action==MotionEvent.ACTION_DOWN)w.animate().scaleX(.985f).scaleY(.985f).setDuration(85).start();
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)w.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }return false;});
        v.setOnClickListener(w->{w.animate().cancel();w.setScaleX(1);w.setScaleY(1);r.run();});
    }
    View glyph(String key,int color){return new View(a){
        @Override protected void onDraw(Canvas c){super.onDraw(c);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            float s=Math.min(getWidth(),getHeight())*.76f;c.save();c.translate((getWidth()-s)/2,(getHeight()-s)/2);c.scale(s/24,s/24);
            if(key.equals("qr")){for(int[] q:new int[][]{{2,2},{15,2},{2,15}}){c.drawRect(q[0],q[1],q[0]+7,q[1]+7,p);c.drawRect(q[0]+2,q[1]+2,q[0]+5,q[1]+5,p);}c.drawLine(13,13,20,13,p);c.drawLine(17,16,17,22,p);c.drawLine(21,18,21,22,p);}
            else if(key.equals("nfc")){c.drawCircle(5,12,1,p);for(int i=0;i<3;i++){int r=4+i*4;c.drawArc(5-r,12-r,5+r,12+r,-63,126,false,p);}}
            else if(key.equals("share")){c.drawCircle(5,12,2.5f,p);c.drawCircle(19,5,2.5f,p);c.drawCircle(19,19,2.5f,p);c.drawLine(7,11,16.5f,6,p);c.drawLine(7,13,16.5f,18,p);}
            else if(key.equals("activity")){for(int i=0;i<3;i++){float left=3+i*7;c.drawRoundRect(left,20-(i+1)*5,left+4,21,1.2f,1.2f,p);}}
            else if(key.equals("tag")){Path q=new Path();q.moveTo(3,12);q.lineTo(12,3);q.lineTo(21,3);q.lineTo(21,12);q.lineTo(12,21);q.close();c.drawPath(q,p);c.drawCircle(16,8,1.6f,p);c.drawLine(8,13,13,8,p);c.drawLine(11,16,16,11,p);}
            else if(key.equals("info")){c.drawCircle(12,12,10,p);c.drawCircle(12,7,.8f,p);c.drawLine(12,11,12,17,p);c.drawLine(10,17,14,17,p);}
            else if(key.equals("team")){c.drawCircle(8,7,3,p);c.drawCircle(17,8,2.6f,p);c.drawArc(1,12,15,23,180,180,false,p);c.drawArc(12,13,23,22,180,180,false,p);}
            else if(key.equals("close")){c.drawLine(6,6,18,18,p);c.drawLine(18,6,6,18,p);}
            else CommercialPremiumUi.draw(c,key,p);c.restore();
        }
    };}
    // Native-resolution glass, specular highlights and curved reflections.
    android.graphics.drawable.Drawable glass(int mode,int radius,int[] colors){
        return new android.graphics.drawable.Drawable(){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
            @Override public void draw(Canvas canvas){
                RectF r=new RectF(getBounds());r.inset(d(.65f),d(.65f));float w=r.width(),h=r.height(),rr=d(radius);if(w<=0||h<=0)return;
                Path mask=new Path();mask.addRoundRect(r,rr,rr,Path.Direction.CW);
                int save=canvas.save();canvas.clipPath(mask);
                paint.setAlpha(255);paint.setStyle(Paint.Style.FILL);paint.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,colors,null,Shader.TileMode.CLAMP));canvas.drawPath(mask,paint);
                paint.setAlpha(255);paint.setShader(new RadialGradient(r.left+w*.2f,r.top+h*.08f,Math.max(w,h)*.83f,new int[]{mode==0?0xafffffff:mode==1?0x30ffffff:0x36ffffff,0x00ffffff},null,Shader.TileMode.CLAMP));canvas.drawPath(mask,paint);
                Path gloss=new Path();gloss.moveTo(r.left,r.top);gloss.lineTo(r.right,r.top);gloss.lineTo(r.right,r.top+h*.23f);gloss.cubicTo(r.left+w*.64f,r.top+h*.02f,r.left+w*.45f,r.top+h*.63f,r.left,r.top+h*.48f);gloss.close();
                paint.setShader(new LinearGradient(0,r.top,0,r.top+h*.55f,new int[]{mode==0?0x55ffffff:mode==1?0x30ffffff:0x48ffffff,0x00ffffff},null,Shader.TileMode.CLAMP));canvas.drawPath(gloss,paint);
                if(mode==2||mode==3){Path wave=new Path();wave.moveTo(r.left,r.bottom);wave.cubicTo(r.left+w*.35f,r.bottom+h*.05f,r.left+w*.53f,r.top+h*.43f,r.right,r.top+h*.64f);wave.lineTo(r.right,r.bottom);wave.close();paint.setShader(new LinearGradient(r.left,r.bottom,r.right,r.top+h*.45f,new int[]{0x0000eacb,0x4200eacb,0x00ffffff},null,Shader.TileMode.CLAMP));canvas.drawPath(wave,paint);}
                // Fine, localised satin reflection, not a thick white frame.
                if(mode==1||mode==2){
                    Path sweep=new Path();sweep.moveTo(r.left+w*.35f,r.bottom);sweep.cubicTo(r.left+w*.68f,r.bottom,r.left+w*.66f,r.top+h*.13f,r.right,r.top+h*.12f);sweep.lineTo(r.right,r.bottom);sweep.close();
                    paint.setAlpha(255);paint.setShader(new LinearGradient(r.left+w*.45f,r.bottom,r.right,r.top,new int[]{0x00ffffff,mode==2?0x2435f5db:0x34ffffff,0x00ffffff},null,Shader.TileMode.CLAMP));canvas.drawPath(sweep,paint);
                }
                canvas.restoreToCount(save);
                paint.setAlpha(255);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,d(mode==2?1.1f:.55f)));
                paint.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,new int[]{mode==2?0xffaaffed:0xd9ffffff,mode==2?0xff13cbb4:0x6076a8ad,mode==2?0xff62e5cf:0x9ce8ffff},null,Shader.TileMode.CLAMP));canvas.drawRoundRect(r,rr,rr,paint);
                paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
            }
            @Override public void getOutline(Outline o){o.setRoundRect(getBounds(),d(radius));}
            @Override public void setAlpha(int alpha){}
            @Override public void setColorFilter(ColorFilter filter){}
            @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        };
    }
    int[] iconColors(String key){
        switch(key){
            case "qr":return new int[]{0xff32b9d2,0xff007a99,0xff00394f};
            case "nfc":return new int[]{0xff53e6b8,0xff009883,0xff003c41};
            case "tag":return new int[]{0xfff3d795,0xffb47d30,0xff70451d};
            case "team":return new int[]{0xff83c4f5,0xff2469ab,0xff18355c};
            case "info":return new int[]{0xffb5e0f0,0xff518f9e,0xff245361};
            case "send":return new int[]{0xff75e1b1,0xff14936b,0xff0a4b42};
            case "clock":case "activity":return new int[]{0xffbc9ef8,0xff7058b4,0xff342466};
            case "settings":return new int[]{0xff5ed1e8,0xff08758d,0xff003c55};
            case "whatsapp":return new int[]{0xff47ee94,0xff08a45f,0xff005f45};
            case "share":return new int[]{0xff9ca9f1,0xff6565ae,0xff3c377e};
            case "download":return new int[]{0xff5ccce9,0xff007d9e,0xff003e62};
            default:return new int[]{0xff63d8ce,0xff008c86,0xff003b43};
        }
    }
    int[] optionColors(String key,boolean selected){
        int[] c=iconColors(key);
        if(selected)return new int[]{blend(0xff123b42,c[1],.65f),c[2],blend(c[2],0xff052b33,.6f)};
        switch(key){
            case "contact":return new int[]{0xfffafff9,0xffe0f5e8,0xffa8d9c4};
            case "qr":case "download":return new int[]{0xfff6fdff,0xffdfedf8,0xffa6d0e8};
            case "nfc":return new int[]{0xffeefff9,0xffc6f3e5,0xff8bd9c5};
            case "tag":return new int[]{0xfffffdf5,0xfff9e9c7,0xffe2c58e};
            case "activity":case "clock":case "share":return new int[]{0xfffcfaff,0xffeee6fa,0xffcabbe5};
            case "settings":return new int[]{0xfff4fcff,0xffd9ebf0,0xffa8cbd6};
            case "team":return new int[]{0xfff7fbff,0xffe0e9fa,0xffb3c8e7};
            default:return new int[]{0xfff8fffd,0xffe0f2ef,0xffb9dcd6};
        }
    }
    int blend(int a,int b,float t){return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),Math.round(Color.green(a)*(1-t)+Color.green(b)*t),Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));}
    FrameLayout jewel(String key,boolean selected){FrameLayout g=new FrameLayout(a);g.setBackground(glass(3,11,iconColors(key)));g.setElevation(d(selected?4:2));g.addView(glyph(key,Color.WHITE),new FrameLayout.LayoutParams(-1,-1));return g;}
    LinearLayout panel(){LinearLayout p=col();p.setPadding(d(8),d(9),d(8),d(9));p.setBackground(glass(0,23,new int[]{0xffe9f4f2,0xffc7dedb,0xff93b9b8}));p.setElevation(d(7));return p;}
    void focus(float target,boolean animated){
        if(focusAnimation!=null){focusAnimation.cancel();focusAnimation=null;}
        View current=host.getChildCount()>0?host.getChildAt(0):null;
        if(current!=focusedBackground){if(focusedBackground!=null&&Build.VERSION.SDK_INT>=31)focusedBackground.setRenderEffect(null);focusedBackground=current;focusAmount=0f;}
        final View background=focusedBackground;
        if(background==null)return;
        if(!animated||!ManagementExperience.animations(a)){applyFocus(background,target);return;}
        focusAnimation=android.animation.ValueAnimator.ofFloat(focusAmount,target);focusAnimation.setDuration(240);
        focusAnimation.setInterpolator(new android.view.animation.PathInterpolator(.22f,.72f,.22f,1f));
        focusAnimation.addUpdateListener(v->applyFocus(background,(Float)v.getAnimatedValue()));
        focusAnimation.start();
    }
    private void applyFocus(View background,float amount){
        if(background!=focusedBackground)return;
        focusAmount=amount;
        if(Build.VERSION.SDK_INT>=31){
            float radius=d(2.1f)*amount;
            background.setRenderEffect(radius>.05f?RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP):null);
        }
    }
    private void removeWindows(){
        if(retiring!=null){retiring.animate().cancel();host.removeView(retiring);retiring=null;}
        if(overlay!=null){overlay.animate().cancel();host.removeView(overlay);}
        overlay=null;primary=secondary=null;
    }
    void close(){removeWindows();focus(0,false);}
    void dismissSoft(){
        final FrameLayout old=overlay;if(old==null)return;if(!ManagementExperience.animations(a)){close();return;}
        overlay=null;primary=secondary=null;retiring=old;focus(0,true);
        old.setClickable(true);old.animate().alpha(0).translationY(d(3)).setDuration(240).setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator()).withEndAction(()->{host.removeView(old);if(retiring==old)retiring=null;}).start();
    }
    void appear(View v,float x,float y,long duration){if(!ManagementExperience.animations(a))return;
        v.setAlpha(0);v.setTranslationX(d(x));v.setTranslationY(d(y));v.setScaleX(.985f);v.setScaleY(.985f);
        v.animate().alpha(1).translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(duration).setInterpolator(new android.view.animation.PathInterpolator(.22f,.72f,.22f,1f)).start();
    }
    void base(){removeWindows();overlay=new FrameLayout(a);overlay.setBackgroundColor(Build.VERSION.SDK_INT>=31?0x15072e32:0x26072e32);overlay.setOnClickListener(v->dismissSoft());host.addView(overlay,new FrameLayout.LayoutParams(-1,-1));focus(1,true);}
    String subtitle(String label){
        switch(label){
            case "Tarjetas":return "Presentación y contacto";
            case "Código QR":return "Escanear y compartir";
            case "NFC":return "Etiqueta y proximidad";
            case "Actividad":return "Historial de acciones";
            case "Configuración comercial":return "Contactos y presentación";
            case "Etiqueta Vía Traslados":return "Configurar o preparar";
            case "Cómo funciona":return "Guía rápida de uso";
            default:return "";
        }
    }
    View option(String icon,String label,boolean selected,boolean cascade,Runnable action){
        LinearLayout r=row();r.setPadding(d(6),d(3),d(5),d(3));
        r.setBackground(glass(selected?2:1,15,optionColors(icon,selected)));r.setElevation(d(selected?4:1.5f));
        FrameLayout g=jewel(icon,selected);r.addView(g,new LinearLayout.LayoutParams(d(33),d(33)));
        LinearLayout lines=col();lines.setPadding(d(6),0,0,0);
        TextView t=text(label,12.7f,true);t.setTextColor(selected?Color.WHITE:0xff082e37);t.setMaxLines(2);t.setIncludeFontPadding(false);lines.addView(t);
        String desc=subtitle(label);if(!desc.isEmpty()){TextView sub=text(desc,9.2f,false);sub.setTextColor(selected?0xffd5fffa:0xff284f57);sub.setMaxLines(2);sub.setIncludeFontPadding(false);lines.addView(sub);}
        r.addView(lines,new LinearLayout.LayoutParams(0,-2,1));
        if(cascade||label.equals("Actividad")||label.equals("Configuración comercial")){View arrow=glyph("right",selected?Color.WHITE:INK);r.addView(arrow,new LinearLayout.LayoutParams(d(13),d(20)));}
        click(r,label,action);return r;
    }
    int menuWidth(){return Math.min(d(184),(host.getWidth()-d(26))/2);}
    void open(View anchor){base();int[] at=new int[2],home=new int[2];anchor.getLocationOnScreen(at);host.getLocationOnScreen(home);int top=Math.max(d(6),at[1]-home[1]+anchor.getHeight()+d(4));menu(top,"");}
    void menu(int top,String category){
        boolean firstOpen=primary==null;
        View connectorOld=overlay.findViewWithTag("commercial-connector");if(connectorOld!=null)overlay.removeView(connectorOld);if(primary!=null)overlay.removeView(primary);if(secondary!=null)overlay.removeView(secondary);secondary=null;
        primary=panel();primary.setTag("commercial-menu");primary.setClickable(true);
        String[] labels=role==2?new String[]{"Tarjetas","Código QR","NFC","Actividad","Configuración comercial"}:new String[]{"Tarjetas","Código QR","NFC","Actividad"};
        String[] icons={"contact","qr","nfc","activity","settings"};
        for(int i=0;i<labels.length;i++){final String l=labels[i];final int index=i;add(primary,option(icons[i],l,category.equals(l),i<3,()->{
            if(index<3)menu(top,l);else if(index==3)activity();else settings();
        }),56,i==0?0:3);}
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(menuWidth(),-2,Gravity.TOP|Gravity.RIGHT);p.rightMargin=d(9);p.topMargin=top;overlay.addView(primary,p);if(firstOpen)appear(primary,0,-5,245);
        View pointer=new View(a){@Override protected void onDraw(Canvas c){Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xffe9f4f2);Path q=new Path();q.moveTo(0,getHeight());q.lineTo(getWidth()/2f,0);q.lineTo(getWidth(),getHeight());q.close();c.drawPath(q,paint);}};
        View old=overlay.findViewWithTag("commercial-pointer");if(old!=null)overlay.removeView(old);pointer.setTag("commercial-pointer");FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(d(22),d(11),Gravity.TOP|Gravity.RIGHT);pp.topMargin=top-d(10);pp.rightMargin=d(20);overlay.addView(pointer,pp);if(firstOpen)appear(pointer,0,-3,220);
        if(category.isEmpty())return;
        secondary=panel();secondary.setClickable(true);secondary.setTag("commercial-submenu");
        int offset=category.equals("Tarjetas")?0:category.equals("Código QR")?59:118;
        if(category.equals("Tarjetas")){
            if(role==2)add(secondary,option("contact","Mi tarjeta personalizada",false,false,()->card(2)),50,0);
            if(role>=1)add(secondary,option("team","Tarjeta institucional",false,false,()->card(1)),50,3);
            add(secondary,option("send","Tarjeta Vía Traslados",false,false,()->card(0)),50,3);
        }else if(category.equals("Código QR")){
            add(secondary,option("qr","Mostrar QR",false,false,this::qr),48,0);
            add(secondary,option("share","Compartir QR",false,false,()->sharePreview("QR institucional",qrImage())),48,3);
        }else{
            add(secondary,option("tag","Etiqueta Vía Traslados",false,false,()->nfc(false)),50,0);
            add(secondary,option("info","Cómo funciona",false,false,()->message("NFC","Requiere una etiqueta física compatible. La lectura y escritura aquí son simuladas.")),50,3);
        }
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(menuWidth(),-2,Gravity.TOP|Gravity.RIGHT);sp.rightMargin=menuWidth()+d(13);sp.topMargin=top+d(offset);overlay.addView(secondary,sp);appear(secondary,8,0,235);
        View connector=new View(a){@Override protected void onDraw(Canvas c){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setShader(new LinearGradient(0,0,getWidth(),0,new int[]{0xffa9d1ca,0xff81e6d4},null,Shader.TileMode.CLAMP));float w=getWidth(),h=getHeight();Path q=new Path();q.moveTo(0,0);q.cubicTo(w*.30f,h*.40f,w*.70f,h*.40f,w,0);q.lineTo(w,h);q.cubicTo(w*.70f,h*.60f,w*.30f,h*.60f,0,h);q.close();c.drawPath(q,p);}};
        View stale=overlay.findViewWithTag("commercial-connector");if(stale!=null)overlay.removeView(stale);
        connector.setTag("commercial-connector");FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(d(13),d(21),Gravity.TOP|Gravity.RIGHT);cp.rightMargin=menuWidth()+d(2);cp.topMargin=top+d(offset+22);overlay.addView(connector,cp);appear(connector,4,0,210);

    }
    LinearLayout page(String title,String detail){base();LinearLayout p=panel();p.setClickable(true);p.setTag("commercial-page");
        LinearLayout head=row();TextView t=text(title,19,true);head.addView(t,new LinearLayout.LayoutParams(0,-2,1));View x=glyph("close",TEAL);head.addView(x,new LinearLayout.LayoutParams(d(44),d(44)));click(x,"Cerrar ventana",this::dismissSoft);add(p,head,-2,0);
        TextView sub=text(detail,12,false);sub.setTextColor(MUTED);add(p,sub,-2,0);
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);LinearLayout body=col();scroll.addView(body,new ScrollView.LayoutParams(-1,-2));add(p,scroll,-2,6);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(host.getWidth()-d(24),d(405)),-2,Gravity.CENTER);overlay.addView(p,lp);appear(p,0,6,255);return body;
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
    View tile(String key,String label,Runnable action){LinearLayout l=col();l.setGravity(Gravity.CENTER);FrameLayout g=jewel(key,false);l.addView(g,new LinearLayout.LayoutParams(d(46),d(46)));TextView t=text(label,11.5f,true);t.setGravity(Gravity.CENTER);add(l,t,-2,4);click(l,label,action);return l;}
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
