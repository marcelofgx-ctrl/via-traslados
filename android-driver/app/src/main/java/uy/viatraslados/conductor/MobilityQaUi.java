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
    interface Provider {
        List<MobilityQa.Request> list() throws Exception;
        MobilityQa.Transport transport();
    }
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
            && actor.valid() && actor.verifiedAdmin;
    }
    static void open(Activity activity, boolean production, MobilityQa.Session session, String requestId) {
        MobilityQa.Actor actor = session.current();
        if (!available(production, actor)) return;
        Provider current = provider;
        try {
            List<MobilityQa.Request> rows = current.list();
            if (!actor.sameSession(session.current()) || rows == null) return;
            if (requestId != null) {
                for (MobilityQa.Request row : rows) {
                    if (row != null && requestId.equals(row.id) && MobilityQa.visible(actor, row)) {
                        detail(activity, production, session, actor, current, row);
                        return;
                    }
                }
                return;
            }
            LinearLayout body = column(activity);
            AlertDialog[] list = new AlertDialog[1];
            for (MobilityQa.Request row : rows) {
                if (!MobilityQa.visible(actor, row)) continue;
                Button item = button(activity, "Movilidad personalizada · " + row.modality + " · " + row.state);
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
                               MobilityQa.Actor actor, Provider current, MobilityQa.Request row) {
        if (!same(production, session, actor, current)) return;
        LinearLayout body = column(activity);
        AlertDialog[] window = new AlertDialog[1];
        body.addView(label(activity, MobilityQa.detail(actor, row)));
        EditText first = new EditText(activity), second = new EditText(activity);
        if (MobilityQa.allowed(actor, row, MobilityQa.Action.QUOTE)) {
            first.setHint("Cotización humana"); second.setHint("Condiciones"); body.addView(first); body.addView(second);
            action(activity, body, "Cotizar", () -> MobilityQa.Command.quote(first.getText().toString(), second.getText().toString()),
                production, session, actor, current, row, window);
        }
        if (MobilityQa.allowed(actor, row, MobilityQa.Action.ASSIGN)) {
            first.setHint("Identificador del conductor QA"); body.addView(first);
            action(activity, body, "Asignar", () -> MobilityQa.Command.assign(first.getText().toString()),
                production, session, actor, current, row, window);
        }
        if (MobilityQa.allowed(actor, row, MobilityQa.Action.CONFIRM))
            action(activity, body, "Confirmar", MobilityQa.Command::confirm, production, session, actor, current, row, window);
        window[0] = dialog(activity, "Detalle QA", body);
    }
    interface CommandFactory { MobilityQa.Command create(); }
    private static void action(Activity activity, LinearLayout body, String label, CommandFactory factory,
                               boolean production, MobilityQa.Session session, MobilityQa.Actor actor,
                               Provider current, MobilityQa.Request row, AlertDialog[] window) {
        Button action = button(activity, label);
        body.addView(action);
        action.setOnClickListener(v -> {
            if (!same(production, session, actor, current)) return;
            action.setEnabled(false);
            MobilityQa.Result result;
            try {
                MobilityQa.Request latest = null;
                for (MobilityQa.Request candidate : current.list()) {
                    if (candidate != null && row.id.equals(candidate.id)) { latest = candidate; break; }
                }
                result = !row.sameSnapshot(latest) ? new MobilityQa.Result(MobilityQa.Outcome.CONFLICT, null)
                    : MobilityQa.simulated(session, current.transport()).perform(factory.create(), latest);
            } catch (Exception e) {
                result = new MobilityQa.Result(MobilityQa.Outcome.NETWORK_ERROR, null);
            }
            action.setEnabled(true);
            if (!same(production, session, actor, current)) return;
            if (result.outcome == MobilityQa.Outcome.UPDATED) {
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
