package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Binder backed by the row level security of the read model (#311, V20):
 * it applies the scope to the transaction through the tenant context.
 */
@Component
@RequiredArgsConstructor
public class TenantContextReportScopeBinder implements ReportScopeBinder {

    /** Sets the scope on the database transaction (SET LOCAL). */
    private final TenantContext tenantContext;

    /**
     * Applies the scope to the current transaction; it must be active.
     *
     * @param scope data the caller may read, already resolved
     */
    @Override
    public void bind(ReportScope scope) {
        tenantContext.apply(scope);
    }
}
