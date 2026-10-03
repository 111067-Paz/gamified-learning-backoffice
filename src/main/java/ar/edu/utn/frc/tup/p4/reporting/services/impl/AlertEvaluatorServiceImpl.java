package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertEvaluatorService;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Implementation of {@link AlertEvaluatorService} (HU14, Task #327).
 * Evaluates indicator metrics against active thresholds, records internal alerts,
 * and handles transitions between ACTIVE and RESOLVED without producing external Kafka events (D-08).
 */
@Service
@Slf4j
@RequiredArgsConstructor
@SuppressWarnings("checkstyle:DesignForExtension")
public class AlertEvaluatorServiceImpl implements AlertEvaluatorService {

    /** Scale used for ratio and rate computations. */
    private static final int CALCULATION_SCALE = 2;

    /** Multiplier constant for percentage computations. */
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    /** Repository managing configurable alert thresholds. */
    private final AlertThresholdRepository alertThresholdRepository;

    /** Repository managing internal alerts. */
    private final AlertRepository alertRepository;

    /** Query service for cohort read models. */
    private final CohortSummaryQuery cohortSummaryQuery;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public Optional<AlertResponseDto> evaluateThreshold(final UUID thresholdId, final BigDecimal metricValue) {
        if (thresholdId == null) {
            throw new IllegalArgumentException("Threshold ID must not be null");
        }
        if (metricValue == null) {
            throw new IllegalArgumentException("Metric value must not be null");
        }

        final AlertThreshold threshold = alertThresholdRepository.findById(thresholdId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert threshold not found with ID: " + thresholdId));

        if (!threshold.isEnabled()) {
            log.debug("Threshold {} is disabled, skipping evaluation", thresholdId);
            return Optional.empty();
        }

        return evaluateThresholdInternal(threshold, metricValue)
                .map(this::mapToResponse);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public List<AlertResponseDto> evaluateIndicator(final AlertIndicator indicator, final String courseId,
                                                    final BigDecimal metricValue) {
        if (indicator == null) {
            throw new IllegalArgumentException("Indicator must not be null");
        }
        if (metricValue == null) {
            throw new IllegalArgumentException("Metric value must not be null");
        }

        final List<AlertThreshold> enabledThresholds = alertThresholdRepository.findByEnabledTrue();
        final List<AlertResponseDto> evaluatedAlerts = new ArrayList<>();

        for (AlertThreshold threshold : enabledThresholds) {
            if (threshold.getIndicator() != indicator) {
                continue;
            }
            final boolean matchesCourse = threshold.getCourseId() == null
                    || (courseId != null && threshold.getCourseId().equalsIgnoreCase(courseId.trim()));

            if (matchesCourse) {
                final Optional<Alert> result = evaluateThresholdInternal(threshold, metricValue);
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
        final List<Alert> entities;
        if (status != null) {
            entities = alertRepository.findByStatus(status);
        } else {
            entities = alertRepository.findAllByOrderByTriggeredAtDesc();
        }

        if (entities == null || entities.isEmpty()) {
            return List.of();
        }

        final String cleanCourseId = (courseId != null && !courseId.isBlank()) ? courseId.trim() : null;

        return entities.stream()
                .filter(alert -> cleanCourseId == null
                        || (alert.getCourseId() != null && alert.getCourseId().equalsIgnoreCase(cleanCourseId)))
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public AlertResponseDto resolveAlert(final UUID alertId) {
        if (alertId == null) {
            throw new IllegalArgumentException("Alert ID must not be null");
        }

        final Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found with ID: " + alertId));

        if (alert.getStatus() == AlertStatus.RESOLVED) {
            return mapToResponse(alert);
        }

        alert.setStatus(AlertStatus.RESOLVED);
        alert.setResolvedAt(OffsetDateTime.now(ZoneOffset.UTC));
        alert.setDetails("Alert resolved manually by administrator");

        final Alert saved = alertRepository.save(alert);
        log.info("Manually resolved alert id={}", saved.getId());
        return mapToResponse(saved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public List<AlertResponseDto> evaluateAll() {
        final List<AlertThreshold> thresholds = alertThresholdRepository.findByEnabledTrue();
        if (thresholds == null || thresholds.isEmpty()) {
            return List.of();
        }

        final List<AlertResponseDto> results = new ArrayList<>();
        for (AlertThreshold threshold : thresholds) {
            if (threshold.getCourseId() == null) {
                continue;
            }
            final BigDecimal metricValue = computeMetricForCourse(threshold.getIndicator(), threshold.getCourseId());
            if (metricValue != null) {
                final Optional<Alert> alert = evaluateThresholdInternal(threshold, metricValue);
                alert.ifPresent(a -> results.add(mapToResponse(a)));
            }
        }

        return results;
    }

    /**
     * Periodic scheduled evaluation of active alert thresholds against read models.
     */
    @Scheduled(cron = "${app.reports.alert-evaluator-cron:0 */15 * * * *}")
    @Transactional
    public void scheduledEvaluation() {
        log.debug("Starting periodic alert threshold evaluation");
        final List<AlertResponseDto> results = evaluateAll();
        if (!results.isEmpty()) {
            log.info("Periodic alert evaluation completed: {} alerts triggered or updated", results.size());
        }
    }

    private Optional<Alert> evaluateThresholdInternal(final AlertThreshold threshold, final BigDecimal metricValue) {
        final boolean belowMin = threshold.getMinValue() != null
                && metricValue.compareTo(threshold.getMinValue()) < 0;
        final boolean aboveMax = threshold.getMaxValue() != null
                && metricValue.compareTo(threshold.getMaxValue()) > 0;
        final boolean isBreach = belowMin || aboveMax;

        final Optional<Alert> existingActive = alertRepository.findByThresholdIdAndCourseIdAndStatus(
                threshold.getId(), threshold.getCourseId(), AlertStatus.ACTIVE);

        if (isBreach) {
            if (existingActive.isPresent()) {
                final Alert activeAlert = existingActive.get();
                activeAlert.setCurrentValue(metricValue);
                activeAlert.setDetails(buildBreachDetails(threshold, metricValue));
                final Alert saved = alertRepository.save(activeAlert);
                log.debug("Updated active alert id={} for indicator={}", saved.getId(), threshold.getIndicator());
                return Optional.of(saved);
            } else {
                final Alert newAlert = new Alert();
                newAlert.setThreshold(threshold);
                newAlert.setIndicator(threshold.getIndicator());
                newAlert.setCourseId(threshold.getCourseId());
                newAlert.setCurrentValue(metricValue);
                newAlert.setStatus(AlertStatus.ACTIVE);
                newAlert.setTriggeredAt(OffsetDateTime.now(ZoneOffset.UTC));
                newAlert.setDetails(buildBreachDetails(threshold, metricValue));
                final Alert saved = alertRepository.save(newAlert);
                log.info("Triggered new alert id={} for indicator={} on course={}",
                        saved.getId(), saved.getIndicator(), saved.getCourseId());
                return Optional.of(saved);
            }
        } else {
            if (existingActive.isPresent()) {
                final Alert activeAlert = existingActive.get();
                activeAlert.setStatus(AlertStatus.RESOLVED);
                activeAlert.setResolvedAt(OffsetDateTime.now(ZoneOffset.UTC));
                activeAlert.setCurrentValue(metricValue);
                activeAlert.setDetails(String.format("Indicator %s value %s restored to acceptable boundaries (min: %s, max: %s)",
                        threshold.getIndicator(), metricValue, threshold.getMinValue(), threshold.getMaxValue()));
                final Alert saved = alertRepository.save(activeAlert);
                log.info("Resolved alert id={} for indicator={}", saved.getId(), saved.getIndicator());
                return Optional.of(saved);
            }
            return Optional.empty();
        }
    }

    private BigDecimal computeMetricForCourse(final AlertIndicator indicator, final String courseId) {
        final List<StudentActivitySummaryDto> summaries = cohortSummaryQuery.getCohortSummary(courseId);
        if (summaries == null || summaries.isEmpty()) {
            return null;
        }

        switch (indicator) {
            case HIGH_RISK_STUDENTS_RATE:
                final long highRiskCount = summaries.stream()
                        .filter(s -> s.getRiskLevel() == RiskLevel.RED)
                        .count();
                return BigDecimal.valueOf(highRiskCount)
                        .multiply(ONE_HUNDRED)
                        .divide(BigDecimal.valueOf(summaries.size()), CALCULATION_SCALE, RoundingMode.HALF_UP);

            case FAILURE_RATE:
                long totalAttempts = 0;
                long totalFailed = 0;
                for (StudentActivitySummaryDto summary : summaries) {
                    if (summary.getAttempts() != null) {
                        totalAttempts += summary.getAttempts();
                    }
                    if (summary.getFailed() != null) {
                        totalFailed += summary.getFailed();
                    }
                }
                if (totalAttempts == 0) {
                    return BigDecimal.ZERO.setScale(CALCULATION_SCALE, RoundingMode.HALF_UP);
                }
                return BigDecimal.valueOf(totalFailed)
                        .multiply(ONE_HUNDRED)
                        .divide(BigDecimal.valueOf(totalAttempts), CALCULATION_SCALE, RoundingMode.HALF_UP);

            default:
                return null;
        }
    }

    private String buildBreachDetails(final AlertThreshold threshold, final BigDecimal metricValue) {
        return String.format("Indicator %s breached threshold: current value=%s (boundaries: min=%s, max=%s)",
                threshold.getIndicator(), metricValue, threshold.getMinValue(), threshold.getMaxValue());
    }

    private AlertResponseDto mapToResponse(final Alert entity) {
        return AlertResponseDto.builder()
                .id(entity.getId())
                .thresholdId(entity.getThreshold() != null ? entity.getThreshold().getId() : null)
                .indicator(entity.getIndicator())
                .courseId(entity.getCourseId())
                .currentValue(entity.getCurrentValue())
                .status(entity.getStatus())
                .triggeredAt(entity.getTriggeredAt())
                .resolvedAt(entity.getResolvedAt())
                .details(entity.getDetails())
                .build();
    }
}
