package uy.viatraslados.conductor;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.content.res.Configuration;

/** Shared presentation only. No API, permissions or policy logic. */
final class DashboardSkin {
 final Activity a; final boolean dark; final int ink,muted,accent,surface,edge,soft,top,bottom;
 DashboardSkin(Activity a){this.a=a;dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
  ink=dark?0xffedf7f6:0xff101d2a;muted=dark?0xffb4c6ca:0xff52636b;accent=dark?0xff91ded1:0xff087f77;
  surface=dark?0xff182e35:0xfffbfefd;edge=dark?0xff2b4248:0xffdceae7;soft=dark?0xff214044:0xffe2f4ee;
  top=dark?0xff11262d:0xfff8fcfb;bottom=dark?0xff20383e:0xffeaf6f1;}
 int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
 GradientDrawable gradient(int first,int last,int radius,boolean border){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{first,last});d.setCornerRadius(dp(radius));if(border)d.setStroke(1,edge);return d;}
 void background(View v){v.setBackground(gradient(top,bottom,0,false));}
 void panel(View v){v.setBackground(gradient(surface,dark?0xff1b3339:0xfff5fbf8,14,true));v.setElevation(0);}
 View buttonGlyph(String glyph,String description,Runnable click){FrameLayout hit=new FrameLayout(a);AlertGlyph g=new AlertGlyph(a,glyph,accent);hit.addView(g,new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));hit.setContentDescription(description);hit.setFocusable(true);hit.setOnClickListener(v->click.run());return hit;}
 void header(LinearLayout root,String title,String subtitle,Runnable back,Runnable refresh,String refreshDescription){
  LinearLayout brand=row();ImageView logo=new ImageView(a);logo.setImageResource(R.drawable.driver_icon);brand.addView(logo,new LinearLayout.LayoutParams(dp(35),dp(35)));
  TextView name=text("Vía Traslados",18,ink,true);name.setPadding(dp(9),0,0,0);brand.addView(name,new LinearLayout.LayoutParams(0,-2,1));brand.addView(buttonGlyph("refresh",refreshDescription,refresh),new LinearLayout.LayoutParams(dp(48),dp(44)));root.addView(brand);
  FrameLayout hero=new FrameLayout(a);hero.setBackground(gradient(top,dark?0xff1e4144:0xffe0f4ed,0,false));
  View art=new View(a){
   final Bitmap bmp=BitmapFactory.decodeResource(getResources(),R.drawable.geo_header_bus);
   final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
   @Override protected void onDraw(Canvas c){super.onDraw(c);if(bmp==null)return;float w=getWidth(),h=getHeight();
    float scale=Math.max(w/bmp.getWidth(),h/bmp.getHeight()),bw=bmp.getWidth()*scale,bh=bmp.getHeight()*scale;
    int save=c.saveLayer(0,0,w,h,null);
    p.setAlpha(dark?145:255);p.setColorFilter(dark?new PorterDuffColorFilter(0xff7db3af,PorterDuff.Mode.MULTIPLY):null);
    c.drawBitmap(bmp,null,new RectF(w-bw,h-bh,w,h),p);p.setAlpha(255);p.setColorFilter(null);
    p.setShader(new LinearGradient(0,0,w,0,new int[]{0x00ffffff,0x00ffffff,0xffffffff,0xffffffff},new float[]{0,.12f,.76f,1},Shader.TileMode.CLAMP));
    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));c.drawRect(0,0,w,h,p);p.setXfermode(null);p.setShader(null);c.restoreToCount(save);
   }
  };
  art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  // A custom View with MATCH_PARENT can consume the entire available height in a wrap-content FrameLayout.
  hero.addView(art,new FrameLayout.LayoutParams(dp(168),dp(56),Gravity.END|Gravity.BOTTOM));
  LinearLayout h=row();h.addView(buttonGlyph("left","Volver",back),new LinearLayout.LayoutParams(dp(42),dp(48)));
  LinearLayout words=col();words.setPadding(0,dp(7),0,dp(7));words.addView(text(title,21,ink,true));TextView sub=text(subtitle,12,muted,false);sub.setPadding(0,dp(3),0,0);words.addView(sub);h.addView(words,new LinearLayout.LayoutParams(0,-2,1));h.setPadding(0,0,dp(40),0);hero.addView(h,new FrameLayout.LayoutParams(-1,-2));
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(2);hp.bottomMargin=dp(4);root.addView(hero,hp);
 }
}
