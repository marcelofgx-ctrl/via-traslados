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
        this.a=a;this.name=name==null?"":name.trim();this.phone=recipient(phone);this.current=current;this.activityLauncher=activityLauncher;ui=new RequestsPremiumUi(a);premium=new CommercialPremiumUi(a);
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
        // Render on an isolated opaque square before compositing, so the QR does not
        // inherit canvas state or fractional sampling from the surrounding design.
        int n=Math.round(size), pad=Math.round(n*.08f);
        Bitmap tile=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);
        tile.eraseColor(Color.WHITE);
        Paint p=new Paint();p.setColor(Color.WHITE);p.setFilterBitmap(false);p.setDither(false);
        new Canvas(tile).drawBitmap(qr,null,new Rect(pad,pad,n-pad,n-pad),p);
        c.drawBitmap(tile,null,new Rect(Math.round(x),Math.round(y),Math.round(x)+n,Math.round(y)+n),p);
        tile.recycle();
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
        p.setColor(Color.WHITE);p.setShader(new LinearGradient(0,y-75,1200,690,colors,null,Shader.TileMode.CLAMP));c.drawPath(wave,p);p.setShader(null);
    }
    static void cardIcon(Canvas c,String name,float x,float y,float size,int color){
        Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);pen.setColor(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2.2f);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
        c.save();c.translate(x,y);c.scale(size/24,size/24);CommercialPremiumUi.draw(c,name,pen);c.restore();
    }
    // Per-activity templates contain only public artwork, never account information.
    // Android 9 may rasterize the same vector/gradient differently across renders.
    // Copy the exact same fixed pixels for each card, then paint only the identity.
    private static final java.util.WeakHashMap<MainActivity,CardTemplates> CARD_TEMPLATES=new java.util.WeakHashMap<>();
    private static final class CardTemplates {
        final Bitmap qr;
        final Bitmap institutional,personal;
        CardTemplates(Bitmap qr,Bitmap institutional,Bitmap personal){this.qr=qr;this.institutional=institutional;this.personal=personal;}
    }
    Bitmap card(Bitmap qr,boolean personal)throws IOException{
        final Bitmap base;
        synchronized(CARD_TEMPLATES){
            CardTemplates templates=CARD_TEMPLATES.get(a);
            if(templates==null||!templates.qr.sameAs(qr)){
                Bitmap institutional=cardTemplate(qr,false),own=cardTemplate(qr,true);
                templates=new CardTemplates(qr.copy(Bitmap.Config.ARGB_8888,false),institutional,own);
                CARD_TEMPLATES.put(a,templates);
            }
            base=personal?templates.personal:templates.institutional;
        }
        Bitmap result=base.copy(Bitmap.Config.ARGB_8888,true);
        Canvas canvas=new Canvas(result);
        // The identity is the only variable element and cannot touch the approved
        // header, QR, service descriptions or footer.
        canvas.save();
        if(personal){
            canvas.clipRect(54,302,755,477);
            words(canvas,name,58,354,49,INK,true,690);
            words(canvas,phone,121,468,40,INK,true,620);
        }else{
            canvas.clipRect(54,304,766,422);
            words(canvas,name,58,359,49,INK,true,705);
            words(canvas,phone,118,407,38,GREEN,true,645);
        }
        canvas.restore();
        return result;
    }
    private Bitmap cardTemplate(Bitmap qr,boolean personal)throws IOException{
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
            words(c,"Conductor · Vía Traslados",60,402,31,INK,false,690);
            cardIcon(c,"whatsapp",60,432,42,GREEN);
            cardIcon(c,"globe",60,494,42,GREEN);words(c,"viatraslados.com",121,527,33,INK,false,620);
        }else{
            // Identity leads the left column; services are secondary. Preserve header,
            // vehicle, original QR, dimensions, footer and public artwork.
            cardIcon(c,"whatsapp",60,374,40,GREEN);
            cardIcon(c,"plane",60,427,29,GREEN);words(c,"Aeropuerto · Hoteles",108,452,29,INK,false,655);
            cardIcon(c,"contact",60,463,29,GREEN);words(c,"Eventos y empresas",108,488,29,INK,false,655);
            cardIcon(c,"bag",60,499,29,GREEN);words(c,"Viajes nacionales",108,524,29,INK,false,655);
            words(c,"Traslados ejecutivos",108,555,25,GREEN,false,655);
        }
        band(c,p,592,12,new int[]{0xff00564c,0xff009b78,0xff003a3d});
        band(c,p,630,-5,new int[]{0xff08b99d,0xff00584c,0xff00393c});
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(0xffd7ba68);line.reset();line.moveTo(0,592);line.cubicTo(370,504,620,704,1200,567);c.drawPath(line,p);p.setStyle(Paint.Style.FILL);
        cardIcon(c,"calendar",58,617,45,Color.WHITE);words(c,"Reservá con anticipación",122,652,37,Color.WHITE,true,660);
        p.setColor(0xff72b9ac);c.drawRoundRect(813,304,1168,664,29,29,p);p.setColor(Color.WHITE);c.drawRoundRect(809,298,1164,658,28,28,p);
        qr(c,qr,832,309,307);words(c,"viatraslados.com",846,646,28,INK,true,280);
        return b;
    }
    Bitmap photo(Bitmap qr){
        // Quick Trip uses a standalone corporate avatar, not a miniature business
        // card. Our original corporate resource is a vector; render only that logo
        // at a fixed square size with an opaque background for JPEG import.
        Bitmap b=Bitmap.createBitmap(360,360,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);c.drawColor(0xff003b38);logo(c,0,0,360);return b;
    }
    File write(String filename,byte[] bytes)throws IOException{
        File folder=new File(a.getCacheDir(),"commercial_share");if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("No se pudo preparar el archivo");
        File[] files=folder.listFiles();if(files!=null)for(File f:files)if(f.isFile()&&System.currentTimeMillis()-f.lastModified()>86400000L){
            try{a.revokeUriPermission(FileProvider.getUriForFile(a,a.getPackageName()+".profilephotos",f),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
            f.delete();
        }
        File file=new File(folder,filename);try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}return file;
    }
    static byte[] image(Bitmap b,Bitmap.CompressFormat format)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();if(!b.compress(format,95,out))throw new IOException("Imagen no disponible");return out.toByteArray();}
    static String recipient(String raw){
        if(raw==null)return "";
        String n=raw.trim().replaceAll("[\\s().-]","");
        if(n.matches("09[0-9]{7}"))n="+598"+n.substring(1);
        else if(n.matches("5989[0-9]{7}"))n="+"+n;
        else if(n.startsWith("00"))n="+"+n.substring(2);
        if(!n.matches("\\+[1-9][0-9]{7,14}")||(n.startsWith("+598")&&!n.matches("\\+598[0-9]{8}")))return "";
        return n;
    }
    static String teamPhone(String raw){
        String number=recipient(raw);
        return number.matches("\\+5989[0-9]{7}")?number:"";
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
        intent.setClipData(new ClipData(file.getName(),new String[]{type},new ClipData.Item(uri)));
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
    // Reuse the native Android sharing contract from the previously working releases.
    // Explicit package launch first; Android sharesheet is an intentional recovery path for
    // Samsung Dual Messenger, work profiles, nonstandard installations and restricted resolution.
    boolean launchWhatsApp(Intent intent){
        if(!checkSession())return false;
        if(tryWhatsApp(intent))return true;
        if("application/octet-stream".equals(intent.getType())&&intent.getClipData()!=null){
            ClipData clip=intent.getClipData();
            Intent vcard=new Intent(intent).setType("text/x-vcard");
            vcard.setClipData(new ClipData(clip.getDescription().getLabel(),new String[]{"text/x-vcard"},clip.getItemAt(0)));
            if(tryWhatsApp(vcard))return true;
        }
        if(!checkSession())return false;
        try{
            Toast.makeText(a,"Elegí WhatsApp en el selector de Android.",Toast.LENGTH_LONG).show();
            activityLauncher.accept(shareChooser(intent,"Elegí WhatsApp"));return true;
        }catch(RuntimeException unavailable){
            android.util.Log.w("ViaCommercial","handoff: chooser unavailable ("+unavailable.getClass().getSimpleName()+")");
            Toast.makeText(a,"No se pudo abrir WhatsApp ni el selector. Podés guardar el archivo y compartirlo desde la galería.",Toast.LENGTH_LONG).show();return false;
        }
    }
    private boolean tryWhatsApp(Intent intent){
        for(String pkg:new String[]{"com.whatsapp","com.whatsapp.w4b"}){
            if(!checkSession())return false;
            Intent target=new Intent(intent).setPackage(pkg);
            Uri uri=target.getParcelableExtra(Intent.EXTRA_STREAM);
            boolean grant=false;
            try{
                // Samsung and certain client versions expect an explicit read grant in addition
                // to ClipData and FLAG_GRANT_READ_URI_PERMISSION. Only the target gets it.
                if(uri!=null&&"content".equals(uri.getScheme())){
                    try{a.grantUriPermission(pkg,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);grant=true;}
                    catch(RuntimeException unavailable){android.util.Log.i("ViaCommercial","handoff: explicit grant unavailable for "+pkg+"; trying intent grant");}
                }
                activityLauncher.accept(target);
                android.util.Log.i("ViaCommercial","handoff: Android accepted "+pkg);
                return true;
            }catch(RuntimeException unavailable){
                if(grant&&uri!=null)try{a.revokeUriPermission(pkg,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
                android.util.Log.w("ViaCommercial","handoff: "+pkg+" unavailable ("+unavailable.getClass().getSimpleName()+")");
            }
        }
        return false;
    }
    Intent cardAttachment(Bitmap card,String message)throws IOException{
        File file=write("Via_Traslados_"+java.util.UUID.randomUUID().toString()+".png",image(card,Bitmap.CompressFormat.PNG));
        return attachment(file,"image/png",message);
    }
    Intent contactAttachment()throws IOException{
        File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString()+".vcf",compactVcf(name,phone).getBytes(StandardCharsets.UTF_8));
        return attachment(file,"text/x-vcard",null);
    }
    static byte[] optimizedPhoto(Bitmap photo)throws IOException{
        if(photo==null)throw new IOException("Imagen no disponible");
        // Encode the standalone corporate logo once as a JPEG; embed the same
        // byte sequence directly in the vCard, as in Quick Trip R21.3.
        byte[] bytes=image(photo,Bitmap.CompressFormat.JPEG);
        if(bytes.length<1024||bytes.length>512000)throw new IOException("Foto fuera del tamaño admitido por el formato Quick Trip");
        return bytes;
    }
    byte[] fullVcfBytes(Bitmap photo)throws IOException{
        return vcf(name,phone,optimizedPhoto(photo)).getBytes(StandardCharsets.UTF_8);
    }
    Intent richContactAttachment(Bitmap photo,boolean document)throws IOException{
        File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString()+".vcf",fullVcfBytes(photo));
        // The native WhatsApp contact preview can replace the embedded PHOTO with
        // the account avatar. Document handoff preserves the original VCF file.
        return attachment(file,document?"application/octet-stream":"text/x-vcard",null);
    }
    void sendRich(Bitmap photo,boolean document){
        if(!checkSession())return;
        try{if(launchWhatsApp(richContactAttachment(photo,document)))record("WhatsApp · VCF con logo");}
        catch(Exception e){Toast.makeText(a,"No se pudo compartir el VCF. Revisá tu nombre y teléfono comercial.",Toast.LENGTH_LONG).show();}
    }
    void send(Bitmap card,Bitmap photo,boolean contact,String message){
        if(!checkSession())return;
        try{
            if(contact){
                // A minimal contact, without embedded photo, folded base64 or extra fields.
                if(launchWhatsApp(contactAttachment()))record("Contacto básico");
            }else{
                if(launchWhatsApp(cardAttachment(card,message)))record("WhatsApp · Tarjeta");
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
            byte[] full=fullVcfBytes(photo);
            File file=write("Contacto_Via_"+java.util.UUID.randomUUID().toString().substring(0,8)+".zip",vcfArchive(full));
            if(launchWhatsApp(attachment(file,"application/zip",null)))record("Contacto completo en ZIP");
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
        download(card,photo,contact,current);
    }
    void download(Bitmap card,Bitmap photo,boolean contact,BooleanSupplier access){
        if(!checkSession()||!access.getAsBoolean())return;
        try{
            byte[] bytes=contact?fullVcfBytes(photo):image(card,Bitmap.CompressFormat.PNG);
            String filename="Via_Traslados_"+System.currentTimeMillis()+(contact?".vcf":".png");
            String mime=contact?"text/x-vcard":"image/png";
            if(android.os.Build.VERSION.SDK_INT<29){a.saveCommercialDocument(bytes,filename,mime,access,null);return;}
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
        LinearLayout p=ui.col();p.setPadding(ui.dp(12),ui.dp(9),ui.dp(12),ui.dp(9));p.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.LIGHT,15,false));p.setElevation(ui.dp(2));return p;
    }
    void label(LinearLayout body,String icon,String title){
        LinearLayout row=ui.row();row.setGravity(Gravity.CENTER_VERTICAL);row.addView(premium.glyph(icon,GREEN),new LinearLayout.LayoutParams(ui.dp(21),ui.dp(21)));TextView t=ui.text(title,14,INK,true);t.setPadding(ui.dp(8),0,0,0);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));body.addView(row);
    }
    void record(String label){
        String key=a.commercialHistoryKey();if(key.isEmpty()||!current.getAsBoolean())return;
        android.content.SharedPreferences prefs=a.getSharedPreferences("commercial_share_history_v1",0);
        try{org.json.JSONArray before=new org.json.JSONArray(prefs.getString(key,"[]")),next=new org.json.JSONArray();
            next.put(new org.json.JSONObject().put("kind",label).put("at",System.currentTimeMillis()));
            for(int k=0;k<Math.min(39,before.length());k++)next.put(before.getJSONObject(k));prefs.edit().putString(key,next.toString()).apply();
        }catch(org.json.JSONException ignored){}
    }
    void historyContent(LinearLayout body){
        if(!checkSession())return;
        String key=a.commercialHistoryKey();
        try{
            org.json.JSONArray entries=new org.json.JSONArray(key.isEmpty()?"[]":a.getSharedPreferences("commercial_share_history_v1",0).getString(key,"[]"));
            if(entries.length()==0)ui.line(body,"Todavía no hay acciones de compartir registradas en este dispositivo.",13,INK,false);
            java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("dd/MM/yyyy · HH:mm",new java.util.Locale("es","UY"));date.setTimeZone(java.util.TimeZone.getTimeZone("America/Montevideo"));
            for(int i=0;i<entries.length();i++){org.json.JSONObject row=entries.getJSONObject(i);LinearLayout item=panel();label(item,"clock",row.optString("kind"));ui.line(item,date.format(new java.util.Date(row.optLong("at")))+" · Acción iniciada",11,INK,false);ui.append(body,item,-2,6);}
        }catch(org.json.JSONException ignored){ui.line(body,"No se pudo leer el historial local.",13,INK,false);}
    }
    void showHistory(){if(!checkSession())return;LinearLayout body=ui.col();historyContent(body);ui.sheet("Actividad comercial","Acciones iniciadas; no confirma entregas.",body);}

    void exportOption(LinearLayout body,Dialog[] sheet,String icon,String title,String detail,int[] colors,Runnable action){
        ui.append(body,premium.option(icon,title,detail,colors,()->{if(sheet[0]!=null)sheet[0].dismiss();if(checkSession())action.run();}),-2,7);
    }
    void openExportMenu(Bitmap card,Bitmap photo,EditText msg){
        if(!checkSession())return;
        LinearLayout body=ui.col();Dialog[] sheet={null};
        exportOption(body,sheet,"download","Guardar tarjeta PNG","Imagen comercial con QR",CommercialPremiumUi.EMERALD,()->download(card,photo,false));
        exportOption(body,sheet,"contact","Guardar VCF completo","Incluye foto corporativa, empresa y sitio web",CommercialPremiumUi.BLUE,()->download(card,photo,true));
        exportOption(body,sheet,"contact","Guardar contacto básico","Nombre y teléfono en formato VCF",CommercialPremiumUi.BLUE,this::downloadCompact);
        exportOption(body,sheet,"send","Compartir tarjeta personal","Imagen PNG con el mensaje editable",CommercialPremiumUi.EMERALD,()->send(card,photo,false,msg.getText().toString()));
        exportOption(body,sheet,"whatsapp","Compartir archivo VCF con logo","Conserva el archivo original para importarlo",CommercialPremiumUi.BLUE,()->sendRich(photo,true));
        exportOption(body,sheet,"whatsapp","Enviar contacto básico","Solo nombre y teléfono",CommercialPremiumUi.GOLD,this::shareCompact);
        exportOption(body,sheet,"download","Compartir VCF completo en ZIP","Importación manual con la foto",CommercialPremiumUi.VIOLET,()->shareArchive(photo));
        sheet[0]=ui.sheet("Descargar y compartir","Elegí el formato que necesitás",body);
    }
    void pageMenu(View anchor,Dialog page,boolean contact){
        if(!checkSession())return;
        LinearLayout menu=ui.col();menu.setPadding(ui.dp(9),ui.dp(8),ui.dp(9),ui.dp(8));menu.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.LIGHT,17,false));
        PopupWindow popup=new PopupWindow(menu,Math.min(ui.dp(290),a.getResources().getDisplayMetrics().widthPixels-ui.dp(24)),-2,true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));popup.setElevation(ui.dp(8));popup.setOutsideTouchable(true);
        ui.append(menu,premium.option("send","Compartir tarjeta","",CommercialPremiumUi.EMERALD,()->{popup.dismiss();if(checkSession()&&contact){page.dismiss();open(false);}}),50,0);
        ui.append(menu,premium.option("contact","Compartir mi contacto","",CommercialPremiumUi.BLUE,()->{popup.dismiss();if(checkSession()&&!contact){page.dismiss();open(true);}}),50,6);
        ui.append(menu,premium.option("clock","Historial de envíos","",CommercialPremiumUi.GOLD,()->{popup.dismiss();showHistory();}),50,6);
        ui.append(menu,premium.option("settings","Configuración","",CommercialPremiumUi.VIOLET,()->{popup.dismiss();if(checkSession()){page.dismiss();a.openCommercialSettings();}}),50,6);
        popup.showAsDropDown(anchor,0,ui.dp(5),Gravity.END);
    }
    void tile(LinearLayout row,String icon,String title,int[] colors,Runnable action){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,ui.dp(66),1);if(row.getChildCount()>0)p.leftMargin=ui.dp(6);
        row.addView(premium.tile(icon,title,colors,action),p);
    }
    void confirmPhone(Dialog page,boolean contact){
        if(!checkSession())return;
        if(!a.commercialPhoneCanEdit()){Toast.makeText(a,"No tenés permiso para cambiar el contacto.",Toast.LENGTH_LONG).show();return;}
        LinearLayout body=panel();label(body,"contact","Teléfono de tu tarjeta");
        ui.line(body,"Este mismo número se imprimirá en la tarjeta y se guardará en el VCF. No modifica tu cuenta ni tu número de WhatsApp.",12,INK,false);
        EditText field=new EditText(a);field.setInputType(android.text.InputType.TYPE_CLASS_PHONE);field.setText(phone);field.setTextColor(INK);field.setHint("+598 ...");field.setSingleLine(true);field.setContentDescription("Número comercial");field.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.LIGHT,12,false));field.setPadding(ui.dp(12),ui.dp(12),ui.dp(12),ui.dp(12));ui.append(body,field,-2,8);
        Dialog[] dialog={null};
        ui.append(body,premium.button("contact","Confirmar teléfono",true,()->{
            String value=recipient(field.getText().toString());
            if(!validContact(name,value)){field.setError("Ingresá un teléfono válido con código de país");return;}
            if(!checkSession())return;
            if(!a.saveCommercialPhone(value)){Toast.makeText(a,"No se pudo guardar el teléfono. Revisá tus permisos.",Toast.LENGTH_LONG).show();return;}
            if(dialog[0]!=null)dialog[0].dismiss();if(page!=null)page.dismiss();a.openCommercialShare(contact);
        }),48,8);
        dialog[0]=ui.sheet("Confirmá tu contacto","El número debe coincidir con el que querés compartir.",body);
        a.watchCommercialPrompt(dialog[0],()->current.getAsBoolean()&&a.commercialPhoneCanEdit());
    }
    Dialog open(boolean contact){
        if(!current.getAsBoolean())return null;
        if(a.commercialPhoneNeedsConfirmation()){confirmPhone(null,contact);return null;}
        if(!validContact(name,phone)){new android.app.AlertDialog.Builder(a).setTitle("Contacto no disponible").setMessage("No encontramos un teléfono válido en tu sesión. Volvé a ingresar con tu cuenta.").setPositiveButton("Entendido",null).show();return null;}
        try{
            Bitmap qr=officialQr(),card=card(qr,contact),photo=contact?photo(qr):null;
            Dialog page=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
            LinearLayout root=ui.col();root.setBackground(CommercialPremiumUi.finish(a,new int[]{0xfffaffff,0xfff0faf8,0xffd6f5ee},0,false));
            LinearLayout header=ui.row();header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8));header.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.HEADER,0,true));
            header.addView(premium.icon("left","Volver",page::dismiss),new LinearLayout.LayoutParams(ui.dp(32),ui.dp(38)));
            ImageView emblem=new ImageView(a);emblem.setImageResource(R.drawable.driver_icon);emblem.setScaleType(ImageView.ScaleType.FIT_CENTER);LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(ui.dp(36),ui.dp(36));ep.leftMargin=ui.dp(6);header.addView(emblem,ep);
            LinearLayout brand=ui.col();brand.setPadding(ui.dp(7),0,ui.dp(4),0);TextView brandName=ui.text("Vía Traslados",15,Color.WHITE,true);brandName.setSingleLine(true);brandName.setEllipsize(TextUtils.TruncateAt.END);brand.addView(brandName);ui.line(brand,"TRASLADOS PRIVADOS",8,0xffd8fff3,false);header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
            TextView update=ui.text("↑ Actualizar",11,Color.WHITE,true);update.setGravity(Gravity.CENTER);update.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.EMERALD,18,true));update.setVisibility(View.GONE);LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(ui.dp(78),ui.dp(34));up.rightMargin=ui.dp(5);header.addView(update,up);
            FrameLayout refresh=premium.icon("refresh","Actualizar solicitudes",a::syncCommercialData);header.addView(refresh,new LinearLayout.LayoutParams(ui.dp(36),ui.dp(38)));
            FrameLayout more=premium.icon("more","Herramientas comerciales",()->{});more.setOnClickListener(v->pageMenu(more,page,contact));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(ui.dp(36),ui.dp(38));mp.leftMargin=ui.dp(5);header.addView(more,mp);
            root.addView(header,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout body=ui.col();body.setPadding(ui.dp(13),ui.dp(11),ui.dp(13),ui.dp(9));
            LinearLayout intro=ui.row();intro.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout badge=new FrameLayout(a);badge.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.EMERALD,13,true));badge.setElevation(ui.dp(3));badge.addView(premium.glyph("contact",Color.WHITE),new FrameLayout.LayoutParams(ui.dp(28),ui.dp(28),Gravity.CENTER));intro.addView(badge,new LinearLayout.LayoutParams(ui.dp(46),ui.dp(46)));
            LinearLayout introWords=ui.col();introWords.setPadding(ui.dp(10),0,0,0);ui.line(introWords,contact?"Compartir mi contacto":"Compartir tarjeta",20,INK,true);ui.line(introWords,contact?"Enviá tu contacto con imagen y datos comerciales.":"Enviá nuestra presentación con QR y mensaje personalizado.",12,INK,false);intro.addView(introWords,new LinearLayout.LayoutParams(0,-2,1));ui.append(body,intro,-2,0);
            ImageView preview=new ImageView(a);preview.setImageBitmap(card);preview.setAdjustViewBounds(true);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setContentDescription("Tarjeta Vía Traslados con QR institucional");preview.setBackground(ui.gradient(Color.WHITE,Color.WHITE,15,0xff95dacc));preview.setClipToOutline(true);preview.setElevation(ui.dp(4));
            preview.setOnClickListener(v->{if(!checkSession())return;ImageView full=new ImageView(a);full.setImageBitmap(card);full.setAdjustViewBounds(true);LinearLayout imageBody=ui.col();imageBody.addView(full);ui.append(imageBody,premium.button("globe","Abrir sitio web",false,()->{if(checkSession())try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(WEB)));}catch(Exception e){Toast.makeText(a,"No se pudo abrir la web.",Toast.LENGTH_SHORT).show();}}),46,8);ui.sheet("Tarjeta Vía Traslados","QR oficial · viatraslados.com",imageBody);});
            ui.append(body,preview,-2,12);
            if(contact){LinearLayout info=panel();label(info,"contact","Contacto para guardar en agenda");ui.line(info,phone+" · VCF con logo corporativo",11,INK,true);ui.line(info,"Tocá para corregir el teléfono de la tarjeta y del VCF.",11,INK,false);if(a.commercialPhoneCanEdit()){info.setContentDescription("Editar teléfono comercial");info.setFocusable(true);info.setOnClickListener(v->confirmPhone(page,contact));}ui.append(body,info,-2,9);}
            EditText msg=new EditText(a);msg.setTextSize(13);msg.setTextColor(INK);msg.setText(contact?"¡Hola! Soy "+firstName(name)+", de Vía Traslados. Te comparto mi tarjeta de contacto.":MESSAGE);msg.setGravity(Gravity.TOP);msg.setMinLines(2);msg.setMaxLines(3);msg.setContentDescription("Mensaje de la tarjeta");msg.setPadding(ui.dp(12),ui.dp(8),ui.dp(12),ui.dp(8));msg.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.LIGHT,13,false));
            LinearLayout note=ui.col();label(note,"message",contact?"Mensaje breve (para imagen)":"Mensaje a enviar (editable)");ui.append(note,msg,-2,5);ui.append(body,note,-2,10);
            ui.append(body,premium.button("whatsapp","Enviar por WhatsApp",true,()->{if(contact)sendRich(photo,false);else send(card,photo,false,msg.getText().toString());}),51,11);
            ui.append(body,premium.button("download",contact?"Descargar archivos":"Descargar tarjeta",false,()->{if(contact)openExportMenu(card,photo,msg);else download(card,photo,false);}),46,8);
            LinearLayout toolsTitle=ui.row();toolsTitle.setGravity(Gravity.CENTER);View left=new View(a),right=new View(a);left.setBackgroundColor(0xff75cbbc);right.setBackgroundColor(0xff75cbbc);toolsTitle.addView(left,new LinearLayout.LayoutParams(0,ui.dp(1),1));TextView tools=ui.text("Herramientas",13,INK,true);tools.setPadding(ui.dp(10),0,ui.dp(10),0);toolsTitle.addView(tools);toolsTitle.addView(right,new LinearLayout.LayoutParams(0,ui.dp(1),1));ui.append(body,toolsTitle,24,9);
            LinearLayout tiles=ui.row();tiles.setClipChildren(false);tiles.setClipToPadding(false);
            tile(tiles,"contact","Contacto",CommercialPremiumUi.EMERALD,()->{if(checkSession()&&!contact){page.dismiss();open(true);}else if(checkSession())preview.performClick();});
            tile(tiles,"send","Envíos",CommercialPremiumUi.BLUE,()->{if(checkSession()&&contact){page.dismiss();open(false);}else if(checkSession())msg.requestFocus();});
            tile(tiles,"clock","Historial",CommercialPremiumUi.GOLD,this::showHistory);
            tile(tiles,"settings","Configuración",CommercialPremiumUi.VIOLET,()->{if(checkSession()){page.dismiss();a.openCommercialSettings();}});
            ui.append(body,tiles,-2,6);
            ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.setClipToPadding(false);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            root.setFocusableInTouchMode(true);root.requestFocus();page.setContentView(root);page.show();Window w=page.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xff003c38);w.setNavigationBarColor(0xffeffaf7);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
            a.bindCommercialUpdate(update,page::dismiss);page.setOnDismissListener(d->a.clearCommercialUpdate(update));
            return page;
        }catch(Exception e){Toast.makeText(a,"No se pudo preparar la tarjeta. No se enviará un QR incorrecto.",Toast.LENGTH_LONG).show();return null;}
    }
}
