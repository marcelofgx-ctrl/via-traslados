package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.*;

/** Native update cards, shared by founder controls and the verified download flow. */
final class PremiumUpdateDialog {
 static final int INK=0xff102b31, MUTED=0xff52646a, GREEN=0xff006b4f, AMBER=0xff8d4e06;
 final Activity a; final Dialog dialog; final LinearLayout card,body;
 PremiumUpdateDialog(Activity activity,String title,String subtitle,String icon){
  a=activity;dialog=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
  card=column();card.setTag("premium-update-dialog");card.setBackground(new Wave());card.setClipToOutline(true);
  card.setPadding(dp(17),dp(15),dp(17),dp(16));
  FrameLayout tile=new FrameLayout(a);tile.setBackground(gradient(0xff17d5a0,0xff00684b,17,0xff76e9c5));tile.setElevation(dp(4));
  View glyph=new AlertGlyph(a,icon,Color.WHITE);tile.addView(glyph,new FrameLayout.LayoutParams(dp(35),dp(35),Gravity.CENTER));
  LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(58),dp(58));ip.gravity=Gravity.CENTER_HORIZONTAL;card.addView(tile,ip);
  TextView heading=label(title,22,INK,true);heading.setGravity(Gravity.CENTER);heading.setPadding(0,dp(12),0,dp(5));card.addView(heading);
  if(!subtitle.isEmpty()){TextView sub=label(subtitle,14,MUTED,false);sub.setGravity(Gravity.CENTER);card.addView(sub);}
  body=column();body.setPadding(0,dp(12),0,0);
  ScrollView scroll=new ScrollView(a){@Override protected void onMeasure(int width,int height){int max=Math.max(dp(130),a.getResources().getDisplayMetrics().heightPixels-dp(265));super.onMeasure(width,View.MeasureSpec.makeMeasureSpec(Math.min(View.MeasureSpec.getMode(height)==View.MeasureSpec.UNSPECIFIED?max:View.MeasureSpec.getSize(height),max),View.MeasureSpec.AT_MOST));}};
  scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));card.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
  dialog.setContentView(card);dialog.setCanceledOnTouchOutside(false);
 }
 int dp(int v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
 LinearLayout column(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
 TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(null,bold?Typeface.BOLD:Typeface.NORMAL);t.setIncludeFontPadding(false);return t;}
 GradientDrawable gradient(int x,int y,int r,int stroke){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{x,y});g.setCornerRadius(dp(r));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
 void gap(LinearLayout p,int n){View v=new View(a);p.addView(v,new LinearLayout.LayoutParams(1,dp(n)));}
 TextView chip(String s,boolean warm){TextView t=label(s,12,warm?AMBER:GREEN,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(7),dp(10),dp(7));t.setBackground(gradient(warm?0xfffff3d3:0xffe2fcf0,warm?0xffffdea0:0xffb9f2d9,18,warm?0xffffcf75:0xffc6eadc));return t;}
 void centeredChip(String s,boolean warm){TextView t=chip(s,warm);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.gravity=Gravity.CENTER_HORIZONTAL;body.addView(t,p);}
 void buttons(String left,Runnable cancel,String right,Runnable confirm){
  gap(card,14);LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
  if(left!=null&&!left.isEmpty()){TextView b=button(left,false);b.setOnClickListener(v->{dialog.dismiss();if(cancel!=null)cancel.run();});row.addView(b,new LinearLayout.LayoutParams(0,dp(46),1));}
  TextView b=button(right,true);b.setOnClickListener(v->{dialog.dismiss();if(confirm!=null)confirm.run();});LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(46),1.1f);if(row.getChildCount()>0)p.leftMargin=dp(9);row.addView(b,p);card.addView(row);
 }
 TextView button(String s,boolean primary){TextView t=label(s,16,primary?Color.WHITE:GREEN,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(8),0,dp(8),0);t.setBackground(primary?gradient(0xff00c98f,0xff006747,24,0xff7fe6cb):gradient(0xfff2fcf9,0xffdff5ec,24,0xffcce8de));t.setElevation(dp(primary?3:1));t.setFocusable(true);return t;}
 void show(){if(a.isFinishing()||a.isDestroyed())return;Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams attrs=w.getAttributes();attrs.dimAmount=.34f;w.setAttributes(attrs);}dialog.show();if(w!=null)w.setLayout(Math.min(dp(420),a.getResources().getDisplayMetrics().widthPixels-dp(32)),-2);}
 void example(LinearLayout parent,String asset,String caption,int height){
  try(InputStream in=a.getAssets().open(asset)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[2048];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);byte[] raw=android.util.Base64.decode(bytes.toByteArray(),android.util.Base64.DEFAULT);Bitmap bmp=BitmapFactory.decodeByteArray(raw,0,raw.length);if(bmp==null)throw new IOException("image");ImageView image=new ImageView(a);image.setImageBitmap(bmp);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setContentDescription(caption);image.setBackground(gradient(0xffedf7f4,0xffe0f5ec,14,0xffcce6dc));image.setClipToOutline(true);parent.addView(image,new LinearLayout.LayoutParams(-1,dp(height)));}catch(Exception e){TextView t=label(caption,13,GREEN,true);t.setGravity(Gravity.CENTER);parent.addView(t);}
 }
 static final class Steps {
  final PremiumUpdateDialog p;final TextView[] marks=new TextView[4],states=new TextView[4],details=new TextView[4];final LinearLayout[] rows=new LinearLayout[4];final ProgressBar bar;final TextView status;
  final String[] titles={"Preparando descarga","Descargando APK","Verificando integridad","Abriendo instalador"};
  final String[] icons={"layers","down","shield","right"};
  Steps(Activity a){
   p=new PremiumUpdateDialog(a,"Actualización de Vía Traslados","Preparando la nueva versión de forma segura.","layers");p.dialog.setCancelable(false);
   for(int i=0;i<4;i++){LinearLayout line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);marks[i]=p.label("○",20,0xff839c96,true);marks[i].setGravity(Gravity.CENTER);line.addView(marks[i],new LinearLayout.LayoutParams(p.dp(25),-2));LinearLayout box=p.column();box.setPadding(p.dp(8),p.dp(8),p.dp(8),p.dp(8));rows[i]=box;
    LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);FrameLayout tile=new FrameLayout(a);tile.setBackground(p.gradient(0xffe6f9f0,0xffc8efdf,11,0));tile.addView(new AlertGlyph(a,icons[i],GREEN),new FrameLayout.LayoutParams(p.dp(22),p.dp(22),Gravity.CENTER));top.addView(tile,new LinearLayout.LayoutParams(p.dp(34),p.dp(34)));
    LinearLayout words=p.column();words.setPadding(p.dp(7),0,0,0);words.addView(p.label(titles[i],14,INK,true));details[i]=p.label("",11,MUTED,false);words.addView(details[i]);top.addView(words,new LinearLayout.LayoutParams(0,-2,1));states[i]=p.label("Pendiente",10,MUTED,true);states[i].setGravity(Gravity.CENTER);states[i].setPadding(p.dp(6),p.dp(5),p.dp(6),p.dp(5));top.addView(states[i],new LinearLayout.LayoutParams(-2,-2));box.addView(top);line.addView(box,new LinearLayout.LayoutParams(0,-2,1));p.body.addView(line);if(i<3)p.gap(p.body,6);
   }
   bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgressTintList(ColorStateList.valueOf(0xff009c68));bar.setIndeterminateTintList(ColorStateList.valueOf(0xff009c68));p.gap(p.body,10);p.body.addView(bar,new LinearLayout.LayoutParams(-1,p.dp(10)));status=p.label("",13,MUTED,false);status.setGravity(Gravity.CENTER);p.gap(p.body,8);p.body.addView(status);set(0,-1,"Solicitando autorización…");
  }
  void set(int step,int percent,String message){for(int i=0;i<4;i++){boolean done=i<step,active=i==step;marks[i].setText(done?"✓":active?"●":"○");marks[i].setTextColor(done?0xff009c68:active?0xffd78b12:0xffa0b1ad);states[i].setText(done?"✓ Completado":active?"En progreso":"Pendiente");states[i].setTextColor(done?GREEN:active?AMBER:MUTED);states[i].setBackground(p.gradient(done?0xffe0fbee:active?0xfffff3d4:0xffedf2f1,done?0xffbdf4d9:active?0xffffdea0:0xffe0e8e7,16,0));rows[i].setBackground(p.gradient(active?0xfffffcf3:0xfff8fdfa,active?0xfffff0d1:0xffeaf6f0,13,active?0xfff4d696:0xffd7e9e2));details[i].setText(done?(i==0?"Entorno listo":i==1?"Archivo recibido":i==2?"Firma e integridad correctas":"Instalador abierto"):(active?message:""));}bar.setIndeterminate(percent<0);if(percent>=0)bar.setProgress(Math.max(0,Math.min(100,percent)));status.setText(message+(percent>=0?" · "+percent+" %":""));}
 }
 private final class Wave extends Drawable{
  final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
  public void draw(Canvas c){Rect b=getBounds();float w=b.width(),h=b.height();if(w<=0||h<=0)return;RectF r=new RectF(b);c.save();Path clip=new Path();clip.addRoundRect(r,dp(25),dp(25),Path.Direction.CW);c.clipPath(clip);brush.setShader(new LinearGradient(r.left,r.top,r.right,r.bottom,new int[]{0xffc7faea,0xffffffff,0xffeffcf8},new float[]{0f,.35f,1f},Shader.TileMode.CLAMP));c.drawRect(r,brush);brush.setShader(null);for(int i=0;i<2;i++){brush.setColor(i==0?0x6630e8ae:0x3375eed2);Path wave=new Path();float y=r.top+dp(23+i*11);wave.moveTo(r.left,y);wave.cubicTo(r.left+w*.26f,y+dp(40),r.left+w*.43f,r.top-dp(24),r.left+w*.68f,y);wave.cubicTo(r.left+w*.82f,y+dp(12),r.right-w*.08f,r.top,r.right,r.top+dp(8));wave.lineTo(r.right,r.top);wave.lineTo(r.left,r.top);wave.close();c.drawPath(wave,brush);}c.restore();brush.setColor(0xfff8fffc);brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(dp(1));r.inset(dp(1)*.5f,dp(1)*.5f);c.drawRoundRect(r,dp(25),dp(25),brush);brush.setStyle(Paint.Style.FILL);}
  public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}public void getOutline(Outline o){o.setRoundRect(getBounds(),dp(25));}
 }
}
