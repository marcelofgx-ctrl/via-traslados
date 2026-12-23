package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.List;

/** Unwired by default; only a separately configured synthetic QA provider can enable it. */
final class MobilityQaUi {
    private static final boolean QA_ENABLED = false;
    static final String ACTION = "uy.viatraslados.conductor.MOBILITY_QA_DETAIL";
    static final String RECIPIENT = "mobility_qa_recipient", REQUEST = "mobility_qa_request";
    interface Provider { MobilityRepositoryQa repository(); }
    private static Provider provider;
    private static WeakReference<AlertDialog> active = new WeakReference<>(null);
    static void close(Activity activity) {
        AlertDialog dialog = active.get();
        if (dialog != null && dialog.getOwnerActivity() == activity) dialog.dismiss();
    }
    static void configure(boolean production, Provider candidate) {
        if (QA_ENABLED && !production) provider = candidate;
    }
    static boolean available(boolean production, MobilityQa.Actor actor) {
        return QA_ENABLED && !production && provider != null && actor != null
            && actor.valid();
    }
    static void open(Activity activity, boolean production, MobilityQa.Session session, String requestId) {
        MobilityQa.Actor actor = session.current();
        if (!available(production, actor)) return;
        Provider current = provider;
        try {
            MobilityRepositoryQa.Result<List<MobilityRepositoryQa.Row>> result = current.repository().list();
            if (!actor.sameSession(session.current()) || result.outcome != MobilityRepositoryQa.Outcome.OK) return;
            List<MobilityRepositoryQa.Row> rows = result.value;
            if (requestId != null) {
                for (MobilityRepositoryQa.Row row : rows) {
                    if (requestId.equals(row.id)) {
                        if (!actor.verifiedAdmin) {
                            new AlertDialog.Builder(activity).setTitle("Movilidad personalizada · QA")
                                .setMessage("Estado: " + row.status).setPositiveButton("Cerrar",null).show();
                            return;
                        }
                        MobilityRepositoryQa.Result<MobilityRepositoryQa.Detail> detail = current.repository().detail(row.id);
                        if (detail.outcome == MobilityRepositoryQa.Outcome.OK && same(production,session,actor,current))
                            detail(activity, production, session, actor, current, row, detail.value);
                        return;
                    }
                }
                return;
            }
            LinearLayout body = column(activity);
            AlertDialog[] list = new AlertDialog[1];
            for (MobilityRepositoryQa.Row row : rows) {
                Button item = button(activity, "Movilidad personalizada · " + row.status);
                item.setOnClickListener(v -> {
                    if (same(production, session, actor, current)) {
                        list[0].dismiss();
                        open(activity, production, session, row.id);
                    }
                });
                body.addView(item);
            }
            if (body.getChildCount() == 0) body.addView(label(activity, "Sin solicitudes disponibles."));
            Button refresh = button(activity, "Actualizar");
            body.addView(refresh);
            AlertDialog dialog = dialog(activity, "Movilidad personalizada · QA", body);
            list[0] = dialog;
            refresh.setOnClickListener(v -> {
                dialog.dismiss();
                if (same(production, session, actor, current)) open(activity, production, session, null);
            });
        } catch (Exception ignored) {
            new AlertDialog.Builder(activity).setMessage("No se pudieron cargar las solicitudes QA.")
                .setPositiveButton("Cerrar", null).show();
        }
    }
    static void openIntent(Activity activity, boolean production, MobilityQa.Session session, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        MobilityQa.Actor actor = session.current();
        if (!available(production, actor) || !actor.id.equals(intent.getStringExtra(RECIPIENT))) return;
        String id = intent.getStringExtra(REQUEST);
        if (id == null || id.trim().isEmpty()) return;
        intent.setAction(null);
        open(activity, production, session, id);
    }
    private static boolean same(boolean production, MobilityQa.Session session, MobilityQa.Actor original, Provider expected) {
        MobilityQa.Actor current = session.current();
        return available(production, current) && provider == expected && original.sameSession(current);
    }
    private static void detail(Activity activity, boolean production, MobilityQa.Session session,
                               MobilityQa.Actor actor, Provider current, MobilityRepositoryQa.Row row,
                               MobilityRepositoryQa.Detail detail) {
        if (!same(production, session, actor, current)) return;
        LinearLayout body = column(activity);
        AlertDialog[] window = new AlertDialog[1];
        MobilityRepositoryQa.Quote existing=detail.quote;
        body.addView(label(activity, "Movilidad personalizada · " + detail.mode
            + "\nInicio: " + detail.start + "\nFin: " + detail.end + "\nRecogida: " + detail.origin
            + "\nPasajeros: " + detail.passengers + " · Valijas: " + detail.bags
            + "\nItinerario: " + (detail.itinerary==null?"Pendiente":detail.itinerary)
            + "\nCotización: " + (existing==null?"Pendiente":existing.price+" UYU · "+existing.duration+" min"
                + "\nKm incluidos: " + (existing.km==null?"No informado":existing.km)
                + "\nTiempo extra: " + existing.extraTime + "\nKm extra: " + existing.extraKm
                + "\nNotas: " + existing.notes)                 + "\nEstado: " + detail.status));
        EditText first = new EditText(activity);
        if (MobilityRepositoryQa.permitted(row, MobilityRepositoryQa.Action.QUOTE)) {
            EditText duration=new EditText(activity), km=new EditText(activity), time=new EditText(activity),
                distance=new EditText(activity), notes=new EditText(activity);
            first.setHint("Precio UYU"); duration.setHint("Minutos incluidos"); km.setHint("Km incluidos (opcional)");
            time.setHint("Condiciones tiempo extra"); distance.setHint("Condiciones km extra"); notes.setHint("Notas (opcional)");
            body.addView(first); body.addView(duration); body.addView(km); body.addView(time); body.addView(distance); body.addView(notes);
            action(activity, body, "Cotizar", () -> {
                try { return new MobilityRepositoryQa.Quote(Integer.parseInt(first.getText().toString().trim()),
                    Integer.parseInt(duration.getText().toString().trim()),km.getText().toString().trim().isEmpty()?null:
                    Integer.valueOf(km.getText().toString().trim()),time.getText().toString(),distance.getText().toString(),notes.getText().toString()); }
                catch (NumberFormatException e) { return null; }
            }, ()->null, MobilityRepositoryQa.Action.QUOTE, production, session, actor, current, row, detail, window);
        }
        if (MobilityRepositoryQa.permitted(row, MobilityRepositoryQa.Action.ASSIGN)) {
            first.setHint("Identificador del conductor QA"); body.addView(first);
            action(activity, body, "Asignar", ()->null, ()->first.getText().toString().trim(),
                MobilityRepositoryQa.Action.ASSIGN, production, session, actor, current, row, detail, window);
        }
        if (MobilityRepositoryQa.permitted(row, MobilityRepositoryQa.Action.CONFIRM))
            action(activity, body, "Confirmar", ()->null, ()->null, MobilityRepositoryQa.Action.CONFIRM,
                production, session, actor, current, row, detail, window);
        if (MobilityRepositoryQa.permitted(row, MobilityRepositoryQa.Action.CANCEL))
            action(activity, body, "Cancelar", ()->null, ()->null, MobilityRepositoryQa.Action.CANCEL,
                production, session, actor, current, row, detail, window);
        window[0] = dialog(activity, "Detalle QA", body);
    }
    interface QuoteFactory { MobilityRepositoryQa.Quote create(); }
    interface DriverFactory { String create(); }
    private static void action(Activity activity, LinearLayout body, String label, QuoteFactory quote, DriverFactory driver,
                               MobilityRepositoryQa.Action operation,
                               boolean production, MobilityQa.Session session, MobilityQa.Actor actor,
                               Provider current, MobilityRepositoryQa.Row row, MobilityRepositoryQa.Detail detail, AlertDialog[] window) {
        Button action = button(activity, label);
        body.addView(action);
        action.setOnClickListener(v -> {
            if (!same(production, session, actor, current)) return;
            action.setEnabled(false);
            MobilityRepositoryQa.Result<MobilityRepositoryQa.Detail> result =
                current.repository().perform(row,detail,operation,quote.create(),driver.create());
            action.setEnabled(true);
            if (!same(production, session, actor, current)) return;
            if (result.outcome == MobilityRepositoryQa.Outcome.OK) {
                window[0].dismiss();
                open(activity, production, session, null);
                return;
            }
            new AlertDialog.Builder(activity).setMessage("Resultado QA: " + result.outcome)
                .setPositiveButton("Cerrar", null).show();
        });
    }
    private static LinearLayout column(Activity activity) {
        LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(16 * activity.getResources().getDisplayMetrics().density);
        view.setPadding(padding, padding, padding, padding);
        return view;
    }
    private static TextView label(Activity activity, String text) {
        TextView view = new TextView(activity); view.setText(text); view.setTextColor(Color.rgb(24,44,48)); view.setTextSize(15); return view;
    }
    private static Button button(Activity activity, String text) {
        Button view = new Button(activity); view.setText(text); return view;
    }
    private static AlertDialog dialog(Activity activity, String title, View content) {
        ScrollView scroll = new ScrollView(activity); scroll.addView(content);
        AlertDialog result = new AlertDialog.Builder(activity).setTitle(title).setView(scroll)
            .setNegativeButton("Cerrar", null).create();
        result.setOwnerActivity(activity);
        active = new WeakReference<>(result);
        result.show(); return result;
    }
}
