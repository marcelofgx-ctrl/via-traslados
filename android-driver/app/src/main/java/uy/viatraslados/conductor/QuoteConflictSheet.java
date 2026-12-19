package uy.viatraslados.conductor;

import android.app.Dialog;
import android.widget.LinearLayout;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Scoped to the driver's own overlaps. No passenger, contact or route data in the notice. */
final class QuoteConflictSheet {
    private QuoteConflictSheet() {}

    static Dialog show(MainActivity activity, List<JSONObject> items, Consumer<String> open) {
        RequestsPremiumUi ui = new RequestsPremiumUi(activity);
        LinearLayout body = ui.col();
        Dialog[] sheet = new Dialog[1];
        DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM yyyy", new Locale("es","UY"));
        for (JSONObject row : items) {
            String id = row.optString("id");
            String status = row.optString("status");
            boolean offer = "quoted".equals(status);
            LinearLayout card = ui.col();
            card.setPadding(ui.dp(12),ui.dp(12),ui.dp(12),ui.dp(12));
            ui.surface(card,false,17,1);
            String label = offer ? "Cotización pendiente de aceptación" :
                "requested".equals(status) ? "Solicitud asignada" : MainActivity.statusName(status);
            card.addView(ui.chip(label,0xff814600,0xffffefcd));
            ui.gap(card,6);
            ui.line(card,LocalDate.parse(row.optString("date")).format(format)+" · "+row.optString("time"),18,RequestsPremiumUi.INK,true);
            ui.line(card,id,13,RequestsPremiumUi.GREEN,true);
            if (offer) {
                ui.gap(card,5);
                ui.line(card,"El pasajero todavía no aceptó. Esta oferta ya ocupa un lugar en tu agenda.",13,RequestsPremiumUi.MUTED,false);
            }
            ui.gap(card,9);
            LinearLayout button = ui.action("document",offer ? "Ver cotización" : "Ver traslado",true,()->{
                if (sheet[0] == null || !sheet[0].isShowing()) return;
                sheet[0].dismiss();
                open.accept(id);
            });
            button.setTag("view-conflict-"+id);
            ui.append(card,button,46,0);
            ui.append(body,card,-2,8);
        }
        if (items.isEmpty()) {
            ui.line(body,"La agenda cambió o el cruce ya no aparece en la lista. Revisá las ofertas y los viajes antes de reintentar.",14,RequestsPremiumUi.INK,false);
        } else {
            ui.line(body,"Cerrá este aviso para seguir editando. Si abrís el detalle, salís de esta propuesta.",12,RequestsPremiumUi.MUTED,false);
        }
        sheet[0] = ui.sheet("Cruce de horario","La propuesta no se envió. Horarios de Uruguay.",body);
        return sheet[0];
    }
}
