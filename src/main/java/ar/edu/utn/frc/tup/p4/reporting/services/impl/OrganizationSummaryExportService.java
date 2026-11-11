package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.authz.AuthzIdentity;
import ar.edu.utn.frc.tup.p4.authz.AuthzProperties;
import ar.edu.utn.frc.tup.p4.authz.PermissionDeniedException;
import ar.edu.utn.frc.tup.p4.authz.PermissionEvaluator;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.configs.security.BackofficePermissions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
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
import ar.edu.utn.frc.tup.p4.reporting.services.CourseOrganizationVerifier;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Requests the ORGANIZATION_SUMMARY export of one organization.
 * An organization session exports its own one (org-reports permission);
 * a platform administrator names it in the request. The job is stored
 * under that organization, so its row-level security and file are its.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OrganizationSummaryExportService {

    /** Message of a summary that has no course in its period. */
    static final String NO_COURSES_MESSAGE = "There are no courses in the period for this organization.";

    /** Legacy role of the organization reports, without enforced grants. */
    private static final String[] ORGANIZATION_REPORTS_LEGACY_ROLES = {"ADMIN"};

    /** Role stored for an administrator. */
    private static final String ADMIN_ROLE = "ADMIN";

    /** Role stored for a caller without one: it grants nothing. */
    private static final String NO_ROLE = "NONE";

    /** Prefix of the role authorities. */
    private static final String ROLE_PREFIX = "ROLE_";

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

    /** Checks the org-reports permission of an organization session. */
    private final PermissionEvaluator permissionEvaluator;

    /** Names of the Gateway identity headers the check reads. */
    private final AuthzProperties authzProperties;

    /** Checks with course-service that the selected courses are the organization's. */
    private final CourseOrganizationVerifier courseVerifier;

    /** Opens the short transaction that stores the job, after the courses are verified. */
    private final PlatformTransactionManager transactionManager;

    /**
     * Validates, verifies the courses (403 foreign, 503 unverifiable) before
     * any transaction opens, then stores the job and starts it after commit.
     * @param request ORGANIZATION_SUMMARY request, format PDF
     * @return the accepted job
     */
    public ExportJobResponseDto requestExport(final ExportRequestDto request) {
        final Authentication caller = accessGuard.currentCaller();
        final Optional<UUID> sessionOrganization = OrganizationContext.currentOrganizationId();
        if (sessionOrganization.isPresent()) {
            requireOrganizationReports();
        } else if (!accessGuard.isAdmin(caller)) {
            throw new AccessDeniedException("Only platform administrators can export an organization summary");
        }
        if (request.getFormat() != ExportFormat.PDF) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organization summary is available only as PDF");
        }
        final UUID organizationId = sessionOrganization.isPresent()
                ? sessionOrganizationOf(sessionOrganization.get(), request)
                : requestedOrganizationOf(request);
        final OrganizationSummaryFiltersDto summary = request.getOrganizationSummary();
        if (summary == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organization_summary is mandatory for organization summary exports");
        }
        if (!organizationStatusRepository.exists(organizationId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization not found: " + organizationId);
        }
        OrganizationSummaryRows.validate(summary, LocalDate.now(OrganizationSummaryRows.ZONE));
        final List<CourseSummaryItemDto> selected = OrganizationSummaryRows.select(summary);
        requireCourses(selected);
        // Organization and platform sessions alike: the front's courses are never trusted.
        // Only what the PDF prints is checked; one foreign course rejects the request.
        final List<CourseSummaryItemDto> verified = courseVerifier.requireAllInOrganization(selected, organizationId);
        // The job keeps the courses as their owner describes them; its dates may
        // move a course out of the period, so the selection is made again.
        final OrganizationSummaryFiltersDto stored = OrganizationSummaryFiltersDto.builder()
                .from(summary.getFrom())
                .to(summary.getTo())
                .courses(verified)
                .build();
        final List<CourseSummaryItemDto> printed = OrganizationSummaryRows.select(stored);
        requireCourses(printed);
        stored.setCourses(printed);
        final ExportJob job = buildJob(request, caller.getName(), requesterRoleOf(caller), organizationId, stored);
        final ExportJob saved = new TransactionTemplate(transactionManager).execute(status -> {
            tenantContext.apply(ReportScope.forOrganization(organizationId));
            final ExportJob persisted = exportJobRepository.save(job);
            dispatchAfterCommit(persisted.getId());
            return persisted;
        });
        return modelMapper.map(saved, ExportJobResponseDto.class);
    }

    private static void requireCourses(final List<CourseSummaryItemDto> courses) {
        if (courses.isEmpty()) {
            throw new BusinessRuleViolationException(BackofficeErrorCode.BACKOFFICE_EXPORT_NO_DATA, Map.of(),
                    NO_COURSES_MESSAGE);
        }
    }

    // Every course of the organization: the org-reports permission,
    // not only the export permission of the endpoint.
    private void requireOrganizationReports() {
        final AuthzIdentity identity = AuthzIdentity.current(authzProperties.getHeaders());
        try {
            permissionEvaluator.require(identity, BackofficePermissions.ORGANIZATION_REPORTS_READ,
                    ORGANIZATION_REPORTS_LEGACY_ROLES);
        } catch (PermissionDeniedException denied) {
            throw new AccessDeniedException("The organization summary needs the organization reports permission",
                    denied);
        }
    }

    // The token names it; the request may repeat it, never change it.
    private static UUID sessionOrganizationOf(final UUID sessionOrganization, final ExportRequestDto request) {
        final UUID requested = request.getOrganizationId();
        if (requested != null && !requested.equals(sessionOrganization)) {
            throw new BackofficeException(HttpStatus.FORBIDDEN, BackofficeErrorCode.ORGANIZATION_MISMATCH,
                    Map.of("field", OrganizationContext.ORGANIZATION_QUERY_PARAM),
                    "organization_id does not match the organization context");
        }
        return sessionOrganization;
    }

    // A platform session has no organization: the request names it.
    private static UUID requestedOrganizationOf(final ExportRequestDto request) {
        final UUID requested = request.getOrganizationId();
        if (requested == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "organization_id is mandatory for organization summary exports");
        }
        return requested;
    }

    // The worker rechecks the requester with this role in legacy mode.
    private String requesterRoleOf(final Authentication caller) {
        if (accessGuard.isAdmin(caller)) {
            return ADMIN_ROLE;
        }
        return caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .findFirst()
                .orElse(NO_ROLE);
    }

    private ExportJob buildJob(final ExportRequestDto request, final String requesterId, final String requesterRole,
                               final UUID organizationId, final OrganizationSummaryFiltersDto summary) {
        final UUID jobId = UUID.randomUUID();
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        final ExportJob job = new ExportJob();
        job.setId(jobId);
        job.setRequesterId(requesterId);
        job.setRequesterRole(requesterRole);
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
