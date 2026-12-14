package uy.viatraslados.conductor;

import android.graphics.*;
import java.io.IOException;

/** Public artwork, with role-specific identity supplied only by the authenticated caller. */
final class CommercialCards {
    static final int GENERIC=0, TEAM=1, PERSONAL=2;
    static boolean allowed(int kind, boolean admin, boolean owner){
        return kind==GENERIC || (kind==TEAM && admin) || (kind==PERSONAL && admin && owner);
    }
    private static final int MINT=0xffe1f8ef, DARK=0xff053e3a, GREEN=0xff007761;
    private static void text(Canvas c,String s,float x,float y,float size,int color,boolean bold,float width){
        CommercialShareFlow.words(c,s,x,y,size,color,bold,width);
    }
    private static void round(Canvas c,Paint p,float l,float t,float r,float b,int[] colors,float radius){
        p.setShader(new LinearGradient(l,t,r,b,colors,null,Shader.TileMode.CLAMP));
        c.drawRoundRect(l,t,r,b,radius,radius,p);p.setShader(null);
    }
    static Bitmap make(CommercialShareFlow flow,Bitmap qr,int kind,String[] team)throws IOException{
        if(kind==TEAM&&(team==null||team.length!=2||CommercialShareFlow.recipient(team[0]).isEmpty()||CommercialShareFlow.recipient(team[1]).isEmpty()||CommercialShareFlow.recipient(team[0]).equals(CommercialShareFlow.recipient(team[1]))))throw new IOException("Contactos comerciales no disponibles");
        if(kind==PERSONAL&&!CommercialShareFlow.validContact(flow.name,flow.phone))throw new IOException("Contacto comercial no disponible");
        Bitmap out=Bitmap.createBitmap(1200,690,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(out);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        round(c,p,0,0,1200,690,new int[]{0xff003e38,0xff08756a,0xff00353c},0);
        Bitmap suv=flow.suv();p.setFilterBitmap(true);c.drawBitmap(suv,null,new RectF(710,0,1200,251),p);suv.recycle();
        p.setShader(new LinearGradient(680,0,850,0,new int[]{0xff034c47,0x00034c47},null,Shader.TileMode.CLAMP));c.drawRect(680,0,850,255,p);p.setShader(null);
        flow.logo(c,49,36,148);text(c,"Vía Traslados",222,104,66,Color.WHITE,true,475);
        text(c,"Traslados privados",224,151,35,Color.WHITE,false,485);text(c,"con reserva previa",224,195,35,Color.WHITE,false,485);
        CommercialShareFlow.band(c,p,240,-12,new int[]{0xff08ae96,0xff82f8dd,0xff00816f});
        CommercialShareFlow.band(c,p,257,0,new int[]{0xfffbffff,0xffe1f8ef,0xffa6e5da});
        text(c,kind==PERSONAL?flow.name:"Reservá tu viaje",45,330,60,DARK,true,735);
        text(c,kind==GENERIC?"Escaneá el QR y solicitá tu traslado":kind==TEAM?"Escaneá el QR o contactá con nuestro equipo":"Tu contacto en Vía Traslados",48,374,29,DARK,false,740);
        int y=403;
        if(kind!=GENERIC){
            String[] numbers=kind==TEAM?team:new String[]{flow.phone};
            for(String n:numbers){
                round(c,p,48,y,408,y+49,new int[]{0xff029d7f,0xff004c43},24);
                CommercialShareFlow.cardIcon(c,"whatsapp",60,y+9,31,Color.WHITE);
                text(c,format(n),103,y+34,32,Color.WHITE,true,294);y+=57;
            }
        }
        float left=kind==TEAM?430:kind==PERSONAL?430:52;
        String[] labels={"Aeropuerto · Hoteles","Eventos y empresas","Viajes nacionales","Traslados ejecutivos"};
        String[] icons={"plane","contact","bag","calendar"};
        for(int i=0;i<labels.length;i++){
            float yy=414+i*37;CommercialShareFlow.cardIcon(c,icons[i],left,yy-25,28,GREEN);
            text(c,labels[i],left+39,yy,kind==GENERIC?31:25,DARK,false,785-left-39);
        }
        CommercialShareFlow.band(c,p,606,11,new int[]{0xff10d9b1,0xff006d60,0xff003c38});
        CommercialShareFlow.band(c,p,625,-7,new int[]{0xff007d6d,0xff005b51,0xff003b3d});
        CommercialShareFlow.cardIcon(c,"calendar",54,631,36,Color.WHITE);
        text(c,"Reservá con anticipación",109,659,38,Color.WHITE,true,1080);
        round(c,p,820,278,1167,602,new int[]{0xffc5faeb,0xffe7fff7},24);
        round(c,p,839,288,1148,329,new int[]{0xff00947a,0xff00564d},21);
        text(c,"Escaneá el QR",871,317,29,Color.WHITE,true,263);
        // Keep original QR modules unchanged; recolor only light pixels to mint,
        // using a uniform high-contrast quiet zone and nearest-neighbor sampling.
        Bitmap tile=Bitmap.createBitmap(239,239,Bitmap.Config.ARGB_8888);
        CommercialShareFlow.qr(new Canvas(tile),qr,0,0,239);
        int[] pixels=new int[239*239];tile.getPixels(pixels,0,239,0,0,239,239);
        for(int i=0;i<pixels.length;i++)if(Color.red(pixels[i])>240&&Color.green(pixels[i])>240&&Color.blue(pixels[i])>240)pixels[i]=MINT;
        tile.setPixels(pixels,0,239,0,0,239,239);p.setFilterBitmap(false);c.drawBitmap(tile,874,333,p);tile.recycle();
        text(c,"viatraslados.com",855,593,31,DARK,true,294);
        return out;
    }
    static String format(String raw){
        String n=CommercialShareFlow.recipient(raw);
        return n.matches("\\+5989[0-9]{7}")?n.substring(0,4)+" "+n.substring(4,6)+" "+n.substring(6,9)+" "+n.substring(9):n;
    }
}
