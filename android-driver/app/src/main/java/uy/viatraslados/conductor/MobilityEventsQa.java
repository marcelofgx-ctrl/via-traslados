package uy.viatraslados.conductor;

import java.util.List;
import java.util.Objects;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Local delivery only; there is deliberately no backend event consumer here. */
final class MobilityEventsQa {
    enum Kind { REQUESTED, QUOTED, ACCEPTED, ASSIGNED, CONFIRMED, CANCELLED }
    enum Outcome { DISABLED, PROCESSED, RETRY }
    static final class Event {
        final String id, recipient;
        final Kind kind;
        final MobilityRepositoryQa.Row request;
        Event(String id, String recipient, Kind kind, MobilityRepositoryQa.Row request) {
            this.id = id;
            this.recipient = recipient;
            this.kind = kind;
            this.request = request;
        }
    }
    static final class Page {
        final List<Event> events;
        final String nextCursor;
        Page(List<Event> events, String nextCursor) {
            this.events = events;
            this.nextCursor = nextCursor;
        }
    }
    interface Source { Page fetch(String recipient, String cursor) throws Exception; }
    interface Store {
        String cursor(String recipient);
        boolean seen(String recipient, String eventId);
        boolean mark(String recipient, String eventId);
        boolean advance(String recipient, String cursor);
    }
    interface Sink { boolean post(String stableTag, String recipient, String requestId, Kind kind) throws Exception; }

    private static final Object CONSUMER_LOCK = new Object();
    private final boolean enabled;
    private final String environment;
    private final MobilityQa.Session session;
    private final Source source;
    private final Store store;
    private final Sink sink;
    private MobilityEventsQa(boolean enabled, String environment, MobilityQa.Session session, Source source, Store store, Sink sink) {
        this.enabled = enabled;
        this.environment = environment;
        this.session = session;
        this.source = source;
        this.store = store;
        this.sink = sink;
    }
    static MobilityEventsQa disabled() { return new MobilityEventsQa(false, null, null, null, null, null); }
    static MobilityEventsQa simulated(String environment, MobilityQa.Session session, Source source, Store store, Sink sink) {
        if (environment == null || environment.trim().isEmpty()) throw new IllegalArgumentException("QA environment required");
        return new MobilityEventsQa(true, environment, Objects.requireNonNull(session), Objects.requireNonNull(source),
            Objects.requireNonNull(store), Objects.requireNonNull(sink));
    }
    static String stableTag(String environment, String recipient, String eventId) {
        return "mobility.qa." + encode(environment) + "." + encode(recipient) + "." + encode(eventId);
    }
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    Outcome poll() {
        if (!enabled) return Outcome.DISABLED;
        synchronized (CONSUMER_LOCK) { return consume(); }
    }
    private Outcome consume() {
        try {
            MobilityQa.Actor actor = session.current();
            if (actor == null || !actor.valid()) return Outcome.RETRY;
            String recipient = actor.id;
            String accountKey = stableTag(environment, recipient, "");
            Page page = source.fetch(recipient, store.cursor(accountKey));
            if (page == null || page.events == null || page.nextCursor == null) return Outcome.RETRY;
            for (Event event : page.events) {
                MobilityQa.Actor current = session.current();
                if (!actor.sameSession(current)
                        || event == null || event.id == null || event.id.trim().isEmpty()
                        || !recipient.equals(event.recipient) || event.kind == null
                        || event.request==null || !(current.verifiedAdmin || event.request.assigned
                            && current.id.equals(event.request.assignedDriverId))) return Outcome.RETRY;
                String dedupe = stableTag("request-kind", event.request.id, event.kind.name());
                if (store.seen(accountKey, dedupe)) continue;
                if (!sink.post(stableTag(environment, recipient, dedupe), recipient, event.request.id, event.kind))
                    return Outcome.RETRY;
                if (!actor.sameSession(session.current()) || !store.mark(accountKey, dedupe)) return Outcome.RETRY;
            }
            MobilityQa.Actor current = session.current();
            if (!actor.sameSession(current)) return Outcome.RETRY;
            return store.advance(accountKey, page.nextCursor) ? Outcome.PROCESSED : Outcome.RETRY;
        } catch (Exception e) {
            return Outcome.RETRY;
        }
    }
}
