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
        MobilityQa.Actor admin = new MobilityQa.Actor("admin", true, true);
        MobilityQa.Actor driver = new MobilityQa.Actor("driver", true, false);
        MobilityQa.Actor stranger = new MobilityQa.Actor("other", true, false);
        MobilityQa.Actor locked = new MobilityQa.Actor("admin", false, true);
        MobilityQa.Request requested = request(MobilityQa.State.REQUESTED, "", "");
        MobilityQa.Request quoted = request(MobilityQa.State.QUOTED, "", "Cotización humana");
        MobilityQa.Request accepted = request(MobilityQa.State.ACCEPTED, "", "Cotización humana");
        MobilityQa.Request assigned = request(MobilityQa.State.ACCEPTED, "driver", "Cotización humana");
        MobilityQa.Request confirmed = request(MobilityQa.State.CONFIRMED, "driver", "Cotización humana");

        check(MobilityQa.disabled().perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.DISABLED);
        check(MobilityQa.visible(admin, requested));
        check(!MobilityQa.visible(driver, requested));
        check(!MobilityQa.visible(locked, requested));
        check(!MobilityQa.visible(stranger, assigned));
        check(MobilityQa.visible(driver, assigned));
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
        check(ok.perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.UPDATED);
        MobilityQa conflict = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(409, null));
        check(conflict.perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.CONFLICT);
        MobilityQa failed = MobilityQa.simulated(() -> admin, (action, row) -> { throw new Exception(); });
        check(failed.perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.NETWORK_ERROR);
        MobilityQa wrong = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, assigned));
        check(wrong.perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.INVALID_RESPONSE);
        MobilityQa assignment = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, assigned));
        check(assignment.perform(MobilityQa.Action.ASSIGN, accepted).outcome == MobilityQa.Outcome.UPDATED);
        MobilityQa confirmation = MobilityQa.simulated(() -> admin, (action, row) -> new MobilityQa.Response(200, confirmed));
        check(confirmation.perform(MobilityQa.Action.CONFIRM, assigned).outcome == MobilityQa.Outcome.UPDATED);
        MobilityQa.Actor[] current = {admin};
        MobilityQa switched = MobilityQa.simulated(() -> current[0], (action, row) -> {
            current[0] = stranger;
            return new MobilityQa.Response(200, quoted);
        });
        check(switched.perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.DENIED);
        MobilityQa[] nested = new MobilityQa[1];
        nested[0] = MobilityQa.simulated(() -> admin, (action, row) -> {
            check(nested[0].perform(action, row).outcome == MobilityQa.Outcome.BUSY);
            return new MobilityQa.Response(200, quoted);
        });
        check(nested[0].perform(MobilityQa.Action.QUOTE, requested).outcome == MobilityQa.Outcome.UPDATED);
        System.out.println("MobilityQaTest: " + checks + " checks passed");
    }
}
