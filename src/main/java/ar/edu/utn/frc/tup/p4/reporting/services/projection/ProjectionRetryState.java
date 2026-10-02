package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Failures in a row of one projection, kept by the job between runs (#305).
 * Past the limit the projection reads one event per transaction to find the
 * failing one, and then skips it.
 */
@Getter
@RequiredArgsConstructor
final class ProjectionRetryState {

    /** Projection name in reporting.projection_checkpoint. */
    private final String projector;

    /** Failed batches in a row. */
    private int failures;

    /** True while the projection reads one event per transaction. */
    private boolean isolating;

    /** Records a batch that committed. */
    void recordSuccess() {
        failures = 0;
    }

    /**
     * Records a batch that failed.
     *
     * @return the failures in a row, this one included
     */
    int recordFailure() {
        failures++;
        return failures;
    }

    /** Starts reading one event per transaction. */
    void startIsolating() {
        isolating = true;
        failures = 0;
    }

    /** Back to full batches with no failures. */
    void reset() {
        isolating = false;
        failures = 0;
    }
}
