package uy.viatraslados.conductor;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;

/** Isolated visual language for the approved commercial tools, never for consolidated screens. */
final class CommercialPremiumUi {
    static final int INK=0xff103b38, MINT=0xffd8f5ee, GREEN=0xff007761;
    static final int[] EMERALD={0xff29e0ac,0xff008d71,0xff004b46};
    static final int[] BLUE={0xff49ddf4,0xff008cbf,0xff034e79};
    static final int[] GOLD={0xffffd46a,0xffe99a06,0xff985406};
    static final int[] VIOLET={0xffdca3ed,0xff9442a9,0xff55216e};
    static final int[] LIGHT={0xffffffff,0xfff0fffb,0xffbcece4};
    static final int[] HEADER={0xff00322f,0xff075954,0xff008c78};
    final Context a; final RequestsPremiumUi ui;
    CommercialPremiumUi(MainActivity a){this.a=a;ui=new RequestsPremiumUi(a);}
    int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    static Drawable finish(Context a,int[] colors,float radius,boolean dark){
        float density=a.getResources().getDisplayMetrics().density;
        return new RippleDrawable(ColorStateList.valueOf(dark?0x35ffffff:0x20007c68),new Surface(colors,radius*density,dark),null);
    }
    static final class Surface extends Drawable {
        final int[] colors; final float radius; final boolean dark; final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Surface(int[] colors,float radius,boolean dark){this.colors=colors;this.radius=radius;this.dark=dark;}
        @Override public void draw(Canvas c){
            RectF r=new RectF(getBounds());if(r.isEmpty())return;
            c.save();Path clip=new Path();clip.addRoundRect(r,radius,radius,Path.Direction.CW);c.clipPath(clip);
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(r.left,r.top,r.right*.7f+r.left*.3f,r.bottom,colors,null,Shader.TileMode.CLAMP));c.drawRect(r,p);p.setShader(null);
            float w=r.width(),h=r.height(),x=r.left,y=r.top;
            Path wave=new Path();wave.moveTo(x,y+h*.66f);wave.cubicTo(x+w*.26f,y+h*.04f,x+w*.50f,y+h*.9f,x+w,y+h*.18f);wave.lineTo(x+w,y+h);wave.lineTo(x,y+h);wave.close();
            p.setShader(new LinearGradient(x,y,x+w,y+h,dark?0x09ffffff:0x0b00b69b,dark?0x33a6ffdc:0x3600b69b,Shader.TileMode.CLAMP));c.drawPath(wave,p);p.setShader(null);
            p.setColor(dark?0x16ffffff:0x1000806d);p.setStrokeWidth(.55f);p.setStyle(Paint.Style.STROKE);
            for(int i=0;i<6;i++){Path thread=new Path();float off=i*h*.045f;thread.moveTo(x+w*.58f,y+h*.98f+off);thread.cubicTo(x+w*.72f,y+h*.68f+off,x+w*.86f,y+h*.88f+off,x+w,y+h*.35f+off);c.drawPath(thread,p);}
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(x,y,x,y+h*.48f,dark?0x35ffffff:0xaaffffff,0x00ffffff,Shader.TileMode.CLAMP));c.drawRect(r,p);p.setShader(null);
            c.restore();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.2f);p.setColor(dark?0xff80ebcf:0xffa3dcd1);r.inset(.8f,.8f);c.drawRoundRect(r,radius,radius,p);p.setStyle(Paint.Style.FILL);
        }
        @Override public void getOutline(Outline outline){outline.setRoundRect(getBounds(),radius);}
        @Override public void setAlpha(int alpha){p.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    View glyph(String kind,int color){return new Glyph(a,kind,color);}
    FrameLayout icon(String kind,String label,Runnable run){
        FrameLayout v=new FrameLayout(a);v.setBackground(finish(a,LIGHT,15,false));v.setElevation(dp(2));
        v.addView(glyph(kind,GREEN),new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER));
        v.setContentDescription(label);v.setFocusable(true);v.setOnClickListener(x->run.run());return v;
    }
    LinearLayout button(String kind,String title,boolean primary,Runnable run){
        LinearLayout row=ui.row();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(14),0,dp(12),0);
        row.setBackground(finish(a,primary?EMERALD:LIGHT,24,primary));row.setElevation(dp(primary?4:2));
        int ink=primary?Color.WHITE:INK;
        row.addView(glyph(kind,ink),new LinearLayout.LayoutParams(dp(28),dp(28)));
        TextView t=ui.text(title,15,ink,true);t.setGravity(Gravity.CENTER);t.setSingleLine(true);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(glyph("right",ink),new LinearLayout.LayoutParams(dp(19),dp(19)));row.setContentDescription(title);row.setFocusable(true);row.setOnClickListener(v->run.run());return row;
    }
    LinearLayout option(String kind,String title,String subtitle,int[] colors,Runnable run){
        LinearLayout row=ui.row();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(8),dp(6),dp(9),dp(6));row.setBackground(finish(a,LIGHT,15,false));row.setElevation(dp(2));
        FrameLayout tile=new FrameLayout(a);tile.setBackground(finish(a,colors,11,true));tile.setElevation(dp(2));tile.addView(glyph(kind,Color.WHITE),new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER));row.addView(tile,new LinearLayout.LayoutParams(dp(39),dp(39)));
        LinearLayout words=ui.col();words.setPadding(dp(9),0,dp(4),0);ui.line(words,title,13,INK,true);if(!subtitle.isEmpty())ui.line(words,subtitle,11,0xff42625e,false);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(glyph("right",GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));row.setContentDescription(title);row.setFocusable(true);row.setOnClickListener(v->run.run());return row;
    }
    LinearLayout tile(String kind,String title,int[] colors,Runnable run){
        LinearLayout tile=ui.col();tile.setGravity(Gravity.CENTER);tile.setPadding(dp(2),dp(5),dp(2),dp(5));tile.setBackground(finish(a,colors,15,true));tile.setElevation(dp(3));tile.addView(glyph(kind,Color.WHITE),new LinearLayout.LayoutParams(dp(28),dp(28)));
        TextView label=ui.text(title,10,Color.WHITE,true);label.setGravity(Gravity.CENTER);label.setMaxLines(2);tile.addView(label,new LinearLayout.LayoutParams(-1,-2));tile.setContentDescription(title);tile.setFocusable(true);tile.setOnClickListener(v->run.run());return tile;
    }
    static final class Glyph extends View {
        final String kind;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(Context c,String kind,int color){super(c);this.kind=kind;p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float k=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*k)/2,(getHeight()-24*k)/2);c.scale(k,k);CommercialPremiumUi.draw(c,kind,p);c.restore();}
    }
    static void draw(Canvas c,String kind,Paint p){
        Path q=new Path();
        switch(kind){
        case "whatsapp":c.drawArc(3,2.5f,21,20.5f,130,325,false,p);q.moveTo(5.2f,16.8f);q.lineTo(3,21);q.lineTo(8,19.4f);c.drawPath(q,p);q.reset();q.moveTo(8,7);q.cubicTo(5,9,10,16,15,16);q.lineTo(17,13.5f);q.lineTo(13.5f,12);q.lineTo(12,13);q.lineTo(9.5f,10.5f);q.lineTo(10,9);q.close();c.drawPath(q,p);break;
        case "nfc":for(int n=0;n<3;n++){float r=4+n*4;c.drawArc(3-r,12-r,3+r,12+r,-63,126,false,p);}c.drawCircle(3,12,1,p);break;
        case "qr":c.drawRect(3,3,9,9,p);c.drawRect(15,3,21,9,p);c.drawRect(3,15,9,21,p);c.drawRect(5,5,7,7,p);c.drawRect(17,5,19,7,p);c.drawRect(5,17,7,19,p);c.drawLine(12,3,12,8,p);c.drawLine(12,12,21,12,p);c.drawLine(15,15,15,21,p);c.drawLine(18,15,21,15,p);c.drawLine(21,18,21,21,p);c.drawLine(12,21,12,18,p);break;
        case "download":c.drawLine(12,3,12,15,p);q.moveTo(7,10);q.lineTo(12,15);q.lineTo(17,10);c.drawPath(q,p);q.reset();q.moveTo(4,15);q.lineTo(4,21);q.lineTo(20,21);q.lineTo(20,15);c.drawPath(q,p);break;
        case "upload":c.drawLine(12,21,12,4,p);q.moveTo(6,10);q.lineTo(12,4);q.lineTo(18,10);c.drawPath(q,p);break;
        case "refresh":c.drawArc(4,4,20,20,200,145,false,p);c.drawArc(4,4,20,20,20,145,false,p);q.moveTo(20,4);q.lineTo(20,10);q.lineTo(14,10);q.moveTo(4,20);q.lineTo(4,14);q.lineTo(10,14);c.drawPath(q,p);break;
        case "more":p.setStyle(Paint.Style.FILL);for(int i=6;i<=18;i+=6)c.drawCircle(12,i,1.7f,p);p.setStyle(Paint.Style.STROKE);break;
        case "left":q.moveTo(14,5);q.lineTo(7,12);q.lineTo(14,19);c.drawPath(q,p);c.drawLine(7,12,21,12,p);break;
        case "right":q.moveTo(9,5);q.lineTo(16,12);q.lineTo(9,19);c.drawPath(q,p);break;
        case "contact":c.drawRoundRect(2,4,22,20,2,2,p);c.drawCircle(8,9,2.4f,p);c.drawArc(4,12,12,19,180,180,false,p);c.drawLine(14,9,19,9,p);c.drawLine(14,13,19,13,p);break;
        case "send":q.moveTo(2,10);q.lineTo(22,2);q.lineTo(15,22);q.lineTo(10,14);q.close();c.drawPath(q,p);c.drawLine(10,14,22,2,p);break;
        case "clock":c.drawArc(4,4,20,20,210,310,false,p);q.moveTo(3,5);q.lineTo(3,11);q.lineTo(9,11);c.drawPath(q,p);c.drawLine(12,7,12,12,p);c.drawLine(12,12,16,14,p);break;
        case "settings":c.drawCircle(12,12,3,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawRoundRect(10,2,14,6,1,1,p);c.restore();}c.drawCircle(12,12,7,p);break;
        case "message":c.drawRoundRect(3,3,21,17,5,5,p);q.moveTo(7,17);q.lineTo(5,22);q.lineTo(13,17);c.drawPath(q,p);break;
        case "plane":q.moveTo(2,11);q.lineTo(10,8);q.lineTo(17,2);q.quadTo(21,1,21,5);q.lineTo(16,12);q.lineTo(14,21);q.lineTo(11,21);q.lineTo(10,15);q.lineTo(6,17);q.lineTo(4,15);q.lineTo(7,12);q.close();c.drawPath(q,p);break;
        case "bag":c.drawRoundRect(3,8,21,21,2,2,p);c.drawRoundRect(8,3,16,8,2,2,p);break;
        case "globe":c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);c.drawLine(3,12,21,12,p);break;
        case "calendar":c.drawRoundRect(3,5,21,21,2,2,p);c.drawLine(3,10,21,10,p);c.drawLine(8,2,8,8,p);c.drawLine(16,2,16,8,p);q.moveTo(8,15);q.lineTo(11,18);q.lineTo(17,12);c.drawPath(q,p);break;
        default:c.drawCircle(12,7,4,p);q.moveTo(4,21);q.lineTo(4,18);q.cubicTo(4,12,20,12,20,18);q.lineTo(20,21);q.close();c.drawPath(q,p);
        }
    }
}
