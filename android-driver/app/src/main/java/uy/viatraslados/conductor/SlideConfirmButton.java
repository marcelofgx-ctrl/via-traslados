package uy.viatraslados.conductor;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;

/** Rectangular, stage-colored deliberate slide. Backend alone confirms completion. */
final class SlideConfirmButton extends Button {
 private final String title, subtitle; private final Runnable commit;
 private final int accent,deep,light,dark,tint;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); private final TextPaint label=new TextPaint(Paint.ANTI_ALIAS_FLAG);
 private float progress=0,start=0; private boolean dragging=false,confirmed=false,pending=false;
 private int pulse=0; private ValueAnimator returnAnimation;
 SlideConfirmButton(Context c,String original,Runnable commit){super(c);this.commit=commit;
  String v=original.toLowerCase(java.util.Locale.ROOT);
  if(v.contains("finalizar")){title="Finalizar viaje";subtitle="Deslizá para confirmar";accent=0xffa34b49;deep=0xff803434;light=0xfff8e8e5;dark=0xff392425;tint=0xfff5c5be;}
  else if(v.contains("llegada")||v.contains("llegué")){title="Llegué a recoger";subtitle="Deslizá para confirmar";accent=0xffac781e;deep=0xff805410;light=0xfffcf2dc;dark=0xff392e1b;tint=0xfff2d79c;}
  else if(v.contains("iniciar viaje")){title="Iniciar viaje";subtitle="Deslizá para comenzar";accent=0xff13836b;deep=0xff075b49;light=0xffe2f3e9;dark=0xff15372c;tint=0xffb0e8d0;}
  else{title="Iniciar recogida";subtitle="Deslizá para comenzar";accent=0xff236b9c;deep=0xff164a75;light=0xffe4eff8;dark=0xff172d40;tint=0xffb8dff8;}
  setBackground(null);setStateListAnimator(null);setElevation(0);setSoundEffectsEnabled(false);setText("");setContentDescription(original+". Activá para revisar la confirmación.");setFocusable(true);
 }
 private float dp(float n){return n*getResources().getDisplayMetrics().density;}
 private float travel(){return Math.max(1,getWidth()-getHeight());}
 private void centered(Canvas c,String t,float x,float y,float available,float size,int color,boolean bold){
  label.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));label.setTextSize(dp(size)*Math.min(1.3f,getResources().getConfiguration().fontScale));label.setColor(color);label.setTextAlign(Paint.Align.CENTER);
  c.drawText(TextUtils.ellipsize(t,label,Math.max(dp(1),available),TextUtils.TruncateAt.END).toString(),x,y-(label.ascent()+label.descent())/2,label);
 }
 private void chevrons(Canvas c,float x,float y,int color,float size){
  p.setShader(null);p.setColor(color);p.setStrokeWidth(dp(2));p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
  for(int i=-1;i<=1;i+=2){float a=x+i*size*.55f;Path path=new Path();path.moveTo(a-size*.4f,y-size*.65f);path.lineTo(a+size*.25f,y);path.lineTo(a-size*.4f,y+size*.65f);c.drawPath(path,p);}p.setStyle(Paint.Style.FILL);
 }
 private void check(Canvas c,float x,float y,int color){
  p.setShader(null);p.setColor(color);p.setStrokeWidth(dp(3));p.setStrokeCap(Paint.Cap.ROUND);
  c.drawLine(x-dp(8),y,x-dp(2),y+dp(6),p);c.drawLine(x-dp(2),y+dp(6),x+dp(10),y-dp(7),p);
 }
 @Override protected void onDraw(Canvas c){
  float w=getWidth(),h=getHeight(),pad=dp(5),r=dp(9);if(w<=h||h<=0)return;
  float cy=h/2,cx=h/2+progress*travel(),half=h/2-pad;
  boolean night=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
  p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,w,h,new int[]{night?dark:Color.WHITE,night?dark:light},null,Shader.TileMode.CLAMP));
  c.drawRoundRect(1,1,w-1,h-1,r,r,p);p.setShader(null);
  p.setColor((accent&0x00ffffff)|(night?0xb3000000:0x66000000));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));c.drawRoundRect(dp(.6f),dp(.6f),w-dp(.6f),h-dp(.6f),r,r,p);p.setStyle(Paint.Style.FILL);
  if(confirmed||pending||progress>.015f){
   p.setShader(new LinearGradient(0,0,w,h,new int[]{accent,deep},null,Shader.TileMode.CLAMP));
   c.drawRoundRect(dp(1),dp(1),confirmed||pending?w-dp(1):cx+half,h-dp(1),r,r,p);p.setShader(null);
  }
  if(confirmed){check(c,h/2,cy,Color.WHITE);centered(c,"Confirmado",w/2+dp(15),cy,w-h-dp(12),16,Color.WHITE,true);return;}
  if(pending){centered(c,"Verificando…",w/2,cy,w-dp(18),15,Color.WHITE,true);return;}
  float labelStart=h+dp(3),labelEnd=w-dp(32);
  if(progress<.18f){
   centered(c,title,(labelStart+labelEnd)/2,cy-dp(9),labelEnd-labelStart,15,night?tint:deep,true);
   centered(c,subtitle,(labelStart+labelEnd)/2,cy+dp(10),labelEnd-labelStart,11,night?tint:deep,false);
  }
  chevrons(c,w-dp(16),cy,(accent&0x00ffffff)|0x77000000,dp(6));
  p.setShader(new LinearGradient(cx-half,pad,cx+half,h-pad,new int[]{accent,deep},null,Shader.TileMode.CLAMP));
  c.drawRoundRect(cx-half,pad,cx+half,h-pad,dp(6),dp(6),p);p.setShader(null);
  chevrons(c,cx,cy,Color.WHITE,dp(10));
 }
 private void haptic(int kind){try{performHapticFeedback(kind);}catch(RuntimeException ignored){}}
 void showConfirmed(){confirmed=true;pending=false;progress=1;invalidate();}
 @Override public boolean onTouchEvent(MotionEvent e){
  if(!isEnabled()||pending||confirmed)return false;
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN: if(e.getX()>getHeight())return false;stopReturn();dragging=true;start=e.getX();progress=0;pulse=0;haptic(HapticFeedbackConstants.VIRTUAL_KEY);if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);return true;
   case MotionEvent.ACTION_MOVE:if(!dragging)return false;progress=Math.max(0,Math.min(1,(e.getX()-start)/travel()));int bucket=Math.min(3,(int)(progress*4));if(bucket>pulse){pulse=bucket;haptic(android.os.Build.VERSION.SDK_INT>=27?HapticFeedbackConstants.CLOCK_TICK:HapticFeedbackConstants.VIRTUAL_KEY);}invalidate();return true;
   case MotionEvent.ACTION_UP:if(!dragging)return false;float completed=Math.max(0,Math.min(1,(e.getX()-start)/travel()));boolean success=completed>=.88f&&e.getY()>=-dp(8)&&e.getY()<=getHeight()+dp(8);if(success&&isEnabled()){reset();pending=true;progress=1;haptic(HapticFeedbackConstants.LONG_PRESS);invalidate();commit.run();}else animateReturn();return true;
   case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:animateReturn();return true;
   default:return dragging;
  }
 }
 private void stopReturn(){if(returnAnimation!=null){returnAnimation.cancel();returnAnimation=null;}}
 private void releaseGesture(){dragging=false;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);}
 private void reset(){stopReturn();releaseGesture();progress=0;invalidate();}
 private void animateReturn(){stopReturn();releaseGesture();returnAnimation=ValueAnimator.ofFloat(progress,0);returnAnimation.setDuration(180);returnAnimation.setInterpolator(new DecelerateInterpolator());returnAnimation.addUpdateListener(a->{progress=(float)a.getAnimatedValue();invalidate();});returnAnimation.start();}
 @Override protected void onDetachedFromWindow(){stopReturn();super.onDetachedFromWindow();}
 @Override public void setEnabled(boolean b){super.setEnabled(b);if(b){pending=false;confirmed=false;reset();}else{pending=true;}invalidate();}
 @Override public boolean performClick(){super.performClick();if(isEnabled()&&!pending&&!confirmed)new AlertDialog.Builder(getContext()).setTitle(title).setMessage("¿Confirmás este cambio del traslado?").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->{if(isEnabled()&&!pending&&!confirmed){pending=true;invalidate();commit.run();}}).show();return true;}
}
