package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertSystemEvaluator;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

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
    private ReportScopeResolver reportScopeResolver;

    @Mock
    private AlertSystemEvaluator alertSystemEvaluator;

    private ModelMapper modelMapper;

    private AlertEvaluatorServiceImpl alertEvaluatorService;

    @BeforeEach
    void setUp() {
        RequestContextHolder.resetRequestAttributes();
        modelMapper = new ModelMapper();
        alertEvaluatorService = new AlertEvaluatorServiceImpl(
                alertThresholdRepository,
                alertRepository,
                reportScopeResolver,
                modelMapper,
                new AlertEvaluationEngine(alertRepository),
                alertSystemEvaluator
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
    void evaluateThreshold_courseScope_appliesScopeBeforeRepository() {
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
    void evaluateIndicator_courseScope_appliesScopeBeforeRepository() {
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
    void evaluateIndicator_differentIndicator_skipsEvaluation() {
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
    void getAlerts_validFilter_appliesScopeAndReturnsDtos() {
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
        final InOrder inOrder = inOrder(reportScopeResolver, alertRepository);
        inOrder.verify(reportScopeResolver).resolve(COURSE_ID);
        inOrder.verify(alertRepository).findByStatusAndCourseIdOrderByTriggeredAtDesc(AlertStatus.ACTIVE, COURSE_ID);
    }

    @Test
    @DisplayName("getAlerts: empty list returns empty without errors")
    void getAlerts_noMatchingAlerts_returnsEmptyList() {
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
    void resolveAlert_existingAlert_appliesScopeBeforeRepository() {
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
    @DisplayName("evaluateAll: delegates to AlertSystemEvaluator")
    void evaluateAll_delegatesToSystemEvaluator() {
        // GIVEN
        final AlertResponseDto dto = new AlertResponseDto();
        dto.setId(UUID.randomUUID());
        when(alertSystemEvaluator.evaluateAll()).thenReturn(List.of(dto));

        // WHEN
        final List<AlertResponseDto> result = alertEvaluatorService.evaluateAll();

        // THEN
        assertNotNull(result);
        assertEquals(1, result.size());
        verify(alertSystemEvaluator).evaluateAll();
    }

    @Test
    @DisplayName("evaluateOrganization: delegates with the trusted organization context")
    void evaluateOrganization_withOrganizationContext_delegatesForThatOrganization() {
        // GIVEN
        UUID organizationId = OrganizationContext.TUP_ORGANIZATION_ID;
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, organizationId.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        AlertResponseDto dto = new AlertResponseDto();
        when(alertSystemEvaluator.evaluateOrganization(organizationId)).thenReturn(List.of(dto));

        // WHEN
        List<AlertResponseDto> result = alertEvaluatorService.evaluateOrganization();

        // THEN
        assertEquals(List.of(dto), result);
        verify(alertSystemEvaluator).evaluateOrganization(organizationId);
    }

    @Test
    @DisplayName("evaluateOrganization: a platform request without organization is not allowed")
    void evaluateOrganization_withoutOrganizationContext_throwsNotFound() {
        // GIVEN: no organization header in the request context

        // WHEN / THEN
        assertThrows(ResponseStatusException.class, () -> alertEvaluatorService.evaluateOrganization());
        verify(alertSystemEvaluator, never()).evaluateOrganization(any());
    }

    @Test
    @DisplayName("scheduledEvaluation: invokes evaluateAll and logs outcome")
    void scheduledEvaluation_onCronTrigger_invokesEvaluateAll() {
        // GIVEN
        when(alertSystemEvaluator.evaluateAll()).thenReturn(List.of());

        // WHEN
        alertEvaluatorService.scheduledEvaluation();

        // THEN
        verify(alertSystemEvaluator).evaluateAll();
    }

    @Test
    @DisplayName("evaluateIndicator: global threshold with null requested course is skipped")
    void evaluateIndicator_globalThresholdNullRequestedCourse_skipsEvaluation() {
        // GIVEN
        final AlertThreshold global = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, null,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(global));

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, null, BigDecimal.valueOf(30));

        // THEN
        assertNotNull(results);
        assertTrue(results.isEmpty());
        verify(alertRepository, never()).save(any(Alert.class));
    }

    @Test
    @DisplayName("evaluateIndicator: global threshold resolves the requested course and evaluates")
    void evaluateIndicator_globalThresholdWithRequestedCourse_evaluates() {
        // GIVEN
        final AlertThreshold global = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, null,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(global));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(any(), eq("C-9"), eq(AlertStatus.ACTIVE)))
                .thenReturn(Optional.empty());

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setThreshold(global);
        alert.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.save(any(Alert.class))).thenReturn(alert);

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, "  C-9  ", BigDecimal.valueOf(30));

        // THEN
        assertNotNull(results);
        assertEquals(1, results.size());
        verify(reportScopeResolver).resolve("  C-9  ");
    }

    @Test
    @DisplayName("evaluateIndicator: course threshold with null requested course is skipped")
    void evaluateIndicator_courseThresholdNullRequestedCourse_skipsEvaluation() {
        // GIVEN
        final AlertThreshold scoped = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(scoped));

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, null, BigDecimal.valueOf(30));

        // THEN
        assertTrue(results.isEmpty());
        verify(alertRepository, never()).save(any(Alert.class));
    }

    @Test
    @DisplayName("evaluateIndicator: course threshold mismatch is skipped")
    void evaluateIndicator_courseThresholdMismatch_skipsEvaluation() {
        // GIVEN
        final AlertThreshold scoped = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(scoped));

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, "OTHER-COURSE", BigDecimal.valueOf(30));

        // THEN
        assertTrue(results.isEmpty());
        verify(alertRepository, never()).save(any(Alert.class));
    }

    @Test
    @DisplayName("getAlerts: repository returns null maps to empty list")
    void getAlerts_repositoryReturnsNull_returnsEmptyList() {
        // GIVEN
        when(alertRepository.findAllByOrderByTriggeredAtDesc()).thenReturn(null);

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.getAlerts(null, null);

        // THEN
        assertNotNull(results);
        assertTrue(results.isEmpty());
    }

    @Test
    @DisplayName("scheduledEvaluation: non-empty results are logged and evaluation still delegated")
    void scheduledEvaluation_nonEmptyResults_delegatesAndLogs() {
        // GIVEN
        final AlertResponseDto dto = new AlertResponseDto();
        dto.setId(UUID.randomUUID());
        when(alertSystemEvaluator.evaluateAll()).thenReturn(List.of(dto));

        // WHEN
        alertEvaluatorService.scheduledEvaluation();

        // THEN
        verify(alertSystemEvaluator).evaluateAll();
    }

    @Test
    @DisplayName("evaluateThreshold: enabled threshold with null courseId evaluates against null course")
    void evaluateThreshold_enabledNullCourseId_evaluatesAgainstNullCourse() {
        // GIVEN
        final UUID thresholdId = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                thresholdId, AlertIndicator.FAILURE_RATE, null,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(thresholdId)).thenReturn(Optional.of(threshold));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(thresholdId, null, AlertStatus.ACTIVE))
                .thenReturn(Optional.empty());
        final Alert saved = new Alert();
        saved.setId(UUID.randomUUID());
        saved.setThreshold(threshold);
        saved.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.save(any(Alert.class))).thenReturn(saved);

        // WHEN
        final Optional<AlertResponseDto> result =
                alertEvaluatorService.evaluateThreshold(thresholdId, BigDecimal.valueOf(30));

        // THEN
        assertTrue(result.isPresent());
        verify(alertRepository).findByThresholdIdAndCourseIdAndStatus(thresholdId, null, AlertStatus.ACTIVE);
    }

    @Test
    @DisplayName("evaluateIndicator: requested course matches threshold course ignoring case")
    void evaluateIndicator_courseDiffersOnlyInCase_evaluates() {
        // GIVEN
        final AlertThreshold scoped = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                null, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByEnabledTrueAndDeletedAtIsNull()).thenReturn(List.of(scoped));
        when(alertRepository.findByThresholdIdAndCourseIdAndStatus(
                scoped.getId(), COURSE_ID, AlertStatus.ACTIVE)).thenReturn(Optional.empty());

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setThreshold(scoped);
        alert.setStatus(AlertStatus.ACTIVE);
        when(alertRepository.save(any(Alert.class))).thenReturn(alert);

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.evaluateIndicator(
                AlertIndicator.FAILURE_RATE, COURSE_ID.toLowerCase(), BigDecimal.valueOf(30));

        // THEN
        assertEquals(1, results.size());
        verify(reportScopeResolver).resolve(COURSE_ID.toLowerCase());
    }

    @Test
    @DisplayName("getAlerts: blank course is ignored and filters by status only")
    void getAlerts_blankCourse_filtersByStatusOnly() {
        // GIVEN
        when(alertRepository.findByStatusOrderByTriggeredAtDesc(AlertStatus.ACTIVE))
                .thenReturn(List.of(new Alert()));

        // WHEN
        final List<AlertResponseDto> results = alertEvaluatorService.getAlerts(AlertStatus.ACTIVE, "   ");

        // THEN
        assertEquals(1, results.size());
        verify(alertRepository).findByStatusOrderByTriggeredAtDesc(AlertStatus.ACTIVE);
    }

    @Test
    @DisplayName("resolveAlert: active alert with null details uses the default resolution message")
    void resolveAlert_activeAlertNullDetails_setsDefaultMessage() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCourseId(COURSE_ID);
        alert.setDetails(null);

        when(alertRepository.findById(alertId)).thenReturn(Optional.of(alert));
        when(alertRepository.save(alert)).thenReturn(alert);

        // WHEN
        final AlertResponseDto result = alertEvaluatorService.resolveAlert(alertId);

        // THEN
        assertNotNull(result);
        assertEquals("Alert resolved manually by administrator", alert.getDetails());
        assertEquals(AlertStatus.RESOLVED, result.getStatus());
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
