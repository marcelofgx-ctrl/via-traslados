package uy.viatraslados.conductor;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Dedicated light premium reservations palette. No impact on other approved screens. */
final class ReservationPremiumUi {
 static final int INK=0xff17242c, GREEN=0xff006747, MINT=0xffe1faf1, BORDER=0xffd4e5e1;
 final Activity a;
 ReservationPremiumUi(Activity a){this.a=a;}
 int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(null,bold?Typeface.BOLD:Typeface.NORMAL);return t;}
 GradientDrawable grad(int x,int y,int radius,int border){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{x,y});g.setCornerRadius(dp(radius));if(border!=0)g.setStroke(dp(1),border);return g;}
 Drawable touch(int x,int y,int radius,int border){return new RippleDrawable(ColorStateList.valueOf(0x22007858),grad(x,y,radius,border),null);}
 void surface(View v,int x,int y,int radius,int border,int elevation){v.setBackground(grad(x,y,radius,border));v.setElevation(dp(elevation));}
 void append(LinearLayout p,View v,int height,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height<0?height:dp(height));lp.bottomMargin=dp(gap);p.addView(v,lp);}
 View glyph(String kind,int color){return new Glyph(a,kind,color);}
 View iconButton(String kind,String desc,Runnable action){FrameLayout f=new FrameLayout(a);f.setBackground(touch(0xfffdfffe,0xffe8f8f4,12,BORDER));f.setElevation(dp(1));f.addView(glyph(kind,GREEN),new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));f.setContentDescription(desc);f.setFocusable(true);f.setOnClickListener(v->action.run());return f;}
 void button(Button b,boolean active){b.setAllCaps(false);b.setTextSize(12);b.setTextColor(active?Color.WHITE:GREEN);b.setIncludeFontPadding(false);b.setStateListAnimator(null);b.setPadding(dp(5),0,dp(5),0);b.setMinHeight(0);b.setMinimumHeight(0);b.setBackground(touch(active?0xff04c79a:0xfffdfffe,active?0xff007958:0xfff3faf7,20,active?0xff87deca:BORDER));}
 LinearLayout nav(String[] names,String[] icons,Runnable[] actions){
  LinearLayout strip=row();strip.setTag("reservation-bottom-nav");strip.setPadding(dp(9),dp(8),dp(9),dp(7));strip.setBackground(new Waves(25));strip.setElevation(dp(4));
  for(int i=0;i<names.length;i++){final int index=i;boolean on=i==0;LinearLayout tile=col();tile.setGravity(Gravity.CENTER);tile.setPadding(dp(2),dp(5),dp(2),dp(5));tile.setBackground(touch(on?0xffc9f9e8:0xfff8fdfa,on?0xffa6edda:0xffe9f8f3,18,on?0xff9fdfca:0xffe0eee9));
   FrameLayout icon=new FrameLayout(a);icon.setBackground(grad(on?0xffe5fff2:0xfff7fffc,on?0xffb5eed8:0xffd9f0e8,12,on?0xff9bdfc8:0xffd1e9df));icon.addView(glyph(icons[i],on?GREEN:0xff356458),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));tile.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(34)));TextView t=text(names[i],10.5f,on?GREEN:INK,on);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(4),0,0);t.setSingleLine(true);tile.addView(t);
   tile.setSelected(on);tile.setContentDescription(names[i]);tile.setFocusable(true);tile.setOnClickListener(v->actions[index].run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(64),1);if(i>0)p.leftMargin=dp(4);strip.addView(tile,p);}
  return strip;
 }
 Drawable waves(){return new Waves(0);}
 private final class Waves extends Drawable{
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final int radius;Waves(int radius){this.radius=radius;}
  @Override public void draw(Canvas c){Rect b=getBounds();RectF r=new RectF(b);float w=b.width(),h=b.height();if(w<=0||h<=0)return;c.save();Path clip=new Path();clip.addRoundRect(r,dp(radius),dp(radius),Path.Direction.CW);c.clipPath(clip);p.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,new int[]{0xfffbfefd,0xfff2fbf8,0xffd6f5ec},null,Shader.TileMode.CLAMP));c.drawRect(r,p);p.setShader(null);for(int i=0;i<3;i++){p.setColor(new int[]{0x3076e7cb,0x466ce5c2,0x4e34d6ac}[i]);float y=r.bottom-h*(.16f+i*.12f);Path q=new Path();q.moveTo(r.left+w*.38f,y+h*.13f);q.cubicTo(r.left+w*.65f,y+h*.15f,r.left+w*.79f,y-h*.44f,r.right,r.top+h*(.1f+i*.19f));q.lineTo(r.right,r.bottom);q.lineTo(r.left+w*.38f,r.bottom);q.close();c.drawPath(q,p);}c.restore();}
  @Override public void setAlpha(int n){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.OPAQUE;}@Override public void getOutline(Outline o){o.setRoundRect(getBounds(),dp(radius));}
 }
 static final class Glyph extends View{
  final String kind;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  Glyph(Activity a,String k,int color){super(a);kind=k;p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  @Override protected void onDraw(Canvas c){super.onDraw(c);float s=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*s)/2,(getHeight()-24*s)/2);c.scale(s,s);Path q=new Path();
   switch(kind){
    case "calendar":c.drawRoundRect(3,5,21,21,2.5f,2.5f,p);c.drawLine(3,10,21,10,p);c.drawLine(8,2,8,7,p);c.drawLine(16,2,16,7,p);c.drawPoint(8,14,p);c.drawPoint(13,14,p);break;
    case "people":c.drawCircle(9,7,3.4f,p);c.drawCircle(17.5f,8,2.7f,p);q.moveTo(2,21);q.lineTo(2,18);q.cubicTo(2,12,16,12,16,18);q.lineTo(16,21);q.close();c.drawPath(q,p);q.reset();q.moveTo(17,14);q.cubicTo(22,13,23,17,23,21);q.lineTo(19,21);c.drawPath(q,p);break;
    case "car":c.drawRoundRect(2.5f,10.5f,21.5f,18.5f,2.5f,2.5f,p);q.moveTo(5,10);q.lineTo(7,5);q.lineTo(17,5);q.lineTo(19,10);c.drawPath(q,p);c.drawLine(5,18,5,21,p);c.drawLine(19,18,19,21,p);c.drawLine(6,14,8,14,p);c.drawLine(16,14,18,14,p);break;
    case "settings":for(int i=0;i<32;i++){double theta=i*Math.PI/16;float r=(i%4==0||i%4==3)?8.6f:10.6f;float x=12+(float)Math.cos(theta)*r,y=12+(float)Math.sin(theta)*r;if(i==0)q.moveTo(x,y);else q.lineTo(x,y);}q.close();c.drawPath(q,p);c.drawCircle(12,12,3.6f,p);break;
    case "document":c.drawRoundRect(5,3,19,21,2,2,p);c.drawLine(8,8,16,8,p);c.drawLine(8,12,16,12,p);c.drawLine(8,16,13,16,p);break;
    case "cancel":c.drawCircle(12,12,9,p);c.drawLine(8,8,16,16,p);c.drawLine(8,16,16,8,p);break;
    case "warning":q.moveTo(11,3);q.quadTo(12,1,13,3);q.lineTo(22,19);q.quadTo(23,21,20,21);q.lineTo(4,21);q.quadTo(1,21,2,19);q.close();c.drawPath(q,p);c.drawLine(12,8,12,14,p);c.drawPoint(12,17,p);break;
    case "search":c.drawCircle(10,10,6.8f,p);c.drawLine(15,15,22,22,p);break;
    case "filter":for(int i=0;i<3;i++){int y=5+i*7,x=i==1?8:16;c.drawLine(2,y,x-2,y,p);c.drawCircle(x,y,2,p);c.drawLine(x+2,y,22,y,p);}break;
    case "sort":c.drawLine(7,3,7,21,p);c.drawLine(3,7,7,3,p);c.drawLine(7,3,11,7,p);c.drawLine(17,3,17,21,p);c.drawLine(13,17,17,21,p);c.drawLine(17,21,21,17,p);break;
    case "menu":for(int y=5;y<=19;y+=7)c.drawLine(3,y,21,y,p);break;
    case "more":p.setStyle(Paint.Style.FILL);for(int y=5;y<=19;y+=7)c.drawCircle(12,y,1.7f,p);p.setStyle(Paint.Style.STROKE);break;
    case "bell":q.moveTo(4,18);q.lineTo(6,15);q.lineTo(6,9);q.cubicTo(6,2,18,2,18,9);q.lineTo(18,15);q.lineTo(20,18);q.close();c.drawPath(q,p);c.drawArc(9,18,15,23,0,180,false,p);break;
    case "person":c.drawCircle(12,7,4,p);q.moveTo(4,22);q.lineTo(4,19);q.cubicTo(4,12,20,12,20,19);q.lineTo(20,22);c.drawPath(q,p);break;
    case "back":q.moveTo(15,4);q.lineTo(7,12);q.lineTo(15,20);c.drawPath(q,p);break;
    case "pin":q.moveTo(12,22);q.cubicTo(9,17,4,13,4,8);q.cubicTo(4,-1,20,-1,20,8);q.cubicTo(20,13,15,17,12,22);q.close();c.drawPath(q,p);c.drawCircle(12,8,2.5f,p);break;
    case "bag":c.drawRoundRect(3,8,21,21,2,2,p);c.drawRoundRect(8,3,16,8,2,2,p);c.drawLine(8,8,8,21,p);c.drawLine(16,8,16,21,p);break;
    case "plane":q.moveTo(2,11);q.lineTo(10,8);q.lineTo(17,2);q.quadTo(21,1,21,5);q.lineTo(16,12);q.lineTo(14,21);q.lineTo(11,21);q.lineTo(10,15);q.lineTo(6,17);q.lineTo(4,15);q.lineTo(7,12);q.close();c.drawPath(q,p);break;
    default:q.moveTo(9,5);q.lineTo(16,12);q.lineTo(9,19);c.drawPath(q,p);break;
   }c.restore();}
 }
}
