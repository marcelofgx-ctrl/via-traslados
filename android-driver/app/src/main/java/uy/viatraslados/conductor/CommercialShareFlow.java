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
    static final String MESSAGE="¡Hola! Te comparto nuestra tarjeta de Vía Traslados. Estamos a tu disposición para coordinar tu próximo viaje.";
    static final int INK=0xff153b3b, GREEN=0xff006e60;
    final MainActivity a;
    final String name,phone;
    final BooleanSupplier current;
    final RequestsPremiumUi ui;
    final CommercialPremiumUi premium;
    final java.util.function.Consumer<Intent> activityLauncher;
    CommercialShareFlow(MainActivity a,String name,String phone,BooleanSupplier current){
        this(a,name,phone,current,a::startActivity);
    }
    CommercialShareFlow(MainActivity a,String name,String phone,BooleanSupplier current,java.util.function.Consumer<Intent> activityLauncher){
        this.a=a;this.name=name==null?"":name.trim();this.phone=phone==null?"":phone.trim();this.current=current;this.activityLauncher=activityLauncher;ui=new RequestsPremiumUi(a);premium=new CommercialPremiumUi(a);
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
    static String structuredName(String name){String[] parts=name.trim().split("\\s+",2);return (parts.length==2?escape(parts[1]):"")+";"+escape(parts[0])+";;;";}
    static String vcf(String name,String phone,byte[] photo){
        if(!validContact(name,phone)||photo==null||photo.length==0)throw new IllegalArgumentException("Invalid contact");
        StringBuilder b=new StringBuilder();
        for(String s:new String[]{"BEGIN:VCARD","VERSION:3.0","N:"+structuredName(name),"FN:"+escape(name.trim()),"ORG:Vía Traslados","TEL;TYPE=CELL:"+phone,"URL:"+WEB,"NOTE:Traslados privados con reserva previa"})line(b,s);
        // Quick Trip: embedded JPEG, Base64 without wrapping, CRLF plus a space on continuation.
        String encoded="PHOTO;ENCODING=b;TYPE=JPEG:"+Base64.encodeToString(photo,Base64.NO_WRAP);
        for(int pos=0;pos<encoded.length();){int end=Math.min(pos+(pos==0?74:73),encoded.length());if(pos>0)b.append(' ');b.append(encoded,pos,end).append("\r\n");pos=end;}
        line(b,"END:VCARD");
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
    Bitmap suv()throws IOException{
        try(InputStream in=a.getAssets().open("commercial_suv.webp.b64");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            byte[] bytes=Base64.decode(out.toByteArray(),Base64.DEFAULT);
            Bitmap image=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
            if(image==null||image.getWidth()!=216||image.getHeight()!=114)throw new IOException("Ilustración comercial inválida");
            return image;
        }
    }
    static void band(Canvas c,Paint p,float y,float offset,int[] colors){
        Path wave=new Path();wave.moveTo(0,y);wave.cubicTo(370,y-100+offset,620,y+100+offset,1200,y-25);wave.lineTo(1200,690);wave.lineTo(0,690);wave.close();
        p.setShader(new LinearGradient(0,y-75,1200,690,colors,null,Shader.TileMode.CLAMP));c.drawPath(wave,p);p.setShader(null);
    }
    static void cardIcon(Canvas c,String name,float x,float y,float size,int color){
        Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);pen.setColor(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2.2f);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
        c.save();c.translate(x,y);c.scale(size/24,size/24);CommercialPremiumUi.draw(c,name,pen);c.restore();
    }
    Bitmap card(Bitmap qr,boolean personal)throws IOException{
        Bitmap b=Bitmap.createBitmap(1200,690,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0,0,1200,690,new int[]{0xff003936,0xff005f56,0xff003a3d},null,Shader.TileMode.CLAMP));c.drawRect(0,0,1200,690,p);p.setShader(null);
        Bitmap vehicle=suv();p.setFilterBitmap(true);c.drawBitmap(vehicle,null,new RectF(650,0,1200,290),p);vehicle.recycle();
        p.setShader(new LinearGradient(570,0,865,0,new int[]{0xff034c47,0xff034c47,0x00034c47},null,Shader.TileMode.CLAMP));c.drawRect(520,0,865,295,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.1f);p.setColor(0x30a0e8e5);
        for(int n=0;n<10;n++){Path thread=new Path();thread.moveTo(0,240+n*8);thread.cubicTo(390,150+n*8,820,260+n*8,1200,90+n*8);c.drawPath(thread,p);}p.setStyle(Paint.Style.FILL);
        logo(c,50,42,154);words(c,"Vía Traslados",234,106,65,Color.WHITE,true,470);
        words(c,"Traslados privados",235,158,35,Color.WHITE,false,455);words(c,"con reserva previa",235,199,35,Color.WHITE,false,455);
        band(c,p,275,-15,new int[]{0xff00a88d,0xff65f1d5,0xff007a6d});
        band(c,p,292,0,new int[]{0xfffbffff,0xffe3f5f2,0xff9fdfd7});
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(0xffe2c069);Path line=new Path();line.moveTo(0,292);line.cubicTo(370,192,620,392,1200,267);c.drawPath(line,p);p.setStyle(Paint.Style.FILL);
        p.setColor(0xffbde2dc);c.drawRect(785,346,787,564,p);
        if(personal){
            words(c,name,58,354,49,INK,true,690);
            words(c,"Conductor · Vía Traslados",60,402,31,INK,false,690);
            cardIcon(c,"whatsapp",60,432,42,GREEN);words(c,phone,121,468,40,INK,true,620);
            cardIcon(c,"globe",60,494,42,GREEN);words(c,"viatraslados.com",121,527,33,INK,false,620);
        }else{
            cardIcon(c,"plane",59,326,49,GREEN);words(c,"Aeropuerto · Hoteles",126,365,37,INK,true,640);
            cardIcon(c,"contact",59,393,49,GREEN);words(c,"Eventos y empresas",126,432,37,INK,true,640);
            cardIcon(c,"bag",59,460,49,GREEN);words(c,"Viajes nacionales",126,499,37,INK,true,640);
            words(c,"Traslados ejecutivos",126,546,27,GREEN,false,640);
        }
        band(c,p,592,12,new int[]{0xff00564c,0xff009b78,0xff003a3d});
        band(c,p,630,-5,new int[]{0xff08b99d,0xff00584c,0xff00393c});
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(0xffd7ba68);line.reset();line.moveTo(0,592);line.cubicTo(370,504,620,704,1200,567);c.drawPath(line,p);p.setStyle(Paint.Style.FILL);
        cardIcon(c,"calendar",58,617,45,Color.WHITE);words(c,"Reservá con anticipación",122,652,37,Color.WHITE,true,660);
        p.setColor(0xff72b9ac);c.drawRoundRect(813,304,1168,664,29,29,p);p.setColor(Color.WHITE);c.drawRoundRect(809,298,1164,658,28,28,p);
        qr(c,qr,832,309,307);words(c,"viatraslados.com",846,636,28,INK,true,280);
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
        String structured=structuredName(name);
        for(String entry:new String[]{"BEGIN:VCARD","VERSION:3.0","N:"+structured,"FN:"+escape(name.trim()),"TEL;TYPE=CELL:"+phone,"END:VCARD"})line(b,entry);
        return b.toString();
    }
    Intent attachment(File file,String type,String message){
        Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".profilephotos",file);
        Intent intent=new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri(file.getName(),uri));
        if(message!=null&&!message.trim().isEmpty())intent.putExtra(Intent.EXTRA_TEXT,message.trim());
        return intent;
    }
    boolean checkSession(){
        if(current.getAsBoolean())return true;
        Toast.makeText(a,"La sesión cambió. Volvé a abrir la herramienta.",Toast.LENGTH_LONG).show();return false;
    }
    static Intent shareChooser(Intent intent,String title){
        Intent chooser=Intent.createChooser(intent,title);
        if(intent.getClipData()!=null){
            chooser.setClipData(intent.getClipData());
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        return chooser;
    }
    void chooser(Intent intent,String title){
        if(!checkSession())return;
        activityLauncher.accept(shareChooser(intent,title));
    }
    void launchWhatsApp(Intent intent){
        // Let Android resolve the installed WhatsApp variant, including cloned/work-profile apps.
        // Do not filter packages or depend on resolveActivity() returning a visible component.
        chooser(intent,"Elegí WhatsApp");
    }
    Intent cardAttachment(Bitmap card,String message)throws IOException{
        File file=write("Via_Traslados_"+java.util.UUID.randomUUID().toString()+".png",image(card,Bitmap.CompressFormat.PNG));
        return attachment(file,"image/png",message);
    }
    Intent contactAttachment()throws IOException{
        File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString()+".vcf",compactVcf(name,phone).getBytes(StandardCharsets.UTF_8));
        return attachment(file,"text/x-vcard",null);
    }
    void send(Bitmap card,Bitmap photo,boolean contact,String message){
        if(!checkSession())return;
        try{
            if(contact){
                // A minimal contact, without embedded photo, folded base64 or extra fields.
                launchWhatsApp(contactAttachment());
            }else{
                launchWhatsApp(cardAttachment(card,message));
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
        if(!checkSession())return;
        try{
            byte[] full=vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8);
            File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString().substring(0,8)+".zip",vcfArchive(full));
            launchWhatsApp(attachment(file,"application/zip",null));
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar el documento ZIP.",Toast.LENGTH_LONG).show();}
    }
    void shareCompact(){send(null,null,true,null);}
    void downloadCompact(){
        if(!checkSession())return;
        try{
            byte[] bytes=compactVcf(name,phone).getBytes(StandardCharsets.UTF_8);
            String filename="Contacto_Via_"+System.currentTimeMillis()+".vcf";
            if(android.os.Build.VERSION.SDK_INT<29){a.saveCommercialDocument(bytes,filename,"text/x-vcard",current,null);return;}
            saveMedia(bytes,filename,"text/x-vcard",false);
            Toast.makeText(a,"Contacto guardado en Descargas / Via Traslados",Toast.LENGTH_LONG).show();
        }catch(Exception e){Toast.makeText(a,"No se pudo guardar el contacto.",Toast.LENGTH_LONG).show();}
    }
    void download(Bitmap card,Bitmap photo,boolean contact){
        if(!checkSession())return;
        try{
            byte[] bytes=contact?vcf(name,phone,image(photo,Bitmap.CompressFormat.JPEG)).getBytes(StandardCharsets.UTF_8):image(card,Bitmap.CompressFormat.PNG);
            String filename="Via_Traslados_"+System.currentTimeMillis()+(contact?".vcf":".png");
            String mime=contact?"text/x-vcard":"image/png";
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
    LinearLayout panel(){
        LinearLayout p=ui.col();p.setPadding(ui.dp(13),ui.dp(12),ui.dp(13),ui.dp(12));p.setBackground(ui.gradient(Color.WHITE,0xfff6fcf9,18,0xffcce5dd));p.setElevation(ui.dp(2));return p;
    }
    void label(LinearLayout body,String icon,String title){
        LinearLayout r=ui.row();r.setGravity(Gravity.CENTER_VERTICAL);r.addView(ui.glyph(icon,GREEN),new LinearLayout.LayoutParams(ui.dp(21),ui.dp(21)));TextView t=ui.text(title,14,INK,true);t.setPadding(ui.dp(8),0,0,0);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));body.addView(r);
    }
    void smallAction(LinearLayout row,String icon,String title,Runnable run,boolean first){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ui.dp(47),1);if(!first)lp.leftMargin=ui.dp(8);row.addView(ui.action(icon,title,false,run),lp);
    }
    void exportOption(LinearLayout body,Dialog[] sheet,String icon,String title,String detail,Runnable action){
        LinearLayout item=panel();label(item,icon,title);ui.gap(item,4);ui.line(item,detail,11,RequestsPremiumUi.MUTED,false);
        item.setContentDescription(title);item.setFocusable(true);item.setOnClickListener(v->{if(sheet[0]!=null)sheet[0].dismiss();if(checkSession())action.run();});
        ui.append(body,item,-2,7);
    }
    void openExportMenu(Bitmap card,Bitmap photo){
        if(!checkSession())return;
        LinearLayout body=ui.col();Dialog[] sheet={null};
        exportOption(body,sheet,"document","Guardar tarjeta PNG","Imagen comercial con QR",()->download(card,photo,false));
        exportOption(body,sheet,"person","Guardar contacto básico","Nombre y teléfono en formato VCF",this::downloadCompact);
        exportOption(body,sheet,"document","Guardar VCF completo","Incluye foto corporativa, empresa y sitio web",()->download(card,photo,true));
        exportOption(body,sheet,"send","Compartir VCF completo en ZIP","Archivo para importar manualmente a la agenda",()->shareArchive(photo));
        sheet[0]=ui.sheet("Descargar y compartir","Elegí el formato que necesitás",body);
    }
    Dialog open(boolean contact){
        if(!current.getAsBoolean())return null;
        if(contact&&!validContact(name,phone)){new android.app.AlertDialog.Builder(a).setTitle("Contacto no disponible").setMessage("No encontramos un teléfono válido en tu sesión. Volvé a ingresar con tu cuenta.").setPositiveButton("Entendido",null).show();return null;}
        try{
            Bitmap qr=officialQr(),card=card(qr,contact),photo=contact?photo(qr):null;
            LinearLayout body=ui.col();
            LinearLayout cardPanel=panel();label(cardPanel,"document",contact?"Tu tarjeta de contacto":"Tarjeta institucional");ui.gap(cardPanel,9);
            ImageView preview=new ImageView(a);preview.setImageBitmap(card);preview.setAdjustViewBounds(true);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setContentDescription("Tarjeta Vía Traslados con QR institucional");preview.setBackground(ui.gradient(Color.WHITE,Color.WHITE,12,0xffcce5dd));preview.setClipToOutline(true);preview.setOnClickListener(v->{if(!checkSession())return;ImageView full=new ImageView(a);full.setImageBitmap(card);full.setAdjustViewBounds(true);new android.app.AlertDialog.Builder(a).setTitle("Tarjeta Vía Traslados").setView(full).setPositiveButton("Cerrar",null).show();});cardPanel.addView(preview,new LinearLayout.LayoutParams(-1,-2));
            ui.gap(cardPanel,7);ui.line(cardPanel,"QR oficial · Tocá la tarjeta para ampliarla",11,GREEN,true);ui.append(body,cardPanel,-2,0);
            EditText msg=new EditText(a);msg.setTextSize(13);msg.setTextColor(INK);msg.setText(contact?"¡Hola! Soy "+firstName(name)+", de Vía Traslados. Te comparto mi tarjeta de contacto.":MESSAGE);msg.setGravity(Gravity.TOP);msg.setMinLines(2);msg.setContentDescription("Mensaje de la tarjeta");msg.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10));msg.setBackground(ui.gradient(Color.WHITE,0xfff1faf6,12,0xffcce5dd));
            LinearLayout note=panel();label(note,"edit","Mensaje breve");ui.append(note,msg,-2,8);ui.gap(note,5);ui.line(note,"Se adjunta la imagen. Elegí WhatsApp y luego el destinatario.",11,RequestsPremiumUi.MUTED,false);ui.append(body,note,-2,10);
            if(contact){
                LinearLayout info=panel();label(info,"person","Contacto para guardar en agenda");
                ui.gap(info,6);ui.line(info,name+" · "+phone,13,INK,true);
                ui.line(info,"Envío ligero: nombre y celular. La foto, empresa y sitio web se conservan en la descarga completa.",11,RequestsPremiumUi.MUTED,false);
                ui.append(body,info,-2,10);
            }
            ui.gap(body,10);
            Dialog page=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
            LinearLayout root=ui.col();root.setBackgroundColor(0xfff2f8f6);root.setPadding(ui.dp(14),ui.dp(8),ui.dp(14),ui.dp(10));
            LinearLayout heading=ui.row();heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(ui.icon("left","Volver",page::dismiss),new LinearLayout.LayoutParams(ui.dp(42),ui.dp(42)));
            LinearLayout title=ui.col();title.setPadding(ui.dp(10),0,0,0);ui.line(title,contact?"Compartir mi contacto":"Enviar tarjeta",20,INK,true);ui.line(title,contact?"Tarjeta personal · Vía Traslados":"WhatsApp · Vía Traslados",12,GREEN,false);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));root.addView(heading);ui.gap(root,12);
            ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            LinearLayout actions=ui.col();actions.setPadding(0,ui.dp(8),0,0);
            ui.append(actions,ui.action("send","Enviar por WhatsApp",true,()->send(card,photo,false,msg.getText().toString())),52,0);
            if(contact)ui.append(actions,ui.action("person","Enviar contacto VCF",false,()->send(card,photo,true,null)),48,7);
            ui.append(actions,ui.action("document",contact?"Descargar archivos":"Descargar tarjeta",false,()->{
                if(!contact){download(card,photo,false);return;}
                openExportMenu(card,photo);
            }),46,7);
            root.addView(actions,new LinearLayout.LayoutParams(-1,-2));root.setFocusableInTouchMode(true);root.requestFocus();page.setContentView(root);page.show();Window w=page.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xfff2f8f6);w.setNavigationBarColor(0xfff2f8f6);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
            return page;
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar la tarjeta. No se enviará un QR incorrecto.",Toast.LENGTH_LONG).show();return null;}
    }
}
