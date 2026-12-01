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
  setBackground(null);setText("");setContentDescription(title+". Deslizá para confirmar; con accesibilidad, activá para revisar la confirmación.");setFocusable(true);
 }
 private float dp(float n){return n*getResources().getDisplayMetrics().density;}
 private float travel(){return Math.max(1,getWidth()-getHeight());}
 @Override protected void onDraw(Canvas c){
  float w=getWidth(),h=getHeight(),pad=dp(4),r=dp(17);if(w<=h||h<=0)return;
  p.setShader(new LinearGradient(0,0,w,h,new int[]{0xff005b49,0xff008d69},null,Shader.TileMode.CLAMP));c.drawRoundRect(0,0,w,h,r,r,p);p.setShader(null);
  if(!isEnabled()){p.setColor(0x880f2823);c.drawRoundRect(0,0,w,h,r,r,p);}
  p.setColor(0x44ffffff);c.drawRoundRect(pad,pad,h+progress*travel()-pad,h-pad,r-dp(3),r-dp(3),p);
  label.setColor(Color.WHITE);label.setTextSize(dp(16)*Math.min(1.2f,getResources().getConfiguration().fontScale));label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setTextAlign(Paint.Align.CENTER);
  String t=isEnabled()?title:"Verificando…";float free=Math.max(dp(1),w-h-dp(24));CharSequence fit=TextUtils.ellipsize(t,label,free,TextUtils.TruncateAt.END);
  if(progress<.32f)c.drawText(fit.toString(),(w+h)/2,h/2-(label.ascent()+label.descent())/2,label);
  float x=pad+progress*travel(),size=h-2*pad;p.setColor(0xfff4fff9);c.drawRoundRect(x,pad,x+size,h-pad,dp(14),dp(14),p);
  p.setColor(0xff006d55);p.setStrokeWidth(dp(2.5f));p.setStrokeCap(Paint.Cap.ROUND);float cx=x+size/2,cy=h/2;c.drawLine(cx-dp(6),cy,cx+dp(6),cy,p);c.drawLine(cx+dp(1),cy-dp(5),cx+dp(6),cy,p);c.drawLine(cx+dp(6),cy,cx+dp(1),cy+dp(5),p);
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
