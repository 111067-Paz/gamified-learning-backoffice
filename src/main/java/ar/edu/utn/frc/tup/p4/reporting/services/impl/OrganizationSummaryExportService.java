package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.OrganizationSummaryFiltersDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AsyncReportExportProcessor;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

/**
 * Requests the ORGANIZATION_SUMMARY export: a platform administrator asks for one organization
 * named in the request, never the organization of the session. The job is stored under that
 * organization, so its row-level security and its file belong to it.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OrganizationSummaryExportService {

    /** Message of a summary that has no course in its period. */
    static final String NO_COURSES_MESSAGE = "There are no courses in the period for this organization.";

    /** Repository of export jobs. */
    private final ExportJobRepository exportJobRepository;

    /** Background worker that builds the file. */
    private final AsyncReportExportProcessor asyncProcessor;

    /** Maps the saved job to the response. */
    private final ModelMapper modelMapper;

    /** Caller checks: authentication and the platform administrator role. */
    private final ExportAccessGuard accessGuard;

    /** Applies the row-level security scope of the organization the job belongs to. */
    private final TenantContext tenantContext;

    /** Checks that the organization exists in the lifecycle read model. */
    private final OrganizationStatusRepository organizationStatusRepository;

    /**
     * Validates the request, stores the job under the requested organization and starts it after
     * the commit.
     *
     * @param request export request with organization_id, organization_summary and format PDF
     * @return the accepted job
     * @throws AccessDeniedException when the caller is not a platform administrator
     * @throws ResponseStatusException 400 for a missing or invalid field, 404 for an unknown organization
     * @throws BusinessRuleViolationException when the period holds no course
     */
    @Transactional
    public ExportJobResponseDto requestExport(final ExportRequestDto request) {
        final Authentication caller = accessGuard.currentCaller();
        if (!accessGuard.isAdmin(caller)) {
            throw new AccessDeniedException("Only platform administrators can export an organization summary");
        }
        if (request.getFormat() != ExportFormat.PDF) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organization summary is available only as PDF");
        }
        final UUID organizationId = request.getOrganizationId();
        if (organizationId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organization_id is mandatory for organization summary exports");
        }
        final OrganizationSummaryFiltersDto summary = request.getOrganizationSummary();
        if (summary == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organization_summary is mandatory for organization summary exports");
        }
        if (!organizationStatusRepository.exists(organizationId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization not found: " + organizationId);
        }
        OrganizationSummaryRows.validate(summary, LocalDate.now(OrganizationSummaryRows.ZONE));
        if (OrganizationSummaryRows.select(summary).isEmpty()) {
            throw new BusinessRuleViolationException(BackofficeErrorCode.BACKOFFICE_EXPORT_NO_DATA, Map.of(), NO_COURSES_MESSAGE);
        }

        final String requesterId = caller.getName();
        tenantContext.apply(ReportScope.forOrganization(organizationId));
        final ExportJob job = buildJob(request, requesterId, organizationId, summary);
        final ExportJob saved = exportJobRepository.save(job);
        dispatchAfterCommit(saved.getId());
        return modelMapper.map(saved, ExportJobResponseDto.class);
    }

    private ExportJob buildJob(final ExportRequestDto request, final String requesterId,
                               final UUID organizationId, final OrganizationSummaryFiltersDto summary) {
        final UUID jobId = UUID.randomUUID();
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        final ExportJob job = new ExportJob();
        job.setId(jobId);
        job.setRequesterId(requesterId);
        job.setRequesterRole("ADMIN");
        job.setOrganizationId(organizationId);
        job.setCourseId(null);
        job.setExportType(ExportType.ORGANIZATION_SUMMARY);
        job.setFormat(ExportFormat.PDF);
        job.setStatus(ExportStatus.PENDING);
        job.setDownloadUrl("/api/backoffice/reports/exports/" + jobId + "/download");
        job.setExpiresAt(now.plusHours(ExportJob.EXPIRATION_HOURS));
        job.setCreatedAt(now);
        job.setLanguage(ReportTexts.normalize(request.getLanguage()));
        job.setFilters(OrganizationSummaryRows.toColumn(summary));
        job.setReportDefinition(null);
        return job;
    }

    private void dispatchAfterCommit(final UUID jobId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            asyncProcessor.processExportAsync(jobId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                asyncProcessor.processExportAsync(jobId);
            }
        });
    }
}
