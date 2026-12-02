package uy.viatraslados.conductor;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;

/** Visual feedback only: does not drive progress, requests or retry state. */
final class CommercialSendingEffect implements View.OnAttachStateChangeListener {
    private final Button button;
    private final float radius;
    private Drawable original;
    private Shine surface;
    private ValueAnimator animator;
    private int left, top, right, bottom;
    CommercialSendingEffect(Button button,float radius) {
        this.button=button; this.radius=radius;
    }
    void start() {
        if(surface!=null)return;
        original=button.getBackground();
        left=button.getPaddingLeft();top=button.getPaddingTop();
        right=button.getPaddingRight();bottom=button.getPaddingBottom();
        surface=new Shine(radius);
        button.setBackground(surface);
        button.setPadding(left,top,right,bottom);
        button.addOnAttachStateChangeListener(this);
        if(button.isAttachedToWindow() && (android.os.Build.VERSION.SDK_INT<26 || ValueAnimator.areAnimatorsEnabled())) {
            animator=ValueAnimator.ofFloat(0f,1f);
            animator.setDuration(1650L);
            animator.setInterpolator(new LinearInterpolator());
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.addUpdateListener(a->{if(surface!=null)surface.phase((Float)a.getAnimatedValue());});
            animator.start();
        }
    }
    void stop() {
        if(animator!=null){animator.removeAllUpdateListeners();animator.cancel();animator=null;}
        button.removeOnAttachStateChangeListener(this);
        if(surface!=null){
            button.setBackground(original);
            button.setPadding(left,top,right,bottom);
            surface=null;original=null;
        }
    }
    @Override public void onViewAttachedToWindow(View v){}
    @Override public void onViewDetachedFromWindow(View v){stop();}

    private static final class Shine extends Drawable {
        private final float radius;
        private final Paint base=new Paint(Paint.ANTI_ALIAS_FLAG),light=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect=new RectF();
        private final Matrix matrix=new Matrix();
        private LinearGradient sweep;
        private float phase=0f,span=1f;
        Shine(float radius){this.radius=radius;}
        @Override protected void onBoundsChange(Rect b){
            super.onBoundsChange(b);rect.set(b);
            if(b.width()<=0||b.height()<=0)return;
            base.setShader(new LinearGradient(rect.left,rect.top,rect.right,rect.bottom,
                new int[]{0xff004a43,0xff006e5c,0xff087a63,0xff00534b},new float[]{0f,.4f,.72f,1f},Shader.TileMode.CLAMP));
            span=Math.max(b.width()*.42f,1f);
            sweep=new LinearGradient(-span*.5f,0,span*.5f,b.height()*.7f,
                new int[]{0x00ffffff,0x0cffffff,0x28b7f5da,0x10ffffff,0x00ffffff},
                new float[]{0f,.23f,.5f,.77f,1f},Shader.TileMode.CLAMP);
            light.setShader(sweep);
        }
        void phase(float value){phase=value;invalidateSelf();}
        @Override public void draw(Canvas canvas){
            if(rect.isEmpty())return;
            canvas.drawRoundRect(rect,radius,radius,base);
            if(sweep!=null){
                matrix.setTranslate(rect.left-span+(rect.width()+2*span)*phase,rect.top);
                sweep.setLocalMatrix(matrix);
                canvas.drawRoundRect(rect,radius,radius,light);
            }
        }
        @Override public void setAlpha(int alpha){base.setAlpha(alpha);light.setAlpha(alpha);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){base.setColorFilter(filter);light.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
