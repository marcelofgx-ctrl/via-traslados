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
        MobilityRepositoryQa.Row request = new MobilityRepositoryQa.Row("request-1", "requested", false, null, true, false, false);
        MobilityEventsQa.Event event = new MobilityEventsQa.Event("event-1", "admin", MobilityEventsQa.Kind.REQUESTED, request);
        Store store = new Store();
        List<String> notifications = new ArrayList<>();
        MobilityEventsQa.Source source = (recipient, cursor) -> new MobilityEventsQa.Page(List.of(event, event), "page-2");
        MobilityEventsQa.Sink sink = (tag, recipient, id, kind) -> { notifications.add(id + ":" + kind); return true; };
        String account = MobilityEventsQa.stableTag("synthetic", "admin", "");
        String firstKey = MobilityEventsQa.stableTag("request-kind", "request-1", "REQUESTED");
        String nextKey = MobilityEventsQa.stableTag("request-kind", "request-1", "QUOTED");
        check(MobilityEventsQa.disabled().poll() == MobilityEventsQa.Outcome.DISABLED);
        MobilityEventsQa first = MobilityEventsQa.simulated("synthetic", () -> admin, source, store, sink);
        check(first.poll() == MobilityEventsQa.Outcome.PROCESSED);
        check(notifications.equals(List.of("request-1:REQUESTED")));
        check(store.cursor(account).equals("page-2"));
        MobilityEventsQa restarted = MobilityEventsQa.simulated("synthetic", () -> admin, source, store, sink);
        check(restarted.poll() == MobilityEventsQa.Outcome.PROCESSED);
        check(notifications.size() == 1);
        MobilityEventsQa.Event replay = new MobilityEventsQa.Event("different-event", "admin", MobilityEventsQa.Kind.REQUESTED, request);
        MobilityEventsQa duplicateKind = MobilityEventsQa.simulated("synthetic", () -> admin,
            (recipient, cursor) -> new MobilityEventsQa.Page(List.of(replay), "page-3"), store, sink);
        check(duplicateKind.poll() == MobilityEventsQa.Outcome.PROCESSED && notifications.size() == 1);
        check(!store.seen("driver", firstKey));

        Store failure = new Store();
        MobilityEventsQa noDelivery = MobilityEventsQa.simulated("synthetic", () -> admin, source, failure, (tag, recipient, id, kind) -> false);
        check(noDelivery.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!failure.seen(account, firstKey) && failure.cursor(account).isEmpty());
        failure.failAdvance = true;
        MobilityEventsQa noCursor = MobilityEventsQa.simulated("synthetic", () -> admin, source, failure, sink);
        check(noCursor.poll() == MobilityEventsQa.Outcome.RETRY);
        check(failure.seen(account, firstKey) && failure.cursor(account).isEmpty());
        int count = notifications.size();
        failure.failAdvance = false;
        check(noCursor.poll() == MobilityEventsQa.Outcome.PROCESSED && notifications.size() == count);
        Store markFailure = new Store();
        markFailure.failMark = true;
        MobilityEventsQa cannotPersist = MobilityEventsQa.simulated("synthetic", () -> admin, source, markFailure, sink);
        check(cannotPersist.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!markFailure.seen(account, firstKey) && markFailure.cursor(account).isEmpty());
        Store pagedStore = new Store();
        MobilityEventsQa.Event next = new MobilityEventsQa.Event("event-3", "admin", MobilityEventsQa.Kind.QUOTED, request);
        MobilityEventsQa paged = MobilityEventsQa.simulated("synthetic", () -> admin, (recipient, cursor) ->
            cursor.isEmpty() ? new MobilityEventsQa.Page(List.of(event), "second")
                : new MobilityEventsQa.Page(List.of(next), "end"), pagedStore, sink);
        check(paged.poll() == MobilityEventsQa.Outcome.PROCESSED && pagedStore.cursor(account).equals("second"));
        check(paged.poll() == MobilityEventsQa.Outcome.PROCESSED && pagedStore.cursor(account).equals("end"));
        check(pagedStore.seen(account, firstKey) && pagedStore.seen(account, nextKey));
        MobilityEventsQa network = MobilityEventsQa.simulated("synthetic", () -> admin,
            (recipient, cursor) -> { throw new Exception(); }, new Store(), sink);
        check(network.poll() == MobilityEventsQa.Outcome.RETRY);
        MobilityEventsQa.Event foreign = new MobilityEventsQa.Event("event-2", "driver", MobilityEventsQa.Kind.REQUESTED, request);
        Store foreignStore = new Store();
        MobilityEventsQa denied = MobilityEventsQa.simulated("synthetic", () -> driver,
            (recipient, cursor) -> new MobilityEventsQa.Page(List.of(foreign), "next"), foreignStore, sink);
        check(denied.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!foreignStore.seen("driver", "event-2") && foreignStore.cursor("driver").isEmpty());
        MobilityQa.Actor[] current = {admin};
        Store switchedStore = new Store();
        MobilityEventsQa switched = MobilityEventsQa.simulated("synthetic", () -> current[0], (recipient, cursor) -> {
            current[0] = driver;
            return new MobilityEventsQa.Page(List.of(event), "next");
        }, switchedStore, sink);
        check(switched.poll() == MobilityEventsQa.Outcome.RETRY);
        check(switchedStore.cursor(account).isEmpty());
        current[0] = admin;
        MobilityEventsQa renewed = MobilityEventsQa.simulated("synthetic", () -> current[0], (recipient, cursor) -> {
            current[0] = new MobilityQa.Actor("admin", true, true, 2);
            return new MobilityEventsQa.Page(List.of(event), "next");
        }, switchedStore, sink);
        check(renewed.poll() == MobilityEventsQa.Outcome.RETRY);
        check(switchedStore.cursor(account).isEmpty());
        Map<String, String> visible = new HashMap<>();
        MobilityEventsQa.Sink replacing = (tag, recipient, id, kind) -> { visible.put(tag, id); return true; };
        Store retryStore = new Store();
        retryStore.failMark = true;
        check(MobilityEventsQa.simulated("synthetic", () -> admin, source, retryStore, replacing).poll()
            == MobilityEventsQa.Outcome.RETRY);
        retryStore.failMark = false;
        check(MobilityEventsQa.simulated("synthetic", () -> admin, source, retryStore, replacing).poll()
            == MobilityEventsQa.Outcome.PROCESSED);
        check(visible.size() == 1);
        check(!MobilityEventsQa.stableTag("synthetic", "admin", "event-1")
            .equals(MobilityEventsQa.stableTag("other", "admin", "event-1")));
        check(!MobilityEventsQa.stableTag("synthetic", "admin", "event-1")
            .equals(MobilityEventsQa.stableTag("synthetic", "driver", "event-1")));
        check(!MobilityEventsQa.stableTag("synthetic", "admin", "event-1")
            .equals(MobilityEventsQa.stableTag("synthetic", "admin", "event-2")));
        Store concurrentStore = new Store();
        int[] deliveries = {0};
        MobilityEventsQa.Sink concurrentSink = (tag, recipient, id, kind) -> { deliveries[0]++; return true; };
        MobilityEventsQa a = MobilityEventsQa.simulated("synthetic", () -> admin, source, concurrentStore, concurrentSink);
        MobilityEventsQa b = MobilityEventsQa.simulated("synthetic", () -> admin, source, concurrentStore, concurrentSink);
        Thread t1 = new Thread(a::poll), t2 = new Thread(b::poll);
        t1.start(); t2.start();
        try { t1.join(); t2.join(); } catch (InterruptedException e) { throw new AssertionError(e); }
        check(deliveries[0] == 1);
        current[0] = admin;
        Store postSwitchStore = new Store();
        MobilityEventsQa postSwitch = MobilityEventsQa.simulated("synthetic", () -> current[0], source, postSwitchStore,
            (tag, recipient, id, kind) -> { current[0] = driver; return true; });
        check(postSwitch.poll() == MobilityEventsQa.Outcome.RETRY);
        check(!postSwitchStore.seen(account, firstKey) && postSwitchStore.cursor(account).isEmpty());
        System.out.println("MobilityEventsQaTest: " + checks + " checks passed");
    }
}
