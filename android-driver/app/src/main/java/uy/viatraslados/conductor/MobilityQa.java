package uy.viatraslados.conductor;

import java.time.Instant;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/** Disconnected QA model. The real wire contract and authorization are not yet integrated. */
final class MobilityQa {
    enum State { REQUESTED, QUOTED, ACCEPTED, CONFIRMED, CANCELLED }
    enum Action { QUOTE, ASSIGN, CONFIRM }
    enum Outcome { DISABLED, DENIED, BUSY, CONFLICT, NETWORK_ERROR, INVALID_RESPONSE, UPDATED }

    static final class Actor {
        final String id;
        final boolean authenticated, verifiedAdmin;
        Actor(String id, boolean authenticated, boolean verifiedAdmin) {
            this.id = id;
            this.authenticated = authenticated;
            this.verifiedAdmin = verifiedAdmin;
        }
        boolean valid() { return authenticated && present(id); }
    }

    static final class Request {
        final String id, assignedDriverId, modality, pickup, itinerary, quote, conditions;
        final State state;
        final Instant start, end;
        final int passengers, luggage;
        Request(String id, State state, String assignedDriverId, String modality, Instant start,
                Instant end, String pickup, int passengers, int luggage, String itinerary,
                String quote, String conditions) {
            this.id = id;
            this.state = state;
            this.assignedDriverId = assignedDriverId;
            this.modality = modality;
            this.start = start;
            this.end = end;
            this.pickup = pickup;
            this.passengers = passengers;
            this.luggage = luggage;
            this.itinerary = itinerary;
            this.quote = quote;
            this.conditions = conditions;
        }
        boolean valid() {
            return present(id) && state != null && present(modality) && start != null && end != null
                && end.isAfter(start) && present(pickup) && passengers > 0 && luggage >= 0
                && (state != State.CONFIRMED || present(assignedDriverId));
        }
        boolean assigned() { return present(assignedDriverId); }
    }

    interface Session { Actor current(); }
    interface Transport { Response send(Action action, Request request) throws Exception; }
    static final class Response {
        final int status;
        final Request request;
        Response(int status, Request request) { this.status = status; this.request = request; }
    }
    static final class Result {
        final Outcome outcome;
        final Request request;
        Result(Outcome outcome, Request request) { this.outcome = outcome; this.request = request; }
    }

    private final boolean enabled;
    private final Session session;
    private final Transport transport;
    private boolean busy;

    private MobilityQa(boolean enabled, Session session, Transport transport) {
        this.enabled = enabled;
        this.session = session;
        this.transport = transport;
    }
    static MobilityQa disabled() { return new MobilityQa(false, null, null); }
    static MobilityQa simulated(Session session, Transport transport) {
        return new MobilityQa(true, Objects.requireNonNull(session), Objects.requireNonNull(transport));
    }
    static boolean visible(Actor actor, Request request) {
        return actor != null && actor.valid() && request != null && request.valid()
            && (actor.verifiedAdmin || (request.assigned() && actor.id.equals(request.assignedDriverId)));
    }
    static boolean allowed(Actor actor, Request request, Action action) {
        if (!visible(actor, request) || !actor.verifiedAdmin || action == null) return false;
        switch (action) {
            case QUOTE: return request.state == State.REQUESTED && !request.assigned();
            case ASSIGN: return request.state == State.ACCEPTED && !request.assigned();
            case CONFIRM: return request.state == State.ACCEPTED && request.assigned();
            default: return false;
        }
    }
    Result perform(Action action, Request request) {
        if (!enabled) return new Result(Outcome.DISABLED, null);
        Actor actor = session.current();
        if (!allowed(actor, request, action)) return new Result(Outcome.DENIED, null);
        synchronized (this) {
            if (busy) return new Result(Outcome.BUSY, null);
            busy = true;
        }
        try {
            Response response = transport.send(action, request);
            Actor current = session.current();
            if (current == null || !current.valid() || !current.verifiedAdmin
                    || !current.id.equals(actor.id)) return new Result(Outcome.DENIED, null);
            if (response == null) return new Result(Outcome.NETWORK_ERROR, null);
            if (response.status == 409) return new Result(Outcome.CONFLICT, null);
            if (response.status < 200 || response.status >= 300) return new Result(Outcome.NETWORK_ERROR, null);
            Request updated = response.request;
            if (updated == null || !updated.valid() || !request.id.equals(updated.id)
                    || !transition(action, request, updated)) return new Result(Outcome.INVALID_RESPONSE, null);
            return new Result(Outcome.UPDATED, updated);
        } catch (Exception e) {
            return new Result(Outcome.NETWORK_ERROR, null);
        } finally {
            synchronized (this) { busy = false; }
        }
    }
    private static boolean transition(Action action, Request before, Request after) {
        switch (action) {
            case QUOTE: return after.state == State.QUOTED && !after.assigned() && present(after.quote);
            case ASSIGN: return after.state == State.ACCEPTED && after.assigned();
            case CONFIRM: return after.state == State.CONFIRMED
                && before.assignedDriverId.equals(after.assignedDriverId);
            default: return false;
        }
    }
    static String detail(Actor actor, Request request) {
        if (!visible(actor, request)) return "";
        DateTimeFormatter format = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Montevideo"));
        return "Movilidad personalizada · " + request.modality + " · "
            + Duration.between(request.start, request.end).toMinutes() + " min"
            + "\nInicio: " + format.format(request.start) + "\nFin: " + format.format(request.end)
            + "\nRecogida: " + request.pickup + "\nPasajeros: " + request.passengers
            + " · Valijas: " + request.luggage + "\nItinerario: " + text(request.itinerary)
            + "\nCotización humana: " + text(request.quote) + "\nCondiciones: " + text(request.conditions)
            + "\nEstado: " + request.state + (request.assigned() ? " · asignado" : " · sin asignar");
    }
    private static String text(String value) { return present(value) ? value : "Pendiente"; }
    private static boolean present(String value) { return value != null && !value.trim().isEmpty(); }
}
