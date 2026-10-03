package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class ExportJobCleanupSchedulerTest {

    @Mock
    private ExportJobRepository exportJobRepository;

    private ExportJobCleanupScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new ExportJobCleanupScheduler(exportJobRepository);
    }

    @Test
    @DisplayName("purgeExpiredJobs purges binary content and marks expired for completed jobs past expiration")
    void purgeExpiredJobs_findsExpired_purgesContent() {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        ExportJob job = new ExportJob();
        job.setId(jobId);
        job.setStatus(ExportStatus.COMPLETED);
        job.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusHours(1));

        when(exportJobRepository.findByStatusAndExpiresAtBefore(eq(ExportStatus.COMPLETED), any(OffsetDateTime.class)))
                .thenReturn(List.of(job));

        // WHEN
        scheduler.purgeExpiredJobs();

        // THEN
        verify(exportJobRepository).purgeExpiredJobContent(jobId);
    }
}
