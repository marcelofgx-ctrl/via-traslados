package uy.viatraslados.conductor;

import java.time.Instant;

public final class MobilityQaTest {
    static int checks;
    static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check " + checks);
    }
    static MobilityQa.Request request(MobilityQa.State state, String driver, String quote) {
        return new MobilityQa.Request("request-1", state, driver, "Por horas",
            Instant.parse("2030-01-02T02:00:00Z"), Instant.parse("2030-01-02T04:30:00Z"),
            "Recogida sintética", 2, 1, "Itinerario sintético", quote, "Condiciones sintéticas");
    }
    public static void main(String[] args) {
        MobilityQa.Actor admin = new MobilityQa.Actor("admin", true, true, 1);
        MobilityQa.Actor driver = new MobilityQa.Actor("driver", true, false, 1);
        MobilityQa.Actor stranger = new MobilityQa.Actor("other", true, false, 1);
        MobilityQa.Actor locked = new MobilityQa.Actor("admin", false, true, 1);
        MobilityQa.Request requested = request(MobilityQa.State.REQUESTED, "", "");
        MobilityQa.Request quoted = request(MobilityQa.State.QUOTED, "", "Cotización humana");
        MobilityQa.Request accepted = request(MobilityQa.State.ACCEPTED, "", "Cotización humana");
        MobilityQa.Request assigned = request(MobilityQa.State.ACCEPTED, "driver", "Cotización humana");
        MobilityQa.Request confirmed = request(MobilityQa.State.CONFIRMED, "driver", "Cotización humana");

        MobilityQa.Command quote = MobilityQa.Command.quote("Cotización humana", "Condiciones sintéticas");
        check(MobilityQa.disabled().perform(quote, requested).outcome == MobilityQa.Outcome.DISABLED);
        check(MobilityQa.visible(admin, requested));
        check(!MobilityQa.visible(driver, requested));
        check(!MobilityQa.visible(locked, requested));
        check(!MobilityQa.visible(stranger, assigned));
        check(MobilityQa.visible(driver, assigned));
        check(!admin.sameSession(new MobilityQa.Actor("admin", true, false, 1)));
        check(requested.sameSnapshot(request(MobilityQa.State.REQUESTED, "", "")));
        check(!requested.sameSnapshot(quoted));
        check(MobilityQa.detail(driver, requested).isEmpty());
        String detail = MobilityQa.detail(admin, requested);
        check(detail.contains("Movilidad personalizada") && detail.contains("150 min"));
        check(detail.contains("01/01/2030 23:00") && detail.contains("02/01/2030 01:30"));
        check(detail.contains("Recogida sintética") && detail.contains("Valijas: 1"));
        check(detail.contains("Itinerario sintético") && detail.contains("Cotización humana: Pendiente"));
        check(MobilityQa.allowed(admin, requested, MobilityQa.Action.QUOTE));
        check(!MobilityQa.allowed(driver, requested, MobilityQa.Action.QUOTE));
        check(!MobilityQa.allowed(admin, quoted, MobilityQa.Action.ASSIGN));
        check(MobilityQa.allowed(admin, accepted, MobilityQa.Action.ASSIGN));
        check(!MobilityQa.allowed(admin, accepted, MobilityQa.Action.CONFIRM));
        check(MobilityQa.allowed(admin, assigned, MobilityQa.Action.CONFIRM));
        check(!MobilityQa.allowed(admin, confirmed, MobilityQa.Action.CONFIRM));
        check(!MobilityQa.allowed(admin, request(MobilityQa.State.CANCELLED, "", ""), MobilityQa.Action.QUOTE));

        MobilityQa ok = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, quoted));
        check(ok.perform(quote, requested).outcome == MobilityQa.Outcome.UPDATED);
        check(ok.perform(MobilityQa.Command.quote("", ""), requested).outcome == MobilityQa.Outcome.DENIED);
        MobilityQa conflict = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(409, null));
        check(conflict.perform(quote, requested).outcome == MobilityQa.Outcome.CONFLICT);
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(401, null))
            .perform(quote, requested).outcome == MobilityQa.Outcome.UNAUTHENTICATED);
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(403, null))
            .perform(quote, requested).outcome == MobilityQa.Outcome.FORBIDDEN);
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(500, null))
            .perform(quote, requested).outcome == MobilityQa.Outcome.HTTP_ERROR);
        MobilityQa failed = MobilityQa.simulated(() -> admin, (action, row) -> { throw new Exception(); });
        check(failed.perform(quote, requested).outcome == MobilityQa.Outcome.NETWORK_ERROR);
        MobilityQa wrong = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, assigned));
        check(wrong.perform(quote, requested).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        MobilityQa assignment = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, assigned));
        check(assignment.perform(MobilityQa.Command.assign("driver"), accepted).outcome == MobilityQa.Outcome.UPDATED);
        check(assignment.perform(MobilityQa.Command.assign("other"), accepted).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        check(assignment.perform(MobilityQa.Command.assign(""), accepted).outcome == MobilityQa.Outcome.DENIED);
        MobilityQa confirmation = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, confirmed));
        check(confirmation.perform(MobilityQa.Command.confirm(), assigned).outcome == MobilityQa.Outcome.UPDATED);
        MobilityQa.Request changedPickup = new MobilityQa.Request("request-1", MobilityQa.State.QUOTED, "",
            "Por horas", requested.start, requested.end, "Otra recogida", 2, 1,
            requested.itinerary, quote.quote, quote.conditions);
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(200, changedPickup))
            .perform(quote, requested).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        MobilityQa.Request changedQuote = request(MobilityQa.State.ACCEPTED, "driver", "Otro precio");
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(200, changedQuote))
            .perform(MobilityQa.Command.assign("driver"), accepted).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        MobilityQa.Request changedWindow = new MobilityQa.Request("request-1", MobilityQa.State.QUOTED, "",
            requested.modality, requested.start, requested.end.plusSeconds(60), requested.pickup,
            requested.passengers, requested.luggage, requested.itinerary, quote.quote, quote.conditions);
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(200, changedWindow))
            .perform(quote, requested).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        MobilityQa.Request changedCapacity = new MobilityQa.Request("request-1", MobilityQa.State.CONFIRMED, "driver",
            assigned.modality, assigned.start, assigned.end, assigned.pickup, 3,
            assigned.luggage, assigned.itinerary, assigned.quote, assigned.conditions);
        check(MobilityQa.simulated(() -> admin, (a, r) -> new MobilityQa.Response(200, changedCapacity))
            .perform(MobilityQa.Command.confirm(), assigned).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        int[] reads = {0};
        MobilityQa staleBeforeSend = MobilityQa.simulated(() -> ++reads[0] == 1 ? admin : stranger,
            (a, r) -> { throw new AssertionError("transport must not run"); });
        check(staleBeforeSend.perform(quote, requested).outcome == MobilityQa.Outcome.DENIED);
        MobilityQa.Actor[] current = {admin};
        MobilityQa switched = MobilityQa.simulated(() -> current[0], (action, row) -> {
            current[0] = stranger;
            return new MobilityQa.Response(200, quoted);
        });
        check(switched.perform(quote, requested).outcome == MobilityQa.Outcome.DENIED);
        current[0] = admin;
        MobilityQa renewed = MobilityQa.simulated(() -> current[0], (command, row) -> {
            current[0] = new MobilityQa.Actor("admin", true, true, 2);
            return new MobilityQa.Response(200, quoted);
        });
        check(renewed.perform(quote, requested).outcome == MobilityQa.Outcome.DENIED);
        MobilityQa[] nested = new MobilityQa[1];
        nested[0] = MobilityQa.simulated(() -> admin, (action, row) -> {
            check(nested[0].perform(action, row).outcome == MobilityQa.Outcome.BUSY);
            return new MobilityQa.Response(200, quoted);
        });
        check(nested[0].perform(quote, requested).outcome == MobilityQa.Outcome.UPDATED);
        System.out.println("MobilityQaTest: " + checks + " checks passed");
    }
}
