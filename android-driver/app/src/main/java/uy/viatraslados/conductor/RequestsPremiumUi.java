package uy.viatraslados.conductor;
import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import org.json.*;

/** Dedicated native palette for the approved requests design and its own sheets. */
final class RequestsPremiumUi {
 final MainActivity a;final ReservationPremiumUi base;
 static final int INK=0xff132536,GREEN=0xff006850, MINT=0xffe4faf2, LINE=0xffc9e6df, MUTED=0xff526a70;
 RequestsPremiumUi(MainActivity a){this.a=a;base=new ReservationPremiumUi(a);}
 int dp(float x){return base.dp(x);}
 LinearLayout row(){return base.row();}
 LinearLayout col(){return base.col();}
 TextView text(String s,float size,int ink,boolean bold){return base.text(s,size,ink,bold);}
 void line(LinearLayout p,String s,float size,int ink,boolean bold){p.addView(text(s,size,ink,bold));}
 void gap(LinearLayout p,int n){base.append(p,new View(a),n,0);}
 void append(LinearLayout p,View v,int h,int gap){base.append(p,v,h,gap);}
 GradientDrawable gradient(int from,int to,int r,int edge){return base.grad(from,to,r,edge);}
 void surface(View v,boolean primary,int radius,int shadow){v.setBackground(new Wave(primary,radius));v.setElevation(dp(shadow));}
 View glyph(String kind,int ink){if("up".equals(kind)){View v=new AlertGlyph(a,"down",ink);v.setRotation(180);return v;}if(java.util.Arrays.asList("more","filter","search","sort","cancel").contains(kind))return base.glyph(kind,ink);return new AlertGlyph(a,kind,ink);}
 LinearLayout action(String kind,String title,boolean primary,Runnable run){
  LinearLayout box=row();box.setGravity(Gravity.CENTER);box.setPadding(dp(6),0,dp(6),0);box.setBackground(base.touch(primary?0xff02be93:0xfffcfffe,primary?0xff006c58:0xffe2f5f2,18,primary?0xff7ee4c6:LINE));box.setElevation(dp(1));
  if(!kind.isEmpty())box.addView(glyph(kind,primary?Color.WHITE:GREEN),new LinearLayout.LayoutParams(dp(20),dp(20)));
  TextView t=text(title,12,primary?Color.WHITE:INK,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(4),0,dp(3),0);t.setMaxLines(2);box.addView(t,new LinearLayout.LayoutParams(0,-2,1));
  box.setContentDescription(title);box.setFocusable(true);box.setOnClickListener(v->run.run());return box;
 }
 FrameLayout icon(String kind,String title,Runnable run){
  FrameLayout box=new FrameLayout(a);box.setBackground(base.touch(Color.WHITE,0xffdcf4ef,13,LINE));box.setElevation(dp(1));View icon="more".equals(kind)||"filter".equals(kind)||"search".equals(kind)||"sort".equals(kind)?base.glyph(kind,GREEN):glyph(kind,GREEN);box.addView(icon,new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));box.setContentDescription(title);box.setFocusable(true);box.setOnClickListener(v->run.run());return box;
 }
 LinearLayout heading(String label,String count,boolean month,boolean open,Runnable toggle){
  LinearLayout bar=row();bar.setPadding(dp(10),0,dp(9),0);surface(bar,month,15,1);
  bar.addView(glyph("calendar",month?Color.WHITE:GREEN),new LinearLayout.LayoutParams(dp(22),dp(22)));
  TextView t=text(label,month?15:14,month?Color.WHITE:INK,true);t.setPadding(dp(8),0,dp(3),0);bar.addView(t,new LinearLayout.LayoutParams(0,-2,1));TextView n=text(count,11,month?Color.WHITE:GREEN,true);bar.addView(n);View chevron=glyph("down",month?Color.WHITE:GREEN);chevron.setRotation(open?180:0);bar.addView(chevron,new LinearLayout.LayoutParams(dp(22),dp(22)));bar.setContentDescription(label+", "+count+(open?", contraer":", expandir"));bar.setFocusable(true);bar.setOnClickListener(v->toggle.run());return bar;
 }
 LinearLayout segment(String[] labels,String[] icons,int selected,java.util.function.IntConsumer choose,TextView[] values){
  LinearLayout bar=row();bar.setBackground(gradient(0xfff8fffc,0xffd8f1ed,20,LINE));bar.setClipToOutline(true);
  for(int i=0;i<labels.length;i++){final int index=i;boolean on=selected==i;LinearLayout part=row();part.setGravity(Gravity.CENTER);if(on){GradientDrawable g=gradient(0xff00b791,0xff00785c,0,0);float r=dp(20);g.setCornerRadii(i==0?new float[]{r,r,0,0,0,0,r,r}:new float[]{0,0,r,r,r,r,0,0});part.setBackground(g);}
   part.addView(glyph(icons[i],on?0xffe2ff9a:GREEN),new LinearLayout.LayoutParams(dp(20),dp(20)));TextView t=text(labels[i],13,on?Color.WHITE:INK,true);t.setPadding(dp(5),0,0,0);t.setGravity(Gravity.CENTER);part.addView(t,new LinearLayout.LayoutParams(-2,-2));if(values!=null)values[i]=t;part.setSelected(on);part.setContentDescription(labels[i]);part.setFocusable(true);part.setOnClickListener(v->choose.accept(index));bar.addView(part,new LinearLayout.LayoutParams(0,-1,1));}
  return bar;
 }
 TextView chip(String label,int fg,int bg){TextView t=text(label,10,fg,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(6),dp(4),dp(6),dp(4));t.setBackground(gradient(bg,bg,14,0));return t;}
 Dialog sheet(String title,String subtitle,LinearLayout body){
  Dialog d=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
  LinearLayout p=col();p.setPadding(dp(15),dp(9),dp(15),dp(14));surface(p,false,23,0);
  View grip=new View(a);grip.setBackground(gradient(0xffa7c9c2,0xffa7c9c2,6,0));LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(36),dp(4));gp.gravity=Gravity.CENTER_HORIZONTAL;p.addView(grip,gp);gap(p,10);
  line(p,title,19,INK,true);if(!subtitle.isEmpty())line(p,subtitle,11,MUTED,false);gap(p,10);
  ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);
  int width=Math.max(dp(220),a.getResources().getDisplayMetrics().widthPixels-dp(30));body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));int max=Math.round(a.getResources().getDisplayMetrics().heightPixels*.64f);
  p.addView(scroll,new LinearLayout.LayoutParams(-1,Math.max(dp(48),Math.min(body.getMeasuredHeight(),max))));gap(p,9);append(p,action("left","Cerrar",false,d::dismiss),46,0);d.setContentView(p);d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);}return d;
 }
 void choices(String title,String subtitle,String[] labels,int current,java.util.function.IntConsumer select){
  LinearLayout items=col();final Dialog[] d={null};
  for(int i=0;i<labels.length;i++){final int n=i;LinearLayout r=row();r.setPadding(dp(10),0,dp(8),0);r.setBackground(base.touch(i==current?0xffd9f9e9:Color.WHITE,i==current?0xffc1eedf:0xfff0faf7,12,LINE));r.addView(glyph(i==current?"check":"calendar",GREEN),new LinearLayout.LayoutParams(dp(23),dp(23)));TextView t=text(labels[i],13,INK,i==current);t.setPadding(dp(8),0,0,0);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));r.setOnClickListener(v->{if(d[0]!=null)d[0].dismiss();select.accept(n);});r.setFocusable(true);append(items,r,48,5);}
  d[0]=sheet(title,subtitle,items);
 }
 View art(String kind){return new Scene(kind);}
 /** Crisp contextual vector illustrations, independent of operational text. */
 final class Scene extends View{
  final String kind;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Scene(String k){super(a);kind=k;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
  void rect(Canvas c,float x,float y,float w,float h,int color){p.setColor(color);c.drawRect(x,y,x+w,y+h,p);}
  void oval(Canvas c,float x,float y,float w,float h,int color){p.setColor(color);c.drawOval(x,y,x+w,y+h,p);}
  @Override protected void onDraw(Canvas c){super.onDraw(c);float s=Math.min(getWidth()/160f,getHeight()/80f);c.save();c.translate((getWidth()-160*s)/2,(getHeight()-80*s)/2);c.scale(s,s);
   Path clip=new Path();clip.addRoundRect(new RectF(0,0,160,80),10,10,Path.Direction.CW);c.clipPath(clip);
   p.setShader(new LinearGradient(0,0,0,80,new int[]{0xff7bd6f4,0xffe9faff,0xfff9eccb},null,Shader.TileMode.CLAMP));c.drawRect(0,0,160,80,p);p.setShader(null);
   for(int i=0;i<4;i++){oval(c,12+i*36,13+i%2*7,35,9,0x99ffffff);oval(c,20+i*36,8+i%2*7,20,14,0x99ffffff);}
   if("airport".equals(kind)){
    rect(c,0,68,160,12,0xffd8e5d9);rect(c,4,48,120,21,0xffbadde6);rect(c,9,51,112,5,0xff308ba5);for(int i=0;i<12;i++)rect(c,12+i*9,57,6,11,0xff4d9eb9);
    p.setColor(0xff1c6c83);Path roof=new Path();roof.moveTo(0,49);roof.quadTo(60,28,126,49);roof.lineTo(126,53);roof.quadTo(65,40,0,53);roof.close();c.drawPath(roof,p);
    rect(c,135,29,9,42,0xffe5ebef);rect(c,130,23,20,8,0xff285e75);rect(c,132,24,16,5,0xff80d5ec);rect(c,139,12,2,11,0xff3c728a);
    p.setColor(0xff347b91);Path plane=new Path();plane.moveTo(32,20);plane.lineTo(51,24);plane.lineTo(68,14);plane.lineTo(72,15);plane.lineTo(62,25);plane.lineTo(83,25);plane.lineTo(88,28);plane.lineTo(59,31);plane.lineTo(46,38);plane.lineTo(43,37);plane.lineTo(49,30);plane.lineTo(34,25);plane.close();c.drawPath(plane,p);
   }else{
    for(int i=0;i<10;i++){int h=14+(i*13)%33;rect(c,40+i*12,62-h,8,h,i%2==0?0xff528eaa:0xffc1cfd7);for(int j=0;j<h-5;j+=7)rect(c,42+i*12,65-h+j,4,3,0xffe6f4ef);}
    rect(c,0,62,160,18,0xff47b4c7);p.setColor(0xfff8e6b6);Path shore=new Path();shore.moveTo(160,60);shore.cubicTo(96,60,70,76,0,80);shore.lineTo(160,80);shore.close();c.drawPath(shore,p);p.setColor(0xafffffff);p.setStrokeWidth(1.6f);c.drawLine(0,72,65,64,p);
   }c.restore();}
 }
 final class Wave extends Drawable{
  final boolean strong;final int radius;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Wave(boolean s,int r){strong=s;radius=r;}
  @Override public void draw(Canvas c){Rect b=getBounds();float x=b.left,y=b.top,w=b.width(),h=b.height();if(w<=0||h<=0)return;RectF f=new RectF(b);Path cp=new Path();cp.addRoundRect(f,dp(radius),dp(radius),Path.Direction.CW);c.save();c.clipPath(cp);p.setShader(new LinearGradient(x,y,x+w,y+h,strong?new int[]{0xff00b392,0xff00886d,0xff00664f}:new int[]{0xfffeffff,0xffeffbf7,0xffddf4f0},null,Shader.TileMode.CLAMP));c.drawRect(f,p);p.setShader(null);for(int i=0;i<3;i++){p.setColor(strong?new int[]{0x4571e8c3,0x2670ffd2,0x3c18d8af}[i]:new int[]{0x2072dcca,0x2057d8bc,0x1834b39c}[i]);Path q=new Path();q.moveTo(x+w*.32f,y+h);q.cubicTo(x+w*.58f,y+h*(.9f-i*.13f),x+w*.58f,y+h*.08f,x+w,y+h*(.08f+i*.18f));q.lineTo(x+w,y+h);q.close();c.drawPath(q,p);}c.restore();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(strong?0xff8ee9d4:LINE);f.inset(dp(1)*.5f,dp(1)*.5f);c.drawRoundRect(f,dp(radius),dp(radius),p);p.setStyle(Paint.Style.FILL);}
  @Override public void setAlpha(int n){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}@Override public void getOutline(Outline o){o.setRoundRect(getBounds(),dp(radius));}
 }
}
