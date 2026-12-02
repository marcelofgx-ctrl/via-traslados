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
  setBackground(null);setStateListAnimator(null);setElevation(0);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setSoundEffectsEnabled(false);setText("");setContentDescription(title+". Deslizá para confirmar; con accesibilidad, activá para revisar la confirmación.");setFocusable(true);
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
  p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,w,h,new int[]{0xfff8fffc,0xffd8f0e5},null,Shader.TileMode.CLAMP));
  c.drawRoundRect(1,1,w-1,h-1,r,r,p);p.setShader(null);
  p.setColor(0xff8fcab2);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));c.drawRoundRect(dp(.6f),dp(.6f),w-dp(.6f),h-dp(.6f),r,r,p);p.setStyle(Paint.Style.FILL);
  if(confirmed||pending||progress>.015f){
   p.setShader(new LinearGradient(0,0,w,h,new int[]{0xff159c70,0xff006c52},null,Shader.TileMode.CLAMP));
   c.drawRoundRect(dp(1),dp(1),confirmed||pending?w-dp(1):cx+thumb,h-dp(1),r,r,p);p.setShader(null);
  }
  if(confirmed){check(c,r,cy,Color.WHITE);centered(c,"Confirmado",w/2+dp(15),cy,w-h-dp(12),16,Color.WHITE,true);return;}
  if(pending){centered(c,"Verificando…",w/2,cy,w-dp(18),15,Color.WHITE,true);return;}
  float free=w-h-dp(28),tx=(w+h)/2-dp(8);
  if(progress<.18f){
   String action=title.startsWith("Deslizá para ")?title.substring(13):title;
   centered(c,"Deslizá para",tx,cy-dp(9),free,11,0xff47786a,false);
   centered(c,action,tx,cy+dp(9),free,16,0xff07594d,true);
   p.setColor(0xff79ac9a);p.setStrokeWidth(dp(1.8f));p.setStrokeCap(Paint.Cap.ROUND);
   float x=w-dp(17);c.drawLine(x-dp(3),cy-dp(4),x+dp(1),cy,p);c.drawLine(x+dp(1),cy,x-dp(3),cy+dp(4),p);
  }
  p.setColor(Color.WHITE);p.setShadowLayer(dp(3),0,dp(2),0x55004734);c.drawCircle(cx,cy,thumb,p);p.clearShadowLayer();
  p.setShader(new LinearGradient(cx,cy-thumb,cx,cy+thumb,new int[]{0xffffffff,0xfff1fbf6},null,Shader.TileMode.CLAMP));c.drawCircle(cx,cy,thumb-dp(1),p);p.setShader(null);
  p.setColor(0xff80baa6);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));c.drawCircle(cx,cy,thumb-dp(.5f),p);p.setStyle(Paint.Style.FILL);
  p.setColor(0xff007c59);p.setStrokeWidth(dp(3));p.setStrokeCap(Paint.Cap.ROUND);
  for(int i=0;i<2;i++){float x=cx-dp(8)+i*dp(9);c.drawLine(x,cy-dp(6),x+dp(6),cy,p);c.drawLine(x+dp(6),cy,x,cy+dp(6),p);}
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
