package uy.viatraslados.conductor;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

/** Isolated management-dashboard appearance and interaction feedback.
 *  Does not change actions, permission gates, alert sounds or network requests. */
final class ManagementExperience {
    static final int WHITE=0xfff7fcff, INK=0xff173b43;
    static final int[] TEAL={0xff109d9e,0xff007b82,0xff004b57};
    static final int[] BLUE={0xff158b91,0xff00686d,0xff06424d};
    static final int[] INDIGO={0xff367fc8,0xff2156a6,0xff183777};
    static final int[] VIOLET={0xff7769cd,0xff4d3ca8,0xff302573};
    static final int[] DISPATCH={0xff0d9abb,0xff06738f,0xff06435e};
    static final int[] METRIC={0xff009eb7,0xff007d90,0xff005969};
    static final int[] AMBER={0xfffff4d4,0xfff5e4c3,0xffe5d0a7};
    static final int[] ALERT={0xffee7c91,0xffc04c78,0xff743065};
    static final int[] SLATE={0xff77a3b2,0xff3a6574,0xff24434e};
    static final int[] GREEN={0xffb8ffdd,0xff95efc4,0xff6dd5ad};
    static final int[] IVORY={0xfffff0c8,0xfffbf0d7,0xffead3a6};
    static final int[] ICE={0xffeffcff,0xffd8eef7,0xffabd8e9};
    static final int[] AVAILABLE={0xff005762,0xff003b49,0xff052d3b};
    static final int[] DANGER={0xffffab4e,0xffe76838,0xffd32d49};
    static final int[] DOCK={0xff083c49,0xff003744,0xff005565};
    static final int GOLD=0xffe2ba66;
    private ManagementExperience(){}
    static int[] palette(String kind){
        switch(kind){
            case "shield":return BLUE;
            case "layers":return INDIGO;
            case "hotel":return AMBER;
            case "bell":return ALERT;
            case "calculator":return DISPATCH;
            case "calendar":return VIOLET;
            case "settings":return SLATE;
            default:return TEAL;
        }
    }
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static boolean animations(Context c){return Settings.Global.getFloat(c.getContentResolver(),Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0;}
    static final class Surface extends Drawable {
        final Context context;final int[] colors;final float radius;final String art;
        float pressed,busy=-1,success;
        int pressGeneration,successGeneration;
        private int drawableAlpha=255;
        private ColorFilter colorFilter;
        Surface(Context c,int[] colors,int radius,String art){context=c;this.colors=colors;this.radius=dp(c,radius);this.art=art;}
        @Override public void draw(Canvas c){
            RectF b=new RectF(getBounds());if(b.isEmpty())return;
            // A Paint carries its previous color alpha even after setShader(). Never
            // reuse the translucent wave/stroke paint for the next base gradient.
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            int outer=c.save();if(drawableAlpha!=255||colorFilter!=null){Paint composite=new Paint();composite.setAlpha(drawableAlpha);composite.setColorFilter(colorFilter);c.saveLayer(b,composite);}
            float w=b.width(),h=b.height(),x=b.left,y=b.top;
            Path clip=new Path();clip.addRoundRect(b,radius,radius,Path.Direction.CW);c.save();c.clipPath(clip);
            ManagementReferenceArt.backdrop(context,c,b,colors,art);
            if(pressed>0){p.setColor(Color.argb((int)(85*pressed),100,255,222));c.drawRect(b,p);}
            if(success>0){p.setColor(Color.argb((int)(65*success),85,255,137));c.drawRect(b,p);}
            c.restore();
            RectF edge=new RectF(b);edge.inset(dp(context,1)*.5f,dp(context,1)*.5f);
            ManagementReferenceArt.edge(c,edge,radius,art,"active-nav".equals(art)||"refresh".equals(art)||pressed>0);
            p.setStyle(Paint.Style.STROKE);
            if(pressed>0){p.setColor(Color.argb((int)(255*pressed),127,255,220));p.setStrokeWidth(dp(context,2));c.drawRoundRect(edge,radius,radius,p);}
            if(busy>=0){p.setColor(GOLD);p.setStrokeWidth(dp(context,2));c.drawRoundRect(edge,radius,radius,p);
                p.setStrokeCap(Paint.Cap.ROUND);p.setColor(0xffffebad);float d=Math.min(h*.30f,dp(context,12));RectF ring=new RectF(b.right-d-dp(context,5),b.top+dp(context,4),b.right-dp(context,5),b.top+dp(context,4)+d);c.drawArc(ring,360*busy,250,false,p);p.setStrokeCap(Paint.Cap.BUTT);}
            p.setStyle(Paint.Style.FILL);c.restoreToCount(outer);
        }
        @Override public void setAlpha(int a){if(drawableAlpha!=a){drawableAlpha=a;invalidateSelf();}}
        @Override public int getAlpha(){return drawableAlpha;}
        @Override public void setColorFilter(ColorFilter f){colorFilter=f;invalidateSelf();}
        @Override public ColorFilter getColorFilter(){return colorFilter;}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public void getOutline(Outline o){o.setRoundRect(getBounds(),radius);}
    }
    static Surface surface(View v,int[] colors,int radius,String art){
        Surface s=new Surface(v.getContext(),colors,radius,art);v.setBackground(s);return s;
    }
    static void sound(Context c){
        try{
            AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
            if(audio==null||audio.getRingerMode()!=AudioManager.RINGER_MODE_NORMAL||Settings.System.getInt(c.getContentResolver(),Settings.System.SOUND_EFFECTS_ENABLED,1)==0)return;
            android.app.NotificationManager nm=(android.app.NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
            if(nm!=null&&nm.getCurrentInterruptionFilter()!=android.app.NotificationManager.INTERRUPTION_FILTER_ALL)return;
            // Original, quiet 110 ms mallet-like two-harmonic cue, not a trip alert.
            // System sonification stream honors device sound settings and silent mode.
            int rate=24000,count=2640;short[] samples=new short[count];
            for(int i=0;i<count;i++){double t=i/(double)rate,fade=Math.min(1,i/120.0)*Math.pow(1-i/(double)count,2.5);
                samples[i]=(short)(3000*fade*(Math.sin(2*Math.PI*392*t)+.34*Math.sin(2*Math.PI*588*t)+.12*Math.sin(2*Math.PI*784*t)));}
            AudioTrack track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(count*2).build();
            try{if(track.getState()!=AudioTrack.STATE_INITIALIZED||track.write(samples,0,count)!=count){track.release();return;}track.setVolume(.55f);track.play();}
            catch(RuntimeException e){track.release();return;}
            new Handler(Looper.getMainLooper()).postDelayed(track::release,200);
        }catch(RuntimeException ignored){}
    }
    static void interactive(View view){
        // Touch feedback only; do not intercept accessibility, clicks or native Switch events.
        view.setSoundEffectsEnabled(false);
        view.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){press(v,true);}
            else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){press(v,false);}
            return false;
        });
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){resetTransient(v);}
            public void onViewDetachedFromWindow(View v){resetTransient(v);}
        });
    }
    static void resetTransient(View v){
        if(v.getBackground() instanceof Surface){Surface s=(Surface)v.getBackground();s.pressGeneration++;s.successGeneration++;s.pressed=0;s.success=0;s.invalidateSelf();}
        v.animate().cancel();v.setPressed(false);v.setScaleX(1);v.setScaleY(1);v.invalidate();
    }
    static void restoreTree(View v){
        if(v.getBackground() instanceof Surface)resetTransient(v);
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)restoreTree(g.getChildAt(i));}
    }
    static void press(View v,boolean down){
        Drawable d=v.getBackground();
        if(d instanceof Surface){Surface s=(Surface)d;int generation=++s.pressGeneration;if(down){s.pressed=1;s.invalidateSelf();}else if(animations(v.getContext())){v.postDelayed(()->{if(s.pressGeneration==generation){s.pressed=0;s.invalidateSelf();}},100);}else{s.pressed=0;s.invalidateSelf();}}
        if(animations(v.getContext()))v.animate().scaleX(down?.975f:1f).scaleY(down?.975f:1f).setDuration(down?85:160).setInterpolator(new DecelerateInterpolator()).start();
    }
    static void click(View v,Runnable action){interactive(v);v.setOnClickListener(w->{sound(w.getContext());try{action.run();}finally{press(w,false);}});}
    static final class Wait {
        final View view;final Surface s;ValueAnimator animator;
        Wait(View view){this.view=view;this.s=view.getBackground() instanceof Surface?(Surface)view.getBackground():null;}
        void start(){
            if(s==null)return;stop(false);s.busy=0;s.invalidateSelf();
            if(!animations(view.getContext()))return;
            animator=ValueAnimator.ofFloat(0,1);animator.setDuration(1050);animator.setRepeatCount(ValueAnimator.INFINITE);animator.setInterpolator(new android.view.animation.LinearInterpolator());
            animator.addUpdateListener(a->{if(!view.isAttachedToWindow()){stop(false);return;}s.busy=(float)a.getAnimatedValue();s.invalidateSelf();});animator.start();
        }
        void stop(boolean ok){if(animator!=null){animator.cancel();animator=null;}if(s==null)return;int generation=++s.successGeneration;s.busy=-1;s.success=ok?1:0;s.invalidateSelf();if(ok)view.postDelayed(()->{if(s.successGeneration==generation){s.success=0;s.invalidateSelf();}},220);}
    }
    static void breathe(View v){
        if(!animations(v.getContext()))return;
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            ValueAnimator animator;
            public void onViewAttachedToWindow(View w){animator=ValueAnimator.ofFloat(.82f,1f);animator.setDuration(1600);animator.setRepeatMode(ValueAnimator.REVERSE);animator.setRepeatCount(ValueAnimator.INFINITE);animator.addUpdateListener(a->w.setAlpha((float)a.getAnimatedValue()));animator.start();}
            public void onViewDetachedFromWindow(View w){if(animator!=null)animator.cancel();w.setAlpha(1);}
        });
    }
}
