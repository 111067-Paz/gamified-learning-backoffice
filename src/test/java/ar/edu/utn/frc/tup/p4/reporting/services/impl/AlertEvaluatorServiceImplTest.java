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
import ar.edu.utn.frc.tup.p4.reporting.services.MinimumSampleProvider;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.InOrder;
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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AlertEvaluatorServiceImpl}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for AlertEvaluatorServiceImpl")
class AlertEvaluatorServiceImplTest {

    private static final String COURSE_ID = "CS-101";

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

    @Mock
    private MinimumSampleProvider minimumSampleProvider;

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
                new AlertEvaluationEngine(alertRepository),
                minimumSampleProvider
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
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());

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
        final AlertThreshold threshold = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(25), false,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(threshold));

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(id, BigDecimal.valueOf(40));

        // THEN
        assertFalse(result.isPresent());
        verify(reportScopeResolver).resolve(null);
    }

    @Test
    @DisplayName("evaluateThreshold: applies admin scope before querying repository")
    void evaluateThreshold_appliesScopeBeforeRepository() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(25), false,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(threshold));

        // WHEN
        alertEvaluatorService.evaluateThreshold(id, BigDecimal.valueOf(40));

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertThresholdRepository).findByIdAndDeletedAtIsNull(id);
    }

    @Test
    @DisplayName("evaluateThreshold: value below min triggers new ACTIVE alert")
    void evaluateThreshold_valueBelowMin_triggersActiveAlert() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                thresholdId, AlertIndicator.CSAT_SATISFACTION, COURSE_ID,
                BigDecimal.valueOf(70), null, true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final BigDecimal observedValue = BigDecimal.valueOf(65);

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, COURSE_ID, AlertStatus.ACTIVE))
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
        final AlertThreshold threshold = buildThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(25), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final BigDecimal observedValue = BigDecimal.valueOf(32);

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, COURSE_ID, AlertStatus.ACTIVE))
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
        final AlertThreshold threshold = buildThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert existingActive = new Alert();
        existingActive.setId(UUID.randomUUID());
        existingActive.setThreshold(threshold);
        existingActive.setIndicator(threshold.getIndicator());
        existingActive.setCourseId(COURSE_ID);
        existingActive.setCurrentValue(BigDecimal.valueOf(22));
        existingActive.setStatus(AlertStatus.ACTIVE);

        final BigDecimal newObservedValue = BigDecimal.valueOf(28);

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, COURSE_ID, AlertStatus.ACTIVE))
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
    @DisplayName("evaluateThreshold: value back in range resolves active alert")
    void evaluateThreshold_valueBackInRange_resolvesActiveAlert() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert existingActive = new Alert();
        existingActive.setId(UUID.randomUUID());
        existingActive.setThreshold(threshold);
        existingActive.setIndicator(threshold.getIndicator());
        existingActive.setCourseId(COURSE_ID);
        existingActive.setCurrentValue(BigDecimal.valueOf(25));
        existingActive.setStatus(AlertStatus.ACTIVE);

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, COURSE_ID, AlertStatus.ACTIVE))
                .thenReturn(Optional.of(existingActive));
        when(alertRepository.save(existingActive)).thenReturn(existingActive);

        // WHEN
        final Optional<AlertResponseDto> result = alertEvaluatorService.evaluateThreshold(thresholdId, BigDecimal.valueOf(15));

        // THEN
        assertTrue(result.isPresent());
        assertEquals(AlertStatus.RESOLVED, result.get().getStatus());
        assertEquals(AlertStatus.RESOLVED, existingActive.getStatus());
        assertNotNull(existingActive.getResolvedAt());
        verify(alertRepository).save(existingActive);
    }

    @Test
    @DisplayName("evaluateIndicator: null indicator throws IllegalArgumentException")
    void evaluateIndicator_nullIndicator_throwsException() {
        // GIVEN

        // WHEN
        final Executable action = () -> alertEvaluatorService.evaluateIndicator(null, COURSE_ID, BigDecimal.TEN);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("evaluateIndicator: null metricValue throws IllegalArgumentException")
    void evaluateIndicator_nullMetricValue_throwsException() {
        // GIVEN

        // WHEN
        final Executable action = () -> alertEvaluatorService.evaluateIndicator(AlertIndicator.FAILURE_RATE, COURSE_ID, null);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("evaluateIndicator: matches indicator and courseId evaluates and returns alerts")
    void evaluateIndicator_matchesIndicatorAndCourse_evaluates() {
        // GIVEN
        final AlertThreshold t1 = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(t1));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(any(), any(), eq(AlertStatus.ACTIVE)))
                .thenReturn(Optional.empty());

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setThreshold(t1);
        alert.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.save(any(Alert.class))).thenReturn(alert);

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, COURSE_ID, BigDecimal.valueOf(30));

        // THEN
        assertNotNull(results);
        assertEquals(1, results.size());
        verify(reportScopeResolver).resolve(COURSE_ID);
    }

    @Test
    @DisplayName("evaluateIndicator: applies course scope before querying repository")
    void evaluateIndicator_appliesScopeBeforeRepository() {
        // GIVEN
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of());

        // WHEN
        alertEvaluatorService.evaluateIndicator(AlertIndicator.FAILURE_RATE, COURSE_ID, BigDecimal.valueOf(30));

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(COURSE_ID);
        inOrder.verify(alertThresholdRepository).findByEnabledTrueAndDeletedAtIsNull();
    }

    @Test
    @DisplayName("evaluateIndicator: skips thresholds with different indicators")
    void evaluateIndicator_skipsDifferentIndicator() {
        // GIVEN
        final AlertThreshold t1 = buildThreshold(
                UUID.randomUUID(), AlertIndicator.HIGH_RISK_STUDENTS_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(t1));

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, COURSE_ID, BigDecimal.valueOf(30));

        // THEN
        assertNotNull(results);
        assertTrue(results.isEmpty());
    }

    @Test
    @DisplayName("getAlerts: delegates to engine with applied scope and returns DTOs")
    void getAlerts_appliesScopeAndReturnsDtos() {
        // GIVEN
        final Alert a1 = new Alert();
        a1.setId(UUID.randomUUID());
        a1.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.findByStatusAndCourseIdOrderByTriggeredAtDesc(AlertStatus.ACTIVE, COURSE_ID))
                .thenReturn(List.of(a1));

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.getAlerts(AlertStatus.ACTIVE, COURSE_ID);

        // THEN
        assertNotNull(results);
        assertEquals(1, results.size());
        verify(reportScopeResolver).resolve(COURSE_ID);
    }

    @Test
    @DisplayName("getAlerts: empty list returns empty without errors")
    void getAlerts_empty_returnsEmptyList() {
        // GIVEN
        when(alertRepository.findAllByOrderByTriggeredAtDesc()).thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.getAlerts(null, null);

        // THEN
        assertNotNull(results);
        assertTrue(results.isEmpty());
    }

    @Test
    @DisplayName("resolveAlert: null alertId throws IllegalArgumentException")
    void resolveAlert_nullAlertId_throwsException() {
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
    @DisplayName("resolveAlert: applies admin scope before querying repository")
    void resolveAlert_appliesScopeBeforeRepository() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setStatus(AlertStatus.RESOLVED);
        alert.setCourseId(COURSE_ID);
        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));

        // WHEN
        alertEvaluatorService.resolveAlert(alertId);

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertRepository).findById(alertId);
    }

    @Test
    @DisplayName("resolveAlert: already resolved alert returns directly")
    void resolveAlert_alreadyResolved_returnsDirectly() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setStatus(AlertStatus.RESOLVED);
        alert.setCourseId(COURSE_ID);
        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));

        // WHEN
        final AlertResponseDto result = alertEvaluatorService.resolveAlert(alertId);

        // THEN
        assertNotNull(result);
        assertEquals(AlertStatus.RESOLVED, result.getStatus());
        verify(reportScopeResolver).resolve(null);
    }

    @Test
    @DisplayName("resolveAlert: active alert is marked resolved with preserved details")
    void resolveAlert_activeAlert_marksResolvedAndPreservesDetails() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCourseId(COURSE_ID);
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
        final TransactionStatus txStatus = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of());

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateAll();

        // THEN
        assertNotNull(result);
        assertTrue(result.isEmpty());
        verify(tenantContext).apply(ReportScope.all());
        verify(reportScopeResolver, never()).resolve(any());
    }

    @Test
    @DisplayName("evaluateAll: evaluates course and global thresholds and executes in transaction")
    void evaluateAll_evaluatesAllThresholds() {
        // GIVEN
        final AlertThreshold threshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.HIGH_RISK_STUDENTS_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final AlertThreshold globalThreshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, null,
                null, BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull())
                .thenReturn(List.of(threshold, globalThreshold));
        when(minimumSampleProvider.getMinimumSample()).thenReturn(5);
        when(alertMetricCalculator.computeMetric(AlertIndicator.HIGH_RISK_STUDENTS_RATE, COURSE_ID, 5))
                .thenReturn(BigDecimal.valueOf(25));
        when(alertMetricCalculator.getAvailableCourses()).thenReturn(List.of(COURSE_ID));
        when(alertMetricCalculator.computeMetric(AlertIndicator.FAILURE_RATE, COURSE_ID, 5))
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
        verify(tenantContext).apply(ReportScope.all());
        verify(tenantContext, times(4)).apply(ReportScope.ofCourse(COURSE_ID));
        verify(reportScopeResolver, never()).resolve(any());
    }

    @Test
    @DisplayName("evaluateAll: failure in one pair continues evaluating other pairs")
    void evaluateAll_failureInOnePair_continuesEvaluatingOtherPairs() {
        // GIVEN: Two thresholds, first one throws exception during metric calculation
        final AlertThreshold failingThreshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.HIGH_RISK_STUDENTS_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final AlertThreshold succeedingThreshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, "CURS-SUCCESS-2",
                null, BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull())
                .thenReturn(List.of(failingThreshold, succeedingThreshold));
        when(minimumSampleProvider.getMinimumSample()).thenReturn(5);

        when(alertMetricCalculator.computeMetric(AlertIndicator.HIGH_RISK_STUDENTS_RATE, COURSE_ID, 5))
                .thenThrow(new RuntimeException("Transient metric error"));
        when(alertMetricCalculator.computeMetric(AlertIndicator.FAILURE_RATE, "CURS-SUCCESS-2", 5))
                .thenReturn(BigDecimal.valueOf(35));

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setThreshold(succeedingThreshold);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCurrentValue(BigDecimal.valueOf(35));

        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(any(), eq("CURS-SUCCESS-2"), eq(AlertStatus.ACTIVE)))
                .thenReturn(Optional.empty());
        when(alertRepository.save(any(Alert.class))).thenReturn(alert);

        final TransactionStatus txStatus = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateAll();

        // THEN: One alert generated from the succeeding pair
        assertNotNull(result);
        assertEquals(1, result.size());
        verify(alertRepository).save(any(Alert.class));
    }

    @Test
    @DisplayName("scheduledEvaluation: invokes evaluateAll and logs outcome")
    void scheduledEvaluation_invokesEvaluateAll() {
        // GIVEN
        final TransactionStatus txStatus = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of());

        // WHEN
        alertEvaluatorService.scheduledEvaluation();

        // THEN
        verify(alertThresholdRepository).findByEnabledTrueAndDeletedAtIsNull();
    }

    private static AlertThreshold buildThreshold(final UUID id, final AlertIndicator indicator,
                                                 final String courseId, final BigDecimal minValue,
                                                 final BigDecimal maxValue, final boolean enabled,
                                                 final OffsetDateTime createdAt,
                                                 final OffsetDateTime updatedAt) {
        return new AlertThreshold(id, indicator, courseId, minValue, maxValue,
                enabled, createdAt, updatedAt, null);
    }
}
