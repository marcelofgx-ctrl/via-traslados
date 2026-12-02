package uy.viatraslados.conductor;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.widget.Button;

/** Deliberate slide from thumb to end, never a tap-to-advance. */
final class SlideConfirmButton extends Button {
 private final String title; private final Runnable commit;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); private final TextPaint label=new TextPaint(Paint.ANTI_ALIAS_FLAG);
 private float progress=0,start=0; private boolean dragging=false;
 SlideConfirmButton(Context c,String title,Runnable commit){super(c);this.title=title;this.commit=commit;
  setBackground(null);setStateListAnimator(null);setElevation(0);setText("");setContentDescription(title+". Deslizá para confirmar; con accesibilidad, activá para revisar la confirmación.");setFocusable(true);
 }
 private float dp(float n){return n*getResources().getDisplayMetrics().density;}
 private float travel(){return Math.max(1,getWidth()-getHeight());}
 @Override protected void onDraw(Canvas c){
  float w=getWidth(),h=getHeight(),pad=dp(4),r=h/2;if(w<=h||h<=0)return;
  p.setStyle(Paint.Style.FILL);
  p.setShader(new LinearGradient(0,0,w,h,new int[]{0xff087b60,0xff00534d},null,Shader.TileMode.CLAMP));
  c.drawRoundRect(0,0,w,h,r,r,p);p.setShader(null);
  p.setColor(0x4488dfbc);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));
  c.drawRoundRect(dp(.5f),dp(.5f),w-dp(.5f),h-dp(.5f),r,r,p);p.setStyle(Paint.Style.FILL);
  if(!isEnabled()){p.setColor(0x880f2823);c.drawRoundRect(0,0,w,h,r,r,p);}
  float cx=h/2+progress*travel(),cy=h/2,thumb=r-pad;
  p.setColor(0x427cdbb8);c.drawRoundRect(h/2,cy-dp(2),Math.max(h/2+dp(24),cx),cy+dp(2),dp(2),dp(2),p);
  if(progress>.01f){p.setColor(0x2277d7af);c.drawRoundRect(pad,pad,cx+thumb,h-pad,thumb,thumb,p);}
  label.setColor(Color.WHITE);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setTextAlign(Paint.Align.CENTER);
  float fontScale=getResources().getConfiguration().fontScale;
  label.setTextSize(dp(15)*Math.min(1.3f,fontScale));
  String t=isEnabled()?title:"Verificando…";float free=Math.max(dp(1),w-h-dp(20));
  if(progress<.24f){
   if(label.measureText(t)>free&&t.startsWith("Deslizá para ")){
    String first="Deslizá para",second=t.substring(first.length()).trim();
    float lineHeight=label.descent()-label.ascent();
    if(lineHeight*2<=h-dp(6)&&label.measureText(second)<=free){
     c.drawText(first,(w+h)/2,cy-lineHeight/2-(label.ascent()+label.descent())/2,label);
     c.drawText(second,(w+h)/2,cy+lineHeight/2-(label.ascent()+label.descent())/2,label);
    }else c.drawText(TextUtils.ellipsize(t,label,free,TextUtils.TruncateAt.END).toString(),(w+h)/2,cy-(label.ascent()+label.descent())/2,label);
   }else c.drawText(TextUtils.ellipsize(t,label,free,TextUtils.TruncateAt.END).toString(),(w+h)/2,cy-(label.ascent()+label.descent())/2,label);
  }
  p.setColor(0x28001f19);c.drawCircle(cx,cy+dp(1),thumb,p);
  p.setShader(new LinearGradient(cx,cy-thumb,cx,cy+thumb,new int[]{0xffffffff,0xffe1f5eb},null,Shader.TileMode.CLAMP));
  c.drawCircle(cx,cy,thumb-dp(1),p);p.setShader(null);
  p.setColor(0xff006d55);p.setStrokeWidth(dp(2.5f));p.setStrokeCap(Paint.Cap.ROUND);
  for(int i=0;i<2;i++){float x=cx-dp(6)+i*dp(7);c.drawLine(x,cy-dp(5),x+dp(5),cy,p);c.drawLine(x+dp(5),cy,x,cy+dp(5),p);}
 }
 @Override public boolean onTouchEvent(MotionEvent e){
  if(!isEnabled())return false;
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN: if(e.getX()>getHeight())return false;dragging=true;start=e.getX();progress=0;getParent().requestDisallowInterceptTouchEvent(true);return true;
   case MotionEvent.ACTION_MOVE:if(!dragging)return false;progress=Math.max(0,Math.min(1,(e.getX()-start)/travel()));invalidate();return true;
   case MotionEvent.ACTION_UP:if(!dragging)return false;float completed=Math.max(0,Math.min(1,(e.getX()-start)/travel()));boolean success=completed>=.88f&&e.getY()>=-dp(8)&&e.getY()<=getHeight()+dp(8);reset();if(success&&isEnabled()){performHapticFeedback(HapticFeedbackConstants.CONFIRM);commit.run();}return true;
   case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:reset();return true;
   default:return dragging;
  }
 }
 private void reset(){dragging=false;progress=0;invalidate();if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);}
 @Override public void setEnabled(boolean b){super.setEnabled(b);if(b)reset();invalidate();}
 @Override public boolean performClick(){super.performClick();if(isEnabled())new AlertDialog.Builder(getContext()).setTitle(title).setMessage("¿Confirmás este cambio del traslado?").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->{if(isEnabled())commit.run();}).show();return true;}
}
