package uy.viatraslados.conductor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MobilityEventsQaTest {
    static int checks;
    static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check " + checks);
    }
    static final class Store implements MobilityEventsQa.Store {
        final Map<String, String> cursors = new HashMap<>();
        final Map<String, Set<String>> seen = new HashMap<>();
        boolean failMark, failAdvance;
        public String cursor(String recipient) { return cursors.getOrDefault(recipient, ""); }
        public boolean seen(String recipient, String eventId) {
            return seen.getOrDefault(recipient, Set.of()).contains(eventId);
        }
        public boolean mark(String recipient, String eventId) {
            if (failMark) return false;
            seen.computeIfAbsent(recipient, key -> new HashSet<>()).add(eventId);
            return true;
        }
        public boolean advance(String recipient, String cursor) {
            if (failAdvance) return false;
            cursors.put(recipient, cursor);
            return true;
        }
    }
    public static void main(String[] args) {
        MobilityQa.Actor admin = new MobilityQa.Actor("admin", true, true, 1);
        MobilityQa.Actor driver = new MobilityQa.Actor("driver", true, false, 1);
        MobilityQa.Request request = MobilityQaTest.request(MobilityQa.State.REQUESTED, "", "");
        MobilityEventsQa.Event event = new MobilityEventsQa.Event("event-1", "admin", MobilityEventsQa.Kind.REQUESTED, request);
        Store store = new Store();
        List<String> notifications = new ArrayList<>();
        MobilityEventsQa.Source source = (recipient, cursor) -> new MobilityEventsQa.Page(List.of(event, event), "page-2");
        MobilityEventsQa.Sink sink = (id, kind) -> { notifications.add(id + ":" + kind); return true; };
        check(MobilityEventsQa.disabled().poll() == MobilityEventsQa.Outcome.DISABLED);
        MobilityEventsQa first = MobilityEventsQa.simulated(() -> admin, source, store, sink);
        check(first.poll() == MobilityEventsQa.Outcome.PROCESSED);
        check(notifications.equals(List.of("request-1:REQUESTED")));
        check(store.cursor("admin").equals("page-2"));
        MobilityEventsQa restarted = MobilityEventsQa.simulated(() -> admin, source, store, sink);
        check(restarted.poll() == MobilityEventsQa.Outcome.PROCESSED);
        check(notifications.size() == 1);
        check(!store.seen("driver", "event-1"));

        Store failure = new Store();
        MobilityEventsQa noDelivery = MobilityEventsQa.simulated(() -> admin, source, failure, (id, kind) -> false);
        check(noDelivery.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!failure.seen("admin", "event-1") && failure.cursor("admin").isEmpty());
        failure.failAdvance = true;
        MobilityEventsQa noCursor = MobilityEventsQa.simulated(() -> admin, source, failure, sink);
        check(noCursor.poll() == MobilityEventsQa.Outcome.RETRY);
        check(failure.seen("admin", "event-1") && failure.cursor("admin").isEmpty());
        int count = notifications.size();
        failure.failAdvance = false;
        check(noCursor.poll() == MobilityEventsQa.Outcome.PROCESSED && notifications.size() == count);
        Store markFailure = new Store();
        markFailure.failMark = true;
        MobilityEventsQa cannotPersist = MobilityEventsQa.simulated(() -> admin, source, markFailure, sink);
        check(cannotPersist.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!markFailure.seen("admin", "event-1") && markFailure.cursor("admin").isEmpty());
        Store pagedStore = new Store();
        MobilityEventsQa.Event next = new MobilityEventsQa.Event("event-3", "admin", MobilityEventsQa.Kind.QUOTED, request);
        MobilityEventsQa paged = MobilityEventsQa.simulated(() -> admin, (recipient, cursor) ->
            cursor.isEmpty() ? new MobilityEventsQa.Page(List.of(event), "second")
                : new MobilityEventsQa.Page(List.of(next), "end"), pagedStore, sink);
        check(paged.poll() == MobilityEventsQa.Outcome.PROCESSED && pagedStore.cursor("admin").equals("second"));
        check(paged.poll() == MobilityEventsQa.Outcome.PROCESSED && pagedStore.cursor("admin").equals("end"));
        check(pagedStore.seen("admin", "event-1") && pagedStore.seen("admin", "event-3"));
        MobilityEventsQa network = MobilityEventsQa.simulated(() -> admin,
            (recipient, cursor) -> { throw new Exception(); }, new Store(), sink);
        check(network.poll() == MobilityEventsQa.Outcome.RETRY);
        MobilityEventsQa.Event foreign = new MobilityEventsQa.Event("event-2", "driver", MobilityEventsQa.Kind.REQUESTED, request);
        Store foreignStore = new Store();
        MobilityEventsQa denied = MobilityEventsQa.simulated(() -> driver,
            (recipient, cursor) -> new MobilityEventsQa.Page(List.of(foreign), "next"), foreignStore, sink);
        check(denied.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!foreignStore.seen("driver", "event-2") && foreignStore.cursor("driver").isEmpty());
        MobilityQa.Actor[] current = {admin};
        Store switchedStore = new Store();
        MobilityEventsQa switched = MobilityEventsQa.simulated(() -> current[0], (recipient, cursor) -> {
            current[0] = driver;
            return new MobilityEventsQa.Page(List.of(event), "next");
        }, switchedStore, sink);
        check(switched.poll() == MobilityEventsQa.Outcome.RETRY);
        check(switchedStore.cursor("admin").isEmpty());
        current[0] = admin;
        MobilityEventsQa renewed = MobilityEventsQa.simulated(() -> current[0], (recipient, cursor) -> {
            current[0] = new MobilityQa.Actor("admin", true, true, 2);
            return new MobilityEventsQa.Page(List.of(event), "next");
        }, switchedStore, sink);
        check(renewed.poll() == MobilityEventsQa.Outcome.RETRY);
        check(switchedStore.cursor("admin").isEmpty());
        System.out.println("MobilityEventsQaTest: " + checks + " checks passed");
    }
}
