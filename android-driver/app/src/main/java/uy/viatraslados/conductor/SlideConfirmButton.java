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
 private float progress=0,start=0; private boolean dragging=false,confirmed=false,pending=false;
 SlideConfirmButton(Context c,String title,Runnable commit){super(c);this.title=title;this.commit=commit;
  setBackground(null);setStateListAnimator(null);setElevation(0);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setSoundEffectsEnabled(false);setText("");setContentDescription(title+". Activá para revisar la confirmación.");setFocusable(true);
 }
 private float dp(float n){return n*getResources().getDisplayMetrics().density;}
 private float travel(){return Math.max(1,getWidth()-getHeight());}
 private void centered(Canvas c,String t,float x,float y,float available,float size,int color,boolean bold){
  label.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));label.setTextSize(dp(size)*Math.min(1.25f,getResources().getConfiguration().fontScale));label.setColor(color);label.setTextAlign(Paint.Align.CENTER);
  c.drawText(TextUtils.ellipsize(t,label,Math.max(dp(1),available),TextUtils.TruncateAt.END).toString(),x,y-(label.ascent()+label.descent())/2,label);
 }
 private void check(Canvas c,float x,float y,int color){
  p.setShader(null);p.setColor(color);p.setStrokeWidth(dp(3));p.setStrokeCap(Paint.Cap.ROUND);
  c.drawLine(x-dp(8),y,x-dp(2),y+dp(6),p);c.drawLine(x-dp(2),y+dp(6),x+dp(10),y-dp(7),p);
 }
 @Override protected void onDraw(Canvas c){
  float w=getWidth(),h=getHeight(),pad=dp(5),r=h/2;if(w<=h||h<=0)return;
  float cy=h/2,thumb=r-pad,cx=r+progress*travel();
  p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,w,h,new int[]{0xfff2faf7,0xffdeefe9},null,Shader.TileMode.CLAMP));
  c.drawRoundRect(1,1,w-1,h-1,r,r,p);p.setShader(null);
  p.setColor(0xffbedbd0);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));c.drawRoundRect(dp(.6f),dp(.6f),w-dp(.6f),h-dp(.6f),r,r,p);p.setStyle(Paint.Style.FILL);
  if(confirmed||pending||progress>.015f){
   p.setShader(new LinearGradient(0,0,w,h,new int[]{0xff159c70,0xff006c52},null,Shader.TileMode.CLAMP));
   c.drawRoundRect(dp(1),dp(1),confirmed||pending?w-dp(1):cx+thumb,h-dp(1),r,r,p);p.setShader(null);
  }
  if(confirmed){check(c,r,cy,Color.WHITE);centered(c,"Confirmado",w/2+dp(15),cy,w-h-dp(12),16,Color.WHITE,true);return;}
  if(pending){centered(c,"Verificando…",w/2,cy,w-dp(18),15,Color.WHITE,true);return;}
  float labelStart=h+dp(3), labelEnd=w-dp(10);
  if(progress<.18f){
   centered(c,title,(labelStart+labelEnd)/2,cy,labelEnd-labelStart,14,0xff10564e,true);
  }
  p.setColor(0xff006960);
  c.drawCircle(cx,cy,thumb,p);
  p.setColor(Color.WHITE);
  p.setStrokeWidth(dp(2));
  p.setStrokeCap(Paint.Cap.ROUND);
  c.drawLine(cx-dp(7),cy,cx+dp(7),cy,p);
  c.drawLine(cx+dp(1),cy-dp(6),cx+dp(7),cy,p);
  c.drawLine(cx+dp(1),cy+dp(6),cx+dp(7),cy,p);
 }
 void showConfirmed(){confirmed=true;pending=false;progress=1;invalidate();}
 @Override public boolean onTouchEvent(MotionEvent e){
  if(!isEnabled()||pending||confirmed)return false;
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN: if(e.getX()>getHeight())return false;dragging=true;start=e.getX();progress=0;getParent().requestDisallowInterceptTouchEvent(true);return true;
   case MotionEvent.ACTION_MOVE:if(!dragging)return false;progress=Math.max(0,Math.min(1,(e.getX()-start)/travel()));invalidate();return true;
   case MotionEvent.ACTION_UP:if(!dragging)return false;float completed=Math.max(0,Math.min(1,(e.getX()-start)/travel()));boolean success=completed>=.88f&&e.getY()>=-dp(8)&&e.getY()<=getHeight()+dp(8);reset();if(success&&isEnabled()){pending=true;invalidate();commit.run();}return true;
   case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:reset();return true;
   default:return dragging;
  }
 }
 private void reset(){dragging=false;progress=0;invalidate();if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);}
 @Override public void setEnabled(boolean b){super.setEnabled(b);if(b){pending=false;confirmed=false;reset();}else{pending=true;}invalidate();}
 @Override public boolean performClick(){super.performClick();if(isEnabled())new AlertDialog.Builder(getContext()).setTitle(title).setMessage("¿Confirmás este cambio del traslado?").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->{if(isEnabled()){pending=true;invalidate();commit.run();}}).show();return true;}
}
