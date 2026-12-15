package uy.viatraslados.conductor;

import android.app.AlertDialog;
import android.content.Intent;
import android.nfc.*;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;
import android.provider.Settings;
import android.widget.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Write only explicit, standard NDEF records; never simulate delivery. */
final class CommercialNfc {
    static NdefMessage publicMessage(){
        return new NdefMessage(new NdefRecord[]{NdefRecord.createUri(CommercialShareFlow.WEB)});
    }
    static NdefMessage personalMessage(CommercialShareFlow flow){
        if(!CommercialShareFlow.validContact(flow.name,flow.phone))throw new IllegalArgumentException("Contacto inválido");
        return new NdefMessage(new NdefRecord[]{
            NdefRecord.createUri("https://wa.me/"+flow.phone.substring(1)),
            NdefRecord.createMime("text/x-vcard",CommercialShareFlow.compactVcf(flow.name,flow.phone).getBytes(java.nio.charset.StandardCharsets.UTF_8))
        });
    }
    static void open(MainActivity a,BooleanSupplier current,NdefMessage payload,boolean personal){
        if(!current.getAsBoolean()){Toast.makeText(a,"Revisá la sesión y los permisos.",Toast.LENGTH_LONG).show();return;}
        final NfcAdapter adapter;
        try{
            adapter=NfcAdapter.getDefaultAdapter(a);
            if(adapter==null){a.watchCommercialPrompt(new AlertDialog.Builder(a).setTitle("NFC no disponible").setMessage("Este teléfono no tiene lector NFC. Podés mostrar el QR o compartir la tarjeta.").setPositiveButton("Entendido",null).show(),current);return;}
            if(!adapter.isEnabled()){
                a.watchCommercialPrompt(new AlertDialog.Builder(a).setTitle("Activar NFC").setMessage("Activá NFC en los ajustes del teléfono y volvé a esta pantalla.").setNegativeButton("Cancelar",null).setPositiveButton("Abrir ajustes",(d,w)->{
                    if(!current.getAsBoolean()){Toast.makeText(a,"La sesión cambió.",Toast.LENGTH_LONG).show();return;}
                    try{a.startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));}
                    catch(RuntimeException e){Toast.makeText(a,"Abrí Ajustes y activá NFC manualmente.",Toast.LENGTH_LONG).show();}
                }).show(),current);return;
            }
        }catch(RuntimeException denied){Toast.makeText(a,"No se pudo acceder a NFC. Revisá los permisos del teléfono.",Toast.LENGTH_LONG).show();return;}
        AtomicBoolean active=new AtomicBoolean(false),busy=new AtomicBoolean(false);
        CommercialPremiumUi premium=new CommercialPremiumUi(a);RequestsPremiumUi ui=premium.ui;
        LinearLayout body=ui.col();body.setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(8));
        ui.line(body,personal?"Escribir contacto en etiqueta NFC":"Prepará tu etiqueta NFC",20,CommercialPremiumUi.INK,true);
        ui.line(body,personal?"La etiqueta abrirá tu WhatsApp. Incluye un contacto básico adicional que algunos lectores pueden importar. No contiene foto.":"Acercá una tarjeta o etiqueta NFC física compatible. El pasajero podrá abrir viatraslados.com desde su teléfono.",13,CommercialPremiumUi.INK,false);
        ui.line(body,"Se reemplazará el contenido existente de la etiqueta. La etiqueta debe ser compatible y regrabable.",12,CommercialPremiumUi.INK,false);
        TextView status=ui.text("Lista para configurar",14,CommercialPremiumUi.GREEN,true);
        ui.append(body,status,-2,12);
        AlertDialog dialog=new AlertDialog.Builder(a).setView(body).setNegativeButton("Cerrar",null).create();
        ui.append(body,premium.button("nfc","Escribir etiqueta NFC",true,()->{
            if(!current.getAsBoolean()){dialog.dismiss();Toast.makeText(a,"La sesión cambió.",Toast.LENGTH_LONG).show();return;}
            if(active.get()){status.setText("El lector está activo. Acercá la etiqueta o tocá Cerrar.");return;}
            active.set(true);status.setText("Acercá la etiqueta a la parte trasera del teléfono…");
            try{adapter.enableReaderMode(a,tag->{
                if(!active.get()||!current.getAsBoolean()||!busy.compareAndSet(false,true))return;
                String result;boolean verified=false,formatting=false;
                try{
                    Ndef ndef=Ndef.get(tag);
                    if(ndef==null){
                        NdefFormatable form=NdefFormatable.get(tag);
                        if(form==null)throw new java.io.IOException("Etiqueta no compatible");
                        try{form.connect();if(!active.get()||!current.getAsBoolean())throw new java.io.IOException("Operación cancelada");form.format(payload);}finally{try{form.close();}catch(Exception ignored){}}
                        formatting=true;result="Etiqueta formateada. Retirala y volvé a acercarla para verificar.";
                    }else{
                        try{ndef.connect();
                            if(!ndef.isWritable())throw new java.io.IOException("Etiqueta de solo lectura");
                            if(ndef.getMaxSize()<payload.toByteArray().length)throw new java.io.IOException("Capacidad insuficiente");
                            NdefMessage previous=ndef.getNdefMessage();
                            if(!active.get()||!current.getAsBoolean())throw new java.io.IOException("Operación cancelada");
                            if(previous==null||!Arrays.equals(previous.toByteArray(),payload.toByteArray()))ndef.writeNdefMessage(payload);
                            NdefMessage read=ndef.getNdefMessage();
                            verified=read!=null&&Arrays.equals(read.toByteArray(),payload.toByteArray());
                            if(!verified)throw new java.io.IOException("No se pudo verificar la escritura");
                        }finally{try{ndef.close();}catch(Exception ignored){}}
                        result="Etiqueta escrita y verificada. Probala con otro teléfono.";
                    }
                }catch(Exception ex){result="No se completó: "+(ex.getMessage()==null?"volvé a acercar la etiqueta":ex.getMessage());}
                final String report=result;final boolean stop=verified||!formatting;
                a.runOnUiThread(()->{
                    busy.set(false);
                    if(!dialog.isShowing()||!active.get()||!current.getAsBoolean())return;
                    status.setText(report);
                    if(stop){active.set(false);try{adapter.disableReaderMode(a);}catch(Exception ignored){}}
                });
            },NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B|NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V,null);}
            catch(Exception e){active.set(false);status.setText("No se pudo iniciar NFC.");}
        }),48,12);
        dialog.setOnDismissListener(d->{active.set(false);try{adapter.disableReaderMode(a);}catch(Exception ignored){}});
        dialog.show();
        a.watchCommercialPrompt(dialog,current);
    }
}
