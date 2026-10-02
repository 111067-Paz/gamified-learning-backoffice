package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Runs the cohort read model projector every few minutes (#305). Each batch
 * is its own transaction; a failed one is retried whole on the next run.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReadModelProjectionJob {

    /** The projector, called through its transactional proxy. */
    private final ReadModelProjector readModelProjector;

    /** Settings of the projection. */
    private final ReadModelProjectionProperties properties;

    /**
     * Projects the pending batches, up to the per-run limit.
     */
    @Scheduled(
            initialDelayString = "${reporting.projection.initial-delay-ms:15000}",
            fixedDelayString = "${reporting.projection.fixed-delay-ms:60000}")
    public void run() {
        if (!properties.isEnabled()) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int projectedEvents = 0;
        try {
            for (int batch = 0; batch < properties.getMaxBatchesPerRun(); batch++) {
                ProjectionBatchResult result = readModelProjector.projectNextBatch(now);
                projectedEvents += result.projectedEvents();
                if (!result.hasMore()) {
                    break;
                }
            }
        } catch (RuntimeException projectionFailure) {
            log.error("Read model projection failed after {} events, retrying on the next run",
                    projectedEvents, projectionFailure);
            return;
        }
        if (projectedEvents > 0) {
            log.info("Projected {} ingested events into the cohort read model", projectedEvents);
        }
    }
}
