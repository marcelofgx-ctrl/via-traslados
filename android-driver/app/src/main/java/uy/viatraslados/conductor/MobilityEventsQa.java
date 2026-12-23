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
    interface Visibility { boolean visible(String bookingId) throws Exception; }
    private static final String ROOT = "/api/operator/mobility-events";
    private static final int MAX_PAGES = 4;
    private static final Object CONSUMER_LOCK = new Object();
    private final String environment;
    private final MobilityQa.Session session;
    private final MobilityRepositoryQa.Transport transport;
    private final Visibility visibility;
    private final Store store;
    private final Sink sink;
    private MobilityEventsQa(String environment, MobilityQa.Session session, MobilityRepositoryQa.Transport transport,
                             Visibility visibility, Store store, Sink sink) {
        this.environment=environment; this.session=session; this.transport=transport;
        this.visibility=visibility; this.store=store; this.sink=sink;
    }
    static MobilityEventsQa disabled() { return new MobilityEventsQa(null,null,null,null,null,null); }
    static MobilityEventsQa injected(String environment, MobilityQa.Session session, MobilityRepositoryQa.Transport transport,
                                     Visibility visibility, Store store, Sink sink) {
        if (environment==null || environment.trim().isEmpty()) throw new IllegalArgumentException("QA environment required");
        return new MobilityEventsQa(environment,Objects.requireNonNull(session),Objects.requireNonNull(transport),
            Objects.requireNonNull(visibility),Objects.requireNonNull(store),Objects.requireNonNull(sink));
    }
    static Visibility fromRepository(MobilityRepositoryQa repository) {
        Objects.requireNonNull(repository);
        return bookingId -> {
            MobilityRepositoryQa.Result<List<MobilityRepositoryQa.Row>> result=repository.list();
            if (result.outcome!=MobilityRepositoryQa.Outcome.OK) return false;
            for (MobilityRepositoryQa.Row row:result.value) if (bookingId.equals(row.id)) return true;
            return false;
        };
    }
    static String stableTag(String environment, String recipient, String eventId) {
        return "mobility.qa."+encode(environment)+"."+encode(recipient)+"."+encode(eventId);
    }
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    Outcome poll() {
        if (environment==null) return Outcome.DISABLED;
        synchronized (CONSUMER_LOCK) { return consume(); }
    }
    private Outcome consume() {
        try {
            MobilityQa.Actor actor=session.current();
            if (actor==null || !actor.valid()) return Outcome.UNAUTHENTICATED;
            String accountKey=stableTag(environment,actor.id,"");
            String cursor=null;
            java.util.Set<String> cursors=new java.util.HashSet<>();
            for (int page=0;page<MAX_PAGES;page++) {
                if (!actor.sameSession(session.current())) return Outcome.RETRY;
                String path=ROOT+"?limit=25"+(cursor==null?"":"&cursor="+query(cursor));
                MobilityRepositoryQa.Response response=transport.request("GET",path,null);
                if (!actor.sameSession(session.current())) return Outcome.RETRY;
                Outcome status=status(response);
                if (status!=Outcome.PROCESSED) return status;
                if (!(response.body instanceof Map)) return Outcome.RETRY;
                Map<?,?> body=(Map<?,?>)response.body;
                Object events=body.get("events"), next=body.get("nextCursor");
                if (!(events instanceof List) || ((List<?>)events).size()>25
                        || !body.containsKey("nextCursor") || next!=null && !(next instanceof String))
                    return Outcome.RETRY;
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
                    Object timestamp=event.get("createdAt");
                    if (!valid(id) || !valid(booking) || !(timestamp instanceof Number)
                            || ((Number)timestamp).doubleValue()!=Math.rint(((Number)timestamp).doubleValue())
                            || ((Number)timestamp).doubleValue()<=0
                            || !Double.isFinite(((Number)timestamp).doubleValue())) return Outcome.RETRY;
                    if (!actor.sameSession(session.current())) return Outcome.RETRY;
                    if (!store.seen(accountKey,id)) {
                        if (!visibility.visible(booking) || !actor.sameSession(session.current())) return Outcome.RETRY;
                        if (!sink.post(stableTag(environment,actor.id,id),actor.id,booking,kind)) return Outcome.RETRY;
                        if (!actor.sameSession(session.current()) || !store.mark(accountKey,id)) return Outcome.RETRY;
                    }
                    if (!actor.sameSession(session.current())) return Outcome.RETRY;
                    Map<String,Object> ack=new LinkedHashMap<>();
                    ack.put("eventId",id); ack.put("bookingId",booking); ack.put("kind",kindText);
                    MobilityRepositoryQa.Response acknowledgement=transport.request("POST",ROOT+"/ack",ack);
                    if (!actor.sameSession(session.current())) return Outcome.RETRY;
                    status=status(acknowledgement);
                    if (status!=Outcome.PROCESSED) return status;
                    if (!(acknowledgement.body instanceof Map)
                            || !Boolean.TRUE.equals(((Map<?,?>)acknowledgement.body).get("acknowledged")))
                        return Outcome.RETRY;
                }
                if (next==null) return Outcome.PROCESSED;
                if (!((List<?>)events).isEmpty()) {
                    cursor=null;
                    cursors.clear();
                    continue;
                }
                cursor=(String)next;
                if (cursor.isEmpty() || cursor.length()>4096 || !cursors.add(cursor)) return Outcome.RETRY;
            }
            return Outcome.RETRY;
        } catch (Exception e) { return Outcome.RETRY; }
    }
    private static String text(Object value) { return value instanceof String ? (String)value : null; }
    private static boolean valid(String value) {
        if (value==null || value.trim().isEmpty() || value.length()>256) return false;
        for (int i=0;i<value.length();i++) if (Character.isISOControl(value.charAt(i))) return false;
        return true;
    }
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
