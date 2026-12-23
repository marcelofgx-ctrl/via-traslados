package uy.viatraslados.conductor;

import java.util.List;
import java.util.Objects;

/** Local delivery only; there is deliberately no backend event consumer here. */
final class MobilityEventsQa {
    enum Kind { REQUESTED, QUOTED, ACCEPTED, ASSIGNED, CONFIRMED, CANCELLED }
    enum Outcome { DISABLED, PROCESSED, RETRY }
    static final class Event {
        final String id, recipient;
        final Kind kind;
        final MobilityQa.Request request;
        Event(String id, String recipient, Kind kind, MobilityQa.Request request) {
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
    interface Sink { boolean post(String requestId, Kind kind) throws Exception; }

    private final boolean enabled;
    private final MobilityQa.Session session;
    private final Source source;
    private final Store store;
    private final Sink sink;
    private MobilityEventsQa(boolean enabled, MobilityQa.Session session, Source source, Store store, Sink sink) {
        this.enabled = enabled;
        this.session = session;
        this.source = source;
        this.store = store;
        this.sink = sink;
    }
    static MobilityEventsQa disabled() { return new MobilityEventsQa(false, null, null, null, null); }
    static MobilityEventsQa simulated(MobilityQa.Session session, Source source, Store store, Sink sink) {
        return new MobilityEventsQa(true, Objects.requireNonNull(session), Objects.requireNonNull(source),
            Objects.requireNonNull(store), Objects.requireNonNull(sink));
    }
    synchronized Outcome poll() {
        if (!enabled) return Outcome.DISABLED;
        try {
            MobilityQa.Actor actor = session.current();
            if (actor == null || !actor.valid()) return Outcome.RETRY;
            String recipient = actor.id;
            Page page = source.fetch(recipient, store.cursor(recipient));
            if (page == null || page.events == null || page.nextCursor == null) return Outcome.RETRY;
            for (Event event : page.events) {
                MobilityQa.Actor current = session.current();
                if (current == null || !current.valid() || !recipient.equals(current.id)
                        || event == null || event.id == null || event.id.trim().isEmpty()
                        || !recipient.equals(event.recipient) || event.kind == null
                        || !MobilityQa.visible(current, event.request)) return Outcome.RETRY;
                if (store.seen(recipient, event.id)) continue;
                if (!sink.post(event.request.id, event.kind) || !store.mark(recipient, event.id))
                    return Outcome.RETRY;
            }
            MobilityQa.Actor current = session.current();
            if (current == null || !current.valid() || !recipient.equals(current.id)) return Outcome.RETRY;
            return store.advance(recipient, page.nextCursor) ? Outcome.PROCESSED : Outcome.RETRY;
        } catch (Exception e) {
            return Outcome.RETRY;
        }
    }
}
