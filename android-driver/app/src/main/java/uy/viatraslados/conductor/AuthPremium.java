package uy.viatraslados.conductor;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

/** Native decorative elements; the actual authentication controls remain standard Android views. */
final class AuthPremium {
 static final int GOLD=0xffdcb45c, DEEP=0xff033e42, TEAL=0xff08766f, PEARL=0xfff6fafb;
 static Drawable surface(Context c,int style){return new Surface(c,style);}
 static Drawable field(Context c){return new Surface(c,5);}
 private static final class Surface extends Drawable{
  final float d;final int style;final Paint p=new Paint(3);
  Surface(Context c,int style){this.style=style;d=c.getResources().getDisplayMetrics().density;}
  @Override public void draw(Canvas c){
   Rect b=getBounds();if(b.width()<=0||b.height()<=0)return;
   float w=b.width(),h=b.height(),r=style==0||style==4?0:style==2?26*d:16*d;
   c.save();c.translate(b.left,b.top);Path clip=new Path();clip.addRoundRect(0,0,w,h,r,r,Path.Direction.CW);c.clipPath(clip);
   int[] colors=style==2||style==4?new int[]{0xff097e77,0xff03575a,0xff032e34}:style==3?new int[]{0xfff9fdff,0xffdcecf3,0xffedf7fa}:style==5?new int[]{0xffffffff,0xfffafdfe,0xffedf5f8}:new int[]{0xffffffff,0xfff5fafb,0xffe6f0f4};
   p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,w*.75f,h,colors,null,Shader.TileMode.CLAMP));c.drawRoundRect(0,0,w,h,r,r,p);p.setShader(null);
   if(style!=1&&style!=5){Path wave=new Path();wave.moveTo(0,h*.96f);wave.cubicTo(w*.30f,h*.89f,w*.64f,h*1.02f,w,h*.86f);wave.lineTo(w,h);wave.lineTo(0,h);wave.close();p.setColor(style==2||style==4?0x3314b2a3:0x1674b6cb);c.drawPath(wave,p);
    if(style==0||style==4){Path edge=new Path();edge.moveTo(0,h*.98f);edge.cubicTo(w*.33f,h*.93f,w*.70f,h*1.04f,w,h*.91f);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.4f*d);p.setColor(GOLD);c.drawPath(edge,p);}}
   if((style>0&&style<4)||style==5){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth((style==2?1.1f:1f)*d);p.setColor(style==2?GOLD:style==3?0xff8abfc8:0xffc4d9e3);c.drawRoundRect(d*.6f,d*.6f,w-d*.6f,h-d*.6f,r,r,p);}
   c.restore();
  }
  @Override public void setAlpha(int a){p.setAlpha(a);}
  @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
  @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
 static final class Door extends View{
  final Paint p=new Paint(3);Door(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  @Override protected void onDraw(Canvas c){float scale=Math.min(getWidth(),getHeight())/40f;c.save();c.translate((getWidth()-40*scale)/2,(getHeight()-40*scale)/2);c.scale(scale,scale);
   p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(13,4,36,36,0xffffedb7,0xffa56d1a,Shader.TileMode.CLAMP));c.drawRoundRect(13,5,33,35,1,1,p);p.setShader(null);
   p.setShader(new RadialGradient(29,20,16,new int[]{0xfffffff0,0xffffdf8c,0xff9b6928},null,Shader.TileMode.CLAMP));c.drawRect(15,7,30,33,p);p.setShader(null);
   p.setColor(0x50ffd67a);Path light=new Path();light.moveTo(25,31);light.lineTo(33,32);light.lineTo(39,39);light.lineTo(19,39);light.close();c.drawPath(light,p);
   Path door=new Path();door.moveTo(8,4);door.lineTo(25,8);door.lineTo(25,34);door.lineTo(8,38);door.close();p.setShader(new LinearGradient(8,5,25,34,0xff9a6627,0xff183f40,Shader.TileMode.CLAMP));c.drawPath(door,p);p.setShader(null);p.setColor(0xfff4d17d);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);c.drawPath(door,p);p.setStyle(Paint.Style.FILL);p.setColor(0xffffdf8c);c.drawCircle(21,21,1.4f,p);c.restore();}
 }
 static Drawable eye(Context c,boolean shown){return new Eye(c,shown);}
 private static final class Eye extends Drawable{
  final Paint p=new Paint(3);final float d;final boolean shown;
  Eye(Context c,boolean shown){d=c.getResources().getDisplayMetrics().density;this.shown=shown;setBounds(0,0,Math.round(20*d),Math.round(20*d));}
  @Override public void draw(Canvas c){Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);p.setColor(TEAL);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);
   Path a=new Path();a.moveTo(2,12);a.cubicTo(7,4,17,4,22,12);a.cubicTo(17,20,7,20,2,12);c.drawPath(a,p);c.drawCircle(12,12,3,p);if(!shown)c.drawLine(3,3,21,21,p);c.restore();}
  @Override public void setAlpha(int a){p.setAlpha(a);}
  @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
  @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
 static final class MovingPhoto extends android.widget.ImageView{
  ValueAnimator motion;
  MovingPhoto(Context c,Bitmap image){super(c);setImageBitmap(image);setScaleType(ScaleType.CENTER_CROP);}
  @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(!ValueAnimator.areAnimatorsEnabled())return;setScaleX(1.045f);setScaleY(1.045f);motion=ValueAnimator.ofFloat(-3f,3f);motion.setDuration(2200);motion.setRepeatCount(ValueAnimator.INFINITE);motion.setRepeatMode(ValueAnimator.REVERSE);motion.addUpdateListener(a->setTranslationX((float)a.getAnimatedValue()*getResources().getDisplayMetrics().density));motion.start();}
  @Override protected void onDetachedFromWindow(){if(motion!=null){motion.cancel();motion=null;}setTranslationX(0);super.onDetachedFromWindow();}
 }
 static final class Progress extends View{
  final Paint p=new Paint(3);ValueAnimator animator;float phase=.5f;
  Progress(Context c){super(c);setContentDescription("Cargando");}
  @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(android.os.Build.VERSION.SDK_INT>=26&&!ValueAnimator.areAnimatorsEnabled())return;animator=ValueAnimator.ofFloat(0,1);animator.setDuration(1550);animator.setRepeatCount(ValueAnimator.INFINITE);animator.setInterpolator(new LinearInterpolator());animator.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});animator.start();}
  @Override protected void onDetachedFromWindow(){if(animator!=null){animator.cancel();animator=null;}super.onDetachedFromWindow();}
  @Override protected void onDraw(Canvas c){float w=getWidth(),h=getHeight(),y=h*.5f,r=h*.17f;p.setStyle(Paint.Style.FILL);p.setShader(null);p.setColor(0x5577b7b5);c.drawRoundRect(0,y-r,w,y+r,r,r,p);float x=(w+w*.36f)*phase-w*.36f; c.save();c.clipRect(0,0,w,h);p.setShader(new LinearGradient(x,0,x+w*.36f,0,new int[]{0x00e2b55a,0xffe4bd6a,0xfffff6d3,0x00e2b55a},null,Shader.TileMode.CLAMP));c.drawRoundRect(x,y-r,x+w*.36f,y+r,r,r,p);p.setShader(null);c.restore();}
 }
}
