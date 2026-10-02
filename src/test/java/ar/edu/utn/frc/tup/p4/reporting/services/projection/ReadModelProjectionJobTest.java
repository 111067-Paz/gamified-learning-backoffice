package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReadModelProjectionJobTest {

    private static final ProjectionBatchResult FULL = new ProjectionBatchResult(10, 3, true);
    private static final ProjectionBatchResult LAST = new ProjectionBatchResult(4, 2, false);

    @Mock
    private ReadModelProjector readModelProjector;

    private ReadModelProjectionProperties properties;

    private ReadModelProjectionJob job;

    @BeforeEach
    void setUp() {
        properties = new ReadModelProjectionProperties();
        properties.setMaxBatchesPerRun(3);
        job = new ReadModelProjectionJob(readModelProjector, properties);
    }

    @Test
    @DisplayName("Disabled projection does not touch the read model")
    void run_disabled_doesNothing() {
        // GIVEN
        properties.setEnabled(false);

        // WHEN
        job.run();

        // THEN
        verifyNoInteractions(readModelProjector);
    }

    @Test
    @DisplayName("It keeps projecting while batches come full and stops at the first partial one")
    void run_fullThenPartialBatch_stopsAfterPartial() {
        // GIVEN
        when(readModelProjector.projectNextBatch(any())).thenReturn(FULL, LAST);

        // WHEN
        job.run();

        // THEN
        verify(readModelProjector, times(2)).projectNextBatch(any());
    }

    @Test
    @DisplayName("A backlog never holds the scheduler for more than the per-run limit")
    void run_backlogLongerThanLimit_stopsAtMaxBatches() {
        // GIVEN
        when(readModelProjector.projectNextBatch(any())).thenReturn(FULL);

        // WHEN
        job.run();

        // THEN
        verify(readModelProjector, times(3)).projectNextBatch(any());
    }

    @Test
    @DisplayName("A failed batch is logged and retried on the next run, never propagated")
    void run_batchFails_doesNotPropagate() {
        // GIVEN
        when(readModelProjector.projectNextBatch(any())).thenThrow(new IllegalStateException("db down"));

        // WHEN / THEN
        assertDoesNotThrow(job::run);
    }
}
