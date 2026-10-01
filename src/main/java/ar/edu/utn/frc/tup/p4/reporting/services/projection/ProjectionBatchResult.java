package ar.edu.utn.frc.tup.p4.reporting.services.projection;

/**
 * Outcome of one projection transaction.
 *
 * @param projectedEvents events read past the checkpoint
 * @param affectedStudents students whose summary and risk were recomputed
 * @param hasMore true when the batch was full and more events may be waiting
 */
public record ProjectionBatchResult(int projectedEvents, int affectedStudents, boolean hasMore) {

    /** Result of a run that found nothing new. */
    public static final ProjectionBatchResult EMPTY = new ProjectionBatchResult(0, 0, false);
}
