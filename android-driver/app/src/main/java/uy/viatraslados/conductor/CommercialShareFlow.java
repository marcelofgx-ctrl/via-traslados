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
        p.setShader(new LinearGradient(0,0,1200,690,new int[]{0xffffffff,0xfff7fcfa,0xffe1f4ef},null,Shader.TileMode.CLAMP));c.drawRect(0,0,1200,690,p);p.setShader(null);
        Path accent=new Path();accent.moveTo(730,0);accent.cubicTo(895,116,1040,65,1200,156);accent.lineTo(1200,0);accent.close();p.setColor(0xffd3eee8);c.drawPath(accent,p);
        logo(c,60,55,108);words(c,"Vía Traslados",190,108,60,INK,true,950);words(c,"Traslados privados con reserva previa",194,153,29,GREEN,false,950);
        p.setColor(0xffc6ded8);c.drawRect(62,194,1138,196,p);
        words(c,personal?"TU CONDUCTOR":"SERVICIO PRIVADO",66,248,24,GREEN,true,670);
        if(personal){words(c,name,64,322,49,INK,true,650);words(c,"Conductor · Vía Traslados",66,376,30,GREEN,false,650);words(c,phone,66,449,39,INK,true,650);}
        else{words(c,"Aeropuerto · Hoteles",64,313,42,INK,true,690);words(c,"Traslados ejecutivos",66,371,35,INK,false,685);words(c,"Eventos y empresas",66,423,35,INK,false,685);words(c,"Viajes nacionales",66,475,35,INK,false,685);}
        p.setColor(0xffd9e9e4);c.drawRoundRect(770,216,1140,586,26,26,p);p.setColor(Color.WHITE);c.drawRoundRect(774,214,1136,582,24,24,p);
        qr(c,qr,798,224,314);words(c,"viatraslados.com",821,564,25,INK,true,300);
        Path wave=new Path();wave.moveTo(0,568);wave.cubicTo(300,520,540,646,750,620);wave.cubicTo(920,606,1050,625,1200,588);wave.lineTo(1200,690);wave.lineTo(0,690);wave.close();
        p.setShader(new LinearGradient(0,590,1200,690,0xff008e78,0xff00635c,Shader.TileMode.CLAMP));c.drawPath(wave,p);p.setShader(null);
        p.setColor(0xffc5ae73);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);Path edge=new Path();edge.moveTo(0,568);edge.cubicTo(300,520,540,646,750,620);edge.cubicTo(920,606,1050,625,1200,588);c.drawPath(edge,p);p.setStyle(Paint.Style.FILL);
        words(c,"Reservá con anticipación",64,649,31,Color.WHITE,true,700);
        return b;
    }
    Bitmap photo(Bitmap qr){
        Bitmap b=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);c.drawColor(Color.WHITE);
        p.setColor(0xffe6f6f0);c.drawCircle(360,360,345,p);p.setColor(Color.WHITE);c.drawRoundRect(100,80,620,640,45,45,p);
        logo(c,280,105,160);qr(c,qr,194,295,332);return b;
    }
    File write(String filename,byte[] bytes)throws IOException{
        File folder=new File(a.getCacheDir(),"commercial_share");if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("No se pudo preparar el archivo");
        File[] files=folder.listFiles();if(files!=null)for(File f:files)if(f.isFile()&&System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
        File file=new File(folder,filename);try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}return file;
    }
    static byte[] image(Bitmap b,Bitmap.CompressFormat format)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();if(!b.compress(format,95,out))throw new IOException("Imagen no disponible");return out.toByteArray();}
    static String recipient(String raw){
        if(raw==null)return "";
        String n=raw.trim().replaceAll("[\\s().-]","");
        if(n.matches("09[0-9]{7}"))n="+598"+n.substring(1);
        else if(n.matches("5989[0-9]{7}"))n="+"+n;
        else if(n.startsWith("00"))n="+"+n.substring(2);
        if(!n.matches("\\+[1-9][0-9]{7,14}"))return "";
        return n;
    }
    static Uri chatUri(String number,String text){
        if(recipient(number).isEmpty())throw new IllegalArgumentException("Número inválido");
        return Uri.parse("https://wa.me/"+recipient(number).substring(1)).buildUpon().appendQueryParameter("text",text==null?"":text).build();
    }
    static String compactVcf(String name,String phone){
        if(!validContact(name,phone))throw new IllegalArgumentException("Invalid contact");
        StringBuilder b=new StringBuilder();
        for(String line:new String[]{"BEGIN:VCARD","VERSION:3.0","N:;"+escape(name)+";;;","FN:"+escape(name),"TEL;TYPE=CELL:"+phone,"ORG:Vía Traslados","URL:"+WEB,"END:VCARD"})line(b,line);
        return b.toString();
    }
    Intent attachment(File file,String type,String message){
        Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".profilephotos",file);
        Intent intent=new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newUri(a.getContentResolver(),file.getName(),uri));
        if(message!=null&&!message.trim().isEmpty())intent.putExtra(Intent.EXTRA_TEXT,message.trim());
        return intent;
    }
    void chooser(Intent intent,String title){
        a.startActivity(Intent.createChooser(intent,title));
    }
    void launchWhatsApp(Intent intent){
        if(!current.getAsBoolean())return;
        java.util.ArrayList<String> apps=new java.util.ArrayList<>();
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        for(String pkg:new String[]{"com.whatsapp","com.whatsapp.w4b"}){
            Intent targeted=new Intent(intent).setPackage(pkg);
            if(targeted.resolveActivity(a.getPackageManager())!=null){apps.add(pkg);labels.add(pkg.endsWith("w4b")?"WhatsApp Business":"WhatsApp");}
        }
        if(apps.size()==1){launchPackage(intent,apps.get(0));return;}
        if(apps.size()>1){new android.app.AlertDialog.Builder(a).setTitle("Elegí WhatsApp").setItems(labels.toArray(new String[0]),(d,w)->launchPackage(intent,apps.get(w))).setNegativeButton("Cancelar",null).show();return;}
        new android.app.AlertDialog.Builder(a).setTitle("No encontramos WhatsApp disponible").setMessage("Podés intentar con el selector de Android o guardar el archivo.").setNegativeButton("Cancelar",null).setPositiveButton("Abrir selector",(d,w)->{if(current.getAsBoolean())chooser(intent,"Compartir archivo");}).show();
    }
    void launchPackage(Intent intent,String pkg){
        if(!current.getAsBoolean())return;
        try{a.startActivity(new Intent(intent).setPackage(pkg));}
        catch(Exception e){try{chooser(intent,"Elegir aplicación");}catch(Exception ignored){Toast.makeText(a,"No se pudo abrir WhatsApp.",Toast.LENGTH_LONG).show();}}
    }
    void send(Bitmap card,Bitmap photo,boolean contact,String message){
        if(!current.getAsBoolean()){Toast.makeText(a,"La sesión cambió. Volvé a abrir la herramienta.",Toast.LENGTH_LONG).show();return;}
        try{
            String suffix=java.util.UUID.randomUUID().toString().substring(0,8);
            if(contact){
                // Deliver the full standard vCard as a document, rather than invoking WhatsApp's limited contact parser.
                File file=write("Via_Traslados_"+suffix+".vcf",vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8));
                launchWhatsApp(attachment(file,"application/octet-stream",null));
            }else{
                File file=write("Via_Traslados_"+suffix+".jpg",image(card,Bitmap.CompressFormat.JPEG));
                // System sharesheet grants the selected app temporary URI access, and supports both WhatsApp variants.
                launchWhatsApp(attachment(file,"image/jpeg",message));
            }
        }catch(Exception e){Toast.makeText(a,"No se pudo abrir el selector de envío. Intentá nuevamente.",Toast.LENGTH_LONG).show();}
    }
    static byte[] vcfArchive(byte[] vcard)throws IOException{
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(buffer)){
            zip.putNextEntry(new java.util.zip.ZipEntry("Via_Traslados.vcf"));zip.write(vcard);zip.closeEntry();
        }
        return buffer.toByteArray();
    }
    void shareArchive(Bitmap photo){
        if(!current.getAsBoolean())return;
        try{
            byte[] full=vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8);
            File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString().substring(0,8)+".zip",vcfArchive(full));
            launchWhatsApp(attachment(file,"application/zip",null));
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar el documento ZIP.",Toast.LENGTH_LONG).show();}
    }
    void shareCompact(){
        if(!current.getAsBoolean())return;
        try{
            File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString().substring(0,8)+".vcf",compactVcf(name,phone).getBytes(StandardCharsets.UTF_8));
            chooser(attachment(file,"text/x-vcard",null),"Compartir contacto básico");
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar el contacto.",Toast.LENGTH_LONG).show();}
    }
    void download(Bitmap card,Bitmap photo,boolean contact){
        if(!current.getAsBoolean())return;
        try{
            byte[] bytes=contact?vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8):image(card,Bitmap.CompressFormat.JPEG);
            String filename="Via_Traslados_"+System.currentTimeMillis()+(contact?".vcf":".jpg");
            String mime=contact?"text/x-vcard":"image/jpeg";
            if(android.os.Build.VERSION.SDK_INT<29){a.saveCommercialDocument(bytes,filename,mime,current,null);return;}
            saveMedia(bytes,filename,mime,!contact);
            Toast.makeText(a,contact?"VCF guardado en Descargas / Via Traslados":"Tarjeta guardada en Imágenes / Via Traslados",Toast.LENGTH_LONG).show();
        }catch(Exception e){Toast.makeText(a,"No se pudo guardar el archivo.",Toast.LENGTH_LONG).show();}
    }
    Uri saveMedia(byte[] bytes,String filename,String mime,boolean picture)throws IOException{
        if(android.os.Build.VERSION.SDK_INT<29)throw new IOException("Android 10 required");
        android.content.ContentResolver resolver=a.getContentResolver();
        android.content.ContentValues values=new android.content.ContentValues();
        values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,filename);
        values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE,mime);
        values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,(picture?android.os.Environment.DIRECTORY_PICTURES:android.os.Environment.DIRECTORY_DOWNLOADS)+"/Via Traslados");
        values.put(android.provider.MediaStore.MediaColumns.IS_PENDING,1);
        Uri collection=picture?android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI:android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        Uri uri=resolver.insert(collection,values);if(uri==null)throw new IOException("No se pudo guardar");
        try{
            try(OutputStream out=resolver.openOutputStream(uri)){if(out==null)throw new IOException("Archivo no disponible");out.write(bytes);}
            values.clear();values.put(android.provider.MediaStore.MediaColumns.IS_PENDING,0);
            if(resolver.update(uri,values,null,null)!=1)throw new IOException("No se pudo publicar el archivo");
            return uri;
        }catch(Exception e){resolver.delete(uri,null,null);throw new IOException("No se pudo guardar",e);}
    }
    void directChat(Bitmap card,Bitmap photo,boolean contact,String raw,String message){
        if(!current.getAsBoolean())return;
        String number=recipient(raw);
        if(number.isEmpty()){Toast.makeText(a,"Ingresá un celular uruguayo 09... o un número internacional con +.",Toast.LENGTH_LONG).show();return;}
        String type=contact?"VCF":"imagen";
        new android.app.AlertDialog.Builder(a).setTitle("Enviar a "+number)
            .setMessage("WhatsApp permite abrir un chat por teléfono, pero no adjuntar un archivo por ese enlace. Podés guardar el "+type+" y abrir el chat para adjuntarlo, o elegir el chat en WhatsApp con el archivo ya preparado.")
            .setNegativeButton("Cancelar",null).setNeutralButton("Elegir chat con archivo",(d,w)->send(card,photo,contact,message))
            .setPositiveButton("Guardar y abrir chat",(d,w)->{
                if(!current.getAsBoolean())return;
                try{
                    byte[] bytes=contact?vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8):image(card,Bitmap.CompressFormat.JPEG);
                    String filename="Via_Traslados_"+System.currentTimeMillis()+(contact?".vcf":".jpg");
                    String mime=contact?"text/x-vcard":"image/jpeg";
                    if(android.os.Build.VERSION.SDK_INT<29){a.saveCommercialDocument(bytes,filename,mime,current,()->launchChat(number,message));return;}
                    saveMedia(bytes,filename,mime,!contact);launchChat(number,message);
                }catch(Exception e){Toast.makeText(a,"No se pudo guardar el archivo. Usá Elegir chat con archivo.",Toast.LENGTH_LONG).show();}
            }).show();
    }
    void launchChat(String number,String message){
        if(!current.getAsBoolean())return;
        Intent intent=new Intent(Intent.ACTION_VIEW,chatUri(number,message));
        launchWhatsApp(intent);
    }
    LinearLayout panel(){
        LinearLayout p=ui.col();p.setPadding(ui.dp(13),ui.dp(12),ui.dp(13),ui.dp(12));p.setBackground(ui.gradient(Color.WHITE,0xfff6fcf9,18,0xffcce5dd));p.setElevation(ui.dp(2));return p;
    }
    void label(LinearLayout body,String icon,String title){
        LinearLayout r=ui.row();r.setGravity(Gravity.CENTER_VERTICAL);r.addView(ui.glyph(icon,GREEN),new LinearLayout.LayoutParams(ui.dp(21),ui.dp(21)));TextView t=ui.text(title,14,INK,true);t.setPadding(ui.dp(8),0,0,0);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));body.addView(r);
    }
    void smallAction(LinearLayout row,String icon,String title,Runnable run,boolean first){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ui.dp(47),1);if(!first)lp.leftMargin=ui.dp(8);row.addView(ui.action(icon,title,false,run),lp);
    }
    Dialog open(boolean contact){
        if(!current.getAsBoolean())return null;
        if(contact&&!validContact(name,phone)){new android.app.AlertDialog.Builder(a).setTitle("Contacto no disponible").setMessage("No encontramos un teléfono válido en tu sesión. Volvé a ingresar con tu cuenta.").setPositiveButton("Entendido",null).show();return null;}
        try{
            Bitmap qr=officialQr(),card=card(qr,contact),photo=contact?photo(qr):null;
            LinearLayout body=ui.col();
            LinearLayout cardPanel=panel();label(cardPanel,"document",contact?"Tu tarjeta de contacto":"Tarjeta institucional");ui.gap(cardPanel,9);
            ImageView preview=new ImageView(a);preview.setImageBitmap(card);preview.setAdjustViewBounds(true);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setContentDescription("Tarjeta Vía Traslados con QR institucional");preview.setBackground(ui.gradient(Color.WHITE,Color.WHITE,12,0xffcce5dd));preview.setClipToOutline(true);cardPanel.addView(preview,new LinearLayout.LayoutParams(-1,-2));
            ui.gap(cardPanel,7);ui.line(cardPanel,"QR oficial · viatraslados.com",11,GREEN,true);ui.append(body,cardPanel,-2,0);
            EditText msg=new EditText(a);msg.setTextSize(13);msg.setTextColor(INK);msg.setText(contact?"Hola, soy "+name+", conductor de Vía Traslados. "+WEB:MESSAGE);msg.setGravity(Gravity.TOP);msg.setMinLines(3);msg.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10));msg.setBackground(ui.gradient(Color.WHITE,0xfff1faf6,12,0xffcce5dd));
            EditText recipientField=new EditText(a);recipientField.setInputType(android.text.InputType.TYPE_CLASS_PHONE);recipientField.setSingleLine(true);recipientField.setTextSize(15);recipientField.setTextColor(INK);recipientField.setHint("099 123 456 o +598...");recipientField.setContentDescription("Teléfono del destinatario");recipientField.setPadding(ui.dp(12),ui.dp(9),ui.dp(12),ui.dp(9));recipientField.setBackground(ui.gradient(Color.WHITE,0xfff1faf6,12,0xffcce5dd));
            LinearLayout destination=panel();label(destination,"phone","Destinatario · opcional");ui.append(destination,recipientField,46,8);ui.gap(destination,5);ui.line(destination,"Sin número, elegís el chat con el archivo adjunto.",11,RequestsPremiumUi.MUTED,false);ui.append(body,destination,-2,10);
            if(contact){
                LinearLayout info=panel();label(info,"person","Información incluida en el VCF");ui.gap(info,7);
                for(String value:new String[]{name,phone,"Vía Traslados · Conductor","Sitio web y foto corporativa con QR"}){
                    LinearLayout item=ui.row();item.setGravity(Gravity.CENTER_VERTICAL);item.addView(ui.glyph("check",GREEN),new LinearLayout.LayoutParams(ui.dp(18),ui.dp(18)));TextView t=ui.text(value,13,INK,false);t.setPadding(ui.dp(7),0,0,0);item.addView(t,new LinearLayout.LayoutParams(0,-2,1));ui.append(info,item,-2,4);
                }
                LinearLayout photoRow=ui.row();photoRow.setGravity(Gravity.CENTER_VERTICAL);
                ImageView avatar=new ImageView(a);avatar.setImageBitmap(photo);avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);avatar.setContentDescription("Foto incluida en el VCF: logo y QR");photoRow.addView(avatar,new LinearLayout.LayoutParams(ui.dp(65),ui.dp(65)));
                LinearLayout photoWords=ui.col();photoWords.setPadding(ui.dp(8),0,0,0);ui.line(photoWords,"Foto de contacto incluida",12,INK,true);ui.line(photoWords,"La agenda puede recortarla. El enlace web se conserva.",11,RequestsPremiumUi.MUTED,false);photoRow.addView(photoWords,new LinearLayout.LayoutParams(0,-2,1));ui.append(info,photoRow,-2,8);ui.append(body,info,-2,10);
                LinearLayout extras=panel();label(extras,"document","Otras formas de compartir");ui.append(extras,ui.action("send","Enviar también mi tarjeta por WhatsApp",false,()->send(card,null,false,msg.getText().toString())),46,8);ui.append(extras,ui.action("document","Enviar VCF en ZIP si WhatsApp lo rechaza",false,()->shareArchive(photo)),46,5);ui.append(extras,ui.action("person","Contacto básico sin foto",false,this::shareCompact),46,5);ui.append(body,extras,-2,10);
            }else{
                LinearLayout note=panel();label(note,"edit","Mensaje sugerido");ui.append(note,msg,-2,8);ui.append(body,note,-2,10);
            }
            ui.gap(body,10);
            Dialog page=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
            LinearLayout root=ui.col();root.setBackgroundColor(0xfff2f8f6);root.setPadding(ui.dp(14),ui.dp(8),ui.dp(14),ui.dp(10));
            LinearLayout heading=ui.row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(ui.icon("left","Volver",page::dismiss),new LinearLayout.LayoutParams(ui.dp(42),ui.dp(42)));
            LinearLayout title=ui.col();title.setPadding(ui.dp(10),0,0,0);ui.line(title,contact?"Compartir mi contacto":"Enviar tarjeta",20,INK,true);ui.line(title,contact?"VCF · Vía Traslados":"WhatsApp · Vía Traslados",12,GREEN,false);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));root.addView(heading);ui.gap(root,12);
            ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            LinearLayout actions=ui.col();actions.setPadding(0,ui.dp(8),0,0);
            LinearLayout secondary=ui.row();
            smallAction(secondary,"eye","Ver tarjeta",()->{if(!current.getAsBoolean())return;ImageView full=new ImageView(a);full.setImageBitmap(card);full.setAdjustViewBounds(true);new android.app.AlertDialog.Builder(a).setTitle("Tarjeta Vía Traslados").setView(full).setPositiveButton("Cerrar",null).show();},true);
            smallAction(secondary,"document",contact?"Descargar VCF":"Descargar tarjeta",()->download(card,photo,contact),false);
            actions.addView(secondary);
            ui.append(actions,ui.action("send",contact?"Enviar VCF por WhatsApp":"Enviar por WhatsApp",true,()->{String number=recipientField.getText().toString().trim();if(!number.isEmpty())directChat(card,photo,contact,number,msg.getText().toString());else send(card,photo,contact,msg.getText().toString());}),51,8);
            root.addView(actions,new LinearLayout.LayoutParams(-1,-2));root.setFocusableInTouchMode(true);root.requestFocus();page.setContentView(root);page.show();Window w=page.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xfff2f8f6);w.setNavigationBarColor(0xfff2f8f6);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
            return page;
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar la tarjeta. No se enviará un QR incorrecto.",Toast.LENGTH_LONG).show();return null;}
    }
}
