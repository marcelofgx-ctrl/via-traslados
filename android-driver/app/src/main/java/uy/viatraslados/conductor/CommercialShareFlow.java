package uy.viatraslados.conductor;

import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import java.util.regex.*;

/** Local, account-bound commercial sharing. No reservation data or new backend access. */
final class CommercialShareFlow {
    static final String WEB="https://viatraslados.com";
    static final String MESSAGE="Hola, te comparto la tarjeta de Vía Traslados. Realizamos traslados privados con reserva previa. Podés reservar en https://viatraslados.com.";
    static final int INK=0xff153b3b, GREEN=0xff006e60;
    final MainActivity a;
    final String name,phone;
    final BooleanSupplier current;
    final RequestsPremiumUi ui;
    CommercialShareFlow(MainActivity a,String name,String phone,BooleanSupplier current){
        this.a=a;this.name=name==null?"":name.trim();this.phone=phone==null?"":phone.trim();this.current=current;ui=new RequestsPremiumUi(a);
    }
    static boolean validContact(String name,String phone){return name!=null&&!name.trim().isEmpty()&&phone!=null&&phone.matches("\\+[1-9][0-9]{7,14}");}
    static String firstName(String name){return name==null||name.trim().isEmpty()?"":name.trim().split("\\s+")[0];}
    static String escape(String s){return s.replace("\\","\\\\").replace("\r\n","\\n").replace("\r","\\n").replace("\n","\\n").replace(";","\\;").replace(",","\\,");}
    static void line(StringBuilder b,String s){
        int n=0;
        for(int i=0;i<s.length();){int cp=s.codePointAt(i);String x=new String(Character.toChars(cp));int len=x.getBytes(StandardCharsets.UTF_8).length;
            if(n+len>75){b.append("\r\n ");n=1;}b.append(x);n+=len;i+=Character.charCount(cp);}
        b.append("\r\n");
    }
    static String vcf(String name,String phone,byte[] photo){
        if(!validContact(name,phone)||photo==null||photo.length==0)throw new IllegalArgumentException("Invalid contact");
        StringBuilder b=new StringBuilder();
        for(String s:new String[]{"BEGIN:VCARD","VERSION:3.0","FN:"+escape(name),"N:;"+escape(name)+";;;","ORG:Vía Traslados","TITLE:Conductor","TEL;TYPE=CELL,VOICE:"+phone,"URL:"+WEB,"NOTE:Traslados privados con reserva previa","PHOTO;ENCODING=b;TYPE=JPEG:"+Base64.encodeToString(photo,Base64.NO_WRAP),"END:VCARD"})line(b,s);
        return b.toString();
    }
    Bitmap officialQr() throws IOException {
        String html;
        try(InputStream in=a.getAssets().open("commercial-preview.html");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);html=out.toString("UTF-8");
        }
        Matcher m=Pattern.compile("<img\\b[^>]*src=\"data:image/png;base64,([A-Za-z0-9+/=]+)\"[^>]*alt=\"Escaneá para cotizar\"[^>]*>").matcher(html);
        if(!m.find())throw new IOException("QR institucional no disponible");
        byte[] bytes=Base64.decode(m.group(1),Base64.DEFAULT);
        try{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);StringBuilder hash=new StringBuilder();for(byte v:digest)hash.append(String.format(java.util.Locale.ROOT,"%02x",v&255));if(!"7f1676b9dd70c4726b14c6c22ade5f5add4b32a1a8439923d0efd865deb0d0f2".equals(hash.toString()))throw new IOException("QR institucional no coincide");}catch(java.security.NoSuchAlgorithmException e){throw new IOException("No se pudo verificar el QR",e);}
        Bitmap qr=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        if(qr==null||qr.getWidth()!=qr.getHeight()||qr.getWidth()<21)throw new IOException("QR institucional inválido");
        return qr;
    }
    static void words(Canvas c,String value,float x,float y,float size,int ink,boolean bold,float width){
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(ink);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextSize(size);
        while(p.measureText(value)>width&&p.getTextSize()>size*.62f)p.setTextSize(p.getTextSize()-1);
        String fit=TextUtils.ellipsize(value,new android.text.TextPaint(p),width,TextUtils.TruncateAt.END).toString();
        c.drawText(fit,x,y,p);
    }
    void logo(Canvas c,float x,float y,float size){android.graphics.drawable.Drawable d=a.getDrawable(R.drawable.driver_icon);if(d!=null){d.setBounds(Math.round(x),Math.round(y),Math.round(x+size),Math.round(y+size));d.draw(c);}}
    static void qr(Canvas c,Bitmap qr,float x,float y,float size){
        Paint p=new Paint();p.setColor(Color.WHITE);c.drawRect(x,y,x+size,y+size,p);
        float quiet=size*.08f; p.setFilterBitmap(false);c.drawBitmap(qr,null,new RectF(x+quiet,y+quiet,x+size-quiet,y+size-quiet),p);
    }
    Bitmap card(Bitmap qr,boolean personal){
        Bitmap b=Bitmap.createBitmap(1200,690,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0,0,1200,690,new int[]{0xffffffff,0xfff3fcfa,0xffd9f5ec},null,Shader.TileMode.CLAMP));c.drawRect(0,0,1200,690,p);p.setShader(null);
        Path wave=new Path();wave.moveTo(0,585);wave.cubicTo(420,490,820,735,1200,540);wave.lineTo(1200,690);wave.lineTo(0,690);wave.close();
        p.setShader(new LinearGradient(0,600,1200,690,0xff00a28a,0xff00685f,Shader.TileMode.CLAMP));c.drawPath(wave,p);p.setShader(null);
        logo(c,62,58,125);words(c,"Vía Traslados",210,115,62,INK,true,920);words(c,"Traslados privados con reserva previa",214,165,31,GREEN,false,900);
        p.setColor(0xffc9e6df);c.drawRect(64,211,1136,214,p);
        if(personal){words(c,name,66,309,49,INK,true,650);words(c,"Conductor · Vía Traslados",68,363,30,GREEN,false,650);words(c,phone,68,430,40,INK,true,650);}
        else{words(c,"Aeropuerto · Hoteles",68,300,40,INK,true,650);words(c,"Traslados ejecutivos",68,359,35,INK,false,650);words(c,"Eventos y empresas",68,414,35,INK,false,650);words(c,"Viajes nacionales",68,469,35,INK,false,650);}
        qr(c,qr,795,231,315);p.setColor(Color.WHITE);c.drawRoundRect(795,546,1110,584,8,8,p);words(c,"viatraslados.com",808,574,27,INK,true,290);
        words(c,"Reservá con anticipación",67,651,31,Color.WHITE,true,710);
        return b;
    }
    Bitmap photo(Bitmap qr){
        Bitmap b=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(Color.WHITE);logo(c,270,100,180);qr(c,qr,185,305,350);return b;
    }
    File write(String filename,byte[] bytes)throws IOException{
        File folder=new File(a.getCacheDir(),"commercial_share");if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("No se pudo preparar el archivo");
        File[] files=folder.listFiles();if(files!=null)for(File f:files)if(f.isFile()&&System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
        File file=new File(folder,filename);try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}return file;
    }
    static byte[] image(Bitmap b,Bitmap.CompressFormat format)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();if(!b.compress(format,95,out))throw new IOException("Imagen no disponible");return out.toByteArray();}
    void send(Bitmap card,Bitmap photo,boolean contact,String message){
        if(!current.getAsBoolean()){Toast.makeText(a,"La sesión cambió. Volvé a abrir la herramienta.",Toast.LENGTH_LONG).show();return;}
        try{
            String suffix=java.util.UUID.randomUUID().toString().substring(0,8);
            File file=contact?write("Via_Traslados_"+suffix+".vcf",vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8)):write("Via_Traslados_"+suffix+".png",image(card,Bitmap.CompressFormat.PNG));
            Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".profilephotos",file);
            Intent share=new Intent(Intent.ACTION_SEND).setType(contact?"text/x-vcard":"image/png").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(ClipData.newUri(a.getContentResolver(),file.getName(),uri));
            if(!contact&&!message.trim().isEmpty())share.putExtra(Intent.EXTRA_TEXT,message.trim());
            if(!contact){for(String pkg:new String[]{"com.whatsapp","com.whatsapp.w4b"}){try{a.startActivity(new Intent(share).setPackage(pkg));return;}catch(android.content.ActivityNotFoundException ignored){}}}
            if(contact)a.startActivity(Intent.createChooser(share,"Compartir contacto"));
            else new android.app.AlertDialog.Builder(a).setTitle("WhatsApp no disponible").setMessage("Podés compartir la tarjeta con otra aplicación.").setNegativeButton("Cancelar",null).setPositiveButton("Otras aplicaciones",(d,w)->{if(current.getAsBoolean())try{a.startActivity(Intent.createChooser(share,"Compartir tarjeta"));}catch(Exception e){Toast.makeText(a,"No hay una aplicación disponible.",Toast.LENGTH_LONG).show();}}).show();
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar el envío. Intentá nuevamente.",Toast.LENGTH_LONG).show();}
    }
    void open(boolean contact){
        if(!current.getAsBoolean())return;
        if(contact&&!validContact(name,phone)){new android.app.AlertDialog.Builder(a).setTitle("Contacto no disponible").setMessage("No encontramos un teléfono válido en tu sesión. Volvé a ingresar con tu cuenta.").setPositiveButton("Entendido",null).show();return;}
        try{
            Bitmap qr=officialQr(),card=card(qr,contact),photo=contact?photo(qr):null;
            LinearLayout body=ui.col();
            ImageView preview=new ImageView(a);preview.setImageBitmap(card);preview.setAdjustViewBounds(true);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setContentDescription("Tarjeta Vía Traslados con QR institucional");ui.append(body,preview,-2,9);
            EditText msg=new EditText(a);msg.setTextSize(13);msg.setTextColor(INK);msg.setText(MESSAGE);msg.setGravity(Gravity.TOP);msg.setMinLines(3);
            if(contact){
                ui.line(body,"Tu archivo VCF incluye",15,INK,true);
                for(String s:new String[]{"Nombre completo: "+name,"Teléfono: "+phone,"Vía Traslados · Conductor","Sitio web y foto corporativa con QR"}){ui.gap(body,5);ui.line(body,"✓  "+s,13,GREEN,false);}
                ui.gap(body,10);
                LinearLayout photoRow=ui.row();photoRow.setGravity(Gravity.CENTER_VERTICAL);photoRow.setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8));ui.surface(photoRow,false,14,1);
                ImageView avatar=new ImageView(a);avatar.setImageBitmap(photo);avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);avatar.setContentDescription("Foto incluida en el VCF: logo y QR");photoRow.addView(avatar,new LinearLayout.LayoutParams(ui.dp(84),ui.dp(84)));
                LinearLayout photoWords=ui.col();photoWords.setPadding(ui.dp(10),0,0,0);ui.line(photoWords,"Foto de contacto incluida",13,INK,true);ui.line(photoWords,"La agenda puede recortarla u omitirla. El enlace web siempre queda incluido.",12,RequestsPremiumUi.MUTED,false);photoRow.addView(photoWords,new LinearLayout.LayoutParams(0,-2,1));ui.append(body,photoRow,-2,6);
                ui.append(body,ui.action("send","Enviar también mi tarjeta por WhatsApp",false,()->send(card,null,false,"Hola, soy "+name+", conductor de Vía Traslados. "+WEB)),48,5);
            }else{ui.line(body,"Mensaje sugerido · editable",14,INK,true);ui.append(body,msg,-2,8);ui.line(body,"Elegí el destinatario y confirmá el envío en WhatsApp.",12,RequestsPremiumUi.MUTED,false);}
            ui.gap(body,10);
            Dialog page=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
            LinearLayout root=ui.col();root.setBackgroundColor(0xfff2f8f6);root.setPadding(ui.dp(14),ui.dp(8),ui.dp(14),ui.dp(12));
            LinearLayout heading=ui.row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(ui.icon("left","Volver",page::dismiss),new LinearLayout.LayoutParams(ui.dp(42),ui.dp(42)));
            LinearLayout title=ui.col();title.setPadding(ui.dp(10),0,0,0);ui.line(title,contact?"Compartir mi contacto (VCF)":"Enviar tarjeta por WhatsApp",18,INK,true);ui.line(title,"Vía Traslados",12,RequestsPremiumUi.MUTED,false);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));root.addView(heading);ui.gap(root,14);
            ui.line(root,contact?"Tu contacto profesional, listo para guardar.":"Una presentación de Vía Traslados para tus clientes.",13,RequestsPremiumUi.MUTED,false);ui.gap(root,12);
            ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            LinearLayout actions=ui.col();ui.gap(actions,8);
            ui.append(actions,ui.action("document","Ver tarjeta",false,()->{if(!current.getAsBoolean())return;ImageView full=new ImageView(a);full.setImageBitmap(card);full.setAdjustViewBounds(true);new android.app.AlertDialog.Builder(a).setTitle("Tarjeta Vía Traslados").setView(full).setPositiveButton("Cerrar",null).show();}),48,6);
            ui.append(actions,ui.action("send",contact?"Compartir contacto (VCF)":"Enviar por WhatsApp",true,()->send(card,photo,contact,msg.getText().toString())),50,0);
            root.addView(actions,new LinearLayout.LayoutParams(-1,-2));page.setContentView(root);page.show();Window w=page.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xfff2f8f6);w.setNavigationBarColor(0xfff2f8f6);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
        }catch(Exception e){Toast.makeText(a,"La tarjeta institucional no está disponible. No se enviará un QR incorrecto.",Toast.LENGTH_LONG).show();}
    }
}
