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
    enum Outcome { DISABLED, DENIED, UNAUTHENTICATED, FORBIDDEN, BUSY, CONFLICT, HTTP_ERROR, NETWORK_ERROR, INVALID_RESPONSE, UPDATED }

    static final class Actor {
        final String id;
        final boolean authenticated, verifiedAdmin;
        final long sessionGeneration;
        Actor(String id, boolean authenticated, boolean verifiedAdmin, long sessionGeneration) {
            this.id = id;
            this.authenticated = authenticated;
            this.verifiedAdmin = verifiedAdmin;
            this.sessionGeneration = sessionGeneration;
        }
        boolean valid() { return authenticated && present(id); }
        boolean sameSession(Actor other) {
            return other != null && valid() && other.valid() && id.equals(other.id)
                && sessionGeneration == other.sessionGeneration && verifiedAdmin == other.verifiedAdmin;
        }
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
                && (state != State.CONFIRMED || present(assignedDriverId))
                && ((state != State.REQUESTED && state != State.QUOTED) || !assigned());
        }
        boolean assigned() { return present(assignedDriverId); }
        boolean sameSnapshot(Request other) {
            return other != null && Objects.equals(id, other.id) && state == other.state
                && Objects.equals(assignedDriverId, other.assignedDriverId)
                && Objects.equals(modality, other.modality) && Objects.equals(start, other.start)
                && Objects.equals(end, other.end) && Objects.equals(pickup, other.pickup)
                && passengers == other.passengers && luggage == other.luggage
                && Objects.equals(itinerary, other.itinerary) && Objects.equals(quote, other.quote)
                && Objects.equals(conditions, other.conditions);
        }
    }

    static final class Command {
        final Action action;
        final String quote, conditions, driverId;
        private Command(Action action, String quote, String conditions, String driverId) {
            this.action = action;
            this.quote = quote;
            this.conditions = conditions;
            this.driverId = driverId;
        }
        static Command quote(String quote, String conditions) { return new Command(Action.QUOTE, quote, conditions, null); }
        static Command assign(String driverId) { return new Command(Action.ASSIGN, null, null, driverId); }
        static Command confirm() { return new Command(Action.CONFIRM, null, null, null); }
        boolean valid() {
            if (action == null) return false;
            switch (action) {
                case QUOTE: return present(quote) && present(conditions);
                case ASSIGN: return present(driverId);
                case CONFIRM: return true;
                default: return false;
            }
        }
    }
    interface Session { Actor current(); }
    interface Transport { Response send(Command command, Request request) throws Exception; }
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
    Result perform(Command command, Request request) {
        if (!enabled) return new Result(Outcome.DISABLED, null);
        Actor actor = session.current();
        if (command == null || !command.valid() || !allowed(actor, request, command.action))
            return new Result(Outcome.DENIED, null);
        synchronized (this) {
            if (busy) return new Result(Outcome.BUSY, null);
            busy = true;
        }
        try {
            Actor beforeSend = session.current();
            if (!actor.sameSession(beforeSend) || !beforeSend.verifiedAdmin)
                return new Result(Outcome.DENIED, null);
            Response response = transport.send(command, request);
            Actor current = session.current();
            if (!actor.sameSession(current) || !current.verifiedAdmin) return new Result(Outcome.DENIED, null);
            if (response == null) return new Result(Outcome.NETWORK_ERROR, null);
            if (response.status == 401) return new Result(Outcome.UNAUTHENTICATED, null);
            if (response.status == 403) return new Result(Outcome.FORBIDDEN, null);
            if (response.status == 409) return new Result(Outcome.CONFLICT, null);
            if (response.status < 200 || response.status >= 300) return new Result(Outcome.HTTP_ERROR, null);
            Request updated = response.request;
            if (updated == null || !updated.valid() || !request.id.equals(updated.id)
                    || !transition(command, request, updated)) return new Result(Outcome.INVALID_RESPONSE, null);
            return new Result(Outcome.UPDATED, updated);
        } catch (Exception e) {
            return new Result(Outcome.NETWORK_ERROR, null);
        } finally {
            synchronized (this) { busy = false; }
        }
    }
    private static boolean transition(Command command, Request before, Request after) {
        if (!Objects.equals(before.modality, after.modality) || !Objects.equals(before.start, after.start)
                || !Objects.equals(before.end, after.end) || !Objects.equals(before.pickup, after.pickup)
                || before.passengers != after.passengers || before.luggage != after.luggage
                || !Objects.equals(before.itinerary, after.itinerary)) return false;
        if (command.action != Action.QUOTE
                && (!Objects.equals(before.quote, after.quote) || !Objects.equals(before.conditions, after.conditions)))
            return false;
        switch (command.action) {
            case QUOTE: return after.state == State.QUOTED && !after.assigned()
                && command.quote.equals(after.quote) && command.conditions.equals(after.conditions);
            case ASSIGN: return after.state == State.ACCEPTED && command.driverId.equals(after.assignedDriverId);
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
