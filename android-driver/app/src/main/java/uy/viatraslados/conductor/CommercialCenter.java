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
    final CommercialGlass glass;
    private View background;
    private android.animation.ValueAnimator focusAnimator;
    private float focusAmount;
    private Dialog window;
    private FrameLayout overlay;
    private View anchor;
    private boolean closing;
    final BooleanSupplier current,admin,owner;
    final java.util.function.Supplier<String[]> team;
    private String[] loadedContacts;
    private final java.util.ArrayList<Dialog> pages=new java.util.ArrayList<>();
    private final android.os.Handler pageHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private long revision;
    private boolean saving;
    private void invalidateRequest(){revision++;saving=false;}
    private void contacts(String[] phones,java.util.function.Consumer<String[]> done){
        if(saving){toast("Se están guardando los teléfonos.");return;}
        saving=phones!=null;
        long request=++revision;
        Dialog source=window;
        Runnable timeout=()->{
            if(request==revision){
                invalidateRequest();
                toast("No hubo respuesta. Volvé a consultar los contactos.");
            }
        };
        pageHandler.postDelayed(timeout,35000);
        pageHandler.postDelayed(()->{if(request==revision)toast(phones==null?"Consultando contactos…":"Guardando teléfonos…");},550);
        a.requestCommercialContacts(phones,reply->{
            pageHandler.removeCallbacks(timeout);
            if(request!=revision||closing||source!=window||(source!=null&&!source.isShowing()))return;
            invalidateRequest();
            if(flow.checkSession())done.accept(reply);
        });
    }
    void closeAll(){invalidateRequest();pageHandler.removeCallbacksAndMessages(null);focus(0,false);for(Dialog dialog:new java.util.ArrayList<>(pages))dialog.dismiss();pages.clear();loadedContacts=null;background=null;window=null;overlay=null;anchor=null;}
    String[] teamNumbers(){return loadedContacts!=null?loadedContacts:team.get();}
    CommercialCenter(MainActivity a,CommercialShareFlow flow,BooleanSupplier admin,BooleanSupplier owner,java.util.function.Supplier<String[]> team){
        this.a=a;this.flow=flow;this.current=flow.current;this.admin=admin;this.owner=owner;this.team=team;premium=flow.premium;ui=flow.ui;glass=new CommercialGlass(a,current);
    }
    boolean allowed(int kind){return current.getAsBoolean()&&CommercialCards.allowed(kind,admin.getAsBoolean(),owner.getAsBoolean());}
    String title(int kind){return kind==CommercialCards.PERSONAL?"Mi tarjeta personalizada":kind==CommercialCards.TEAM?"Tarjeta institucional":"Tarjeta Vía Traslados";}
    void toast(String message){Toast.makeText(a,message,Toast.LENGTH_LONG).show();}
    private void focus(float target,boolean animated){
        if(focusAnimator!=null){focusAnimator.cancel();focusAnimator=null;}
        if(background==null)background=a.findViewById(android.R.id.content);
        final View v=background;if(v==null)return;
        java.util.function.Consumer<Float> draw=amount->{focusAmount=amount;if(android.os.Build.VERSION.SDK_INT>=31){float radius=glass.d(2.1f)*amount;v.setRenderEffect(radius>.05f?RenderEffect.createBlurEffect(radius,radius,Shader.TileMode.CLAMP):null);}};
        if(!animated||!ManagementExperience.animations(a)){draw.accept(target);return;}
        focusAnimator=android.animation.ValueAnimator.ofFloat(focusAmount,target);focusAnimator.setDuration(240);
        focusAnimator.setInterpolator(new android.view.animation.PathInterpolator(.22f,.72f,.22f,1f));focusAnimator.addUpdateListener(x->draw.accept((Float)x.getAnimatedValue()));focusAnimator.start();
    }
    private void dismissSoft(){
        if(window==null||closing)return;invalidateRequest();final Dialog d=window;closing=true;
        if(!ManagementExperience.animations(a)){d.dismiss();return;}
        focus(0,true);overlay.animate().alpha(0).setDuration(240).withEndAction(()->{if(d.isShowing())d.dismiss();}).start();
    }
    private Dialog ensureWindow(BooleanSupplier guard){
        if(!guard.getAsBoolean())return null;
        if(window!=null&&window.isShowing()&&!closing)return window;
        if(window!=null)window.dismiss();
        final Dialog d=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
        closing=false;window=d;overlay=new FrameLayout(a);overlay.setBackgroundColor(android.os.Build.VERSION.SDK_INT>=31?0x15072e32:0x26072e32);
        overlay.setOnClickListener(v->dismissSoft());d.setContentView(overlay);d.setCanceledOnTouchOutside(false);
        Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);w.setStatusBarColor(0xff082e39);w.setNavigationBarColor(0xffeefaf7);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
        d.show();if(w!=null)w.setLayout(-1,-1);pages.add(d);focus(1,true);
        Runnable verify=new Runnable(){@Override public void run(){if(!d.isShowing())return;if(a.isFinishing()||a.isDestroyed()||!flow.checkSession()){d.dismiss();return;}pageHandler.postDelayed(this,250);}};
        d.setOnDismissListener(x->{pageHandler.removeCallbacks(verify);pages.remove(d);if(window==d){invalidateRequest();if(background!=null)focus(0,false);background=null;window=null;overlay=null;closing=false;loadedContacts=null;}});
        pageHandler.postDelayed(verify,250);return d;
    }
    Dialog page(String title,String detail,java.util.function.Consumer<LinearLayout> content){return page(title,detail,current,content);}
    Dialog page(String title,String detail,BooleanSupplier guard,java.util.function.Consumer<LinearLayout> content){
        if(!guard.getAsBoolean())return null;
        Dialog d=ensureWindow(guard);if(d==null)return null;invalidateRequest();overlay.removeAllViews();
        LinearLayout panel=glass.panel();panel.setClickable(true);
        LinearLayout head=glass.row();TextView heading=glass.text(title,19,true);head.addView(heading,new LinearLayout.LayoutParams(0,-2,1));View x=glass.glyph("close",CommercialGlass.TEAL);head.addView(x,new LinearLayout.LayoutParams(glass.d(44),glass.d(44)));glass.click(x,"Cerrar ventana",this::dismissSoft);glass.add(panel,head,-2,0);
        if(!detail.isEmpty()){TextView subtitle=glass.text(detail,12,false);subtitle.setTextColor(CommercialGlass.MUTED);glass.add(panel,subtitle,-2,0);}
        LinearLayout body=glass.col();body.setPadding(glass.d(3),0,glass.d(3),glass.d(4));content.accept(body);
        ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));glass.add(panel,scroll,-2,4);
        int width=Math.min(a.getResources().getDisplayMetrics().widthPixels-glass.d(24),glass.d(405));
        overlay.addView(panel,new FrameLayout.LayoutParams(width,-2,Gravity.CENTER));glass.appear(panel,0,6,255);
        final FrameLayout captured=overlay;
        pageHandler.postDelayed(new Runnable(){public void run(){if(window!=d||!d.isShowing()||overlay!=captured||panel.getParent()!=captured)return;if(!guard.getAsBoolean()){d.dismiss();return;}pageHandler.postDelayed(this,250);}},250);
        return d;
    }
    void option(LinearLayout body,String icon,String title,String detail,int[] palette,Runnable run){
        ui.append(body,premium.option(icon,title,detail,palette,()->{if(flow.checkSession())run.run();}),62,7);
    }
    void button(LinearLayout body,String icon,String title,boolean strong,Runnable run){
        ui.append(body,premium.button(icon,title,strong,()->{if(flow.checkSession())run.run();}),48,7);
    }
    void preview(LinearLayout body,Bitmap card,String description,Runnable click){
        ImageView img=new ImageView(a);img.setImageBitmap(card);img.setAdjustViewBounds(true);img.setScaleType(ImageView.ScaleType.FIT_CENTER);img.setContentDescription(description);img.setElevation(ui.dp(3));img.setBackground(CommercialPremiumUi.finish(a,CommercialPremiumUi.LIGHT,15,false));img.setClipToOutline(true);
        if(click!=null)img.setOnClickListener(v->{if(flow.checkSession())click.run();});
        ui.append(body,img,-2,12);
    }
    Dialog open(){return open(null);}
    Dialog open(View anchor){this.anchor=anchor;Dialog d=ensureWindow(current);if(d==null)return null;
        // Wait for window measurement to anchor in the same screen coordinate system.
        if(anchor!=null){FrameLayout frame=overlay;frame.post(()->{if(window==d&&overlay==frame&&d.isShowing())menu("");});}
        else menu(""); // instrumentation and legacy fallback
        return d;
    }
    private int menuWidth(){int width=overlay.getWidth();if(width<=0)width=a.getResources().getDisplayMetrics().widthPixels;return Math.min(glass.d(184),(width-glass.d(26))/2);}
    private int menuTop(){
        if(anchor==null)return glass.d(12);
        int[] at=new int[2],origin=new int[2];anchor.getLocationOnScreen(at);overlay.getLocationOnScreen(origin);
        return Math.max(glass.d(6),at[1]-origin[1]+anchor.getHeight()+glass.d(4));
    }
    void menu(String category){
        if(!flow.checkSession()||window==null||closing)return;
        invalidateRequest();
        overlay.removeAllViews();int width=menuWidth(),top=menuTop();
        LinearLayout main=glass.panel();main.setClickable(true);main.setTag("commercial-menu");
        String[] labels={"Tarjetas","Código QR","NFC","Actividad","Configuración comercial"};
        String[] icons={"contact","qr","nfc","activity","settings"};
        for(int i=0;i<(allowed(CommercialCards.PERSONAL)?5:4);i++){
            final String label=labels[i];final int index=i;
            glass.add(main,glass.option(icons[i],label,category.equals(label),i<3,()->{if(index<3)menu(label);else if(index==3)activity();else configureCommercial();}),56,i==0?0:3);
        }
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,-2,Gravity.TOP|Gravity.RIGHT);p.rightMargin=glass.d(9);p.topMargin=top;overlay.addView(main,p);
        View pointer=new View(a){@Override protected void onDraw(Canvas c){Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xffe9f4f2);Path q=new Path();q.moveTo(0,getHeight());q.lineTo(getWidth()/2f,0);q.lineTo(getWidth(),getHeight());q.close();c.drawPath(q,paint);}};
        FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(glass.d(22),glass.d(11),Gravity.TOP|Gravity.RIGHT);pp.topMargin=top-glass.d(10);pp.rightMargin=glass.d(20);overlay.addView(pointer,pp);
        if(category.isEmpty()){glass.appear(main,0,-5,245);glass.appear(pointer,0,-3,220);return;}
        LinearLayout sub=glass.panel();sub.setClickable(true);sub.setTag("commercial-submenu");
        int offset=category.equals("Tarjetas")?0:category.equals("Código QR")?59:118;
        if(category.equals("Tarjetas")){
            if(allowed(CommercialCards.PERSONAL))glass.add(sub,glass.option("contact","Mi tarjeta personalizada",false,false,()->card(CommercialCards.PERSONAL)),50,0);
            if(allowed(CommercialCards.TEAM))glass.add(sub,glass.option("team","Tarjeta institucional",false,false,()->card(CommercialCards.TEAM)),50,3);
            glass.add(sub,glass.option("send","Tarjeta Vía Traslados",false,false,()->card(CommercialCards.GENERIC)),50,3);
        }else if(category.equals("Código QR")){
            glass.add(sub,glass.option("qr","Mostrar QR",false,false,this::qr),48,0);
            glass.add(sub,glass.option("share","Compartir QR",false,false,this::shareQr),48,3);
        }else{
            glass.add(sub,glass.option("tag","Etiqueta Vía Traslados",false,false,this::nfc),50,0);
            glass.add(sub,glass.option("info","Cómo funciona",false,false,this::nfcHelp),50,3);
        }
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(width,-2,Gravity.TOP|Gravity.RIGHT);sp.rightMargin=width+glass.d(13);sp.topMargin=top+glass.d(offset);overlay.addView(sub,sp);glass.appear(sub,8,0,235);
        View connector=new View(a){@Override protected void onDraw(Canvas c){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float w=getWidth(),h=getHeight();p.setShader(new LinearGradient(0,0,w,0,new int[]{0xffa9d1ca,0xff81e6d4},null,Shader.TileMode.CLAMP));Path q=new Path();q.moveTo(0,0);q.cubicTo(w*.30f,h*.40f,w*.70f,h*.40f,w,0);q.lineTo(w,h);q.cubicTo(w*.70f,h*.60f,w*.30f,h*.60f,0,h);q.close();c.drawPath(q,p);}};
        connector.setTag("commercial-connector");FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(glass.d(13),glass.d(21),Gravity.TOP|Gravity.RIGHT);cp.rightMargin=width+glass.d(2);cp.topMargin=top+glass.d(offset+22);overlay.addView(connector,cp);glass.appear(connector,4,0,210);
    }
    void shareQr(){try{if(allowed(CommercialCards.GENERIC)){android.content.Intent intent=flow.cardAttachment(flow.officialQr(),CommercialShareFlow.WEB);closeAll();flow.chooser(intent,"Compartir QR");flow.record("QR · Selector abierto");}}catch(Exception e){toast("No se pudo compartir el QR.");}}
    void activity(){page("Actividad comercial","Acciones locales · no confirma entregas",body->flow.historyContent(body));}
    void nfcHelp(){page("Cómo funciona NFC","Compartí Vía Traslados",body->{ui.line(body,"Programá una etiqueta física compatible con la web. El pasajero podrá leerla con su teléfono. Para compartir directamente entre teléfonos usá QR o Compartir.",13,CommercialPremiumUi.INK,false);glass.tiles(body,glass.tile("nfc","Preparar etiqueta",this::nfc),glass.tile("qr","Mostrar QR",this::qr));});}
    Bitmap make(int kind)throws Exception{
        if(!allowed(kind))throw new SecurityException();
        return CommercialCards.make(flow,flow.officialQr(),kind,kind==CommercialCards.TEAM?teamNumbers():null);
    }
    void card(int kind){
        if(!allowed(kind)){toast("Tu sesión ya no permite usar esta tarjeta.");return;}
        if(kind==CommercialCards.TEAM&&teamNumbers().length!=2){
            contacts(null,contacts->{
                if(!allowed(kind)){toast("Tu sesión ya no permite usar esta tarjeta.");return;}
                if(contacts==null){page("Tarjeta institucional","Contactos comerciales no disponibles",()->allowed(kind),body->{ui.line(body,"No se pudo consultar el servidor. No se utilizarán teléfonos sin verificar.",13,CommercialPremiumUi.INK,false);glass.tiles(body,glass.tile("refresh","Reintentar",()->card(kind)),glass.tile("send","Tarjeta Vía",()->card(CommercialCards.GENERIC)));});return;}
                if(contacts.length!=2){if(owner.getAsBoolean())configureTeam();else toast("La presentación institucional no está disponible por el momento.");return;}
                loadedContacts=contacts;card(kind);
            });return;
        }
        if(kind==CommercialCards.PERSONAL&&a.commercialPhoneNeedsConfirmation()){closeAll();flow.confirmPhone(null,true);return;}
        try{
            Bitmap image=make(kind);
            page(title(kind),kind==CommercialCards.PERSONAL?"Tu presentación personal de Vía Traslados":"Reservá tu viaje con anticipación",()->allowed(kind),body->{
                preview(body,image,"Tarjeta Vía Traslados con QR institucional",this::qr);
                java.util.ArrayList<View> actions=new java.util.ArrayList<>();
                View whatsapp=glass.tile("whatsapp","WhatsApp",()->sendDirect(kind,image,defaultMessage(kind)));
                // Keep optional editing without adding a second mandatory WhatsApp tap.
                whatsapp.setOnLongClickListener(v->{if(allowed(kind)){sendCard(kind,image);return true;}return false;});
                actions.add(whatsapp);
                actions.add(glass.tile("download","Guardar",()->{if(allowed(kind))flow.download(image,null,false,()->allowed(kind));}));
                actions.add(glass.tile("qr","QR",this::qr));
                actions.add(glass.tile("share","Compartir",()->{if(allowed(kind)){try{android.content.Intent intent=flow.cardAttachment(image,CommercialShareFlow.MESSAGE);handoff(()->flow.chooser(intent,"Compartir tarjeta"));flow.record("Tarjeta · Selector abierto");}catch(Exception e){toast("No se pudo compartir.");}}}));
                if(kind==CommercialCards.PERSONAL){
                    actions.add(glass.tile("nfc","NFC",()->{if(allowed(kind)){closeAll();CommercialNfc.open(a,()->allowed(kind),CommercialNfc.personalMessage(flow),true);}}));
                    actions.add(glass.tile("contact","VCF",()->{if(allowed(kind)){handoff(()->flow.sendRich(flow.photo(null),true));}}));
                }else if(kind==CommercialCards.GENERIC)actions.add(glass.tile("nfc","NFC",this::nfc));
                glass.tiles(body,actions.toArray(new View[0]));
            });
        }catch(Exception e){toast(kind==CommercialCards.TEAM?"No se encontraron los dos números comerciales completos. Actualizá los datos y volvé a intentar.":"No se pudo preparar la tarjeta. Revisá tu contacto.");}
    }
    private String defaultMessage(int kind){return kind==CommercialCards.PERSONAL?"¡Hola! Soy "+CommercialShareFlow.firstName(flow.name)+", de Vía Traslados.":CommercialShareFlow.MESSAGE;}
    private void sendDirect(int kind,Bitmap image,String message){
        if(!allowed(kind)){toast("Tu sesión ya no permite usar esta tarjeta.");return;}
        handoff(()->flow.send(image,null,false,message));
    }
    private void handoff(Runnable launch){
        // MainActivity.onPause closes the commercial window when an external
        // activity actually takes over. Do not hide it before attempting launch.
        final Dialog source=window;
        launch.run();
        if(source!=null)pageHandler.postDelayed(()->{
            if(window==source&&source.isShowing()&&source.getWindow()!=null
                    &&source.getWindow().getDecorView().hasWindowFocus()){
                android.util.Log.w("ViaCommercial","handoff: commercial window still focused");
                flow.record("Envío · No se observó apertura externa");
                toast("Si no se abrió WhatsApp, probá Compartir o Guardar. La tarjeta sigue disponible.");
            }
        },2200);
    }
    void sendCard(int kind,Bitmap image){
        if(!allowed(kind)){toast("Tu sesión ya no permite usar esta tarjeta.");return;}
        page("Enviar tarjeta","Editá el mensaje antes de compartir",()->allowed(kind),body->{
            EditText msg=new EditText(a);msg.setTextSize(13);msg.setTextColor(CommercialPremiumUi.INK);msg.setMinLines(2);msg.setMaxLines(4);
            msg.setText(defaultMessage(kind));msg.setContentDescription("Mensaje de la tarjeta");glass.add(body,msg,-2,6);
            glass.tiles(body,glass.tile("whatsapp","WhatsApp",()->sendDirect(kind,image,msg.getText().toString())),glass.tile("close","Volver",()->card(kind)));
        });
    }
    void configureCommercial(){
        if(!allowed(CommercialCards.PERSONAL))return;
        page("Configuración comercial","Acceso exclusivo del fundador",()->allowed(CommercialCards.PERSONAL),body->{
            button(body,"contact","Contactos comerciales",false,this::configureTeam);
            button(body,"settings","Acceso de pasajeros",true,this::configurePassengerAccess);
        });
    }
    void configurePassengerAccess(){
        if(!allowed(CommercialCards.PERSONAL))return;
        Dialog source=page("Acceso de pasajeros","Consultando política segura del servidor…",()->allowed(CommercialCards.PERSONAL),body->{});
        final long request=revision;
        a.requestPassengerAccess(null,result->{
            if(window!=source||revision!=request||closing||!allowed(CommercialCards.PERSONAL))return;
            showPassengerAccess(result);
        });
    }
    void showPassengerAccess(org.json.JSONObject data){
        if(!allowed(CommercialCards.PERSONAL))return;
        page("Acceso de pasajeros","La configuración se aplica en el servidor.",()->allowed(CommercialCards.PERSONAL),body->{
            if(data==null){ui.line(body,"No se pudo verificar la política. No se aplicaron cambios.",13,CommercialPremiumUi.INK,false);button(body,"refresh","Reintentar",true,this::configurePassengerAccess);return;}
            boolean guest="guest_uy".equals(data.optString("mode"));
            boolean ready=data.optBoolean("guestReady",false);
            ui.line(body,guest?"Activo: acceso flexible · Uruguay":"Activo: registro obligatorio",15,CommercialPremiumUi.INK,true);
            ui.line(body,"Con invitados habilitados, los pasajeros con IP de Uruguay pueden elegir entre ingresar con su cuenta o viajar sin registrarse. Desde el exterior se exige registro.",13,CommercialPremiumUi.INK,false);
            if(!ready)ui.line(body,"El modo invitado aún no está disponible en el servidor.",12,CommercialPremiumUi.INK,false);
            if(guest||ready)button(body,"settings",guest?"Exigir registro":"Permitir invitados de Uruguay",true,()->{
                if(!allowed(CommercialCards.PERSONAL))return;
                String mode=guest?"registered":"guest_uy";
                page("Confirmar modalidad",guest?"Se exigirá registro para nuevas solicitudes.":"Los pasajeros con IP de Uruguay podrán elegir entre registrarse o solicitar como invitados.",()->allowed(CommercialCards.PERSONAL),confirmation->{
                    button(confirmation,"settings","Confirmar cambio",true,()->{
                        if(!allowed(CommercialCards.PERSONAL))return;
                        Dialog pending=page("Acceso de pasajeros","Guardando y verificando política…",()->allowed(CommercialCards.PERSONAL),b->{});
                        final long request=revision;
                        a.requestPassengerAccess(mode,result->{
                            if(window!=pending||revision!=request||closing||!allowed(CommercialCards.PERSONAL))return;
                            if(result==null){toast("No se confirmó el cambio. Consultá el estado nuevamente.");configurePassengerAccess();return;}
                            a.requestPassengerAccess(null,verified->{
                                if(window!=pending||revision!=request||closing||!allowed(CommercialCards.PERSONAL))return;
                                if(verified==null||!mode.equals(verified.optString("mode"))||("guest_uy".equals(mode)&&!verified.optBoolean("guestReady",false))){
                                    toast("El servidor no confirmó la modalidad solicitada. Consultá el estado nuevamente.");
                                    configurePassengerAccess();return;
                                }
                                showPassengerAccess(verified);
                            });
                        });
                    });
                    button(confirmation,"close","Cancelar cambio",false,()->showPassengerAccess(data));
                });
            });
            button(body,"refresh","Actualizar estado",false,this::configurePassengerAccess);
        });
    }
    void configureTeam(){
        if(!allowed(CommercialCards.PERSONAL)){toast("Solo el fundador puede configurar estos contactos.");return;}
        contacts(null,contacts->{
            if(!allowed(CommercialCards.PERSONAL)){toast("Solo el fundador puede configurar estos contactos.");return;}
            if(contacts==null){page("Contactos comerciales","No se pudo consultar el servidor",()->allowed(CommercialCards.PERSONAL),body->{ui.line(body,"La configuración debe estar disponible en el servidor antes de guardar los teléfonos del equipo.",13,CommercialPremiumUi.INK,false);glass.tiles(body,glass.tile("refresh","Reintentar",this::configureTeam),glass.tile("close","Cerrar",this::dismissSoft));});return;}
            page("Contactos comerciales","Indicá únicamente los números destinados a las tarjetas del equipo.",()->allowed(CommercialCards.PERSONAL),body->{
                final EditText first=new EditText(a),second=new EditText(a);
                for(EditText field:new EditText[]{first,second}){field.setInputType(android.text.InputType.TYPE_CLASS_PHONE);field.setTextColor(CommercialPremiumUi.INK);field.setSingleLine(true);field.setHint("+598 9…");ui.append(body,field,48,10);}
                first.setContentDescription("Primer teléfono comercial");second.setContentDescription("Segundo teléfono comercial");
                if(contacts.length==2){first.setText(contacts[0]);second.setText(contacts[1]);}
                ui.line(body,"Estos dos números aparecerán sin nombres personales en la tarjeta del equipo. No cambian los teléfonos de inicio de sesión.",12,CommercialPremiumUi.INK,false);
                button(body,"contact","Guardar teléfonos comerciales",true,()->{
                    if(!allowed(CommercialCards.PERSONAL)){toast("Solo el fundador puede configurar estos contactos.");return;}
                    String x=CommercialShareFlow.teamPhone(first.getText().toString()),y=CommercialShareFlow.teamPhone(second.getText().toString());
                    if(x.isEmpty()||y.isEmpty()||x.equals(y)){toast("Ingresá dos celulares uruguayos distintos (09… o +598 9…).");return;}
                    contacts(new String[]{x,y},saved->{
                        if(!allowed(CommercialCards.PERSONAL)){toast("Solo el fundador puede configurar estos contactos.");return;}
                        if(saved==null||saved.length!=2){toast("No se pudo guardar la configuración.");return;}
                        loadedContacts=saved;toast("Contactos comerciales guardados.");card(CommercialCards.TEAM);
                    });
                });
            });
        });
    }
    void nearby(int kind){
        if(!allowed(kind)){toast("Tu sesión ya no permite usar esta tarjeta.");return;}
        try{android.content.Intent intent=flow.cardAttachment(make(kind),CommercialShareFlow.MESSAGE);closeAll();flow.chooser(intent,"Compartir cerca");flow.record("Compartir tarjeta");}
        catch(Exception e){toast("No se pudo compartir la tarjeta.");}
    }
    void qr(){
        if(!flow.checkSession())return;
        try{
            Bitmap original=flow.officialQr();
            page("Reservá tu viaje","Escaneá el código con la cámara de tu teléfono",body->{
                ImageView img=new ImageView(a);img.setImageBitmap(original);img.setScaleType(ImageView.ScaleType.FIT_CENTER);img.setContentDescription("QR oficial a viatraslados.com");img.setBackgroundColor(Color.WHITE);ui.append(body,img,238,8);
                ui.line(body,"viatraslados.com",19,CommercialPremiumUi.INK,true);
                glass.tiles(body,glass.tile("share","Compartir",this::shareQr),glass.tile("download","Guardar",()->flow.download(original,null,false)),glass.tile("globe","Abrir web",()->{
                    try{closeAll();a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(CommercialShareFlow.WEB)));}
                    catch(RuntimeException unavailable){toast("No se pudo abrir viatraslados.com. Revisá tu navegador.");}
                }));
            });
        }catch(Exception e){toast("QR institucional no disponible.");}
    }
    void nfc(){
        if(!flow.checkSession())return;
        closeAll();CommercialNfc.open(a,()->allowed(CommercialCards.GENERIC),CommercialNfc.publicMessage(),false);
    }
}
