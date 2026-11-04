package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportConfigDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.services.MinimumSampleProvider;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

/**
 * Tells, before an export job exists, whether the report has anything to put in its file. A report with no
 * rows is refused when it is requested, so the person reads why right away instead of downloading a file that
 * says "no records". It reads with the same query and scope the job will use, in a read-only transaction of
 * its own.
 */
@Component
@RequiredArgsConstructor
public class ExportDataPrecheck {

    /** Why a report is refused: nothing to export. Kept in English like every message of the API. */
    static final String NO_DATA_MESSAGE = "There is no data to export for this report";

    /** Formats the rows of each report type. */
    private final ReportDatasetFormatter datasetFormatter;

    /** Applies the row level security scope of the read. */
    private final TenantContext tenantContext;

    /** Platform transaction manager for the read. */
    private final PlatformTransactionManager transactionManager;

    /** Minimum sample (PAR-18) of the dynamic reports. */
    private final MinimumSampleProvider minimumSampleProvider;

    /**
     * Refuses a report that has no rows.
     *
     * @param type export type
     * @param courseId course of the report, or null for a platform report
     * @param organizationId organization of the request
     * @param auditFilter filters of a PARAMETERS_AUDIT export, or null
     * @param definition definition of a DYNAMIC_METRICS export, or null
     * @throws BusinessRuleViolationException (422, BACKOFFICE_EXPORT_NO_DATA) when the report has no rows
     */
    public void requireData(final ExportType type, final String courseId, final UUID organizationId,
                            final AuditHistoryFilter auditFilter, final ReportConfigDto definition) {
        // PAR-18 is in the administration schema, which the RLS role of the read below cannot read:
        // it is asked first, outside of that transaction.
        final int minimumSample = type == ExportType.DYNAMIC_METRICS
                ? minimumSampleProvider.getMinimumSample(organizationId) : 0;
        final ReportScope scope = courseId != null
                ? ReportScope.forCourse(courseId, organizationId)
                : ReportScope.forOrganization(organizationId);
        final TransactionTemplate readTx = new TransactionTemplate(transactionManager);
        readTx.setReadOnly(true);
        readTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        final Boolean empty = readTx.execute(status -> {
            tenantContext.apply(scope);
            if (type == ExportType.DYNAMIC_METRICS) {
                return datasetFormatter.getDynamicTable(definition, scope, minimumSample).rows().isEmpty();
            }
            return datasetFormatter.getRows(type, courseId, OffsetDateTime.now(ZoneOffset.UTC), auditFilter,
                    organizationId).isEmpty();
        });
        if (Boolean.TRUE.equals(empty)) {
            throw new BusinessRuleViolationException(BackofficeErrorCode.BACKOFFICE_EXPORT_NO_DATA, Map.of(),
                    NO_DATA_MESSAGE);
        }
    }
}
