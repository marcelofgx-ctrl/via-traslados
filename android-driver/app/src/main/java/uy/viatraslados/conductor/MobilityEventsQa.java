package uy.viatraslados.conductor;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Proposed QA protocol only. No transport is installed by default. */
final class MobilityEventsQa {
    enum Kind { REQUESTED, QUOTED, ACCEPTED, ASSIGNED, CONFIRMED, CANCELLED }
    enum Outcome { DISABLED, PROCESSED, RETRY, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND }
    interface Store {
        boolean seen(String recipient, String eventId);
        boolean mark(String recipient, String eventId);
    }
    interface Sink { boolean post(String stableTag, String recipient, String requestId, Kind kind) throws Exception; }
    private static final String ROOT = "/api/operator/mobility-events";
    private static final int MAX_PAGES = 4;
    private static final Object CONSUMER_LOCK = new Object();
    private final String environment;
    private final MobilityQa.Session session;
    private final MobilityRepositoryQa.Transport transport;
    private final Store store;
    private final Sink sink;
    private String continuation;
    private MobilityQa.Actor continuationActor;
    private boolean enabled;
    private MobilityEventsQa(String environment, MobilityQa.Session session, MobilityRepositoryQa.Transport transport,
                             Store store, Sink sink) {
        this.environment=environment; this.session=session; this.transport=transport;
        this.store=store; this.sink=sink;
        this.enabled=environment!=null;
    }
    static MobilityEventsQa disabled() { return new MobilityEventsQa(null,null,null,null,null); }
    static MobilityEventsQa injected(String environment, MobilityQa.Session session, MobilityRepositoryQa.Transport transport,
                                     Store store, Sink sink) {
        if (environment==null || environment.trim().isEmpty()) throw new IllegalArgumentException("QA environment required");
        return new MobilityEventsQa(environment,Objects.requireNonNull(session),Objects.requireNonNull(transport),
            Objects.requireNonNull(store),Objects.requireNonNull(sink));
    }
    static String stableTag(String environment, String recipient, String eventId) {
        return "mobility.qa."+encode(environment)+"."+encode(recipient)+"."+encode(eventId);
    }
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    Outcome poll() {
        synchronized (CONSUMER_LOCK) {
            if (!enabled) return Outcome.DISABLED;
            MobilityQa.Actor actor;
            try { actor=session.current(); }
            catch (Exception e) { reset(); return Outcome.RETRY; }
            if (actor==null || !actor.valid()) {
                reset();
                return Outcome.UNAUTHENTICATED;
            }
            if (continuationActor!=null && !continuationActor.sameSession(actor)) reset();
            try {
                Outcome outcome=consume(actor);
                if (!actor.sameSession(session.current())) {
                    reset();
                    return Outcome.RETRY;
                }
                if (outcome==Outcome.UNAUTHENTICATED || outcome==Outcome.FORBIDDEN) reset();
                return outcome;
            } catch (Exception e) {
                try {
                    if (!actor.sameSession(session.current())) reset();
                } catch (Exception ignored) { reset(); }
                return Outcome.RETRY;
            }
        }
    }
    void disable() {
        synchronized (CONSUMER_LOCK) {
            enabled=false;
            reset();
        }
    }
    private void reset() {
        continuation=null;
        continuationActor=null;
    }
    private Outcome consume(MobilityQa.Actor actor) throws Exception {
            String accountKey=stableTag(environment,actor.id,"");
            String cursor=continuation;
            java.util.Set<String> cursors=new java.util.HashSet<>();
            if (cursor!=null) cursors.add(cursor);
            for (int page=0;page<MAX_PAGES;page++) {
                if (!actor.sameSession(session.current())) return Outcome.RETRY;
                String path=ROOT+"?limit=25"+(cursor==null?"":"&cursor="+query(cursor));
                MobilityRepositoryQa.Response response=transport.request("GET",path,null);
                if (!actor.sameSession(session.current())) return Outcome.RETRY;
                if (cursor!=null && response!=null && response.status==400
                        && response.body instanceof Map
                        && "invalid_cursor".equals(((Map<?,?>)response.body).get("error"))) {
                    reset();
                    return Outcome.RETRY;
                }
                Outcome status=status(response);
                if (status!=Outcome.PROCESSED) return status;
                if (!(response.body instanceof Map)) return Outcome.RETRY;
                Map<?,?> body=(Map<?,?>)response.body;
                Object events=body.get("events"), next=body.get("nextCursor");
                if (!(events instanceof List) || ((List<?>)events).size()>25
                        || !body.containsKey("nextCursor") || next!=null && !(next instanceof String))
                    return Outcome.RETRY;
                if (next!=null && !((String)next).matches("[A-Za-z0-9_-]{16}\\.[A-Za-z0-9_-]{22,768}")) return Outcome.RETRY;
                for (Object value:(List<?>)events) {
                    if (!(value instanceof Map)) return Outcome.RETRY;
                    Map<?,?> event=(Map<?,?>)value;
                    String id=text(event.get("id")), booking=text(event.get("bookingId")), kindText=text(event.get("kind"));
                    Kind kind;
                    try {
                        kind=Kind.valueOf(kindText==null?"":kindText.toUpperCase(java.util.Locale.ROOT));
                        if (!kind.name().toLowerCase(java.util.Locale.ROOT).equals(kindText)) return Outcome.RETRY;
                    }
                    catch (IllegalArgumentException e) { return Outcome.RETRY; }
                    if (!actor.verifiedAdmin && kind!=Kind.ASSIGNED && kind!=Kind.CONFIRMED
                            && kind!=Kind.CANCELLED) return Outcome.RETRY;
                    Object timestamp=event.get("createdAt");
                    if (id==null || !id.matches("mob1_[A-Za-z0-9_-]{43}")
                            || booking==null || !booking.matches("[A-Za-z0-9_-]{1,128}") || !(timestamp instanceof Number)
                            || ((Number)timestamp).doubleValue()!=Math.rint(((Number)timestamp).doubleValue())
                            || ((Number)timestamp).doubleValue()<0
                            || ((Number)timestamp).doubleValue()>9007199254740991d
                            || !Double.isFinite(((Number)timestamp).doubleValue())) return Outcome.RETRY;
                    if (!actor.sameSession(session.current())) return Outcome.RETRY;
                    if (!store.seen(accountKey,id)) {
                        if (!sink.post(stableTag(environment,actor.id,id),actor.id,booking,kind)) return Outcome.RETRY;
                        if (!actor.sameSession(session.current()) || !store.mark(accountKey,id)) return Outcome.RETRY;
                    }
                    if (!actor.sameSession(session.current())) return Outcome.RETRY;
                    Map<String,Object> ack=new LinkedHashMap<>();
                    ack.put("eventId",id); ack.put("bookingId",booking); ack.put("kind",kindText);
                    MobilityRepositoryQa.Response acknowledgement=transport.request("POST",ROOT+"/ack",ack);
                    if (!actor.sameSession(session.current())) return Outcome.RETRY;
                    status=status(acknowledgement);
                    if (status==Outcome.NOT_FOUND) continue;
                    if (status!=Outcome.PROCESSED) return status;
                    if (!(acknowledgement.body instanceof Map)
                            || !Boolean.TRUE.equals(((Map<?,?>)acknowledgement.body).get("acknowledged")))
                        return Outcome.RETRY;
                }
                if (next==null) {
                    reset();
                    return Outcome.PROCESSED;
                }
                cursor=(String)next;
                if (!cursors.add(cursor)) {
                    reset();
                    return Outcome.RETRY;
                }
                continuation=cursor;
                continuationActor=actor;
            }
            return Outcome.RETRY;
    }
    private static String text(Object value) { return value instanceof String ? (String)value : null; }
    private static String query(String value) throws java.io.UnsupportedEncodingException {
        return java.net.URLEncoder.encode(value,"UTF-8");
    }
    private static Outcome status(MobilityRepositoryQa.Response response) {
        if (response==null) return Outcome.RETRY;
        switch (response.status) {
            case 200: return Outcome.PROCESSED;
            case 401: return Outcome.UNAUTHENTICATED;
            case 403: return Outcome.FORBIDDEN;
            case 404: return Outcome.NOT_FOUND;
            default: return Outcome.RETRY;
        }
    }
}
