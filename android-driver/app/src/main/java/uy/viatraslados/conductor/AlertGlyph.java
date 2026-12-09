package uy.viatraslados.conductor;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Small original line glyphs drawn at dp-independent scale. */
final class AlertGlyph extends View {
    private final String kind;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    AlertGlyph(Context context,String kind,int color){super(context);this.kind=kind;p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);int width=getWidth()-getPaddingLeft()-getPaddingRight(),height=getHeight()-getPaddingTop()-getPaddingBottom();float scale=Math.min(width,height)/24f;c.save();c.translate(getPaddingLeft()+(width-24*scale)/2,getPaddingTop()+(height-24*scale)/2);c.scale(scale,scale);
        Path a=new Path();
        switch(kind){
        case "premiumBell":
            p.setStrokeWidth(1.45f);a.moveTo(5.5f,17.5f);a.cubicTo(7,16,7.4f,14.5f,7.4f,10.5f);a.cubicTo(7.4f,6.8f,9.1f,4.8f,12,4.8f);a.cubicTo(14.9f,4.8f,16.6f,6.8f,16.6f,10.5f);a.cubicTo(16.6f,14.5f,17,16,18.5f,17.5f);a.close();c.drawPath(a,p);c.drawArc(9.8f,17.8f,14.2f,22,0,180,false,p);c.drawLine(12,3.2f,12,4.8f,p);c.drawArc(3,3.8f,12,14.8f,180,65,false,p);c.drawArc(12,3.8f,21,14.8f,295,65,false,p);break;
        case "bell":a.moveTo(4,17);a.lineTo(6,14);a.lineTo(6,9);a.cubicTo(6,5,9,3,12,3);a.cubicTo(15,3,18,5,18,9);a.lineTo(18,14);a.lineTo(20,17);a.close();c.drawPath(a,p);c.drawArc(9,17,15,22,0,180,false,p);c.drawLine(12,1,12,3,p);break;
        case "phone":
            a.moveTo(6,3);a.cubicTo(2,4,2,8,6,14);a.cubicTo(10,20,17,23,21,19);a.lineTo(17,15);a.cubicTo(15,17,12,15,9,12);a.cubicTo(7,10,7,8,9,7);a.close();c.drawPath(a,p);break;
        case "lock":
            c.drawRoundRect(4,10,20,22,2.5f,2.5f,p);c.drawArc(7,2,17,16,180,180,false,p);c.drawLine(7,9,7,10,p);c.drawLine(17,9,17,10,p);c.drawCircle(12,15,1,p);c.drawLine(12,16,12,18,p);break;
        case "eye":case "eyeOff":
            a.moveTo(2,12);a.cubicTo(7,4,17,4,22,12);a.cubicTo(17,20,7,20,2,12);c.drawPath(a,p);c.drawCircle(12,12,3,p);if("eyeOff".equals(kind))c.drawLine(3,3,21,21,p);break;
        case "fingerprint":
            c.drawArc(2,1,22,22,205,130,false,p);c.drawArc(5,4,19,20,190,155,false,p);
            a.moveTo(3,16);a.cubicTo(5,12,4,6,12,6);a.cubicTo(21,6,21,16,17,22);c.drawPath(a,p);
            a.reset();a.moveTo(7,20);a.cubicTo(10,15,7,10,12,10);a.cubicTo(17,10,17,16,13,23);c.drawPath(a,p);
            a.reset();a.moveTo(10,22);a.cubicTo(12,18,13,15,12,13);c.drawPath(a,p);break;
        case "mail":
            c.drawRoundRect(2,5,22,20,2,2,p);a.moveTo(3,6);a.lineTo(12,13);a.lineTo(21,6);c.drawPath(a,p);break;
        case "headset":
            c.drawArc(3,2,21,21,180,180,false,p);c.drawRoundRect(2,10,6,18,2,2,p);c.drawRoundRect(18,10,22,18,2,2,p);a.moveTo(20,18);a.cubicTo(20,22,15,22,12,22);c.drawPath(a,p);break;
        case "tag":a.moveTo(3,12);a.lineTo(12,3);a.lineTo(20,3);a.lineTo(21,12);a.lineTo(12,21);a.close();c.drawPath(a,p);c.drawCircle(16,7,1.5f,p);break;
        case "pin":a.moveTo(12,22);a.cubicTo(10,18,4,12,4,9);a.cubicTo(4,-1,20,-1,20,9);a.cubicTo(20,12,14,18,12,22);a.close();c.drawPath(a,p);c.drawCircle(12,9,2.5f,p);break;
        case "toll":c.drawLine(2,20,22,20,p);c.drawLine(5,20,5,7,p);c.drawLine(19,20,19,7,p);c.drawRect(3,4,21,8,p);c.drawLine(7,12,17,12,p);c.drawLine(11,12,11,20,p);break;
        case "parking":c.drawRoundRect(3,3,21,21,3,3,p);a.moveTo(9,17);a.lineTo(9,7);a.lineTo(13,7);a.cubicTo(17,7,17,12,13,12);a.lineTo(9,12);c.drawPath(a,p);break;
        case "plane":a.moveTo(2,11);a.lineTo(10,8);a.lineTo(17,2);a.quadTo(21,1,21,5);a.lineTo(16,12);a.lineTo(14,21);a.lineTo(11,21);a.lineTo(10,15);a.lineTo(6,17);a.lineTo(4,15);a.lineTo(7,12);a.lineTo(2,11);a.close();c.drawPath(a,p);break;
        case "return":c.drawLine(3,7,20,7,p);c.drawLine(15,3,20,7,p);c.drawLine(15,11,20,7,p);c.drawLine(21,17,4,17,p);c.drawLine(9,13,4,17,p);c.drawLine(9,21,4,17,p);break;
        case "send":a.moveTo(2,10);a.lineTo(22,2);a.lineTo(15,22);a.lineTo(10,14);a.close();c.drawPath(a,p);c.drawLine(10,14,22,2,p);break;
        case "edit":a.moveTo(4,15);a.lineTo(15,4);a.lineTo(20,9);a.lineTo(9,20);a.lineTo(3,21);a.close();c.drawPath(a,p);c.drawLine(12,7,17,12,p);break;
        case "coins":c.drawOval(3,3,21,9,p);c.drawArc(3,6,21,12,0,180,false,p);c.drawArc(3,10,21,16,0,180,false,p);c.drawArc(3,14,21,20,0,180,false,p);c.drawLine(3,6,3,17,p);c.drawLine(21,6,21,17,p);break;
        case "calendar":c.drawRoundRect(3,5,21,21,2,2,p);c.drawLine(3,10,21,10,p);c.drawLine(8,3,8,7,p);c.drawLine(16,3,16,7,p);break;
        case "clock":c.drawCircle(12,12,9,p);c.drawLine(12,6,12,12,p);c.drawLine(12,12,16,14,p);break;
        case "route":c.drawCircle(5,18,3,p);c.drawCircle(19,5,3,p);a.moveTo(8,18);a.cubicTo(20,18,6,5,16,5);c.drawPath(a,p);break;
        case "stopwatch":c.drawCircle(12,14,8,p);c.drawLine(12,6,12,2,p);c.drawLine(9,2,15,2,p);c.drawLine(18,6,20,4,p);c.drawLine(12,14,12,9,p);break;
        case "person":c.drawCircle(12,7,4,p);a.moveTo(4,21);a.lineTo(4,18);a.cubicTo(4,12,20,12,20,18);a.lineTo(20,21);a.close();c.drawPath(a,p);break;
        case "document":c.drawRoundRect(5,3,19,21,2,2,p);c.drawLine(8,8,16,8,p);c.drawLine(8,12,16,12,p);c.drawLine(8,16,13,16,p);break;
        case "screen":c.drawRoundRect(3,4,21,17,2,2,p);c.drawLine(12,17,12,21,p);c.drawLine(7,21,17,21,p);break;
        case "shield":a.moveTo(12,3);a.lineTo(21,7);a.lineTo(21,12);a.cubicTo(21,17,16,21,12,22);a.cubicTo(8,21,3,17,3,12);a.lineTo(3,7);a.close();c.drawPath(a,p);a.reset();a.moveTo(8,12);a.lineTo(11,15);a.lineTo(16,9);c.drawPath(a,p);break;
        case "layers":a.moveTo(2,8);a.lineTo(12,3);a.lineTo(22,8);a.lineTo(12,13);a.close();c.drawPath(a,p);a.reset();a.moveTo(2,12);a.lineTo(12,17);a.lineTo(22,12);a.moveTo(2,16);a.lineTo(12,21);a.lineTo(22,16);c.drawPath(a,p);break;
        case "check":a.moveTo(4,12);a.lineTo(9,17);a.lineTo(20,6);c.drawPath(a,p);break;
        case "block":c.drawCircle(12,12,9,p);c.drawLine(6,6,18,18,p);break;
        case "info":c.drawCircle(12,12,9,p);c.drawPoint(12,7,p);c.drawLine(12,10,12,17,p);break;
        case "chart":c.drawLine(5,20,5,14,p);c.drawLine(12,20,12,9,p);c.drawLine(19,20,19,4,p);break;
        case "spark":a.moveTo(12,2);a.quadTo(14,10,22,12);a.quadTo(14,14,12,22);a.quadTo(10,14,2,12);a.quadTo(10,10,12,2);c.drawPath(a,p);break;
        case "down":a.moveTo(6,9);a.lineTo(12,15);a.lineTo(18,9);c.drawPath(a,p);break;
        case "right":a.moveTo(9,6);a.lineTo(15,12);a.lineTo(9,18);c.drawPath(a,p);break;
        case "left":a.moveTo(15,6);a.lineTo(9,12);a.lineTo(15,18);c.drawPath(a,p);break;
        case "sun":c.drawCircle(12,12,4,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,2,12,5,p);c.restore();}break;
        case "moon":a.moveTo(14,3);a.cubicTo(5,1,1,11,7,18);a.cubicTo(12,24,21,19,21,12);a.cubicTo(15,17,8,10,14,3);c.drawPath(a,p);break;
        case "refresh":c.drawArc(4,4,20,20,40,290,false,p);a.moveTo(20,3);a.lineTo(20,10);a.lineTo(13,10);c.drawPath(a,p);break;
        case "globe":c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);c.drawLine(3,12,21,12,p);break;
        case "hotel":c.drawRoundRect(4,4,20,21,1,1,p);c.drawRect(10,16,14,21,p);for(int x=7;x<=17;x+=5)for(int y=8;y<=12;y+=4)c.drawPoint(x,y,p);break;
        case "calculator":c.drawRoundRect(5,2,19,22,2,2,p);c.drawRect(8,5,16,9,p);for(int x=8;x<=16;x+=4)for(int y=13;y<=19;y+=3)c.drawPoint(x,y,p);break;
        case "percent":c.drawCircle(7,7,3,p);c.drawCircle(17,17,3,p);c.drawLine(5,19,19,5,p);break;
        case "wallet":c.drawRoundRect(3,5,21,20,2,2,p);c.drawRoundRect(14,10,22,15,1,1,p);c.drawPoint(17,12.5f,p);break;
        case "management":a.moveTo(12,3);a.lineTo(21,12);a.lineTo(12,21);a.lineTo(3,12);a.close();c.drawPath(a,p);a.reset();a.moveTo(12,8);a.lineTo(16,12);a.lineTo(12,16);a.lineTo(8,12);a.close();c.drawPath(a,p);break;
        case "requests":for(int y=5;y<=19;y+=7){c.drawLine(4,y,7,y,p);c.drawLine(11,y,21,y,p);}break;
        case "trips":c.drawRoundRect(4,3,20,21,1,1,p);for(int y=8;y<=16;y+=4)c.drawLine(4,y,20,y,p);break;
        case "settings":c.drawCircle(12,12,6,p);c.drawCircle(12,12,2.5f,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,3,12,6,p);c.restore();}break;
        case "bag":c.drawRoundRect(3,8,21,21,2,2,p);c.drawRoundRect(8,3,16,8,2,2,p);break;
        case "car":c.drawRoundRect(3,11,21,19,2,2,p);a.moveTo(5,11);a.lineTo(7,6);a.lineTo(17,6);a.lineTo(19,11);c.drawPath(a,p);c.drawLine(6,19,6,22,p);c.drawLine(18,19,18,22,p);c.drawLine(6,15,8,15,p);c.drawLine(16,15,18,15,p);break;
        default:c.drawCircle(9,7,3,p);c.drawCircle(17,8,2.5f,p);a.moveTo(3,20);a.lineTo(3,17);a.cubicTo(3,11,15,11,15,17);a.lineTo(15,20);c.drawPath(a,p);a.reset();a.moveTo(16,13);a.cubicTo(20,13,22,15,22,19);c.drawPath(a,p);break;
        }c.restore();
    }
}
