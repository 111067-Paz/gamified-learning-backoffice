package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReadyEventPayload;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.CsvStreamGenerator;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportExportService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of {@link ReportExportService} for exports and notifications.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public final class ReportExportServiceImpl implements ReportExportService {

    /** Default Kafka topic for outbox notifications. */
    public static final String DEFAULT_NOTIFICATIONS_TOPIC = "notifications.events";

    /** CSV Content-Type with UTF-8 character encoding. */
    private static final String CSV_CONTENT_TYPE = "text/csv; charset=UTF-8";

    /** DateTime formatter for file naming timestamps. */
    private static final DateTimeFormatter FILE_TS_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** Role name for administrator. */
    private static final String ROLE_ADMIN = "ROLE_ADMIN";

    /** Repository for managing export job entities. */
    private final ExportJobRepository exportJobRepository;

    /** Generator for RFC 4180 compliant CSV buffers. */
    private final CsvStreamGenerator csvStreamGenerator;

    /** Helper formatter for report datasets into tabular rows. */
    private final ReportDatasetFormatter datasetFormatter;

    /** Transactional outbox writer for platform domain events. */
    private final DomainEventOutbox domainEventOutbox;

    /** Optional resolver for row-level security course scope. */
    private final Optional<ReportScopeResolver> reportScopeResolver;

    /** Destination topic name for notifications. */
    @Value("${app.notifications.topic:" + DEFAULT_NOTIFICATIONS_TOPIC + "}")
    private String notificationsTopic = DEFAULT_NOTIFICATIONS_TOPIC;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ExportJobResponseDto requestExport(final ExportRequestDto request) {
        if (request == null || request.getExportType() == null) {
            throw new IllegalArgumentException("Export request and exportType must not be null");
        }

        final Authentication caller = getAuthenticatedCaller();
        final String requesterId = caller.getName();
        final boolean isAdmin = hasAuthority(caller, ROLE_ADMIN);
        final String requesterRole = isAdmin ? "ADMIN" : "PROFESSOR";
        final String courseId = StringUtils.hasText(request.getCourseId()) ? request.getCourseId().trim() : null;

        validateScope(isAdmin, courseId);

        final ExportJob job = buildInitialJob(request, requesterId, requesterRole, courseId);
        executeJob(job);

        final ExportJob savedJob = exportJobRepository.save(job);
        if (savedJob.getStatus() == ExportStatus.COMPLETED) {
            publishExportReadyEvent(savedJob);
        }

        return mapToDto(savedJob);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ExportJobResponseDto getExportJob(final UUID jobId) {
        final ExportJob job = findJobById(jobId);
        final Authentication caller = getAuthenticatedCaller();

        validateJobAccess(job, caller);
        checkAndApplyExpiration(job);

        return mapToDto(job);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ExportDownloadDto downloadExport(final UUID jobId) {
        final ExportJob job = findJobById(jobId);
        final Authentication caller = getAuthenticatedCaller();

        validateJobAccess(job, caller);

        if (checkAndApplyExpiration(job)) {
            throw new ResponseStatusException(HttpStatus.GONE, "Export download link has expired");
        }

        if (job.getStatus() != ExportStatus.COMPLETED || job.getFileContent() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Export is not ready for download");
        }

        return ExportDownloadDto.builder()
                .fileName(job.getFileName())
                .contentType(CSV_CONTENT_TYPE)
                .content(job.getFileContent())
                .build();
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

    private void executeJob(final ExportJob job) {
        try {
            processExport(job);
        } catch (Exception ex) {
            log.error("Failed to process export job {}", job.getId(), ex);
            job.setStatus(ExportStatus.FAILED);
            job.setErrorMessage(ex.getMessage());
            job.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
    }

    private void processExport(final ExportJob job) {
        job.setStatus(ExportStatus.PROCESSING);
        final String timestamp = OffsetDateTime.now(ZoneOffset.UTC).format(FILE_TS_FORMATTER);

        final List<String> headers = datasetFormatter.getHeaders(job.getExportType());
        final List<List<String>> rows = datasetFormatter.getRows(job.getExportType(), job.getCourseId(), timestamp);

        final byte[] csvBytes = csvStreamGenerator.generateCsvBytes(headers, rows);
        final String coursePrefix = job.getCourseId() != null ? job.getCourseId() + "_" : "";
        final String typeName = job.getExportType().name().toLowerCase(Locale.ROOT);
        final String fileName = "export_" + typeName + "_" + coursePrefix + timestamp + ".csv";

        job.setFileContent(csvBytes);
        job.setFileName(fileName);
        job.setStatus(ExportStatus.COMPLETED);
        job.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
    }

    private void publishExportReadyEvent(final ExportJob job) {
        final ExportReadyEventPayload payload = ExportReadyEventPayload.builder()
                .exportId(job.getId())
                .requesterId(job.getRequesterId())
                .courseId(job.getCourseId())
                .format(job.getFormat().name())
                .downloadUrl(job.getDownloadUrl())
                .expiresAt(job.getExpiresAt())
                .build();

        final String topic = StringUtils.hasText(notificationsTopic) ? notificationsTopic : DEFAULT_NOTIFICATIONS_TOPIC;
        final String partitionKey = job.getCourseId() != null ? job.getCourseId() : job.getId().toString();

        domainEventOutbox.append(OutboxEventRequestDto.builder()
                .aggregateType("ReportExport")
                .aggregateId(job.getId().toString())
                .partitionKey(partitionKey)
                .eventType("EXPORT_READY")
                .payload(payload)
                .topic(topic)
                .build());

        log.info("Published EXPORT_READY outbox event for exportId {}", job.getId());
    }

    private ExportJob findJobById(final UUID jobId) {
        return exportJobRepository.findById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Export job not found: " + jobId));
    }

    private void validateJobAccess(final ExportJob job, final Authentication caller) {
        final boolean isAdmin = hasAuthority(caller, ROLE_ADMIN);
        if (!isAdmin && !job.getRequesterId().equals(caller.getName())) {
            throw new AccessDeniedException("Access denied: You can only access your own export jobs");
        }
    }

    private boolean checkAndApplyExpiration(final ExportJob job) {
        if (job.getExpiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC))) {
            if (job.getStatus() != ExportStatus.EXPIRED) {
                job.setStatus(ExportStatus.EXPIRED);
                exportJobRepository.save(job);
            }
            return true;
        }
        return false;
    }

    private Authentication getAuthenticatedCaller() {
        final Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null || !caller.isAuthenticated()) {
            throw new AccessDeniedException("Caller is not authenticated");
        }
        return caller;
    }

    private boolean hasAuthority(final Authentication caller, final String authority) {
        if (caller == null || caller.getAuthorities() == null) {
            return false;
        }
        return caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> authority.equalsIgnoreCase(a) || authority.equalsIgnoreCase("ROLE_" + a));
    }

    private ExportJobResponseDto mapToDto(final ExportJob job) {
        return ExportJobResponseDto.builder()
                .jobId(job.getId())
                .status(job.getStatus())
                .exportType(job.getExportType())
                .format(job.getFormat())
                .courseId(job.getCourseId())
                .downloadUrl(job.getDownloadUrl())
                .expiresAt(job.getExpiresAt())
                .createdAt(job.getCreatedAt())
                .completedAt(job.getCompletedAt())
                .errorMessage(job.getErrorMessage())
                .build();
    }
}
