package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertEvaluatorService;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertMetricCalculator;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.services.MinimumSampleProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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
@RequiredArgsConstructor
@SuppressWarnings("PMD.GodClass")
public class AlertEvaluatorServiceImpl implements AlertEvaluatorService {

    /** Repository managing configurable alert thresholds. */
    private final AlertThresholdRepository alertThresholdRepository;

    /** Repository managing internal alerts. */
    private final AlertRepository alertRepository;

    /** Calculator computing metric values for indicators. */
    private final AlertMetricCalculator alertMetricCalculator;

    /** Tenant context for applying RLS scopes. */
    private final TenantContext tenantContext;

    /** Scope resolver applying RLS policies to authenticated transactions. */
    private final Optional<ReportScopeResolver> reportScopeResolver;

    /** Transaction manager for isolated threshold evaluations. */
    private final PlatformTransactionManager transactionManager;

    /** ModelMapper for entity-DTO transformations. */
    private final ModelMapper modelMapper;

    /** Evaluation engine managing threshold checks and alert persistence. */
    private final AlertEvaluationEngine alertEvaluationEngine;

    /** Provider for minimum CSAT sample size from PAR-18. */
    private final MinimumSampleProvider minimumSampleProvider;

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
        final TransactionTemplate readOnlyTx = new TransactionTemplate(transactionManager);
        readOnlyTx.setReadOnly(true);

        final EvaluationTargets targets = loadEvaluationTargets(readOnlyTx);
        if (targets == null || targets.thresholds() == null || targets.thresholds().isEmpty()) {
            return List.of();
        }

        final int minimumSample = minimumSampleProvider.getMinimumSample();
        final TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
        writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        final List<AlertResponseDto> results = new ArrayList<>();
        for (AlertThreshold threshold : targets.thresholds()) {
            evaluateThresholdForCourses(
                    threshold, targets.courses(), minimumSample, readOnlyTx, writeTx, results);
        }

        return results;
    }

    private EvaluationTargets loadEvaluationTargets(final TransactionTemplate readOnlyTx) {
        return readOnlyTx.execute(status -> {
            tenantContext.apply(ReportScope.all());
            final List<AlertThreshold> thresholds =
                    alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull();
            final List<String> courses = alertMetricCalculator.getAvailableCourses();
            return new EvaluationTargets(thresholds, courses);
        });
    }

    private void evaluateThresholdForCourses(final AlertThreshold threshold,
                                             final List<String> availableCourses,
                                             final int minimumSample,
                                             final TransactionTemplate readOnlyTx,
                                             final TransactionTemplate writeTx,
                                             final List<AlertResponseDto> results) {
        final List<String> targetCourses = resolveCoursesForThreshold(threshold, availableCourses);
        for (String courseId : targetCourses) {
            evaluateCourseThresholdPair(threshold, courseId, minimumSample, readOnlyTx, writeTx)
                    .ifPresent(results::add);
        }
    }

    private List<String> resolveCoursesForThreshold(final AlertThreshold threshold,
                                                    final List<String> availableCourses) {
        if (threshold.getCourseId() != null) {
            return List.of(threshold.getCourseId());
        }
        return availableCourses != null ? availableCourses : List.of();
    }

    private Optional<AlertResponseDto> evaluateCourseThresholdPair(final AlertThreshold threshold,
                                                                   final String courseId,
                                                                   final int minimumSample,
                                                                   final TransactionTemplate readOnlyTx,
                                                                   final TransactionTemplate writeTx) {
        try {
            final BigDecimal metricValue = readOnlyTx.execute(status -> {
                tenantContext.apply(ReportScope.ofCourse(courseId));
                return alertMetricCalculator.computeMetric(
                        threshold.getIndicator(), courseId, minimumSample);
            });

            if (metricValue == null) {
                return Optional.empty();
            }

            final Optional<Alert> alert = writeTx.execute(status -> {
                tenantContext.apply(ReportScope.ofCourse(courseId));
                return alertEvaluationEngine.evaluate(threshold, courseId, metricValue);
            });

            return alert.map(this::mapToResponse);
        } catch (Exception ex) {
            log.error("Failed to evaluate alert threshold id={} for course {}: {}",
                    threshold.getId(), courseId, ex.getMessage(), ex);
            return Optional.empty();
        }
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
        if (reportScopeResolver.isPresent()) {
            reportScopeResolver.get().resolve(courseId);
        }
    }

    private void applyAdminScope() {
        if (reportScopeResolver.isPresent()) {
            reportScopeResolver.get().resolve(null);
        }
    }

    private AlertResponseDto mapToResponse(final Alert entity) {
        final AlertResponseDto dto = modelMapper.map(entity, AlertResponseDto.class);
        if (entity.getThreshold() != null) {
            dto.setThresholdId(entity.getThreshold().getId());
        }
        return dto;
    }

    private record EvaluationTargets(List<AlertThreshold> thresholds, List<String> courses) { }
}


