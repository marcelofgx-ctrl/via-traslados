package uy.viatraslados.conductor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.BooleanSupplier;
/** Native-resolution commercial glass shared with approved Lab 0.1.7. No simulated actions. */
final class CommercialGlass {
    final MainActivity a;
    final BooleanSupplier current;
    static final int INK=0xff103b40,TEAL=0xff006b65,MUTED=0xff496d70;
    CommercialGlass(MainActivity a,BooleanSupplier current){this.a=a;this.current=current;}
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
        v.setOnClickListener(w->{w.animate().cancel();w.setScaleX(1);w.setScaleY(1);if(!w.isAttachedToWindow())return;
            if(!current.getAsBoolean()){Toast.makeText(a,"La sesión o los permisos cambiaron. Volvé a abrir el menú.",Toast.LENGTH_LONG).show();return;}
            try{r.run();}catch(RuntimeException error){Toast.makeText(a,"No se pudo completar la acción. Volvé a intentarlo.",Toast.LENGTH_LONG).show();}});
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
    void appear(View v,float x,float y,long duration){if(!ManagementExperience.animations(a))return;
        v.setAlpha(0);v.setTranslationX(d(x));v.setTranslationY(d(y));v.setScaleX(.985f);v.setScaleY(.985f);
        v.animate().alpha(1).translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(duration).setInterpolator(new android.view.animation.PathInterpolator(.22f,.72f,.22f,1f)).start();
    }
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
    View tile(String key,String label,Runnable action){LinearLayout l=col();l.setGravity(Gravity.CENTER);FrameLayout g=jewel(key,false);l.addView(g,new LinearLayout.LayoutParams(d(46),d(46)));TextView t=text(label,11.5f,true);t.setGravity(Gravity.CENTER);add(l,t,-2,4);click(l,label,action);return l;}
    void tiles(LinearLayout body,View... items){for(int i=0;i<items.length;i+=3){LinearLayout r=row();r.setGravity(Gravity.CENTER);for(int j=i;j<Math.min(i+3,items.length);j++)r.addView(items[j],new LinearLayout.LayoutParams(0,d(72),1));add(body,r,-2,3);}}

}
