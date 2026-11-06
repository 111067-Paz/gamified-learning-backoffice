package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRowDto;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.practice.PracticeSnapshotFreshness;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

// The shared resolver applies the scope to the database transaction (V20),
// so it needs one already open; the strategy then joins that transaction.
/**
 * Resolves the scope of a dynamic report (US-15) and executes its plan in
 * one read-only transaction, so every read runs under that scope.
 */
@Service
@RequiredArgsConstructor
public class ScopedReportRunner {

    /** Decides what the caller may read; a denial answers 403. */
    private final ReportScopeGuard scopeGuard;

    /** Executes the plan with the strategy of each metric family. */
    private final DynamicReportExecutor executor;

    /** Dates the practice counts by their last refresh. */
    private final PracticeSnapshotFreshness practiceFreshness;

    /**
     * Resolves the scope first and reads only when the caller is allowed.
     *
     * @param plan validated plan with the executable metrics
     * @param courseId course asked for, or null for the platform
     * @param minimumSample PAR-18, read before this transaction (surveys only)
     * @return the rows of the report, ordered by its dimensions
     */
    @Transactional(readOnly = true)
    public List<ReportRowDto> run(ReportPlan plan, String courseId, int minimumSample) {
        ReportScope scope = scopeGuard.resolve(courseId);
        return executor.execute(plan, scope, minimumSample);
    }

    // A transaction of its own, because the freshness is asked after the read
    // (a missing PAR must not roll it back); the scope is resolved again so the
    // counts it dates are the ones the caller was allowed to read.
    /**
     * Gives the oldest refresh among the practice counts a report of that
     * course reads.
     *
     * @param courseId course asked for, or null for the platform
     * @return the instant, empty when none of those courses was refreshed
     */
    @Transactional(readOnly = true)
    public Optional<OffsetDateTime> practiceSnapshotSyncOf(String courseId) {
        return practiceFreshness.oldestSyncOf(scopeGuard.resolve(courseId));
    }
}
