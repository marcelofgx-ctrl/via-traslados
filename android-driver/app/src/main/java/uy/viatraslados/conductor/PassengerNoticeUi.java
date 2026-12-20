package uy.viatraslados.conductor;

import android.app.Dialog;
import android.view.Gravity;
import android.widget.TextView;

/** Optional after-save notification: no mutation, network access or automatic delivery. */
final class PassengerNoticeUi {
    private PassengerNoticeUi(){}
    static Dialog offer(MainActivity a,boolean quote,Runnable prepare){
        PremiumUpdateDialog ui=new PremiumUpdateDialog(a,quote?"Propuesta enviada":"Estado actualizado",
            quote?"La cotización ya está registrada.":"El cambio ya está registrado.","check");
        ui.card.setTag("passenger-notice-prompt");
        ui.centeredChip("Guardado correctamente",false);
        ui.gap(ui.body,12);
        TextView text=ui.label(quote?"¿Querés compartir la tarjeta de cotización con el pasajero por WhatsApp?":
            "¿Querés compartir la tarjeta de estado con el pasajero por WhatsApp?",15,PremiumUpdateDialog.INK,true);
        text.setGravity(Gravity.CENTER);ui.body.addView(text);
        ui.gap(ui.body,8);
        TextView note=ui.label("Es opcional. La reserva y sus comunicaciones habituales no se modifican.",13,PremiumUpdateDialog.MUTED,false);
        note.setGravity(Gravity.CENTER);ui.body.addView(note);
        ui.buttons("Ahora no",null,"Ver tarjeta",prepare);
        ui.show();return ui.dialog;
    }
}
