package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertNotificationRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertEvaluatorService;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertSystemEvaluator;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualNoticeService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service evaluating metric values against configurable alert thresholds
 * (HU14, Task #327).
 * Maintains internal alert lifecycle without publishing Kafka events (D-08).
 */
@Service
@Slf4j
public class AlertEvaluatorServiceImpl implements AlertEvaluatorService {

    /** Repository managing configurable alert thresholds. */
    private final AlertThresholdRepository alertThresholdRepository;

    /** Repository managing internal alerts. */
    private final AlertRepository alertRepository;

    /** Scope resolver applying RLS policies to authenticated transactions. */
    private final ReportScopeResolver reportScopeResolver;

    /** ModelMapper for entity-DTO transformations. */
    private final ModelMapper modelMapper;

    /** Evaluation engine managing threshold checks and alert persistence. */
    private final AlertEvaluationEngine alertEvaluationEngine;

    /** System-level evaluator executing batch background evaluations. */
    private final AlertSystemEvaluator alertSystemEvaluator;

    /** Query port for cohort student rosters and academic risk summaries. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /** Optional service dispatching manual student notices (S3-28 / S3-31). */
    private final Optional<ManualNoticeService> manualNoticeService;

    /**
     * Primary constructor injecting all dependencies.
     *
     * @param alertThresholdRepository alert threshold repository
     * @param alertRepository alert repository
     * @param reportScopeResolver scope resolver
     * @param modelMapper DTO model mapper
     * @param alertEvaluationEngine evaluation engine
     * @param alertSystemEvaluator batch system evaluator
     * @param cohortSummaryQuery cohort query port
     * @param manualNoticeService optional notice dispatch port
     */
    public AlertEvaluatorServiceImpl(final AlertThresholdRepository alertThresholdRepository,
                                     final AlertRepository alertRepository,
                                     final ReportScopeResolver reportScopeResolver,
                                     final ModelMapper modelMapper,
                                     final AlertEvaluationEngine alertEvaluationEngine,
                                     final AlertSystemEvaluator alertSystemEvaluator,
                                     final CohortSummaryQuery cohortSummaryQuery,
                                     final Optional<ManualNoticeService> manualNoticeService) {
        this.alertThresholdRepository = alertThresholdRepository;
        this.alertRepository = alertRepository;
        this.reportScopeResolver = reportScopeResolver;
        this.modelMapper = modelMapper;
        this.alertEvaluationEngine = alertEvaluationEngine;
        this.alertSystemEvaluator = alertSystemEvaluator;
        this.cohortSummaryQuery = cohortSummaryQuery;
        this.manualNoticeService = manualNoticeService != null ? manualNoticeService : Optional.empty();
    }

    /**
     * Backwards-compatible constructor for existing tests and components.
     *
     * @param alertThresholdRepository alert threshold repository
     * @param alertRepository alert repository
     * @param reportScopeResolver scope resolver
     * @param modelMapper DTO model mapper
     * @param alertEvaluationEngine evaluation engine
     * @param alertSystemEvaluator batch system evaluator
     */
    public AlertEvaluatorServiceImpl(final AlertThresholdRepository alertThresholdRepository,
                                     final AlertRepository alertRepository,
                                     final ReportScopeResolver reportScopeResolver,
                                     final ModelMapper modelMapper,
                                     final AlertEvaluationEngine alertEvaluationEngine,
                                     final AlertSystemEvaluator alertSystemEvaluator) {
        this(alertThresholdRepository, alertRepository, reportScopeResolver, modelMapper,
                alertEvaluationEngine, alertSystemEvaluator, null, Optional.empty());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public Optional<AlertResponseDto> evaluateThreshold(final UUID thresholdId, final BigDecimal metricValue) {
        applyAdminScope();
        if (thresholdId == null) {
            throw new IllegalArgumentException("Threshold ID must not be null");
        }
        if (metricValue == null) {
            throw new IllegalArgumentException("Metric value must not be null");
        }

        final AlertThreshold threshold = alertThresholdRepository.findByIdAndDeletedAtIsNull(thresholdId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert threshold not found with ID: " + thresholdId));

        if (!threshold.isEnabled()) {
            log.debug("Threshold {} is disabled, skipping evaluation", thresholdId);
            return Optional.empty();
        }

        return alertEvaluationEngine.evaluate(threshold, threshold.getCourseId(), metricValue)
                .map(this::mapToResponse);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public List<AlertResponseDto> evaluateIndicator(final AlertIndicator indicator, final String courseId,
                                                    final BigDecimal metricValue) {
        applyScope(courseId);
        if (indicator == null) {
            throw new IllegalArgumentException("Indicator must not be null");
        }
        if (metricValue == null) {
            throw new IllegalArgumentException("Metric value must not be null");
        }

        final List<AlertThreshold> enabledThresholds =
                alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull();
        final List<AlertResponseDto> evaluatedAlerts = new ArrayList<>();

        for (AlertThreshold threshold : enabledThresholds) {
            if (threshold.getIndicator() != indicator) {
                continue;
            }
            final String targetCourseId = resolveTargetCourseId(threshold, courseId);
            if (targetCourseId != null) {
                final Optional<Alert> result = alertEvaluationEngine.evaluate(threshold, targetCourseId, metricValue);
                result.ifPresent(alert -> evaluatedAlerts.add(mapToResponse(alert)));
            }
        }

        return evaluatedAlerts;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<AlertResponseDto> getAlerts(final AlertStatus status, final String courseId) {
        applyScope(courseId);
        final List<Alert> entities = alertEvaluationEngine.findAlerts(status, courseId);
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }
        return entities.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public AlertResponseDto resolveAlert(final UUID alertId) {
        applyAdminScope();
        if (alertId == null) {
            throw new IllegalArgumentException("Alert ID must not be null");
        }

        final Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found with ID: " + alertId));

        final Alert resolved = alertEvaluationEngine.resolveManually(alert);
        return mapToResponse(resolved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<AlertResponseDto> evaluateAll() {
        return alertSystemEvaluator.evaluateAll();
    }

    /**
     * Periodic scheduled evaluation of active alert thresholds against read models.
     */
    @Scheduled(cron = "${app.reports.alert-evaluator-cron:0 */15 * * * *}")
    public void scheduledEvaluation() {
        log.debug("Starting periodic alert threshold evaluation");
        final List<AlertResponseDto> results = evaluateAll();
        if (!results.isEmpty()) {
            log.info("Periodic alert evaluation completed: {} alerts triggered or updated", results.size());
        }
    }

    private String resolveTargetCourseId(final AlertThreshold threshold, final String requestedCourseId) {
        if (threshold.getCourseId() == null) {
            return requestedCourseId != null ? requestedCourseId.trim() : null;
        }
        if (requestedCourseId != null && threshold.getCourseId().equalsIgnoreCase(requestedCourseId.trim())) {
            return threshold.getCourseId();
        }
        return null;
    }

    private void applyScope(final String courseId) {
        reportScopeResolver.resolve(courseId);
    }

    private void applyAdminScope() {
        reportScopeResolver.resolve(null);
    }

    private AlertResponseDto mapToResponse(final Alert entity) {
        final AlertResponseDto dto = modelMapper.map(entity, AlertResponseDto.class);
        if (entity.getThreshold() != null) {
            dto.setThresholdId(entity.getThreshold().getId());
        }
        return dto;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public AlertResponseDto notifyAlert(final UUID alertId, final AlertNotificationRequestDto request) {
        if (alertId == null) {
            throw new IllegalArgumentException("Alert ID must not be null");
        }

        final Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found with ID: " + alertId));

        applyScope(alert.getCourseId());

        if (alert.getStatus() != AlertStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only active alerts can be notified");
        }

        if (alert.getNotifiedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Alert has already been notified on " + alert.getNotifiedAt());
        }

        final List<UUID> targetStudentIds = resolveTargetStudents(alert, request);
        if (targetStudentIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No affected students found to notify for alert " + alertId);
        }

        final String reason = resolveReason(alert, request);
        final String actorId = resolveCurrentActor();

        int dispatchedCount = 0;
        if (manualNoticeService != null && manualNoticeService.isPresent()) {
            final ManualNoticeService noticeService = manualNoticeService.get();
            final String courseId = alert.getCourseId() != null ? alert.getCourseId() : "GLOBAL";
            for (UUID studentId : targetStudentIds) {
                final String idempotencyKey = "alert-" + alert.getId() + "-student-" + studentId;
                final ManualNoticeRequestDto noticeReq = ManualNoticeRequestDto.builder()
                        .courseId(courseId)
                        .studentId(studentId)
                        .reason(reason)
                        .build();
                noticeService.notify(noticeReq, idempotencyKey, actorId);
                dispatchedCount++;
            }
        } else {
            log.warn("ManualNoticeService bean is not available; recording notification timestamp without outbox dispatch");
            dispatchedCount = targetStudentIds.size();
        }

        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        alert.setNotifiedAt(now);
        alert.setNotifiedBy(actorId);
        final Alert saved = alertRepository.save(alert);

        final AlertResponseDto responseDto = mapToResponse(saved);
        responseDto.setDispatchedNoticesCount(dispatchedCount);
        return responseDto;
    }

    private List<UUID> resolveTargetStudents(final Alert alert, final AlertNotificationRequestDto request) {
        if (request != null && request.getStudentIds() != null && !request.getStudentIds().isEmpty()) {
            return request.getStudentIds().stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
        }

        if (cohortSummaryQuery == null || alert.getCourseId() == null || alert.getCourseId().isBlank()) {
            return List.of();
        }

        final List<StudentActivitySummaryDto> summaries = cohortSummaryQuery.getCohortSummary(alert.getCourseId());
        if (summaries == null || summaries.isEmpty()) {
            return List.of();
        }

        final List<UUID> resolvedIds = new ArrayList<>();
        if (alert.getIndicator() == AlertIndicator.HIGH_RISK_STUDENTS_RATE) {
            for (StudentActivitySummaryDto summary : summaries) {
                if (summary.getRiskLevel() == RiskLevel.RED) {
                    parseStudentUuid(summary.getStudentId()).ifPresent(resolvedIds::add);
                }
            }
        } else if (alert.getIndicator() == AlertIndicator.FAILURE_RATE) {
            for (StudentActivitySummaryDto summary : summaries) {
                if (summary.getChallengesFailed() != null && summary.getChallengesFailed() > 0) {
                    parseStudentUuid(summary.getStudentId()).ifPresent(resolvedIds::add);
                }
            }
        }

        if (resolvedIds.isEmpty()) {
            for (StudentActivitySummaryDto summary : summaries) {
                parseStudentUuid(summary.getStudentId()).ifPresent(resolvedIds::add);
            }
        }

        return resolvedIds.stream().distinct().collect(Collectors.toList());
    }

    private Optional<UUID> parseStudentUuid(final String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(rawId.trim()));
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid student UUID in cohort summary: {}", rawId);
            return Optional.empty();
        }
    }

    private String resolveReason(final Alert alert, final AlertNotificationRequestDto request) {
        if (request != null && request.getReason() != null && !request.getReason().isBlank()) {
            final String trimmed = request.getReason().trim();
            return trimmed.length() > AlertNotificationRequestDto.REASON_MAX_LENGTH
                    ? trimmed.substring(0, AlertNotificationRequestDto.REASON_MAX_LENGTH)
                    : trimmed;
        }
        if (alert.getDetails() != null && !alert.getDetails().isBlank()) {
            final String details = alert.getDetails().trim();
            return details.length() > AlertNotificationRequestDto.REASON_MAX_LENGTH
                    ? details.substring(0, AlertNotificationRequestDto.REASON_MAX_LENGTH)
                    : details;
        }
        return "Alerta de riesgo academico: " + alert.getIndicator();
    }

    private String resolveCurrentActor() {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null && !auth.getName().isBlank()) {
            return auth.getName().trim();
        }
        return "system";
    }
}
