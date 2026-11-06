package ar.edu.utn.frc.tup.p4.reporting.services.practice;

import ar.edu.utn.frc.tup.p4.reporting.configs.t05.PracticeClientConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the refresh of the attempt counts of Practicals (T05) every half hour
 * by default (reporting.practice.sync-cron). The lock keeps two replicas from
 * asking for the same courses at once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = PracticeClientConfig.ENABLED_PROPERTY, havingValue = "true")
public class PracticeSummarySyncJob {

    /** The refresh. */
    private final PracticeSummarySyncService syncService;

    /**
     * Refreshes the counts of every known course. A failure is logged and the
     * next run tries again: the stored counts stay as they were.
     */
    @Scheduled(cron = "${reporting.practice.sync-cron:0 */30 * * * *}")
    @SchedulerLock(name = "practiceSummarySync", lockAtMostFor = "PT20M", lockAtLeastFor = "PT1M")
    public void run() {
        try {
            syncService.refreshAll();
        } catch (RuntimeException failure) {
            log.error("The refresh of the attempt summaries of Practicals failed", failure);
        }
    }
}
