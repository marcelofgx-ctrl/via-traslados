package uy.viatraslados.conductor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Explain a rejected quote using the authorized operator feed. The server owns the write decision. */
final class QuoteSchedule {
    private QuoteSchedule() {}

    static boolean rejected(int code, String error) {
        return code == 409 && error != null &&
            (error.contains("VIA_QUOTE_OVERLAP") || error.contains("otro viaje en ese horario"));
    }

    private static boolean mine(JSONObject row, String account) {
        return row != null && account != null && !account.isEmpty() && !"null".equals(account)
            && !row.isNull("id") && !row.optString("id").isEmpty()
            && account.equals(row.optString("assignedDriverId", ""));
    }

    // via_quote_guard uses [start, start + max(60 min, route) + 30 min).
    // Starts have minute precision, so the API's rounded-up route minutes preserve strict overlap.
    private static long end(JSONObject row, long start) {
        JSONObject route = row.optJSONObject("route");
        int minutes = route == null ? 0 : route.optInt("durationMinutes", 0);
        return start + (Math.max(60L, minutes) + 30L) * 60L;
    }

    static List<JSONObject> conflicts(JSONObject target, JSONArray rows, String account) {
        List<JSONObject> matches = new ArrayList<>();
        long start = ReservationClock.scheduled(target);
        if (start == Long.MIN_VALUE || target.isNull("id") || rows == null) return matches;
        long until = end(target, start);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject other = rows.optJSONObject(i);
            if (!mine(other, account) || target.optString("id").equals(other.optString("id"))) continue;
            String state = other.optString("status");
            if (!"quoted".equals(state) && !"requested".equals(state) && !TripAgendaPresentation.active(other)) continue;
            long at = ReservationClock.scheduled(other);
            if (at != Long.MIN_VALUE && at < until && start < end(other, at)) matches.add(other);
        }
        matches.sort(Comparator.comparingLong(ReservationClock::scheduled));
        return matches;
    }

    static int pending(JSONArray rows, String account, long now) {
        int count = 0;
        if (rows != null) for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (mine(row, account) && "quoted".equals(row.optString("status"))
                    && ReservationClock.scheduled(row) > now) count++;
        }
        return count;
    }
}
