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
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AlertEvaluatorServiceImpl}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for AlertEvaluatorServiceImpl")
class AlertEvaluatorServiceImplTest {

    @Mock
    private AlertThresholdRepository alertThresholdRepository;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    @InjectMocks
    private AlertEvaluatorServiceImpl alertEvaluatorService;

    @Test
    @DisplayName("evaluateThreshold: value below min triggers new ACTIVE alert")
    void evaluateThreshold_valueBelowMin_triggersActiveAlert() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = new AlertThreshold(
                thresholdId, AlertIndicator.CSAT_SATISFACTION, "CS-101",
                BigDecimal.valueOf(70), null, true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final BigDecimal observedValue = BigDecimal.valueOf(65);

        when(alertThresholdRepository.findById(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, "CS-101", AlertStatus.ACTIVE))
                .thenReturn(Optional.empty());

        final Alert savedAlert = new Alert();
        savedAlert.setId(UUID.randomUUID());
        savedAlert.setThreshold(threshold);
        savedAlert.setIndicator(threshold.getIndicator());
        savedAlert.setCourseId(threshold.getCourseId());
        savedAlert.setCurrentValue(observedValue);
        savedAlert.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.save(any(Alert.class))).thenReturn(savedAlert);

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(thresholdId, observedValue);

        // THEN
        assertTrue(result.isPresent());
        assertEquals(AlertStatus.ACTIVE, result.get().getStatus());
        assertEquals(observedValue, result.get().getCurrentValue());
        verify(alertRepository).save(any(Alert.class));
    }

    @Test
    @DisplayName("evaluateThreshold: value above max triggers new ACTIVE alert")
    void evaluateThreshold_valueAboveMax_triggersActiveAlert() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = new AlertThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, "CS-101",
                null, BigDecimal.valueOf(25), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final BigDecimal observedValue = BigDecimal.valueOf(32);

        when(alertThresholdRepository.findById(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, "CS-101", AlertStatus.ACTIVE))
                .thenReturn(Optional.empty());

        final Alert savedAlert = new Alert();
        savedAlert.setId(UUID.randomUUID());
        savedAlert.setThreshold(threshold);
        savedAlert.setIndicator(threshold.getIndicator());
        savedAlert.setCourseId(threshold.getCourseId());
        savedAlert.setCurrentValue(observedValue);
        savedAlert.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.save(any(Alert.class))).thenReturn(savedAlert);

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(thresholdId, observedValue);

        // THEN
        assertTrue(result.isPresent());
        assertEquals(AlertStatus.ACTIVE, result.get().getStatus());
        verify(alertRepository).save(any(Alert.class));
    }

    @Test
    @DisplayName("evaluateThreshold: existing active alert and breach continues updates current value")
    void evaluateThreshold_existingActiveAlertAndBreachContinues_updatesActiveAlert() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = new AlertThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, "CS-101",
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert existingActive = new Alert();
        existingActive.setId(UUID.randomUUID());
        existingActive.setThreshold(threshold);
        existingActive.setIndicator(threshold.getIndicator());
        existingActive.setCourseId("CS-101");
        existingActive.setCurrentValue(BigDecimal.valueOf(22));
        existingActive.setStatus(AlertStatus.ACTIVE);

        final BigDecimal newObservedValue = BigDecimal.valueOf(28);

        when(alertThresholdRepository.findById(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, "CS-101", AlertStatus.ACTIVE))
                .thenReturn(Optional.of(existingActive));
        when(alertRepository.save(existingActive)).thenReturn(existingActive);

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(thresholdId, newObservedValue);

        // THEN
        assertTrue(result.isPresent());
        assertEquals(AlertStatus.ACTIVE, result.get().getStatus());
        assertEquals(newObservedValue, existingActive.getCurrentValue());
        verify(alertRepository).save(existingActive);
    }

    @Test
    @DisplayName("evaluateThreshold: existing active alert and value within boundaries resolves alert")
    void evaluateThreshold_existingActiveAlertAndValueWithinRange_resolvesAlert() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = new AlertThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, "CS-101",
                null, BigDecimal.valueOf(25), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert existingActive = new Alert();
        existingActive.setId(UUID.randomUUID());
        existingActive.setThreshold(threshold);
        existingActive.setIndicator(threshold.getIndicator());
        existingActive.setCourseId("CS-101");
        existingActive.setCurrentValue(BigDecimal.valueOf(30));
        existingActive.setStatus(AlertStatus.ACTIVE);

        final BigDecimal normalizedValue = BigDecimal.valueOf(18);

        when(alertThresholdRepository.findById(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, "CS-101", AlertStatus.ACTIVE))
                .thenReturn(Optional.of(existingActive));
        when(alertRepository.save(existingActive)).thenReturn(existingActive);

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(thresholdId, normalizedValue);

        // THEN
        assertTrue(result.isPresent());
        assertEquals(AlertStatus.RESOLVED, result.get().getStatus());
        assertEquals(AlertStatus.RESOLVED, existingActive.getStatus());
        assertNotNull(existingActive.getResolvedAt());
        verify(alertRepository).save(existingActive);
    }

    @Test
    @DisplayName("evaluateThreshold: disabled threshold returns empty optional")
    void evaluateThreshold_disabledThreshold_returnsEmpty() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold disabledThreshold = new AlertThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, "CS-101",
                null, BigDecimal.valueOf(25), false,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findById(thresholdId)).thenReturn(Optional.of(disabledThreshold));

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(thresholdId, BigDecimal.valueOf(40));

        // THEN
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("resolveAlert: existing active alert is marked as resolved")
    void resolveAlert_existingActiveAlert_marksAsResolved() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert activeAlert = new Alert();
        activeAlert.setId(alertId);
        activeAlert.setStatus(AlertStatus.ACTIVE);
        activeAlert.setCurrentValue(BigDecimal.valueOf(35));

        when(alertRepository.findById(alertId)).thenReturn(Optional.of(activeAlert));
        when(alertRepository.save(activeAlert)).thenReturn(activeAlert);

        // WHEN
        final AlertResponseDto result = alertEvaluatorService.resolveAlert(alertId);

        // THEN
        assertNotNull(result);
        assertEquals(AlertStatus.RESOLVED, activeAlert.getStatus());
        assertNotNull(activeAlert.getResolvedAt());
        verify(alertRepository).save(activeAlert);
    }

    @Test
    @DisplayName("resolveAlert: not found alert throws ResourceNotFoundException")
    void resolveAlert_notFound_throwsResourceNotFoundException() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        when(alertRepository.findById(alertId)).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(ResourceNotFoundException.class, () -> alertEvaluatorService.resolveAlert(alertId));
    }

    @Test
    @DisplayName("evaluateAll: high risk rate breached creates active alert")
    void evaluateAll_highRiskRateBreached_createsAlert() {
        // GIVEN
        final String courseId = "CS-101";
        final AlertThreshold threshold = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.HIGH_RISK_STUDENTS_RATE, courseId,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrue()).thenReturn(List.of(threshold));

        final StudentActivitySummaryDto student1 = StudentActivitySummaryDto.builder()
                .studentId("S1")
                .riskLevel(RiskLevel.RED)
                .build();
        final StudentActivitySummaryDto student2 = StudentActivitySummaryDto.builder()
                .studentId("S2")
                .riskLevel(RiskLevel.GREEN)
                .build();

        // 1 out of 2 students is RED -> 50% > 20%
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(student1, student2));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(threshold.getId(), courseId, AlertStatus.ACTIVE))
                .thenReturn(Optional.empty());

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setThreshold(threshold);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCurrentValue(BigDecimal.valueOf(50).setScale(2));
        when(alertRepository.save(any(Alert.class))).thenReturn(alert);

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateAll();

        // THEN
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals(AlertStatus.ACTIVE, result.get(0).getStatus());
        verify(alertRepository).save(any(Alert.class));
    }
}
