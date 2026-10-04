package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;

/**
 * Seam of the row level security of a dynamic report (US-15): the single
 * place where the scope of the caller is fixed on the database session.
 */
public interface ReportScopeBinder {

    /**
     * Binds the scope to the current transaction, before its first read.
     *
     * @param scope data the caller may read, already resolved
     */
    void bind(ReportScope scope);
}
