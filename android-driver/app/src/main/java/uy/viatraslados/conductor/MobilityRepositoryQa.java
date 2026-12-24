package uy.viatraslados.conductor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Transport receives decoded JSON values; no implementation or endpoint is configured. */
final class MobilityRepositoryQa {
    enum Outcome { OK, DISABLED, DENIED, UNAUTHENTICATED, FORBIDDEN, NOT_FOUND, CONFLICT,
        UNAVAILABLE, NETWORK_ERROR, HTTP_ERROR, INVALID_RESPONSE, REFRESH_REQUIRED }
    enum Action { QUOTE, ASSIGN, CONFIRM, CANCEL }
    interface Transport { Response request(String method, String path, Map<String, Object> body) throws Exception; }
    interface Drivers { boolean authorized(String driverId); }
    static final class Response {
        final int status;
        final Object body;
        Response(int status, Object body) { this.status = status; this.body = body; }
    }
    static final class Result<T> {
        final Outcome outcome;
        final T value;
        Result(Outcome outcome, T value) { this.outcome = outcome; this.value = value; }
    }
    static final class Quote {
        final int price, duration;
        final Integer km;
        final String extraTime, extraKm, notes;
        Quote(int price, int duration, Integer km, String extraTime, String extraKm, String notes) {
            this.price = price; this.duration = duration; this.km = km;
            this.extraTime = extraTime == null ? "" : extraTime.trim();
            this.extraKm = extraKm == null ? "" : extraKm.trim();
            this.notes = notes == null ? "" : notes.trim();
        }
        boolean valid(int requested) {
            return price >= 1 && price <= 10000000 && duration >= requested && duration <= 1440
                && duration % 30 == 0 && (km == null || km >= 0 && km <= 5000)
                && extraTime.length() >= 1 && extraTime.length() <= 1500
                && extraKm.length() >= 1 && extraKm.length() <= 1500 && notes.length() <= 1500;
        }
        Map<String, Object> payload() {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("price", price); body.put("includedDurationMinutes", duration);
            if (km != null) body.put("includedKm", km);
            body.put("extraTimeTerms", extraTime); body.put("extraKmTerms", extraKm);
            if (!notes.isEmpty()) body.put("quoteNotes", notes);
            return body;
        }
    }
    static final class Row {
        final String id, status, assignedDriverId;
        final boolean assigned, canQuote, canAssign, canConfirm;
        Row(String id, String status, boolean assigned, String driver, boolean quote, boolean assign, boolean confirm) {
            this.id=id; this.status=status; this.assigned=assigned; this.assignedDriverId=driver;
            this.canQuote=quote; this.canAssign=assign; this.canConfirm=confirm;
        }
    }
    static final class Detail {
        final String id, status, origin, mode, itinerary, assignedDriverId;
        final LocalDateTime start, end;
        final int passengers, bags, requestedMinutes;
        final Integer price;
        final boolean assigned;
        final Quote quote;
        Detail(String id, String status, String origin, String mode, String itinerary, String driver,
               LocalDateTime start, int passengers, int bags, int requested, Integer price, boolean assigned, Quote quote) {
            this.id=id; this.status=status; this.origin=origin; this.mode=mode; this.itinerary=itinerary;
            this.assignedDriverId=driver; this.start=start; this.passengers=passengers; this.bags=bags;
            this.requestedMinutes=requested; this.price=price; this.assigned=assigned; this.quote=quote;
            this.end=start.plusMinutes(Math.max(requested, quote == null ? requested : quote.duration));
        }
        boolean sameRequest(Detail other) {
            return other!=null && id.equals(other.id) && origin.equals(other.origin) && mode.equals(other.mode)
                && Objects.equals(itinerary,other.itinerary) && start.equals(other.start)
                && passengers==other.passengers && bags==other.bags && requestedMinutes==other.requestedMinutes;
        }
        boolean sameQuote(Detail other) {
            if (!Objects.equals(price,other.price)) return false;
            if (quote==null || other.quote==null) return quote==other.quote;
            return quote.price==other.quote.price && quote.duration==other.quote.duration
                && Objects.equals(quote.km,other.quote.km) && quote.extraTime.equals(other.quote.extraTime)
                && quote.extraKm.equals(other.quote.extraKm) && quote.notes.equals(other.quote.notes);
        }
    }
    private static final String ROOT = "/api/operator/requests";
    private static final java.util.Set<String> IN_FLIGHT = new java.util.HashSet<>();
    private final MobilityQa.Session session;
    private final Transport transport;
    private final Drivers drivers;
    private final boolean enabled;
    private final java.util.Set<String> refreshRequired = new java.util.HashSet<>();
    private MobilityRepositoryQa(boolean enabled, MobilityQa.Session session, Transport transport, Drivers drivers) {
        this.enabled=enabled; this.session=session; this.transport=transport; this.drivers=drivers;
    }
    static MobilityRepositoryQa disabled() { return new MobilityRepositoryQa(false,null,null,null); }
    static MobilityRepositoryQa injected(MobilityQa.Session session, Transport transport, Drivers drivers) {
        return new MobilityRepositoryQa(true,Objects.requireNonNull(session),Objects.requireNonNull(transport),Objects.requireNonNull(drivers));
    }
    Result<List<Row>> list() {
        if (!enabled) return result(Outcome.DISABLED,null);
        MobilityQa.Actor actor=session.current();
        if (actor==null || !actor.valid()) return result(Outcome.DENIED,null);
        try {
            Response response=transport.request("GET",ROOT,null);
            if (!actor.sameSession(session.current())) return result(Outcome.DENIED,null);
            Outcome status=check(response);
            if (status!=Outcome.OK) return result(status,null);
            if (!(response.body instanceof List)) return result(Outcome.INVALID_RESPONSE,null);
            List<Row> rows=new ArrayList<>();
            for (Object value:(List<?>)response.body) {
                if (!(value instanceof Map)) return result(Outcome.INVALID_RESPONSE,null);
                Map<?,?> object=(Map<?,?>)value;
                if (!"hourly".equals(object.get("serviceType"))) continue;
                Row row=decodeRow(object);
                if (row==null) return result(Outcome.INVALID_RESPONSE,null);
                if (actor.verifiedAdmin || row.assigned && actor.id.equals(row.assignedDriverId)) rows.add(row);
            }
            return result(Outcome.OK,Collections.unmodifiableList(rows));
        } catch (Exception e) { return result(Outcome.NETWORK_ERROR,null); }
    }
    Result<Detail> detail(String id) {
        if (!enabled) return result(Outcome.DISABLED,null);
        MobilityQa.Actor actor=session.current();
        if (actor==null || !actor.valid() || !actor.verifiedAdmin || !safeId(id)) return result(Outcome.DENIED,null);
        return detailFor(actor,id);
    }
    private Result<Detail> detailFor(MobilityQa.Actor actor, String id) {
        try {
            if (!actor.sameSession(session.current())) return result(Outcome.DENIED,null);
            Response response=transport.request("GET",ROOT+"/"+segment(id)+"/mobility-detail",null);
            if (!actor.sameSession(session.current())) return result(Outcome.DENIED,null);
            Outcome status=check(response);
            if (status!=Outcome.OK) return result(status,null);
            Detail detail=decodeDetail(response.body);
            if (detail==null || !id.equals(detail.id)) return result(Outcome.INVALID_RESPONSE,null);
            synchronized (this) { refreshRequired.remove(id); }
            return result(Outcome.OK,detail);
        } catch (Exception e) { return result(Outcome.NETWORK_ERROR,null); }
    }
    Result<Detail> perform(Row row, Detail before, Action action, Quote quote, String driver) {
        if (!enabled) return result(Outcome.DISABLED,null);
        MobilityQa.Actor actor=session.current();
        if (actor==null || !actor.valid() || !actor.verifiedAdmin || row==null || before==null
                || !row.id.equals(before.id) || !row.status.equals(before.status)
                || row.assigned!=before.assigned || !Objects.equals(row.assignedDriverId,before.assignedDriverId)
                || !permitted(row,action) || !safeId(row.id)) return result(Outcome.DENIED,null);
        Map<String,Object> body;
        String suffix, expected;
        switch(action) {
            case QUOTE:
                if (quote==null || !quote.valid(before.requestedMinutes)) return result(Outcome.DENIED,null);
                body=quote.payload(); suffix="mobility-quote"; expected="quoted"; break;
            case ASSIGN:
                if (!safeId(driver) || !drivers.authorized(driver)) return result(Outcome.DENIED,null);
                body=Collections.singletonMap("driverId",driver); suffix="mobility-assign"; expected="accepted"; break;
            case CONFIRM: body=Collections.emptyMap(); suffix="mobility-confirm"; expected="confirmed"; break;
            case CANCEL: body=Collections.emptyMap(); suffix="mobility-cancel"; expected="cancelled"; break;
            default: return result(Outcome.DENIED,null);
        }
        final String flightKey=actor.id.length()+":"+actor.id+row.id;
        synchronized (IN_FLIGHT) {
            if (!IN_FLIGHT.add(flightKey)) return result(Outcome.DENIED,null);
        }
        synchronized (this) {
            if (refreshRequired.contains(row.id)) {
                synchronized (IN_FLIGHT) { IN_FLIGHT.remove(flightKey); }
                return result(Outcome.REFRESH_REQUIRED,null);
            }
        }
        try {
            if (!actor.sameSession(session.current())) return result(Outcome.DENIED,null);
            Result<List<Row>> freshRows=list();
            if (freshRows.outcome!=Outcome.OK) return result(freshRows.outcome,null);
            Row fresh=null;
            for (Row candidate:freshRows.value) if (row.id.equals(candidate.id)) { fresh=candidate; break; }
            if (fresh==null || !permitted(fresh,action) || !row.status.equals(fresh.status)
                    || row.assigned!=fresh.assigned || !Objects.equals(row.assignedDriverId,fresh.assignedDriverId))
                return result(Outcome.CONFLICT,null);
            Result<Detail> freshDetail=detailFor(actor,row.id);
            if (freshDetail.outcome!=Outcome.OK) return result(freshDetail.outcome,null);
            Detail latest=freshDetail.value;
            if (!before.sameRequest(latest) || !before.sameQuote(latest) || !before.status.equals(latest.status)
                    || before.assigned!=latest.assigned || !Objects.equals(before.assignedDriverId,latest.assignedDriverId))
                return result(Outcome.CONFLICT,null);
            if (!actor.sameSession(session.current())) return result(Outcome.DENIED,null);
            Response response;
            try { response=transport.request("POST",ROOT+"/"+segment(row.id)+"/"+suffix,body); }
            catch (Exception e) {
                synchronized (this) { refreshRequired.add(row.id); }
                detailFor(actor,row.id);
                return result(Outcome.NETWORK_ERROR,null);
            }
            if (!actor.sameSession(session.current())) return result(Outcome.DENIED,null);
            if (response==null) {
                synchronized (this) { refreshRequired.add(row.id); }
                detailFor(actor,row.id);
                return result(Outcome.NETWORK_ERROR,null);
            }
            Outcome status=check(response);
            if (status==Outcome.CONFLICT) {
                synchronized (this) { refreshRequired.add(row.id); }
                detailFor(actor,row.id);
                return result(status,null);
            }
            if (response.status>=500) {
                synchronized (this) { refreshRequired.add(row.id); }
                detailFor(actor,row.id);
                return result(status,null);
            }
            if (status!=Outcome.OK) return result(status,null);
            synchronized (this) { refreshRequired.add(row.id); }
            if (!(response.body instanceof Map)) return result(Outcome.INVALID_RESPONSE,null);
            Map<?,?> partial=(Map<?,?>)response.body;
            if (!row.id.equals(partial.get("id")) || !expected.equals(partial.get("status"))
                    || !"hourly".equals(partial.get("serviceType"))
                    || (action==Action.QUOTE && !Boolean.FALSE.equals(partial.get("assigned")))
                    || (action==Action.ASSIGN && !Boolean.TRUE.equals(partial.get("assigned"))))
                return result(Outcome.INVALID_RESPONSE,null);
            Result<Detail> refreshed=detailFor(actor,row.id);
            if (refreshed.outcome!=Outcome.OK) return result(Outcome.REFRESH_REQUIRED,null);
            Detail after=refreshed.value;
            if (!expected.equals(after.status) || action==Action.QUOTE && after.assigned
                    || action==Action.ASSIGN && (!after.assigned || !driver.equals(after.assignedDriverId))
                    || !before.sameRequest(after) || action!=Action.QUOTE && !before.sameQuote(after)
                    || action==Action.CONFIRM && (!after.assigned || !Objects.equals(before.assignedDriverId,after.assignedDriverId))
                    || action==Action.QUOTE && (after.quote==null || after.quote.price!=quote.price
                        || after.quote.duration!=quote.duration || !Objects.equals(after.quote.km,quote.km)
                        || !after.quote.extraTime.equals(quote.extraTime) || !after.quote.extraKm.equals(quote.extraKm)
                        || !after.quote.notes.equals(quote.notes))) {
                synchronized (this) { refreshRequired.add(row.id); }
                return result(Outcome.INVALID_RESPONSE,null);
            }
            return refreshed;
        } finally { synchronized (IN_FLIGHT) { IN_FLIGHT.remove(flightKey); } }
    }
    static boolean permitted(Row row, Action action) {
        if (row==null) return false;
        if (action==null) return false;
        switch(action) {
            case QUOTE: return row.canQuote && "requested".equals(row.status) && !row.assigned;
            case ASSIGN: return row.canAssign && "accepted".equals(row.status) && !row.assigned;
            case CONFIRM: return row.canConfirm && "accepted".equals(row.status) && row.assigned;
            case CANCEL: return "requested".equals(row.status) || "quoted".equals(row.status)
                || "accepted".equals(row.status) || "confirmed".equals(row.status);
            default: return false;
        }
    }
    private static Row decodeRow(Map<?,?> m) {
        String id=str(m.get("id")), state=str(m.get("status")), driver=nullableString(m.get("assignedDriverId"));
        Boolean assigned=bool(m.get("assigned")), quote=bool(m.get("canMobilityQuote")),
            assign=bool(m.get("canMobilityAssign")), confirm=bool(m.get("canMobilityConfirm"));
        if (!safeId(id) || !state(state) || assigned==null || quote==null || assign==null || confirm==null
                || !Boolean.FALSE.equals(m.get("canQuote")) || !Boolean.FALSE.equals(m.get("canRelease"))
                || assigned && !safeId(driver) || !assigned && driver!=null && !driver.isEmpty()) return null;
        return new Row(id,state,assigned,driver,quote,assign,confirm);
    }
    private static Detail decodeDetail(Object value) {
        if (!(value instanceof Map)) return null;
        Map<?,?> m=(Map<?,?>)value;
        try {
            String id=str(m.get("id")), state=str(m.get("status")), origin=str(m.get("origin")),
                mode=str(m.get("mobilityMode")), driver=nullableString(m.get("assignedDriverId")),
                itinerary=nullableString(m.get("itineraryNotes"));
            Integer passengers=integer(m.get("passengers")), bags=integer(m.get("bags")),
                requested=integer(m.get("requestedDurationMinutes"));
            Integer price=m.get("price")==null ? null : integer(m.get("price"));
            Boolean assigned=bool(m.get("assigned"));
            if (!safeId(id) || !state(state) || !"hourly".equals(m.get("serviceType"))
                    || m.get("destination")!=null || origin==null || origin.trim().isEmpty()
                    || mode==null || mode.trim().isEmpty() || passengers==null || passengers<1
                    || bags==null || bags<0 || requested==null || requested<1 || requested>1440
                    || assigned==null || assigned && !safeId(driver)
                    || !assigned && driver!=null && !driver.isEmpty()
                    || m.get("price")!=null && price==null) return null;
            Quote quote=null;
            if (m.get("quote")!=null) {
                if (!(m.get("quote") instanceof Map)) return null;
                Map<?,?> q=(Map<?,?>)m.get("quote");
                Integer qp=integer(q.get("price_uyu")), duration=integer(q.get("included_duration_minutes"));
                Integer km=q.get("included_km")==null ? null : integer(q.get("included_km"));
                if (qp==null || duration==null || q.get("included_km")!=null && km==null) return null;
                quote=new Quote(qp,duration,km,str(q.get("extra_time_terms")),str(q.get("extra_km_terms")),nullableString(q.get("quote_notes")));
                if (!quote.valid(requested)) return null;
            }
            LocalDateTime start=LocalDateTime.of(LocalDate.parse(str(m.get("date"))),LocalTime.parse(str(m.get("time"))));
            start.atZone(ZoneId.of("America/Montevideo"));
            return new Detail(id,state,origin,mode,itinerary,driver,start,passengers,bags,requested,price,assigned,quote);
        } catch (RuntimeException e) { return null; }
    }
    private static boolean state(String value) {
        return "requested".equals(value)||"quoted".equals(value)||"accepted".equals(value)
            ||"confirmed".equals(value)||"cancelled".equals(value);
    }
    private static String str(Object value) { return value instanceof String ? (String)value : null; }
    private static String nullableString(Object value) { return value==null ? null : str(value); }
    private static Boolean bool(Object value) { return value instanceof Boolean ? (Boolean)value : null; }
    private static Integer integer(Object value) {
        if (!(value instanceof Number)) return null;
        double d=((Number)value).doubleValue();
        return Double.isFinite(d) && d==Math.rint(d) && d>=Integer.MIN_VALUE && d<=Integer.MAX_VALUE ? (int)d : null;
    }
    private static boolean safeId(String id) {
        if (id==null || id.trim().isEmpty() || id.length()>256 || id.equals(".") || id.equals("..")) return false;
        for (int i=0;i<id.length();i++) if (Character.isISOControl(id.charAt(i))) return false;
        return true;
    }
    private static String segment(String value) {
        byte[] bytes=value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        StringBuilder out=new StringBuilder();
        final char[] hex="0123456789ABCDEF".toCharArray();
        for (byte b:bytes) {
            int c=b&255;
            if (c>='a'&&c<='z' || c>='A'&&c<='Z' || c>='0'&&c<='9'
                    || c=='-' || c=='_' || c=='.' || c=='~') out.append((char)c);
            else out.append('%').append(hex[c>>>4]).append(hex[c&15]);
        }
        return out.toString();
    }
    private static Outcome check(Response response) {
        if (response==null) return Outcome.NETWORK_ERROR;
        switch(response.status) {
            case 200: return Outcome.OK; case 401: return Outcome.UNAUTHENTICATED;
            case 403: return Outcome.FORBIDDEN; case 404: return Outcome.NOT_FOUND;
            case 409: return Outcome.CONFLICT; case 503: return Outcome.UNAVAILABLE;
            default: return Outcome.HTTP_ERROR;
        }
    }
    private static <T> Result<T> result(Outcome outcome,T value) { return new Result<>(outcome,value); }
}
