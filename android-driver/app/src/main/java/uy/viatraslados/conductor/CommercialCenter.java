package uy.viatraslados.conductor;

import android.app.Dialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.function.BooleanSupplier;

/** Shared presentation flow; only permitted choices are composed. */
final class CommercialCenter {
    final MainActivity a;
    final CommercialShareFlow flow;
    final CommercialPremiumUi premium;
    final RequestsPremiumUi ui;
    final BooleanSupplier current,admin,owner;
    final java.util.function.Supplier<String[]> team;
    private String[] loadedContacts;
    private final java.util.ArrayList<Dialog> pages=new java.util.ArrayList<>();
    private final android.os.Handler pageHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    void closeAll(){for(Dialog dialog:new java.util.ArrayList<>(pages))dialog.dismiss();pages.clear();loadedContacts=null;}
    String[] teamNumbers(){return loadedContacts!=null?loadedContacts:team.get();}
    CommercialCenter(MainActivity a,CommercialShareFlow flow,BooleanSupplier admin,BooleanSupplier owner,java.util.function.Supplier<String[]> team){
        this.a=a;this.flow=flow;this.current=flow.current;this.admin=admin;this.owner=owner;this.team=team;premium=flow.premium;ui=flow.ui;
    }
    boolean allowed(int kind){return current.getAsBoolean()&&CommercialCards.allowed(kind,admin.getAsBoolean(),owner.getAsBoolean());}
    String title(int kind){return kind==CommercialCards.PERSONAL?"Mi tarjeta personalizada":kind==CommercialCards.TEAM?"Tarjeta institucional":"Tarjeta Vía Traslados";}
    void toast(String message){Toast.makeText(a,message,Toast.LENGTH_LONG).show();}
    Dialog page(String title,String detail,java.util.function.Consumer<LinearLayout> content){
        return page(title,detail,current,content);
    }
    Dialog page(String title,String detail,BooleanSupplier guard,java.util.function.Consumer<LinearLayout> content){
        if(!guard.getAsBoolean())return null;
        Dialog d=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout root=ui.col();root.setBackground(CommercialPremiumUi.finish(a,new int[]{0xfff7ffff,0xffe4f7f5,0xffd3eeef},0,false));
        LinearLayout head=ui.row();head.setGravity(Gravity.CENTER_VERTICAL);head.setPadding(ui.dp(10),ui.dp(7),ui.dp(10),ui.dp(7));
        ManagementExperience.surface(head,ManagementExperience.DOCK,0,"hero");
        head.addView(premium.icon("left","Volver",d::dismiss),new LinearLayout.LayoutParams(ui.dp(38),ui.dp(40)));
        ImageView emblem=new ImageView(a);emblem.setImageResource(R.drawable.driver_icon);head.addView(emblem,new LinearLayout.LayoutParams(ui.dp(38),ui.dp(38)));
        LinearLayout words=ui.col();words.setPadding(ui.dp(8),0,0,0);
        ui.line(words,"Vía Traslados",21,Color.WHITE,true);ui.line(words,"Hola, "+CommercialShareFlow.firstName(flow.name),12,0xffd3fff4,false);
        head.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        head.addView(premium.icon("refresh","Actualizar solicitudes",a::syncCommercialData),new LinearLayout.LayoutParams(ui.dp(38),ui.dp(40)));
        root.addView(head);
        LinearLayout body=ui.col();body.setPadding(ui.dp(12),ui.dp(12),ui.dp(12),ui.dp(12));
        ui.line(body,title,21,CommercialPremiumUi.INK,true);ui.line(body,detail,12,CommercialPremiumUi.INK,false);
        content.accept(body);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(dock(d),new LinearLayout.LayoutParams(-1,ui.dp(60)));
        d.setContentView(root);d.show();Window w=d.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(0xff003b3c);w.setNavigationBarColor(0xffeefaf7);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
        pages.add(d);
        Runnable verify=new Runnable(){@Override public void run(){if(!d.isShowing())return;if(!guard.getAsBoolean()){closeAll();return;}pageHandler.postDelayed(this,500);}};
        d.setOnDismissListener(dialog->{pageHandler.removeCallbacks(verify);pages.remove(d);if(pages.isEmpty())loadedContacts=null;});
        pageHandler.postDelayed(verify,500);
        return d;
    }
    LinearLayout dock(Dialog dialog){
        LinearLayout dock=ui.row();ManagementExperience.surface(dock,ManagementExperience.DOCK,0,"dock");dock.setPadding(ui.dp(8),ui.dp(3),ui.dp(8),ui.dp(3));dock.setBaselineAligned(false);
        for(String route:a.commercialNavigationRoutes()){
            final String label=a.commercialNavigationLabel(route);
            final String glyph="administrar".equals(route)?"layers":"solicitudes".equals(route)?"requests":"viajes".equals(route)?"car":"historial".equals(route)?"clock":"settings";
            final boolean selected=a.commercialNavigationSelected(route);
            View slot=new View(a){
                @Override protected void onDraw(Canvas c){super.onDraw(c);
                    float cx=getWidth()/2f;Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
                    float size=ui.dp(24);int saved=c.save();c.translate(cx-size/2f,ui.dp(6));c.scale(size/24f,size/24f);ManagementReferenceArt.drawGlyph(c,glyph,p);c.restoreToCount(saved);
                    Paint text=new Paint(Paint.ANTI_ALIAS_FLAG);text.setColor(Color.WHITE);text.setTypeface(Typeface.create("sans-serif",selected?Typeface.BOLD:Typeface.NORMAL));text.setTextSize(11*a.getResources().getDisplayMetrics().scaledDensity);text.setTextAlign(Paint.Align.CENTER);
                    float max=getWidth()-ui.dp(4);if(max<=0)return;if(text.measureText(label)>max)text.setTextSize(text.getTextSize()*max/text.measureText(label));
                    Paint.FontMetrics fm=text.getFontMetrics();c.drawText(label,cx,getHeight()-ui.dp(12)-(fm.ascent+fm.descent)/2f,text);
                }
                @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
            };
            if(selected)ManagementExperience.surface(slot,ManagementExperience.AVAILABLE,15,"active-nav");
            slot.setContentDescription("Ir a "+label);slot.setFocusable(true);
            ManagementExperience.click(slot,()->{if(current.getAsBoolean()){closeAll();a.navigateFromCommercial(route);}});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ui.dp(54),1);if(dock.getChildCount()>0)lp.leftMargin=ui.dp(2);dock.addView(slot,lp);
        }
        return dock;
    }
    void option(LinearLayout body,String icon,String title,String detail,int[] palette,Runnable run){
        ui.append(body,premium.option(icon,title,detail,palette,()->{if(current.getAsBoolean())run.run();}),62,7);
    }
    void button(LinearLayout body,String icon,String title,boolean strong,Runnable run){
        ui.append(body,premium.button(icon,title,strong,()->{if(current.getAsBoolean())run.run();}),48,7);
    }
    void preview(LinearLayout body,Bitmap card,String description,Runnable click){
        ImageView img=new ImageView(a);img.setImageBitmap(card);img.setAdjustViewBounds(true);img.setScaleType(ImageView.ScaleType.FIT_CENTER);img.setContentDescription(description);img.setElevation(ui.dp(3));img.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.LIGHT,15,false));img.setClipToOutline(true);
        if(click!=null)img.setOnClickListener(v->{if(current.getAsBoolean())click.run();});
        ui.append(body,img,-2,12);
    }
    Dialog open(){
        if(!current.getAsBoolean())return null;
        return page("Herramientas comerciales","Presentación y contacto · Elegí cómo compartir Vía Traslados",body->{
            if(allowed(CommercialCards.PERSONAL))option(body,"contact","Mi tarjeta personalizada","Tu presentación personal",CommercialPremiumUi.GOLD,()->card(CommercialCards.PERSONAL));
            if(allowed(CommercialCards.TEAM))option(body,"contact","Tarjeta institucional","Presentación y contactos del equipo",CommercialPremiumUi.EMERALD,()->card(CommercialCards.TEAM));
            option(body,"send","Tarjeta Vía Traslados","Reservá tu viaje · Marca y QR",CommercialPremiumUi.EMERALD,()->card(CommercialCards.GENERIC));
            option(body,"qr","Mostrar QR","Acceso directo a viatraslados.com",CommercialPremiumUi.BLUE,this::qr);
            option(body,"send","Compartir cerca","Elegí el método disponible en tu teléfono",CommercialPremiumUi.VIOLET,()->nearby(CommercialCards.GENERIC));
            option(body,"nfc","NFC","Prepará una etiqueta para el vehículo",CommercialPremiumUi.GOLD,this::nfc);
            option(body,"clock","Historial de envíos","",CommercialPremiumUi.BLUE,flow::showHistory);
            if(allowed(CommercialCards.PERSONAL))option(body,"settings","Contactos comerciales","Configurá los dos teléfonos institucionales",CommercialPremiumUi.BLUE,this::configureTeam);
        });
    }
    Bitmap make(int kind)throws Exception{
        if(!allowed(kind))throw new SecurityException();
        return CommercialCards.make(flow,flow.officialQr(),kind,kind==CommercialCards.TEAM?teamNumbers():null);
    }
    void card(int kind){
        if(!allowed(kind))return;
        if(kind==CommercialCards.TEAM&&teamNumbers().length!=2){
            a.requestCommercialContacts(null,contacts->{
                if(!allowed(kind))return;
                if(contacts==null){toast("No se pudo consultar la tarjeta institucional.");return;}
                if(contacts.length!=2){if(owner.getAsBoolean())configureTeam();else toast("La presentación institucional no está disponible por el momento.");return;}
                loadedContacts=contacts;card(kind);
            });return;
        }
        if(kind==CommercialCards.PERSONAL&&a.commercialPhoneNeedsConfirmation()){flow.confirmPhone(null,true);return;}
        try{
            Bitmap image=make(kind);
            page(title(kind),kind==CommercialCards.PERSONAL?"Tu presentación personal de Vía Traslados":"Reservá tu viaje con anticipación",()->allowed(kind),body->{
                preview(body,image,"Tarjeta Vía Traslados con QR institucional",this::qr);
                EditText msg=new EditText(a);msg.setTextSize(13);msg.setTextColor(CommercialPremiumUi.INK);msg.setMinLines(2);msg.setMaxLines(3);msg.setContentDescription("Mensaje de la tarjeta");msg.setText(kind==CommercialCards.PERSONAL?"¡Hola! Soy "+CommercialShareFlow.firstName(flow.name)+", de Vía Traslados.":CommercialShareFlow.MESSAGE);ui.append(body,msg,-2,10);
                button(body,"whatsapp","Enviar por WhatsApp",true,()->{if(allowed(kind))flow.send(image,null,false,msg.getText().toString());});
                button(body,"download","Descargar tarjeta",false,()->{if(allowed(kind))flow.download(image,null,false);});
                button(body,"qr","Mostrar QR",false,this::qr);
                button(body,"send","Compartir cerca",false,()->nearby(kind));
                if(kind==CommercialCards.PERSONAL){
                    button(body,"nfc","NFC · Mi contacto",false,()->{if(allowed(kind))CommercialNfc.open(a,()->allowed(kind),CommercialNfc.personalMessage(flow),true);});
                    button(body,"contact","Compartir contacto VCF",false,()->{if(allowed(kind))flow.sendRich(flow.photo(null),false);});
                }else if(kind==CommercialCards.GENERIC)button(body,"nfc","NFC",false,this::nfc);
            });
        }catch(Exception e){toast(kind==CommercialCards.TEAM?"No se encontraron los dos números comerciales completos. Actualizá los datos y volvé a intentar.":"No se pudo preparar la tarjeta. Revisá tu contacto.");}
    }
    void configureTeam(){
        if(!allowed(CommercialCards.PERSONAL))return;
        a.requestCommercialContacts(null,contacts->{
            if(!allowed(CommercialCards.PERSONAL))return;
            if(contacts==null){toast("No se pudo consultar la configuración comercial.");return;}
            page("Contactos comerciales","Indicá únicamente los números destinados a las tarjetas del equipo.",()->allowed(CommercialCards.PERSONAL),body->{
                final EditText first=new EditText(a),second=new EditText(a);
                for(EditText field:new EditText[]{first,second}){field.setInputType(android.text.InputType.TYPE_CLASS_PHONE);field.setTextColor(CommercialPremiumUi.INK);field.setSingleLine(true);field.setHint("+598 9…");ui.append(body,field,48,10);}
                first.setContentDescription("Primer teléfono comercial");second.setContentDescription("Segundo teléfono comercial");
                if(contacts.length==2){first.setText(contacts[0]);second.setText(contacts[1]);}
                ui.line(body,"Estos dos números aparecerán sin nombres personales en la tarjeta del equipo. No cambian los teléfonos de inicio de sesión.",12,CommercialPremiumUi.INK,false);
                button(body,"contact","Guardar teléfonos comerciales",true,()->{
                    if(!allowed(CommercialCards.PERSONAL))return;
                    String x=CommercialShareFlow.recipient(first.getText().toString()),y=CommercialShareFlow.recipient(second.getText().toString());
                    if(x.isEmpty()||y.isEmpty()||x.equals(y)){toast("Ingresá dos teléfonos válidos y distintos.");return;}
                    a.requestCommercialContacts(new String[]{x,y},saved->{
                        if(!allowed(CommercialCards.PERSONAL))return;
                        if(saved==null||saved.length!=2){toast("No se pudo guardar la configuración.");return;}
                        loadedContacts=saved;toast("Contactos comerciales guardados.");card(CommercialCards.TEAM);
                    });
                });
            });
        });
    }
    void nearby(int kind){
        if(!allowed(kind))return;
        try{flow.chooser(flow.cardAttachment(make(kind),CommercialShareFlow.MESSAGE),"Compartir cerca");flow.record("Compartir tarjeta");}
        catch(Exception e){toast("No se pudo compartir la tarjeta.");}
    }
    void qr(){
        if(!allowed(CommercialCards.GENERIC))return;
        try{
            Bitmap original=flow.officialQr();
            page("Reservá tu viaje","Escaneá el código con la cámara de tu teléfono",body->{
                ImageView img=new ImageView(a);img.setImageBitmap(original);img.setScaleType(ImageView.ScaleType.FIT_CENTER);img.setContentDescription("QR oficial a viatraslados.com");img.setBackgroundColor(Color.WHITE);ui.append(body,img,290,15);
                ui.line(body,"viatraslados.com",19,CommercialPremiumUi.INK,true);
                button(body,"globe","Abrir sitio web",true,()->a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(CommercialShareFlow.WEB))));
            });
        }catch(Exception e){toast("QR institucional no disponible.");}
    }
    void nfc(){
        if(!allowed(CommercialCards.GENERIC))return;
        try{Bitmap image=make(CommercialCards.GENERIC);
            page("Compartir Vía Traslados por NFC","Presentá nuestro servicio de forma rápida",body->{
                preview(body,image,"Tarjeta genérica sin datos personales",this::qr);
                ui.line(body,"Información de Vía Traslados · viatraslados.com",15,CommercialPremiumUi.INK,true);
                ui.line(body,"Programá una etiqueta física compatible para que el pasajero abra nuestra web. Para compartir directamente entre teléfonos, utilizá el QR o el selector de Android.",13,CommercialPremiumUi.INK,false);
                button(body,"nfc","Configurar etiqueta NFC",true,()->CommercialNfc.open(a,()->allowed(CommercialCards.GENERIC),CommercialNfc.publicMessage(),false));
                button(body,"qr","Mostrar QR en pantalla",false,this::qr);
                button(body,"whatsapp","Enviar por WhatsApp",false,()->flow.send(image,null,false,CommercialShareFlow.MESSAGE));
            });
        }catch(Exception e){toast("No se pudo preparar la presentación.");}
    }
}
