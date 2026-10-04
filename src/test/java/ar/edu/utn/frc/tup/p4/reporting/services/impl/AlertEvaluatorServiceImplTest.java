package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertMetricCalculator;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
    private AlertMetricCalculator alertMetricCalculator;

    @Mock
    private TenantContext tenantContext;

    @Mock
    private ReportScopeResolver reportScopeResolver;

    @Mock
    private PlatformTransactionManager transactionManager;

    private ModelMapper modelMapper;

    private AlertEvaluatorServiceImpl alertEvaluatorService;

    @BeforeEach
    void setUp() {
        modelMapper = new ModelMapper();
        alertEvaluatorService = new AlertEvaluatorServiceImpl(
                alertThresholdRepository,
                alertRepository,
                alertMetricCalculator,
                tenantContext,
                Optional.of(reportScopeResolver),
                transactionManager,
                modelMapper,
                new AlertEvaluationEngine(alertRepository)
        );
    }

    @Test
    @DisplayName("evaluateThreshold: null thresholdId throws IllegalArgumentException")
    void evaluateThreshold_nullThresholdId_throwsException() {
        // GIVEN
        final BigDecimal metric = BigDecimal.TEN;

        // WHEN
        final Executable action = () -> alertEvaluatorService.evaluateThreshold(null, metric);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("evaluateThreshold: null metricValue throws IllegalArgumentException")
    void evaluateThreshold_nullMetricValue_throwsException() {
        // GIVEN
        final UUID id = UUID.randomUUID();

        // WHEN
        final Executable action = () -> alertEvaluatorService.evaluateThreshold(id, null);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("evaluateThreshold: threshold not found throws ResourceNotFoundException")
    void evaluateThreshold_notFound_throwsResourceNotFound() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertEvaluatorService.evaluateThreshold(id, BigDecimal.TEN);

        // THEN
        assertThrows(ResourceNotFoundException.class, action);
    }

    @Test
    @DisplayName("evaluateThreshold: disabled threshold returns empty optional")
    void evaluateThreshold_disabledThreshold_returnsEmpty() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold threshold = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                null, BigDecimal.valueOf(25), false,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(threshold));

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(id, BigDecimal.valueOf(40));

        // THEN
        assertFalse(result.isPresent());
        verify(reportScopeResolver).resolve("CS-101");
    }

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
    @DisplayName("evaluateThreshold: existing active alert and breach continues updates active alert")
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
    @DisplayName("evaluateIndicator: null indicator or metricValue throws exception")
    void evaluateIndicator_nullInputs_throwsException() {
        // GIVEN

        // WHEN
        final Executable action1 = () -> alertEvaluatorService.evaluateIndicator(null, "CS-101", BigDecimal.TEN);
        final Executable action2 = () -> alertEvaluatorService.evaluateIndicator(AlertIndicator.FAILURE_RATE, "CS-101", null);

        // THEN
        assertThrows(IllegalArgumentException.class, action1);
        assertThrows(IllegalArgumentException.class, action2);
    }

    @Test
    @DisplayName("evaluateIndicator: evaluates matching course and global thresholds")
    void evaluateIndicator_matchingThresholds_evaluates() {
        // GIVEN
        final String courseId = "CS-101";
        final AlertThreshold courseThreshold = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, courseId,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final AlertThreshold globalThreshold = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, null,
                null, BigDecimal.valueOf(15), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final AlertThreshold otherIndicator = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.CSAT_SATISFACTION, courseId,
                null, BigDecimal.valueOf(80), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrue())
                .thenReturn(List.of(courseThreshold, globalThreshold, otherIndicator));

        final Alert alert1 = new Alert();
        alert1.setId(UUID.randomUUID());
        alert1.setThreshold(courseThreshold);
        alert1.setStatus(AlertStatus.ACTIVE);
        alert1.setCurrentValue(BigDecimal.valueOf(25));

        final Alert alert2 = new Alert();
        alert2.setId(UUID.randomUUID());
        alert2.setThreshold(globalThreshold);
        alert2.setStatus(AlertStatus.ACTIVE);
        alert2.setCurrentValue(BigDecimal.valueOf(25));

        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(eq(courseThreshold.getId()), eq(courseId), eq(AlertStatus.ACTIVE)))
                .thenReturn(Optional.empty());
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(eq(globalThreshold.getId()), eq(courseId), eq(AlertStatus.ACTIVE)))
                .thenReturn(Optional.empty());
        when(alertRepository.save(any(Alert.class))).thenReturn(alert1, alert2);

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, courseId, BigDecimal.valueOf(25));

        // THEN
        assertNotNull(result);
        assertEquals(2, result.size());
        verify(reportScopeResolver).resolve(courseId);
    }

    @Test
    @DisplayName("getAlerts: delegates to repository with all filter combinations")
    void getAlerts_filterCombinations_callsRepo() {
        // GIVEN
        when(alertRepository.findByStatusAndCourseIdOrderByTriggeredAtDesc(AlertStatus.ACTIVE, "CS-101"))
                .thenReturn(List.of());
        when(alertRepository.findByStatusOrderByTriggeredAtDesc(AlertStatus.RESOLVED))
                .thenReturn(List.of());
        when(alertRepository.findByCourseIdOrderByTriggeredAtDesc("CS-102"))
                .thenReturn(List.of());
        when(alertRepository.findAllByOrderByTriggeredAtDesc())
                .thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> r1 = alertEvaluatorService.getAlerts(AlertStatus.ACTIVE, "CS-101");
        final List<AlertResponseDto> r2 = alertEvaluatorService.getAlerts(AlertStatus.RESOLVED, null);
        final List<AlertResponseDto> r3 = alertEvaluatorService.getAlerts(null, "CS-102");
        final List<AlertResponseDto> r4 = alertEvaluatorService.getAlerts(null, null);

        // THEN
        assertNotNull(r1);
        assertNotNull(r2);
        assertNotNull(r3);
        assertNotNull(r4);
        verify(alertRepository).findByStatusAndCourseIdOrderByTriggeredAtDesc(AlertStatus.ACTIVE, "CS-101");
        verify(alertRepository).findByStatusOrderByTriggeredAtDesc(AlertStatus.RESOLVED);
        verify(alertRepository).findByCourseIdOrderByTriggeredAtDesc("CS-102");
        verify(alertRepository).findAllByOrderByTriggeredAtDesc();
    }

    @Test
    @DisplayName("resolveAlert: null alertId throws IllegalArgumentException")
    void resolveAlert_nullId_throwsException() {
        // GIVEN

        // WHEN
        final Executable action = () -> alertEvaluatorService.resolveAlert(null);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("resolveAlert: alert not found throws ResourceNotFoundException")
    void resolveAlert_notFound_throwsException() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        when(alertRepository.findById(alertId)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertEvaluatorService.resolveAlert(alertId);

        // THEN
        assertThrows(ResourceNotFoundException.class, action);
    }

    @Test
    @DisplayName("resolveAlert: already resolved alert returns directly")
    void resolveAlert_alreadyResolved_returnsDirectly() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setStatus(AlertStatus.RESOLVED);
        alert.setCourseId("CS-101");
        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));

        // WHEN
        final AlertResponseDto result = alertEvaluatorService.resolveAlert(alertId);

        // THEN
        assertNotNull(result);
        assertEquals(AlertStatus.RESOLVED, result.getStatus());
        verify(reportScopeResolver).resolve("CS-101");
    }

    @Test
    @DisplayName("resolveAlert: active alert is marked resolved with preserved details")
    void resolveAlert_activeAlert_marksResolvedAndPreservesDetails() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCourseId("CS-101");
        alert.setDetails("Breach detected on failure rate");

        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));
        when(alertRepository.save(alert)).thenReturn(alert);

        // WHEN
        final AlertResponseDto result = alertEvaluatorService.resolveAlert(alertId);

        // THEN
        assertNotNull(result);
        assertEquals(AlertStatus.RESOLVED, alert.getStatus());
        assertNotNull(alert.getResolvedAt());
        assertTrue(alert.getDetails().contains("Breach detected on failure rate"));
        assertTrue(alert.getDetails().contains("Alert resolved manually by administrator"));
        verify(alertRepository).save(alert);
    }

    @Test
    @DisplayName("evaluateAll: empty enabled thresholds returns empty list")
    void evaluateAll_emptyThresholds_returnsEmpty() {
        // GIVEN
        when(alertThresholdRepository.findByEnabledTrue()).thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateAll();

        // THEN
        assertNotNull(result);
        assertTrue(result.isEmpty());
        verify(reportScopeResolver).resolve(null);
    }

    @Test
    @DisplayName("evaluateAll: evaluates course and global thresholds and executes in transaction")
    void evaluateAll_evaluatesAllThresholds() {
        // GIVEN
        final String courseId = "CS-101";
        final AlertThreshold threshold = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.HIGH_RISK_STUDENTS_RATE, courseId,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final AlertThreshold globalThreshold = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, null,
                null, BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrue()).thenReturn(List.of(threshold, globalThreshold));
        when(alertMetricCalculator.computeMetric(AlertIndicator.HIGH_RISK_STUDENTS_RATE, courseId))
                .thenReturn(BigDecimal.valueOf(25));
        when(alertMetricCalculator.getAvailableCourses()).thenReturn(List.of(courseId));
        when(alertMetricCalculator.computeMetric(AlertIndicator.FAILURE_RATE, courseId))
                .thenReturn(BigDecimal.valueOf(35));

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setThreshold(threshold);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCurrentValue(BigDecimal.valueOf(25));

        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(any(), any(), eq(AlertStatus.ACTIVE)))
                .thenReturn(Optional.empty());
        when(alertRepository.save(any(Alert.class))).thenReturn(alert);

        final TransactionStatus txStatus = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateAll();

        // THEN
        assertNotNull(result);
        assertEquals(2, result.size());
    }

    @Test
    @DisplayName("scheduledEvaluation: invokes evaluateAll and logs outcome")
    void scheduledEvaluation_invokesEvaluateAll() {
        // GIVEN
        when(alertThresholdRepository.findByEnabledTrue()).thenReturn(List.of());

        // WHEN
        alertEvaluatorService.scheduledEvaluation();

        // THEN
        verify(alertThresholdRepository).findByEnabledTrue();
    }
}
