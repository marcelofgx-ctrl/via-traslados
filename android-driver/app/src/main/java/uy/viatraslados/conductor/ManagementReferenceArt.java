package uy.viatraslados.conductor;

import android.content.Context;
import android.graphics.*;
import android.util.Base64;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.security.MessageDigest;
import java.util.HashMap;

/** Reference-only decorative resources. No baked labels, account data or hit targets. */
final class ManagementReferenceArt {
    private static final HashMap<String,Bitmap> ART=new HashMap<>();
    static final int DARK=0xff09363e, AQUA=0xff79f8ed, GOLD=0xffffd86d;
    private ManagementReferenceArt(){}
    static synchronized Bitmap bitmap(Context c,String key){
        if(ART.containsKey(key))return ART.get(key);
        String expected;int width,height;
        switch(key){
            case "hero":expected="6967b81ca1b0fcd1b2ce00587625ef73994e9fc419c2ff96ef306027ac03c116";width=360;height=155;break;
            case "hotel":expected="4acc806b915d26b851ae25b9dd5649b02a01a3dede527c3982404d8648b3c1d0";width=99;height=76;break;
            case "laptop":expected="33676601298f2daba58262fc8c0c5f28e8e9e1670955dc85ddc0541db7deb603";width=156;height=90;break;
            default:return null;
        }
        Bitmap image=null;
        try(InputStream in=c.getAssets().open("management_"+key+".webp.b64");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            byte[] bytes=Base64.decode(out.toByteArray(),Base64.DEFAULT);
            StringBuilder sha=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(bytes))sha.append(String.format(java.util.Locale.ROOT,"%02x",v&255));
            if(!expected.contentEquals(sha))throw new IOException("Reference art integrity: "+key);
            image=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
            if(image==null||image.getWidth()!=width||image.getHeight()!=height)throw new IOException("Reference art dimensions: "+key);
        }catch(Exception e){android.util.Log.e("ViaManagementArt","Invalid decorative resource "+key,e);image=null;}
        ART.put(key,image);return image;
    }
    private static void fill(Canvas c,RectF b,Shader shader){
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setShader(shader);c.drawRect(b,p);
    }
    private static void path(Canvas c,Path path,Shader shader){
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setShader(shader);c.drawPath(path,p);
    }
    private static void glow(Canvas c,RectF b,float x,float y,float radius,int color){
        if(radius<=0)return;
        fill(c,b,new RadialGradient(x,y,radius,new int[]{color,color&0x00ffffff},null,Shader.TileMode.CLAMP));
    }
    private static void image(Canvas c,Bitmap bmp,RectF b,boolean fadeLeft){
        if(bmp==null||b.width()<=0||b.height()<=0)return;
        float scale=Math.max(b.width()/bmp.getWidth(),b.height()/bmp.getHeight());
        float sw=b.width()/scale,sh=b.height()/scale;
        Rect src=new Rect(Math.max(0,Math.round((bmp.getWidth()-sw)/2)),Math.max(0,Math.round((bmp.getHeight()-sh)/2)),Math.min(bmp.getWidth(),Math.round((bmp.getWidth()+sw)/2)),Math.min(bmp.getHeight(),Math.round((bmp.getHeight()+sh)/2)));
        int layer=c.saveLayer(b,null);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG|Paint.DITHER_FLAG);c.drawBitmap(bmp,src,b,p);
        p.setColor(Color.WHITE);p.setShader(new LinearGradient(b.left,b.top,b.right,b.top,fadeLeft?new int[]{0x00ffffff,0xffffffff,0xffffffff}:new int[]{0xffffffff,0xffffffff,0x00ffffff},fadeLeft?new float[]{0,.22f,1}:new float[]{0,.76f,1},Shader.TileMode.CLAMP));
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));c.drawRect(b,p);c.restoreToCount(layer);
    }
    static void backdrop(Context ctx,Canvas c,RectF b,int[] colors,String kind){
        final float x=b.left,y=b.top,w=b.width(),h=b.height();
        if(w<=0||h<=0)return;
        // All base gradients are opaque. All overlays have separate, short-lived Paint.
        fill(c,b,new LinearGradient(x,y,x+w,y+h,colors,null,Shader.TileMode.CLAMP));
        if("hero".equals(kind)){
            Bitmap photo=bitmap(ctx,"hero");
            if(photo!=null){
                float aw=w*.585f;
                image(c,photo,new RectF(b.right-aw,b.top,b.right,b.bottom),true);
            }
            fill(c,b,new LinearGradient(x,y+h*.1f,x+w*.59f,y+h*.1f,new int[]{0xff062f3b,0xa0073440,0x00073440},null,Shader.TileMode.CLAMP));
            glow(c,b,x+w*.19f,y+h*.70f,w*.27f,0x9643bfcb);
            glow(c,b,x+w*.23f,y+h*.62f,w*.09f,0x886dfff9);
            Path ribbon=new Path();ribbon.moveTo(x+w*.04f,y+h*.51f);
            ribbon.cubicTo(x+w*.25f,y+h*.78f,x+w*.30f,y+h*.42f,x+w*.47f,y+h*.49f);
            ribbon.cubicTo(x+w*.31f,y+h*.47f,x+w*.29f,y+h*.84f,x+w*.04f,y+h*.51f);ribbon.close();
            path(c,ribbon,new LinearGradient(x,y,x+w*.48f,y+h,new int[]{0x0024ddd4,0xffbaffff,0xff21e2d1,0x221ae1d9},new float[]{0,.51f,.72f,1},Shader.TileMode.CLAMP));
            fill(c,b,new LinearGradient(x,y+h*.70f,x,y+h,new int[]{0x000a3c48,0x285fa3ad,0x759fc2c7},null,Shader.TileMode.CLAMP));
            return;
        }
        if("laptop".equals(kind))image(c,bitmap(ctx,"laptop"),new RectF(x,y,x+w*.317f,b.bottom),false);
        if("hotel".equals(kind))image(c,bitmap(ctx,"hotel"),new RectF(b.right-w*.226f,y+h*.18f,b.right,b.bottom),true);
        boolean light=colors==ManagementExperience.ICE||colors==ManagementExperience.IVORY||colors==ManagementExperience.AMBER||colors==ManagementExperience.GREEN;
        if("nav-idle".equals(kind))return;
        if("dock".equals(kind))return;
        boolean warm=colors==ManagementExperience.DANGER||colors==ManagementExperience.ALERT;
        glow(c,b,x+w*.12f,y+h*.06f,w*.46f,light?0x64ffffff:warm?0x35ffd99e:0x2458f6f0);
        if(kind.startsWith("profile-")){
            glow(c,b,x+w*.45f,y,w*.43f,0xadffffff);
            glow(c,b,x+w*.56f,b.bottom,w*.35f,0x90ffffff);
        }
        glow(c,b,x+w*.89f,b.bottom,w*.32f,light?0x38ffffff:warm?0x24ff537d:0x3437b5bf);
        fill(c,b,new LinearGradient(x,y,x,b.bottom,new int[]{0x32ffffff,0x00ffffff,0x05000000,0x25ffffff},new float[]{0,.23f,.74f,1},Shader.TileMode.CLAMP));
        if("active-nav".equals(kind)){
            glow(c,b,x+w*.24f,y+h*.07f,w*.66f,0xb40adcb7);
            glow(c,b,x+w*.82f,y+h,w*.34f,0xc43ff9ef);
        }
        if("available".equals(kind)){
            glow(c,b,x+h*.54f,y+h*.49f,h*.60f,0xb322ff26);
            Path wave=new Path();wave.moveTo(x+w*.32f,b.bottom);wave.cubicTo(x+w*.58f,y+h*.88f,x+w*.64f,y+h*.22f,x+w*.85f,y+h*.60f);wave.cubicTo(x+w*.64f,y+h*.41f,x+w*.67f,b.bottom,x+w*.32f,b.bottom);wave.close();
            int hue="available".equals(kind)?0xff19ed37:0xff88dcf1;
            path(c,wave,new LinearGradient(x+w*.38f,b.bottom,x+w*.8f,y+h*.40f,new int[]{hue&0x00ffffff,0xef25f33c,0x0000bb23},null,Shader.TileMode.CLAMP));
        }
        // Vector satin filaments restricted to the decorative right-hand area.
        // Stroke width is expressed in device pixels, never a stretched texture.
        boolean material="shield".equals(kind)||"layers".equals(kind)||"calendar".equals(kind)
            ||"calculator".equals(kind)||"settings".equals(kind)||"people".equals(kind)
            ||"bell".equals(kind)||"pause".equals(kind)||"metric-document".equals(kind);
        if(material){
            Paint fine=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
            fine.setStyle(Paint.Style.STROKE);fine.setStrokeWidth(Math.max(.7f,h*.006f));
            fine.setShader(new LinearGradient(x+w*.43f,y,b.right,b.bottom,
                new int[]{0x00ffffff,0x16d6ffff,0x43f1ffff,0x00ffffff},
                new float[]{0,.46f,.78f,1},Shader.TileMode.CLAMP));
            for(int i=0;i<15;i++){
                float k=i/14f;Path thread=new Path();
                thread.moveTo(x+w*(.43f+k*.22f),b.bottom);
                thread.cubicTo(x+w*(.75f+k*.10f),b.bottom-h*.04f,
                    x+w*(.68f+k*.23f),y+h*(.25f+k*.14f),b.right,y+h*(.07f+k*.42f));
                c.drawPath(thread,fine);
            }
            Path satin=new Path();satin.moveTo(x+w*.46f,b.bottom);
            satin.cubicTo(x+w*.72f,b.bottom,x+w*.72f,y+h*.12f,b.right,y+h*.12f);
            satin.lineTo(b.right,b.bottom);satin.close();
            path(c,satin,new LinearGradient(x+w*.48f,b.bottom,b.right,y,
                new int[]{0x00ffffff,0x112bffff,0x00ffffff},null,Shader.TileMode.CLAMP));
        }
        if("metric-people".equals(kind)||"people".equals(kind)){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setColor(light?0x6645a68d:0x4a004d60);
            float u=h*.25f;for(int i=0;i<2;i++){float cx=b.right-h*.70f+i*u*1.25f;c.drawCircle(cx,y+h*.36f,u*.45f,p);c.drawRoundRect(cx-u*.75f,y+h*.51f,cx+u*.75f,b.bottom+h*.1f,u*.67f,u*.67f,p);}
        }else if("calculator".equals(kind)){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setColor(0x65a4f5ee);float u=h*.095f;
            for(int i=0;i<4;i++){float left=b.right-h*.88f+i*u*1.65f;c.drawRect(left,b.bottom-u*(i+1)*1.25f,left+u,b.bottom,p);}
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,h*.033f));p.setStrokeCap(Paint.Cap.ROUND);
            Path a=new Path();a.moveTo(b.right-h*.95f,b.bottom-h*.25f);a.quadTo(b.right-h*.47f,b.bottom-h*.36f,b.right-h*.30f,y+h*.36f);a.moveTo(b.right-h*.55f,y+h*.39f);a.lineTo(b.right-h*.30f,y+h*.36f);a.lineTo(b.right-h*.34f,y+h*.62f);c.drawPath(a,p);
        }else if("settings".equals(kind)||"metric-document".equals(kind)){
            int save=c.save();float d=h*.76f;c.translate(b.right-d*1.14f,y+h*.30f);c.scale(d/24,d/24);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setColor(0x44c4f6ee);p.setStrokeWidth(1.4f);p.setStyle(Paint.Style.STROKE);drawGlyph(c,"settings".equals(kind)?"settings":"document",p);c.restoreToCount(save);
        }
    }
    static void edge(Canvas c,RectF b,float radius,String kind,boolean strong){
        if("hero".equals(kind)||"nav-idle".equals(kind)||"dock".equals(kind))return;
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1,b.height()*.013f));
        p.setShader(new LinearGradient(b.left,b.top,b.right,b.bottom,new int[]{0xe8ffffff,0xa8b1f2ee,0xc8ffffff},null,Shader.TileMode.CLAMP));
        c.drawRoundRect(b,radius,radius,p);p.setShader(null);
        float inset=Math.max(1,b.height()*.028f);RectF inner=new RectF(b);inner.inset(inset,inset);if(inner.isEmpty())return;
        p.setStrokeWidth(Math.max(.7f,b.height()*.008f));
        p.setShader(new LinearGradient(inner.left,inner.top,inner.left,inner.bottom,new int[]{strong?0xff8fffee:0x60ffffff,0x00ffffff,strong?0xff86ffed:0x70ffffff},null,Shader.TileMode.CLAMP));c.drawRoundRect(inner,Math.max(0,radius-inset),Math.max(0,radius-inset),p);
        if(strong){p.setShader(null);p.setColor(0x6687ffeb);p.setStrokeWidth(Math.max(1,b.height()*.04f));c.drawRoundRect(inner,radius,radius,p);}
    }
    static View glyph(Context c,String kind,int color,boolean highlight){
        return new View(c){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
            {setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
            @Override protected void onDraw(Canvas canvas){
                super.onDraw(canvas);float s=Math.min(getWidth(),getHeight())/28f;int save=canvas.save();
                canvas.translate((getWidth()-24*s)/2,(getHeight()-24*s)/2);canvas.scale(s,s);
                p.setStrokeWidth(1.65f);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.STROKE);
                if(highlight){
                    // Crisp small depth pass rather than a broad coloured blur.
                    canvas.save();canvas.translate(.25f,.40f);p.setColor(0x6600242c);p.setStrokeWidth(1.95f);drawGlyph(canvas,kind,p);canvas.restore();p.setStrokeWidth(1.65f);
                }
                p.setColor(color);drawGlyph(canvas,kind,p);canvas.restoreToCount(save);
            }
        };
    }
    static void drawGlyph(Canvas c,String kind,Paint p){
        Path a=new Path();
        switch(kind){
            case "settings":
                for(int i=0;i<8;i++){
                    for(int j=0;j<4;j++){
                        double angle=(i*45+j*11.25-5.625)*Math.PI/180;
                        float d=(j<2?10.65f:8.35f),x=12+d*(float)Math.cos(angle),y=12+d*(float)Math.sin(angle);
                        if(i==0&&j==0)a.moveTo(x,y);else a.lineTo(x,y);
                    }
                }
                a.close();c.drawPath(a,p);c.drawCircle(12,12,4.1f,p);break;
            case "clock":
                c.drawCircle(12,12,10,p);c.drawLine(12,5,12,12,p);c.drawLine(12,12,18,12,p);break;
            case "calendar":
                c.drawRoundRect(2.5f,4,21.5f,22,2,2,p);c.drawLine(3,9,21,9,p);
                c.drawLine(7,1.5f,7,6,p);c.drawLine(17,1.5f,17,6,p);
                for(int col=0;col<3;col++)for(int row=0;row<2;row++)c.drawPoint(7+5*col,13+4*row,p);
                break;
            case "bell":a.moveTo(3,18);a.lineTo(6,14);a.lineTo(6,9);a.cubicTo(6,4,9,3,12,3);a.cubicTo(15,3,18,4,18,9);a.lineTo(18,14);a.lineTo(21,18);a.close();c.drawPath(a,p);c.drawArc(8.5f,17.5f,15.5f,23,0,180,false,p);c.drawLine(12,1,12,3,p);break;
            case "requests":for(int i=0;i<3;i++){c.drawCircle(3,5+i*7,1.1f,p);c.drawLine(8,5+i*7,22,5+i*7,p);}break;
            case "file":c.drawRoundRect(4,2,20,22,2,2,p);for(int i=0;i<3;i++)c.drawLine(8,7+i*5,16,7+i*5,p);break;
            case "wifi":for(int i=0;i<3;i++){float d=9-i*3;c.drawArc(12-d,5+i*3,12+d,5+i*3+2*d,218,104,false,p);}c.drawCircle(12,18,1,p);break;
            case "leaf":a.moveTo(4,20);a.cubicTo(3,6,12,3,21,3);a.cubicTo(20,14,14,20,4,20);a.close();c.drawPath(a,p);c.drawLine(3,22,17,7,p);break;
            case "document":c.drawRoundRect(4,4,20,22,2,2,p);c.drawRoundRect(8,2,16,6,2,2,p);a.moveTo(8,13);a.lineTo(11,16);a.lineTo(17,10);c.drawPath(a,p);break;
            case "pause":c.drawCircle(12,12,10,p);c.drawLine(9,8,9,16,p);c.drawLine(15,8,15,16,p);break;
            case "external":a.moveTo(12,5);a.lineTo(4,5);a.lineTo(4,21);a.lineTo(20,21);a.lineTo(20,13);c.drawPath(a,p);c.drawLine(10,15,21,4,p);c.drawLine(15,4,21,4,p);c.drawLine(21,4,21,10,p);break;
            case "hotel":c.drawRoundRect(3,9,21,20,2,2,p);c.drawRoundRect(5,4,19,11,2,2,p);c.drawRoundRect(6,6,11,11,1,1,p);c.drawRoundRect(13,6,18,11,1,1,p);c.drawLine(3,15,21,15,p);c.drawLine(4,20,4,22,p);c.drawLine(20,20,20,22,p);break;
            case "shield":a.moveTo(12,2);a.lineTo(21,6);a.lineTo(20,14);a.quadTo(18,19,12,22);a.quadTo(6,19,4,14);a.lineTo(3,6);a.close();c.drawPath(a,p);a.reset();a.moveTo(7,11);a.lineTo(11,15);a.lineTo(17,8);c.drawPath(a,p);break;
            case "layers":a.moveTo(12,2);a.lineTo(23,8);a.lineTo(12,14);a.lineTo(1,8);a.close();c.drawPath(a,p);for(int i=0;i<2;i++){a.reset();a.moveTo(1,12+i*4);a.lineTo(12,18+i*4);a.lineTo(23,12+i*4);c.drawPath(a,p);}break;
            case "car":c.drawRoundRect(3,10,21,18,2,2,p);a.moveTo(5,10);a.lineTo(7,5);a.lineTo(17,5);a.lineTo(19,10);c.drawPath(a,p);c.drawLine(5,18,5,21,p);c.drawLine(19,18,19,21,p);c.drawLine(6,14,9,14,p);c.drawLine(15,14,18,14,p);break;
            case "people":c.drawCircle(12,6,3,p);c.drawCircle(4.5f,9,2.3f,p);c.drawCircle(19.5f,9,2.3f,p);c.drawArc(5,11,19,25,180,180,false,p);c.drawArc(0,13,10,24,180,90,false,p);c.drawArc(14,13,24,24,270,90,false,p);break;
            case "calculator":c.drawRoundRect(5,2,19,22,2,2,p);c.drawRect(8,5,16,9,p);for(int i=0;i<3;i++)for(int j=0;j<2;j++)c.drawPoint(9+j*6,12+i*3.5f,p);break;
            case "check":c.drawCircle(12,12,10,p);a.moveTo(7,12);a.lineTo(10,15);a.lineTo(17,8);c.drawPath(a,p);break;
            default:CommercialPremiumUi.draw(c,kind,p);
        }
    }
    static android.graphics.drawable.Drawable compoundGlyph(Context c,String kind,int color,int dp){
        return new android.graphics.drawable.Drawable(){
            @Override public int getIntrinsicWidth(){return ManagementExperience.dp(c,dp);}
            @Override public int getIntrinsicHeight(){return ManagementExperience.dp(c,dp);}
            @Override public void draw(Canvas canvas){Rect b=getBounds();float s=Math.min(b.width(),b.height())/26f;int save=canvas.save();canvas.translate(b.left+(b.width()-24*s)/2,b.top+(b.height()-24*s)/2);canvas.scale(s,s);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);drawGlyph(canvas,kind,p);canvas.restoreToCount(save);}
            @Override public void setAlpha(int alpha){}
            @Override public void setColorFilter(ColorFilter filter){}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    static View medallion(Context c,String kind,int color,int inner,int edge,boolean luminous){
        FrameLayout frame=new FrameLayout(c);
        frame.setBackground(new android.graphics.drawable.Drawable(){
            @Override public void draw(Canvas canvas){Rect b=getBounds();float x=b.exactCenterX(),y=b.exactCenterY(),r=Math.min(b.width(),b.height())/2f;if(r<=0)return;Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);p.setShader(new RadialGradient(x-r*.32f,y-r*.37f,r*1.7f,new int[]{inner,edge},null,Shader.TileMode.CLAMP));canvas.drawCircle(x,y,r*.94f,p);
                if(luminous&&"car".equals(kind)){
                    p.setShader(new RadialGradient(x,y,r,new int[]{0x0000ff00,0x0000ff00,0xc000ff34,0x0000ff00},new float[]{0,.64f,.87f,1},Shader.TileMode.CLAMP));
                    canvas.drawCircle(x,y,r,p);
                }
                p.setShader(null);p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r*("car".equals(kind)?.072f:.027f));
                p.setColor("car".equals(kind)||"check".equals(kind)?0xffecfffb:0x68ffffff);
                canvas.drawCircle(x,y,r*("car".equals(kind)?.87f:.93f),p);
            }
            @Override public void setAlpha(int alpha){}
            @Override public void setColorFilter(ColorFilter filter){}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
            @Override public void getOutline(Outline o){o.setOval(getBounds());}
        });
        frame.setElevation(ManagementExperience.dp(c,2));
        int gap=ManagementExperience.dp(c,"car".equals(kind)?6:"check".equals(kind)?0:3);
        frame.setPadding(gap,gap,gap,gap);
        frame.addView(glyph(c,kind,color,luminous),new FrameLayout.LayoutParams(-1,-1));return frame;
    }
    static View ribbon(Context c){return new View(c){
        @Override protected void onDraw(Canvas canvas){float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
            Path a=new Path();a.moveTo(0,h*.44f);a.cubicTo(w*.31f,h*.9f,w*.51f,-h*.17f,w,h*.35f);a.cubicTo(w*.59f,h*.03f,w*.35f,h*1.25f,0,h*.44f);a.close();
            path(canvas,a,new LinearGradient(0,0,w,0,new int[]{0xff0db5b9,0xff0ebabc,0xffffce13},new float[]{0,.68f,1},Shader.TileMode.CLAMP));
            Path b=new Path();b.moveTo(w*.34f,h*.8f);b.cubicTo(w*.64f,h*.6f,w*.62f,-h*.15f,w,h*.36f);b.cubicTo(w*.76f,h*.05f,w*.61f,h*.96f,w*.34f,h*.8f);b.close();path(canvas,b,new LinearGradient(0,0,w,h,0xfff5bd12,0xffffdb56,Shader.TileMode.CLAMP));
        }
    };}
}
