package uy.viatraslados.conductor;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.util.Locale;
import java.util.ArrayList;

/** Shared native alert presentation. Does not own event, account or acknowledgement state. */
final class PremiumAlertCard {
    static final int INK=0xff102f27, MUTED=0xff526b63, GREEN=0xff008c6a, DARK=0xff006d55, BORDER=0xffb7dcd0;
    static final int SCHEDULE_BLUE=0xff1554ad, SCHEDULE_EDGE=0xffb5d3f4, SCHEDULE_PALE=0xffe7f2ff;
    final Context c;
    PremiumAlertCard(Context c){this.c=c;}
    int dp(float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    TextView text(String s,int size,int color,boolean strong){TextView t=new TextView(c);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(strong)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;}
    GradientDrawable gradient(int a,int b,int radius,int border){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{a,b});d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
    GradientDrawable sheet(){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{Color.WHITE,0xfff7fcfa,0xffd3eee3});d.setCornerRadii(new float[]{dp(24),dp(24),dp(24),dp(24),0,0,0,0});d.setStroke(dp(1),BORDER);return d;}
    void gap(LinearLayout parent,int n){parent.addView(new View(c),new LinearLayout.LayoutParams(1,dp(n)));}
    void rule(LinearLayout parent){View v=new View(c);v.setBackgroundColor(0xffd9e9e3);parent.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    FrameLayout bell(){FrameLayout f=new FrameLayout(c);f.setBackground(gradient(0xff00b78d,DARK,13,0));f.addView(new AlertGlyph(c,"bell",Color.WHITE),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));return f;}
    FrameLayout peekBell(){
        FrameLayout f=new FrameLayout(c);f.setBackground(gradient(0xff14bc8a,0xff006344,12,0));f.setElevation(dp(2));f.addView(new AlertGlyph(c,"premiumBell",Color.WHITE),new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.CENTER));return f;
    }
    static String firstName(String name){String n=name==null?"":name.trim();return n.isEmpty()?"":n.split("\\s+")[0];}
    CharSequence peekSubtitle(String name,boolean accepted,int count){
        String first=firstName(name);String status=accepted?(count==1?"reserva por confirmar":count+" reservas por confirmar"):(count==1?"nueva solicitud":count+" nuevas solicitudes");
        String prefix=first.isEmpty()?"":""+first+"  ·  ";String all=prefix+"●  "+status;
        android.text.SpannableString span=new android.text.SpannableString(all);
        if(!first.isEmpty()){span.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,first.length(),33);span.setSpan(new android.text.style.ForegroundColorSpan(INK),0,first.length(),33);}
        span.setSpan(new android.text.style.ForegroundColorSpan(0xff00a66c),prefix.length(),prefix.length()+1,33);return span;
    }
    TextView peekHint(boolean accepted){TextView t=text(accepted?"Deslizá hacia arriba para ver la reserva":"Deslizá hacia arriba para ver el traslado",11,MUTED,false);t.setTypeface(Typeface.create("sans-serif",Typeface.ITALIC));t.setGravity(Gravity.CENTER);t.setPadding(0,dp(5),0,dp(4));return t;}
    android.graphics.drawable.Drawable peekSheet(){
        return new android.graphics.drawable.Drawable(){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas canvas){Rect b=getBounds();float w=b.width(),h=b.height();if(w<=0||h<=0)return;canvas.save();canvas.translate(b.left,b.top);
                Path outline=new Path();float r=dp(24);outline.addRoundRect(new RectF(0,0,w,h),new float[]{r,r,r,r,0,0,0,0},Path.Direction.CW);canvas.clipPath(outline);
                p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,0,h,new int[]{Color.WHITE,0xfff7fcfa,0xffd3eee3},null,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,p);p.setShader(null);
                Path wave=new Path();wave.moveTo(0,h*.64f);wave.cubicTo(w*.22f,h*.93f,w*.51f,h*.95f,w*.77f,h*.78f);wave.quadTo(w*.91f,h*.68f,w,h*.57f);wave.lineTo(w,h);wave.lineTo(0,h);wave.close();p.setColor(0x2552c6a0);canvas.drawPath(wave,p);
                Path lower=new Path();lower.moveTo(0,h*.87f);lower.cubicTo(w*.4f,h*1.04f,w*.72f,h*.89f,w,h*.71f);lower.lineTo(w,h);lower.lineTo(0,h);lower.close();p.setColor(0x2350c7a1);canvas.drawPath(lower,p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(BORDER);canvas.drawPath(outline,p);canvas.restore();
            }
            @Override public void setAlpha(int a){}
            @Override public void setColorFilter(ColorFilter f){}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    View grip(){LinearLayout zone=row();zone.setGravity(Gravity.CENTER);View v=new View(c);v.setBackground(gradient(0xff8fa89f,0xff78938a,3,0));zone.addView(v,new LinearLayout.LayoutParams(dp(32),dp(4)));return zone;}
    TextView action(String title,boolean primary){TextView t=text(title,16,primary?Color.WHITE:INK,true);t.setGravity(Gravity.CENTER);t.setBackground(primary?gradient(0xff00b78d,DARK,14,0):gradient(Color.WHITE,0xfff7fcfa,14,GREEN));t.setMinHeight(dp(50));t.setFocusable(true);return t;}
    LinearLayout actions(TextView seen,TextView open){LinearLayout r=row();r.addView(seen,new LinearLayout.LayoutParams(0,-2,2));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,3);p.leftMargin=dp(8);r.addView(open,p);return r;}
    static String value(JSONObject r,String key,String fallback){String s=r.isNull(key)?"":r.optString(key,"").trim();return s.isEmpty()?fallback:s;}
    static String date(JSONObject r){String s=value(r,"date","");try{return java.time.LocalDate.parse(s).format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",new Locale("es","UY")));}catch(Exception e){return "Fecha pendiente";}}
    static String time(JSONObject r){String s=value(r,"time","");try{return java.time.LocalTime.parse(s).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))+" h";}catch(Exception e){return "Hora pendiente";}}
    void iconLine(LinearLayout p,String icon,String s){LinearLayout r=row();r.addView(new AlertGlyph(c,icon,DARK),new LinearLayout.LayoutParams(dp(17),dp(17)));TextView t=text(s,12,INK,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.leftMargin=dp(5);r.addView(t,lp);p.addView(r);}
    void summary(LinearLayout parent,JSONObject r,boolean accepted,Bitmap photo){
        LinearLayout person=row();person.setBaselineAligned(false);person.setPadding(0,dp(7),0,dp(7));person.setBackground(gradient(0xfff7fcfa,0xffedf8f3,12,0));
        FrameLayout ring=new FrameLayout(c);ring.setBackground(gradient(GREEN,DARK,24,0));ring.setPadding(dp(2),dp(2),dp(2),dp(2));
        FrameLayout white=new FrameLayout(c);white.setBackground(gradient(Color.WHITE,Color.WHITE,24,0));white.setPadding(dp(2),dp(2),dp(2),dp(2));ring.addView(white,new FrameLayout.LayoutParams(-1,-1));
        FrameLayout avatar=new FrameLayout(c);avatar.setBackground(gradient(0xffe8f6f0,0xffd3eee3,24,0));avatar.setClipToOutline(true);white.addView(avatar,new FrameLayout.LayoutParams(-1,-1));
        String name=value(r,"name","Pasajero"),initials="";
        for(String s:name.split("\\s+"))if(!s.isEmpty()&&initials.length()<2)initials+=s.substring(0,1).toUpperCase(Locale.ROOT);
        TextView letter=text(initials,15,DARK,true);letter.setGravity(Gravity.CENTER);avatar.addView(letter,new FrameLayout.LayoutParams(-1,-1));
        if(photo!=null){ImageView img=new ImageView(c);img.setScaleType(ImageView.ScaleType.CENTER_CROP);img.setImageBitmap(photo);avatar.addView(img,new FrameLayout.LayoutParams(-1,-1));}
        person.addView(ring,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout names=column();LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,-2,1);np.leftMargin=dp(8);person.addView(names,np);TextView nt=text(name,16,INK,true);nt.setMaxLines(2);nt.setEllipsize(android.text.TextUtils.TruncateAt.END);names.addView(nt,new LinearLayout.LayoutParams(-1,-2));names.addView(text(accepted?"Aceptó tu cotización":"Pasajero",12,MUTED,false),new LinearLayout.LayoutParams(-1,-2));
        View div=new View(c);div.setBackgroundColor(BORDER);LinearLayout.LayoutParams dl=new LinearLayout.LayoutParams(dp(1),dp(34));dl.leftMargin=dp(5);dl.rightMargin=dp(7);person.addView(div,dl);
        JSONObject change=!accepted&&ScheduleAlert.changed(r)?r.optJSONObject("scheduleChange"):null;
        boolean dateChanged=change!=null&&!change.optString("oldDate").equals(r.optString("date"));
        boolean timeChanged=change!=null&&!change.optString("oldTime").equals(r.optString("time"));
        LinearLayout when=column();
        scheduleIconLine(when,"calendar",date(r),dateChanged);gap(when,3);
        scheduleIconLine(when,"clock",time(r),timeChanged);
        if(change!=null){gap(when,2);TextView mark=text("Horario modificado",10,SCHEDULE_BLUE,true);mark.setPadding(dp(3),dp(1),dp(3),dp(1));when.addView(mark,new LinearLayout.LayoutParams(-1,-2));}
        int whenWidth=dp(116*Math.max(1f,c.getResources().getConfiguration().fontScale));
        if(c.getResources().getConfiguration().screenWidthDp<360||c.getResources().getConfiguration().fontScale>1.2f){person.removeView(div);parent.addView(person,new LinearLayout.LayoutParams(-1,-2));when.setPadding(dp(56),0,0,dp(4));parent.addView(when,new LinearLayout.LayoutParams(-1,-2));}else{person.addView(when,new LinearLayout.LayoutParams(whenWidth,-2));parent.addView(person,new LinearLayout.LayoutParams(-1,-2));}gap(parent,5);
        if(accepted){int price=r.optInt("price",0);if(price>0){TextView amount=text(String.format(new Locale("es","UY"),"$ %,d",price),17,DARK,true);parent.addView(amount);}parent.addView(text("Pendiente de tu confirmación definitiva",11,MUTED,false));gap(parent,5);}
        FrameLayout panel=new ContentSizedFrame(c);panel.setBackground(gradient(Color.WHITE,0xfff7fcfa,15,BORDER));panel.setClipToOutline(true);
        panel.addView(new Road(c),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout points=column();points.setPadding(dp(12),dp(9),dp(10),dp(9));
        LinearLayout a=point("ORIGEN",value(r,"origin","Sin dirección"),true);
        LinearLayout b=point("DESTINO",value(r,"destination","Sin dirección"),false);
        points.addView(a);gap(points,5);LinearLayout line=row();line.setPadding(dp(31),0,0,0);rule(line);points.addView(line);gap(points,5);points.addView(b);
        panel.addView(points,new FrameLayout.LayoutParams(-1,-2));panel.addView(new View(c){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas){float x=dp(22),y1=points.getTop()+a.getTop()+dp(10),y2=points.getTop()+b.getTop()+dp(10);p.setColor(DARK);p.setStrokeWidth(dp(1));p.setPathEffect(new DashPathEffect(new float[]{dp(3),dp(3)},0));canvas.drawLine(x,y1+dp(9),x,y2-dp(6),p);p.setPathEffect(null);pin(canvas,p,x,y1,GREEN);pin(canvas,p,x,y2,DARK);}
        },new FrameLayout.LayoutParams(-1,-1));parent.addView(panel,new LinearLayout.LayoutParams(-1,-2));
        if(change!=null){gap(parent,6);scheduleComparison(parent,r,change,dateChanged);}
    }
    private void scheduleIconLine(LinearLayout p,String icon,String value,boolean highlight){
        if(!highlight){iconLine(p,icon,value);return;}
        LinearLayout line=row();line.setPadding(dp(3),dp(2),dp(3),dp(2));
        line.setBackground(gradient(SCHEDULE_PALE,0xffd4e9ff,9,0));
        line.addView(new AlertGlyph(c,icon,SCHEDULE_BLUE),new LinearLayout.LayoutParams(dp(17),dp(17)));
        TextView t=text(value,13,SCHEDULE_BLUE,true);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(4);line.addView(t,lp);
        p.addView(line,new LinearLayout.LayoutParams(-1,-2));
    }
    private String compareDate(String value){
        try{return java.time.LocalDate.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu",new Locale("es","UY")));}
        catch(Exception ignored){return value;}
    }
    private String compareTime(String value){
        try{return java.time.LocalTime.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))+" h";}
        catch(Exception ignored){return value;}
    }
    private LinearLayout scheduleTile(String label,String day,String hour,boolean next,boolean showDate){
        LinearLayout tile=column();tile.setGravity(Gravity.CENTER);tile.setPadding(dp(4),dp(5),dp(4),dp(5));
        tile.setBackground(next?gradient(0xffdceeff,0xffc7e1fa,10,0):gradient(Color.WHITE,0xffeef3f7,10,0));
        TextView tag=text(label,10,next?SCHEDULE_BLUE:MUTED,true);tag.setGravity(Gravity.CENTER);tile.addView(tag);
        if(showDate){TextView dateLabel=text(compareDate(day),11,next?SCHEDULE_BLUE:INK,false);dateLabel.setGravity(Gravity.CENTER);tile.addView(dateLabel);}
        TextView clock=text(compareTime(hour),17,next?SCHEDULE_BLUE:INK,true);clock.setGravity(Gravity.CENTER);tile.addView(clock);
        return tile;
    }
    private void scheduleComparison(LinearLayout parent,JSONObject r,JSONObject change,boolean dateChanged){
        LinearLayout box=column();box.setPadding(dp(8),dp(6),dp(8),dp(6));
        box.setBackground(gradient(0xfff0f7ff,SCHEDULE_PALE,13,SCHEDULE_EDGE));
        LinearLayout title=row();title.addView(new AlertGlyph(c,"calendar",SCHEDULE_BLUE),new LinearLayout.LayoutParams(dp(18),dp(18)));
        TextView heading=text(dateChanged?"Cambio de fecha y horario":"Cambio de horario",12,SCHEDULE_BLUE,true);
        LinearLayout.LayoutParams titleParams=new LinearLayout.LayoutParams(-2,-2);titleParams.leftMargin=dp(5);title.addView(heading,titleParams);
        box.addView(title);gap(box,4);
        LinearLayout comparison=row();comparison.setBaselineAligned(false);
        LinearLayout old=scheduleTile("Anterior",change.optString("oldDate"),change.optString("oldTime"),false,dateChanged);
        LinearLayout next=scheduleTile("Nuevo",r.optString("date"),r.optString("time"),true,dateChanged);
        comparison.addView(old,new LinearLayout.LayoutParams(0,-2,1));
        TextView arrow=text("→",20,SCHEDULE_BLUE,true);arrow.setGravity(Gravity.CENTER);comparison.addView(arrow,new LinearLayout.LayoutParams(dp(26),-2));
        comparison.addView(next,new LinearLayout.LayoutParams(0,-2,1));
        box.addView(comparison,new LinearLayout.LayoutParams(-1,-2));parent.addView(box,new LinearLayout.LayoutParams(-1,-2));
    }
    void pin(Canvas canvas,Paint p,float x,float y,int color){float r=dp(7);p.setColor(color);p.setStyle(Paint.Style.FILL);Path path=new Path();path.moveTo(x,y+r*1.7f);path.cubicTo(x-r*1.3f,y+r*.3f,x-r,y-r,x,y-r);path.cubicTo(x+r,y-r,x+r*1.3f,y+r*.3f,x,y+r*1.7f);path.close();canvas.drawPath(path,p);p.setColor(Color.WHITE);canvas.drawCircle(x,y,dp(2.7f),p);}
    LinearLayout point(String tag,String address,boolean origin){
        LinearLayout words=column();words.setPadding(dp(31),0,0,0);
        TextView capsule=text(tag,10,DARK,true);capsule.setPadding(dp(6),dp(2),dp(6),dp(2));capsule.setBackground(gradient(0xffe0f4eb,0xffc9e8da,10,0));words.addView(capsule,new LinearLayout.LayoutParams(-2,-2));gap(words,3);
        ArrayList<String> parts=new ArrayList<>();for(String part:address.split(",\\s*")){String s=part.trim();if(!s.isEmpty()&&(parts.isEmpty()||!parts.get(parts.size()-1).equalsIgnoreCase(s)))parts.add(s);}
        words.addView(text(parts.isEmpty()?address:parts.get(0),15,INK,true));
        if(parts.size()>1)words.addView(text(String.join(", ",parts.subList(1,parts.size())),12,MUTED,false));
        return words;
    }
    void metrics(LinearLayout parent,JSONObject r,JSONObject route){
        double km=route==null?Double.NaN:route.optDouble("distanceKm",Double.NaN);int min=route==null?-1:route.optInt("durationMinutes",-1);
        int pax=r.optInt("passengers",-1),bags=r.optInt("bags",-1);
        String[] values={Double.isFinite(km)&&km>0?String.format(new Locale("es","UY"),"%.1f km",km):"—",min>0?min+" min":"—",pax>=0?String.valueOf(pax):"—",bags>=0?String.valueOf(bags):"—"};
        String[] labels={"Distancia","Duración",pax==1?"Pasajero":"Pasajeros",bags==1?"Valija":"Valijas"};
        String[] icons={"route","stopwatch","person","bag"};
        boolean narrow=c.getResources().getConfiguration().screenWidthDp<340||c.getResources().getConfiguration().fontScale>1.25f;
        LinearLayout line=null;
        for(int i=0;i<4;i++){if(i==0||(narrow&&i==2)){if(i>0)gap(parent,5);line=row();line.setBaselineAligned(false);parent.addView(line,new LinearLayout.LayoutParams(-1,-2));}
            LinearLayout tile=column();tile.setGravity(Gravity.CENTER);tile.setMinimumHeight(dp(49));tile.setPadding(dp(3),dp(6),dp(3),dp(6));tile.setBackground(gradient(Color.WHITE,0xffe8f6f0,11,BORDER));
            LinearLayout top=row();top.setGravity(Gravity.CENTER);top.addView(new AlertGlyph(c,icons[i],GREEN),new LinearLayout.LayoutParams(dp(18),dp(18)));TextView v=text(values[i],14,INK,true);v.setGravity(Gravity.CENTER);v.setMaxLines(1);top.addView(v,new LinearLayout.LayoutParams(-2,-2));tile.addView(top);
            TextView label=text(labels[i],10,MUTED,false);label.setGravity(Gravity.CENTER);tile.addView(label);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0&&!(narrow&&i==2))lp.leftMargin=dp(5);line.addView(tile,lp);
        }
    }
    /** Decorative MATCH_PARENT children never determine the wrap-content height. */
    static final class ContentSizedFrame extends FrameLayout {
        ContentSizedFrame(Context c){super(c);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            View content=getChildAt(1);
            int width=MeasureSpec.getSize(widthSpec);
            content.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            int height=content.getMeasuredHeight();
            setMeasuredDimension(width,height);
            for(int i=0;i<getChildCount();i++)if(i!=1)getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
        }
    }
    static final class Road extends View{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Road(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){float w=getWidth(),h=getHeight();if(w==0||h==0)return;
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(w*.45f,0,w,h,new int[]{0x00ffffff,0x2271cf98,0x5586d9ad},null,Shader.TileMode.CLAMP));
            Path hill=new Path();hill.moveTo(w*.42f,h*.65f);hill.cubicTo(w*.65f,h*.34f,w*.76f,h*.22f,w,h*.12f);hill.lineTo(w,h);hill.lineTo(w*.42f,h);hill.close();canvas.drawPath(hill,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(h*.17f);p.setColor(0x3397cbb3);Path road=new Path();road.moveTo(w*.57f,h*.58f);road.cubicTo(w*.91f,h*.48f,w*.98f,h*.75f,w*.78f,h*1.1f);canvas.drawPath(road,p);p.setStrokeWidth(2);p.setColor(0xaaffffff);canvas.drawPath(road,p);p.setStyle(Paint.Style.FILL);
        }
    }
}
