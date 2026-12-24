package uy.viatraslados.conductor;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import java.util.function.BooleanSupplier;

final class MobilityQaNotification implements MobilityEventsQa.Sink {
    private static final int ID = 1;
    private final Context context;
    private final MobilityQa.Session session;
    private final BooleanSupplier enabled;
    private final String channel;
    private final boolean production;
    MobilityQaNotification(Context context, MobilityQa.Session session, BooleanSupplier enabled, String channel, boolean production) {
        this.context = context.getApplicationContext();
        this.session = session;
        this.enabled = enabled;
        this.channel = channel;
        this.production = production;
    }
    @Override public boolean post(String stableTag, String recipient, String requestId, MobilityEventsQa.Kind kind) {
        MobilityQa.Actor actor = session.current();
        if (!enabled.getAsBoolean() || channel==null || !channel.startsWith("via_mobility_qa_")
                || !MobilityQaUi.available(production, actor)
                || !recipient.equals(actor.id) || stableTag == null || stableTag.isEmpty()
                || requestId == null || requestId.isEmpty() || kind == null) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled() || manager.getNotificationChannel(channel) == null
                || manager.getNotificationChannel(channel).getImportance() == NotificationManager.IMPORTANCE_NONE
                || (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)) return false;
        Intent target = new Intent().setClassName(context, context.getPackageName() + ".MainActivity")
            .setAction(MobilityQaUi.ACTION).setData(Uri.parse("via-mobility-qa://event/" + Uri.encode(stableTag)))
            .putExtra(MobilityQaUi.RECIPIENT, recipient).putExtra(MobilityQaUi.REQUEST, requestId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 0, target,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, channel)
            .setSmallIcon(context.getApplicationInfo().icon)
            .setContentTitle("Movilidad personalizada · QA")
            .setContentText("Hay una actualización disponible.")
            .setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true).build();
        if (!enabled.getAsBoolean() || !MobilityQaUi.available(production, session.current())
                || !actor.sameSession(session.current())) return false;
        try { manager.notify(stableTag, ID, notification); return true; }
        catch (RuntimeException e) { return false; }
    }
}
