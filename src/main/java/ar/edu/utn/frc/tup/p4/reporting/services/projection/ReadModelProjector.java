package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import java.time.OffsetDateTime;

/**
 * Projects the ingested events into the cohort read model of V19 (#305):
 * challenge outcomes of T03 into student_activity_summary, and the roster.
 */
public interface ReadModelProjector {

    /**
     * Projects the next batch after the checkpoint, in one transaction.
     *
     * @param now instant of the run, also used to recompute the risk
     * @return what was projected
     */
    ProjectionBatchResult projectNextBatch(OffsetDateTime now);
}
