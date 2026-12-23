package uy.viatraslados.conductor;

import java.util.List;

/** Revalidates access on opening, independently of notification delivery. */
final class MobilityOpenQa {
    static final class Result {
        final MobilityRepositoryQa.Row row;
        final MobilityRepositoryQa.Detail detail;
        Result(MobilityRepositoryQa.Row row, MobilityRepositoryQa.Detail detail) {
            this.row=row; this.detail=detail;
        }
    }
    static Result resolve(MobilityQa.Session session, MobilityRepositoryQa repository, String id) {
        MobilityQa.Actor actor=session.current();
        if (actor==null || !actor.valid() || id==null) return null;
        if (actor.verifiedAdmin) {
            MobilityRepositoryQa.Result<MobilityRepositoryQa.Detail> detail=repository.detail(id);
            if (detail.outcome!=MobilityRepositoryQa.Outcome.OK || !actor.sameSession(session.current())) return null;
            MobilityRepositoryQa.Row row=find(repository.list(),id);
            return actor.sameSession(session.current()) ? new Result(row,detail.value) : null;
        }
        MobilityRepositoryQa.Row row=find(repository.list(),id);
        return actor.sameSession(session.current()) && row!=null
            && row.assigned && actor.id.equals(row.assignedDriverId) ? new Result(row,null) : null;
    }
    private static MobilityRepositoryQa.Row find(MobilityRepositoryQa.Result<List<MobilityRepositoryQa.Row>> result, String id) {
        if (result.outcome!=MobilityRepositoryQa.Outcome.OK) return null;
        for (MobilityRepositoryQa.Row row:result.value) if (id.equals(row.id)) return row;
        return null;
    }
}
