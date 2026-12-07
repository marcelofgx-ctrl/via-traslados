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
 static boolean darkSelected(Activity a){return a.getSharedPreferences("security_dashboard_appearance",Activity.MODE_PRIVATE).getBoolean("graphite",false);}
 static void selectDark(Activity a,boolean dark){a.getSharedPreferences("security_dashboard_appearance",Activity.MODE_PRIVATE).edit().putBoolean("graphite",dark).apply();}
 DashboardSkin(Activity a){this.a=a;dark=darkSelected(a);
  ink=dark?0xfff3f4f6:0xff101d2a;muted=dark?0xffc0c2c6:0xff52636b;accent=dark?0xff91ded1:0xff087f77;
  surface=dark?0xff222428:0xfffdfefd;edge=dark?0xff3e4146:0xffdceae7;soft=dark?0xff303438:0xffe2f4ee;
  top=dark?0xff141518:0xfffafdfe;bottom=dark?0xff191a1d:0xfff3fbf8;}
 int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(LinearLayout.VERTICAL);return l;}
 LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
 GradientDrawable gradient(int first,int last,int radius,boolean border){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{first,last});d.setCornerRadius(dp(radius));if(border)d.setStroke(1,edge);return d;}
 void applyWindow(Window w){if(w==null)return;w.setStatusBarColor(top);w.setNavigationBarColor(bottom);int flags=w.getDecorView().getSystemUiVisibility();int light=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;w.getDecorView().setSystemUiVisibility(dark?flags&~light:flags|light);}
 void background(View v){v.setBackground(gradient(top,bottom,0,false));}
 void panel(View v){v.setBackground(gradient(surface,dark?0xff292b2f:0xfff5fbf8,14,true));v.setElevation(0);}
 View buttonGlyph(String glyph,String description,Runnable click){FrameLayout hit=new FrameLayout(a);AlertGlyph g=new AlertGlyph(a,glyph,accent);hit.addView(g,new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));hit.setContentDescription(description);hit.setFocusable(true);hit.setOnClickListener(v->click.run());return hit;}
 void header(LinearLayout root,String title,String subtitle,Runnable back,Runnable refresh,String refreshDescription,Runnable changeTheme){
  LinearLayout brand=row();ImageView logo=new ImageView(a);logo.setImageResource(R.drawable.driver_icon);brand.addView(logo,new LinearLayout.LayoutParams(dp(35),dp(35)));
  TextView name=text("Vía Traslados",18,ink,true);name.setPadding(dp(9),0,0,0);brand.addView(name,new LinearLayout.LayoutParams(0,-2,1));brand.addView(buttonGlyph(dark?"sun":"moon",dark?"Usar diseño claro":"Usar diseño oscuro grafito",changeTheme),new LinearLayout.LayoutParams(dp(40),dp(44)));brand.addView(buttonGlyph("refresh",refreshDescription,refresh),new LinearLayout.LayoutParams(dp(48),dp(44)));root.addView(brand);
  FrameLayout hero=new FrameLayout(a);hero.setBackground(gradient(top,dark?0xff25272b:0xffe0f4ed,0,false));
  View art=new View(a){
   final Bitmap bmp=BitmapFactory.decodeResource(getResources(),R.drawable.geo_header_bus);
   final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
   @Override protected void onDraw(Canvas c){super.onDraw(c);if(bmp==null)return;float w=getWidth(),h=getHeight();
    float scale=Math.max(w/bmp.getWidth(),h/bmp.getHeight()),bw=bmp.getWidth()*scale,bh=bmp.getHeight()*scale;
    int save=c.saveLayer(0,0,w,h,null);
    p.setAlpha(dark?100:255);ColorMatrix cm=new ColorMatrix();cm.setSaturation(dark?0f:1f);p.setColorFilter(dark?new ColorMatrixColorFilter(cm):null);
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
