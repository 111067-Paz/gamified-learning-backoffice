package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Periodic cleanup scheduler that purges expired export jobs.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ExportJobCleanupScheduler {

    /** Repository managing export jobs. */
    private final ExportJobRepository exportJobRepository;

    /**
     * Periodically finds expired export jobs and purges content.
     */
    @Scheduled(cron = "${app.reports.export-cleanup-cron:0 0 * * * *}")
    @Transactional
    public void purgeExpiredJobs() {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final List<ExportJob> expiredJobs =
                exportJobRepository.findByStatusAndExpiresAtBefore(ExportStatus.COMPLETED, now);

        for (ExportJob job : expiredJobs) {
            exportJobRepository.purgeExpiredJobContent(job.getId());
            log.info("Purged binary content for expired export job {}", job.getId());
        }
    }
}
