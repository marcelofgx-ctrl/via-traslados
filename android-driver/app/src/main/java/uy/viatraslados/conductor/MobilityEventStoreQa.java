package uy.viatraslados.conductor;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class MobilityEventStoreQa implements MobilityEventsQa.Store {
    private final SharedPreferences preferences;
    MobilityEventStoreQa(Context context) {
        preferences = context.getApplicationContext().getSharedPreferences("via_mobility_events_qa", Context.MODE_PRIVATE);
    }
    private static String part(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String cursorKey(String recipient) { return "cursor." + part(recipient); }
    private static String eventKey(String recipient, String event) { return "event." + part(recipient) + "." + part(event); }
    public String cursor(String recipient) { return preferences.getString(cursorKey(recipient), ""); }
    public boolean seen(String recipient, String eventId) { return preferences.getBoolean(eventKey(recipient, eventId), false); }
    public boolean mark(String recipient, String eventId) {
        return preferences.edit().putBoolean(eventKey(recipient, eventId), true).commit();
    }
    public boolean advance(String recipient, String cursor) {
        return preferences.edit().putString(cursorKey(recipient), cursor).commit();
    }
}
