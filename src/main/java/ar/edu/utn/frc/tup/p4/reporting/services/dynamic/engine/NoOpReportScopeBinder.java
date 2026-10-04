package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import lombok.NoArgsConstructor;

/**
 * Fallback binder for a context without row level security: the engine
 * still filters every read by the course of the scope. It is registered
 * by ReportScopeBinderConfig only when no other binder exists.
 */
@NoArgsConstructor
public class NoOpReportScopeBinder implements ReportScopeBinder {

    /**
     * Does nothing: there is no session variable to set yet.
     *
     * @param scope data the caller may read
     */
    @Override
    public void bind(ReportScope scope) {
        // No row level security to bind to yet.
    }
}
