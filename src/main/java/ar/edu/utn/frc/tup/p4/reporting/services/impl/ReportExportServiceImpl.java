package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobSummaryProjection;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AsyncReportExportProcessor;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportExportService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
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
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

/**
 * Service implementation orchestrating asynchronous exports and downloads.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportExportServiceImpl implements ReportExportService {

    /** CSV Content-Type with UTF-8 character encoding. */
    private static final String CSV_CONTENT_TYPE = "text/csv; charset=UTF-8";

    /** PDF Content-Type. */
    private static final String PDF_CONTENT_TYPE = "application/pdf";

    /** XLSX Content-Type. */
    private static final String XLSX_CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    /** Repository for managing export job entities. */
    private final ExportJobRepository exportJobRepository;

    /** Background processor for async export execution. */
    private final AsyncReportExportProcessor asyncProcessor;

    /** Optional resolver for row-level security course scope. */
    private final Optional<ReportScopeResolver> reportScopeResolver;

    /** Injected ModelMapper for DTO conversion. */
    private final ModelMapper modelMapper;

    /** Caller checks: authentication, ADMIN role and job ownership. */
    private final ExportAccessGuard accessGuard;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ExportJobResponseDto requestExport(final ExportRequestDto request) {
        if (request == null || request.getExportType() == null) {
            throw new IllegalArgumentException("Export request and export_type must not be null");
        }

        final Authentication caller = accessGuard.currentCaller();
        final String requesterId = caller.getName();
        final boolean isAdmin = accessGuard.isAdmin(caller);
        final String requesterRole = isAdmin ? "ADMIN" : "PROFESSOR";
        final String courseId = (request.getExportType() == ExportType.PARAMETERS_AUDIT)
                ? null
                : (StringUtils.hasText(request.getCourseId()) ? request.getCourseId().trim() : null);

        if ((request.getExportType() == ExportType.COHORT_SUMMARY
                || request.getExportType() == ExportType.TEACHER_PANEL
                || request.getExportType() == ExportType.STUDENTS_AT_RISK)
                && (courseId == null || courseId.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Course ID is mandatory for cohort, panel, and students at risk reports");
        }

        if (request.getExportType() == ExportType.PARAMETERS_AUDIT && !isAdmin) {
            throw new AccessDeniedException("Only administrators can export parameters audit");
        }

        if (request.getExportType() == ExportType.AI_CONSUMPTION_METRICS
                && !isAdmin && (courseId == null || courseId.isBlank())) {
            throw new AccessDeniedException("Only administrators can export platform-wide AI consumption metrics");
        }

        validateScope(isAdmin, courseId);

        final ExportJob job = buildInitialJob(request, requesterId, requesterRole, courseId);
        final ExportJob savedJob = exportJobRepository.save(job);

        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    asyncProcessor.processExportAsync(savedJob.getId());
                }
            });
        } else {
            asyncProcessor.processExportAsync(savedJob.getId());
        }

        return modelMapper.map(savedJob, ExportJobResponseDto.class);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ExportJobResponseDto getExportJob(final UUID jobId) {
        final ExportJobSummaryProjection summary = exportJobRepository.findSummaryById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Export job not found: " + jobId));
        accessGuard.checkJobAccess(summary.getRequesterId(), accessGuard.currentCaller());
        checkAndApplyProjectionExpiration(summary);

        return mapProjectionToDto(summary);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ExportDownloadDto downloadExport(final UUID jobId) {
        final ExportJob job = exportJobRepository.findById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Export job not found: " + jobId));
        accessGuard.checkJobAccess(job.getRequesterId(), accessGuard.currentCaller());

        if (job.getExpiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC))) {
            exportJobRepository.purgeExpiredJobContent(job.getId());
            throw new ResponseStatusException(HttpStatus.GONE, "Export download link has expired");
        }

        if (job.getStatus() != ExportStatus.COMPLETED || job.getFileContent() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Export is not ready for download");
        }

        return ExportDownloadDto.builder()
                .fileName(job.getFileName())
                .contentType(resolveContentType(job.getFormat()))
                .content(job.getFileContent())
                .build();
    }

    private String resolveContentType(final ExportFormat format) {
        if (format == null) {
            return CSV_CONTENT_TYPE;
        }
        return switch (format) {
            case CSV -> CSV_CONTENT_TYPE;
            case PDF -> PDF_CONTENT_TYPE;
            case XLSX -> XLSX_CONTENT_TYPE;
        };
    }

    private void validateScope(final boolean isAdmin, final String courseId) {
        if (reportScopeResolver.isPresent()) {
            reportScopeResolver.get().resolve(courseId);
        } else if (!isAdmin && (courseId == null || courseId.isBlank())) {
            throw new AccessDeniedException("Course ID is required for non-admin export requests");
        }
    }

    private ExportJob buildInitialJob(final ExportRequestDto request,
                                      final String requesterId,
                                      final String requesterRole,
                                      final String courseId) {
        final ExportFormat format = request.getFormat() != null ? request.getFormat() : ExportFormat.CSV;
        final UUID jobId = UUID.randomUUID();
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final OffsetDateTime expiresAt = now.plusHours(ExportJob.EXPIRATION_HOURS);
        final String downloadUrl = "/api/backoffice/reports/exports/" + jobId + "/download";

        final ExportJob job = new ExportJob();
        job.setId(jobId);
        job.setRequesterId(requesterId);
        job.setRequesterRole(requesterRole);
        job.setCourseId(courseId);
        job.setExportType(request.getExportType());
        job.setFormat(format);
        job.setStatus(ExportStatus.PENDING);
        job.setDownloadUrl(downloadUrl);
        job.setExpiresAt(expiresAt);
        job.setCreatedAt(now);
        return job;
    }

    private void checkAndApplyProjectionExpiration(final ExportJobSummaryProjection summary) {
        if (summary.getExpiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC))
                && summary.getStatus() != ExportStatus.EXPIRED) {
            exportJobRepository.updateStatus(summary.getId(), ExportStatus.EXPIRED);
        }
    }

    private ExportJobResponseDto mapProjectionToDto(final ExportJobSummaryProjection summary) {
        final ExportStatus currentStatus = summary.getExpiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC))
                ? ExportStatus.EXPIRED : summary.getStatus();

        return ExportJobResponseDto.builder()
                .jobId(summary.getId())
                .status(currentStatus)
                .exportType(summary.getExportType())
                .format(summary.getFormat())
                .courseId(summary.getCourseId())
                .downloadUrl(summary.getDownloadUrl())
                .expiresAt(summary.getExpiresAt())
                .createdAt(summary.getCreatedAt())
                .completedAt(summary.getCompletedAt())
                .errorMessage(summary.getErrorMessage())
                .build();
    }
}
