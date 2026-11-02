package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRowDto;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
}
