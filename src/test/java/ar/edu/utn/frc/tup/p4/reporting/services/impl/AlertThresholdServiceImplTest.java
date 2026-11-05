package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.entities.CourseOrganization;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CourseOrganizationRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import org.junit.jupiter.api.BeforeEach;
import ar.edu.utn.frc.tup.p4.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.InOrder;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

/**
 * Unit tests for {@link AlertThresholdServiceImpl}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for AlertThresholdServiceImpl")
class AlertThresholdServiceImplTest {

    private static final String COURSE_ID = "CS-101";
    private static final UUID ORGANIZATION = UUID.fromString("10000000-0000-4000-8000-000000000001");

    @Mock
    private AlertThresholdRepository alertThresholdRepository;

    @Mock
    private AlertBreachTracker breachTracker;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private CourseOrganizationRepository courseOrganizationRepository;

    @Mock
    private ReportScopeResolver reportScopeResolver;

    private ModelMapper modelMapper;

    private AlertThresholdServiceImpl alertThresholdService;

    @BeforeEach
    void setUp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, ORGANIZATION.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        lenient().when(courseOrganizationRepository.findById(anyString())).thenAnswer(invocation ->
                Optional.of(courseOrganization(invocation.getArgument(0))));
        modelMapper = new ModelMapper();
        alertThresholdService = new AlertThresholdServiceImpl(
                alertThresholdRepository,
                alertRepository,
                courseOrganizationRepository,
                reportScopeResolver,
                modelMapper,
                new AlertThresholdValidator(),
                breachTracker
        );
    }

    @AfterEach
    void cleanUpOrganizationContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static CourseOrganization courseOrganization(String courseId) {
        CourseOrganization course = new CourseOrganization();
        course.setCourseId(courseId);
        course.setOrganizationId(ORGANIZATION);
        return course;
    }

    @Test
    @DisplayName("createThreshold: valid payload creates threshold and returns DTO")
    void createThreshold_validPayload_createsAndReturnsDto() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .maxValue(BigDecimal.valueOf(30))
                .enabled(true)
                .build();

        final UUID id = UUID.randomUUID();
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final AlertThreshold savedThreshold = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true, now, now);

        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID))
                .thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class))).thenReturn(savedThreshold);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.createThreshold(request);

        // THEN
        assertNotNull(response);
        assertEquals(id, response.getId());
        assertEquals(AlertIndicator.FAILURE_RATE, response.getIndicator());
        assertEquals(COURSE_ID, response.getCourseId());
        assertEquals(BigDecimal.valueOf(10), response.getMinValue());
        assertEquals(BigDecimal.valueOf(30), response.getMaxValue());
        assertTrue(response.isEnabled());
        verify(reportScopeResolver).resolve(null);
        verify(alertThresholdRepository).saveAndFlush(any(AlertThreshold.class));
    }

    @Test
    @DisplayName("createThreshold: applies admin scope before checking repository")
    void createThreshold_courseScope_appliesScopeBeforeRepository() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .maxValue(BigDecimal.valueOf(30))
                .build();

        final AlertThreshold savedThreshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID))
                .thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class))).thenReturn(savedThreshold);

        // WHEN
        alertThresholdService.createThreshold(request);

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertThresholdRepository).findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID);
        inOrder.verify(alertThresholdRepository).saveAndFlush(any(AlertThreshold.class));
    }

    @Test
    @DisplayName("createThreshold: duplicate indicator and courseId throws BusinessConflictException")
    void createThreshold_duplicateIndicatorCourse_throwsConflictException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .build();
        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID))
                .thenReturn(Optional.of(new AlertThreshold()));

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(BusinessConflictException.class, action);
    }

    @Test
    @DisplayName("createThreshold: data integrity violation throws BusinessConflictException")
    void createThreshold_dataIntegrityViolation_throwsConflictException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .build();
        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID))
                .thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class)))
                .thenThrow(new DataIntegrityViolationException("ux_alert_threshold_indicator_course"));

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(BusinessConflictException.class, action);
    }

    @Test
    @DisplayName("createThreshold: null indicator throws IllegalArgumentException")
    void createThreshold_nullIndicator_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(null)
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, action);
        assertEquals("Indicator is mandatory", exception.getMessage());
    }

    @Test
    @DisplayName("createThreshold: both min and max null throws IllegalArgumentException")
    void createThreshold_bothMinMaxNull_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .minValue(null)
                .maxValue(null)
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("createThreshold: min greater than max throws IllegalArgumentException")
    void createThreshold_minGreaterThanMax_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .minValue(BigDecimal.valueOf(50))
                .maxValue(BigDecimal.valueOf(20))
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, action);
        assertEquals("Minimum value cannot be greater than maximum value", exception.getMessage());
    }

    @Test
    @DisplayName("createThreshold: negative min value throws IllegalArgumentException")
    void createThreshold_negativeMin_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .minValue(BigDecimal.valueOf(-5))
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("createThreshold: scope marker ALL as courseId throws IllegalArgumentException")
    void createThreshold_scopeMarkerAll_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("ALL")
                .minValue(BigDecimal.valueOf(10))
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, action);
        assertEquals("Course ID cannot be the reserved scope marker 'ALL'", exception.getMessage());
    }

    @Test
    @DisplayName("updateThreshold: valid update modifies boundaries, keeps the duration it did not receive and returns DTO")
    void updateThreshold_validPayload_updatesAndReturnsDto() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        existing.setDurationMinutes(15);

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .maxValue(BigDecimal.valueOf(35))
                .enabled(true)
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNotNull(response);
        assertEquals(BigDecimal.valueOf(15), existing.getMinValue());
        assertEquals(BigDecimal.valueOf(35), existing.getMaxValue());
        assertEquals(15, existing.getDurationMinutes());
        verify(breachTracker).reset(id);
        verify(reportScopeResolver).resolve(null);
        verify(alertThresholdRepository).save(existing);
    }

    @Test
    @DisplayName("updateThreshold: an explicit null duration clears the stored one")
    void updateThreshold_explicitNullDuration_clearsTheDuration() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        existing.setDurationMinutes(45);
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .maxValue(BigDecimal.valueOf(30))
                .build();
        request.setDurationMinutes(null);
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNull(existing.getDurationMinutes());
        verify(breachTracker).reset(id);
    }

    @Test
    @DisplayName("updateThreshold: a new duration replaces the stored one")
    void updateThreshold_newDuration_replacesTheDuration() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        existing.setDurationMinutes(45);
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .maxValue(BigDecimal.valueOf(30))
                .durationMinutes(60)
                .build();
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        alertThresholdService.updateThreshold(id, request);

        // THEN
        assertEquals(60, existing.getDurationMinutes());
        verify(breachTracker).reset(id);
    }

    @Test
    @DisplayName("updateThreshold: applies admin scope before querying repository")
    void updateThreshold_courseScope_appliesScopeBeforeRepository() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .maxValue(BigDecimal.valueOf(35))
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        alertThresholdService.updateThreshold(id, request);

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertThresholdRepository).findByIdAndDeletedAtIsNull(id);
    }

    @Test
    @DisplayName("updateThreshold: changing indicator throws IllegalArgumentException")
    void updateThreshold_changeIndicator_throwsException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));

        // WHEN
        final Executable action = () -> alertThresholdService.updateThreshold(id, request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("updateThreshold: changing courseId throws IllegalArgumentException")
    void updateThreshold_changeCourseId_throwsException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-202")
                .minValue(BigDecimal.valueOf(15))
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));

        // WHEN
        final Executable action = () -> alertThresholdService.updateThreshold(id, request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("updateThreshold: disabling threshold resolves its active alerts")
    void updateThreshold_disabling_resolvesActiveAlerts() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert activeAlert = new Alert();
        activeAlert.setId(UUID.randomUUID());
        activeAlert.setStatus(AlertStatus.ACTIVE);

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .enabled(false)
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);
        when(alertRepository.findByThresholdIdAndStatus(id, AlertStatus.ACTIVE))
                .thenReturn(List.of(activeAlert));

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNotNull(response);
        assertFalse(existing.isEnabled());
        assertEquals(AlertStatus.RESOLVED, activeAlert.getStatus());
        verify(alertRepository).save(activeAlert);
        verify(breachTracker).reset(id);
    }

    @Test
    @DisplayName("updateThreshold: null id throws IllegalArgumentException")
    void updateThreshold_nullId_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .minValue(BigDecimal.TEN)
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.updateThreshold(null, request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("updateThreshold: not found threshold throws ResourceNotFoundException")
    void updateThreshold_notFound_throwsResourceNotFound() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .minValue(BigDecimal.TEN)
                .build();
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertThresholdService.updateThreshold(id, request);

        // THEN
        assertThrows(ResourceNotFoundException.class, action);
    }

    @Test
    @DisplayName("deleteThreshold: soft-deletes, clears its sustained windows and resolves active alerts")
    void deleteThreshold_existingThreshold_performsSoftDelete() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert activeAlert = new Alert();
        activeAlert.setId(UUID.randomUUID());
        activeAlert.setStatus(AlertStatus.ACTIVE);

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertRepository.findByThresholdIdAndStatus(id, AlertStatus.ACTIVE))
                .thenReturn(List.of(activeAlert));

        // WHEN
        alertThresholdService.deleteThreshold(id);

        // THEN
        assertFalse(existing.isEnabled());
        assertNotNull(existing.getDeletedAt());
        assertEquals(AlertStatus.RESOLVED, activeAlert.getStatus());
        verify(reportScopeResolver).resolve(null);
        verify(alertThresholdRepository).save(existing);
        verify(alertRepository).save(activeAlert);
        // The soft delete does not fire ON DELETE CASCADE, so the windows are removed here.
        verify(breachTracker).reset(id);
    }

    @Test
    @DisplayName("deleteThreshold: applies admin scope before querying repository")
    void deleteThreshold_courseScope_appliesScopeBeforeRepository() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertRepository.findByThresholdIdAndStatus(id, AlertStatus.ACTIVE)).thenReturn(List.of());

        // WHEN
        alertThresholdService.deleteThreshold(id);

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertThresholdRepository).findByIdAndDeletedAtIsNull(id);
    }

    @Test
    @DisplayName("deleteThreshold: null id throws IllegalArgumentException")
    void deleteThreshold_nullId_throwsException() {
        // GIVEN

        // WHEN
        final Executable action = () -> alertThresholdService.deleteThreshold(null);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("getThresholdById: existing threshold returns DTO")
    void getThresholdById_existingThreshold_returnsDto() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.getThresholdById(id);

        // THEN
        assertNotNull(response);
        assertEquals(id, response.getId());
        verify(reportScopeResolver).resolve(null);
    }

    @Test
    @DisplayName("getThresholdById: applies admin scope before querying repository")
    void getThresholdById_courseScope_appliesScopeBeforeRepository() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));

        // WHEN
        alertThresholdService.getThresholdById(id);

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertThresholdRepository).findByIdAndDeletedAtIsNull(id);
    }

    @Test
    @DisplayName("getThresholdById: null id throws IllegalArgumentException")
    void getThresholdById_nullId_throwsException() {
        // GIVEN

        // WHEN
        final Executable action = () -> alertThresholdService.getThresholdById(null);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("getThresholds: courseId provided delegates to findByCourseIdAndDeletedAtIsNull")
    void getThresholds_withCourseId_callsFindByCourseId() {
        // GIVEN
        when(alertThresholdRepository.findByCourseIdAndDeletedAtIsNull(COURSE_ID)).thenReturn(List.of());

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds(COURSE_ID);

        // THEN
        assertNotNull(response);
        verify(alertThresholdRepository).findByCourseIdAndDeletedAtIsNull(COURSE_ID);
        verify(reportScopeResolver).resolve(null);
    }

    @Test
    @DisplayName("getThresholds: applies admin scope before querying repository")
    void getThresholds_courseScope_appliesScopeBeforeRepository() {
        // GIVEN
        when(alertThresholdRepository.findByDeletedAtIsNull()).thenReturn(List.of());

        // WHEN
        alertThresholdService.getThresholds(null);

        // THEN
        final InOrder inOrder = inOrder(reportScopeResolver, alertThresholdRepository);
        inOrder.verify(reportScopeResolver).resolve(null);
        inOrder.verify(alertThresholdRepository).findByDeletedAtIsNull();
    }

    @Test
    @DisplayName("getThresholds: courseId null delegates to findByDeletedAtIsNull")
    void getThresholds_withoutCourseId_callsFindByDeletedAtIsNull() {
        // GIVEN
        when(alertThresholdRepository.findByDeletedAtIsNull()).thenReturn(List.of());

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds(null);

        // THEN
        assertNotNull(response);
        verify(alertThresholdRepository).findByDeletedAtIsNull();
        verify(reportScopeResolver).resolve(null);
    }

    @Test
    @DisplayName("createThreshold: explicit disabled flag persists a disabled threshold")
    void createThreshold_disabledFlag_persistsDisabledThreshold() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .maxValue(BigDecimal.valueOf(30))
                .enabled(false)
                .build();

        final AlertThreshold savedThreshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), false,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID)).thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class))).thenReturn(savedThreshold);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.createThreshold(request);

        // THEN
        assertNotNull(response);
        assertFalse(response.isEnabled());
        final ArgumentCaptor<AlertThreshold> thresholdCaptor = ArgumentCaptor.forClass(AlertThreshold.class);
        verify(alertThresholdRepository).saveAndFlush(thresholdCaptor.capture());
        assertFalse(thresholdCaptor.getValue().isEnabled());
    }

    @Test
    @DisplayName("updateThreshold: already disabled threshold does not resolve active alerts")
    void updateThreshold_alreadyDisabled_doesNotResolveAlerts() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), false,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .enabled(false)
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNotNull(response);
        assertFalse(existing.isEnabled());
        verify(alertRepository, never()).findByThresholdIdAndStatus(id, AlertStatus.ACTIVE);
    }

    @Test
    @DisplayName("updateThreshold: disabling an alert with existing details appends the resolution reason")
    void updateThreshold_disablingWithExistingDetails_appendsReason() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert activeAlert = new Alert();
        activeAlert.setId(UUID.randomUUID());
        activeAlert.setStatus(AlertStatus.ACTIVE);
        activeAlert.setDetails("Previous breach note");

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .enabled(false)
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);
        when(alertRepository.findByThresholdIdAndStatus(id, AlertStatus.ACTIVE))
                .thenReturn(List.of(activeAlert));

        // WHEN
        alertThresholdService.updateThreshold(id, request);

        // THEN
        assertEquals(AlertStatus.RESOLVED, activeAlert.getStatus());
        assertEquals("Previous breach note | Resolved because threshold was disabled",
                activeAlert.getDetails());
        verify(alertRepository).save(activeAlert);
    }

    @Test
    @DisplayName("deleteThreshold: threshold not found throws ResourceNotFoundException")
    void deleteThreshold_notFound_throwsResourceNotFoundException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertThresholdService.deleteThreshold(id);

        // THEN
        final ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, action);
        assertEquals("Alert threshold not found with ID: " + id, exception.getReason());
    }

    @Test
    @DisplayName("getThresholds: blank courseId delegates to findByDeletedAtIsNull")
    void getThresholds_blankCourseId_callsFindByDeletedAtIsNull() {
        // GIVEN
        when(alertThresholdRepository.findByDeletedAtIsNull()).thenReturn(List.of());

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds("   ");

        // THEN
        assertNotNull(response);
        assertTrue(response.isEmpty());
        verify(alertThresholdRepository).findByDeletedAtIsNull();
        verify(alertThresholdRepository, never()).findByCourseIdAndDeletedAtIsNull(any(String.class));
    }

    @Test
    @DisplayName("getThresholds: non-empty result maps every entity to a DTO")
    void getThresholds_nonEmptyResult_mapsEveryEntity() {
        // GIVEN
        final AlertThreshold first = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        final AlertThreshold second = buildThreshold(
                UUID.randomUUID(), AlertIndicator.CSAT_SATISFACTION, COURSE_ID,
                BigDecimal.valueOf(1), BigDecimal.valueOf(5), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByCourseIdAndDeletedAtIsNull(COURSE_ID))
                .thenReturn(List.of(first, second));

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds(COURSE_ID);

        // THEN
        assertNotNull(response);
        assertEquals(2, response.size());
        assertEquals(first.getId(), response.get(0).getId());
        assertEquals(second.getId(), response.get(1).getId());
    }

    @Test
    @DisplayName("getThresholds: repository returns null maps to empty list")
    void getThresholds_repositoryReturnsNull_returnsEmptyList() {
        // GIVEN
        when(alertThresholdRepository.findByDeletedAtIsNull()).thenReturn(null);

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds(null);

        // THEN
        assertNotNull(response);
        assertTrue(response.isEmpty());
    }

    @Test
    @DisplayName("updateThreshold: null enabled leaves the existing enabled state unchanged")
    void updateThreshold_nullEnabled_leavesEnabledUnchanged() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .enabled(null)
                .build();

        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNotNull(response);
        assertTrue(existing.isEnabled());
        verify(alertRepository, never()).findByThresholdIdAndStatus(id, AlertStatus.ACTIVE);
    }

    @Test
    @DisplayName("createThreshold: explicit null enabled defaults to enabled")
    void createThreshold_nullEnabled_defaultsToEnabled() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .maxValue(BigDecimal.valueOf(30))
                .enabled(null)
                .build();

        final AlertThreshold savedThreshold = buildThreshold(
                UUID.randomUUID(), AlertIndicator.FAILURE_RATE, COURSE_ID,
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, COURSE_ID)).thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class))).thenReturn(savedThreshold);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.createThreshold(request);

        // THEN
        assertNotNull(response);
        assertTrue(response.isEnabled());
        final ArgumentCaptor<AlertThreshold> thresholdCaptor = ArgumentCaptor.forClass(AlertThreshold.class);
        verify(alertThresholdRepository).saveAndFlush(thresholdCaptor.capture());
        assertTrue(thresholdCaptor.getValue().isEnabled());
    }

    @Test
    @DisplayName("getThresholdById: threshold not found throws ResourceNotFoundException")
    void getThresholdById_notFound_throwsResourceNotFoundException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertThresholdService.getThresholdById(id);

        // THEN
        final ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, action);
        assertEquals("Alert threshold not found with ID: " + id, exception.getReason());
    }

    @Test
    @DisplayName("createThreshold: a null request is rejected before touching the repository")
    void createThreshold_nullRequest_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = null;

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, action);
        assertEquals("Threshold request payload must not be null", exception.getMessage());
        verifyNoInteractions(alertThresholdRepository);
    }

    @Test
    @DisplayName("updateThreshold: a request with both boundaries null is rejected")
    void updateThreshold_bothBoundariesNull_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .minValue(null)
                .maxValue(null)
                .build();

        // WHEN
        final Executable action = () -> alertThresholdService.updateThreshold(UUID.randomUUID(), request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
    }

    @Test
    @DisplayName("getThresholds: the reserved ALL marker as courseId is rejected")
    void getThresholds_scopeMarkerAll_throwsIllegalArgumentException() {
        // GIVEN

        // WHEN
        final Executable action = () -> alertThresholdService.getThresholds("ALL");

        // THEN
        final IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, action);
        assertEquals("Course ID cannot be the reserved scope marker 'ALL'", exception.getMessage());
        verify(alertThresholdRepository, never()).findByCourseIdAndDeletedAtIsNull(any(String.class));
    }

    @Test
    @DisplayName("createThreshold: course not found throws ResourceNotFoundException")
    void createThreshold_courseNotFound_throwsResourceNotFoundException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .build();
        when(courseOrganizationRepository.findById(COURSE_ID)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        final ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, action);
        assertEquals("Alert threshold course not found", exception.getMessage());
        verify(alertThresholdRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("createThreshold: course belonging to another organization throws ResourceNotFoundException")
    void createThreshold_courseBelongingToAnotherOrganization_throwsResourceNotFoundException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(10))
                .build();
        CourseOrganization otherOrgCourse = new CourseOrganization();
        otherOrgCourse.setCourseId(COURSE_ID);
        otherOrgCourse.setOrganizationId(TestOrganizations.OTHER_ORGANIZATION_ID);
        when(courseOrganizationRepository.findById(COURSE_ID)).thenReturn(Optional.of(otherOrgCourse));

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        final ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, action);
        assertEquals("Alert threshold course not found", exception.getMessage());
        verify(alertThresholdRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("createThreshold: duplicate indicator and null courseId throws BusinessConflictException")
    void createThreshold_duplicateIndicatorNullCourse_throwsConflictException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(null)
                .minValue(BigDecimal.valueOf(10))
                .build();
        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, null))
                .thenReturn(Optional.of(new AlertThreshold()));

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(BusinessConflictException.class, action);
    }

    @Test
    @DisplayName("createThreshold: data integrity violation with null courseId throws BusinessConflictException")
    void createThreshold_dataIntegrityViolationNullCourse_throwsConflictException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(null)
                .minValue(BigDecimal.valueOf(10))
                .build();
        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(
                AlertIndicator.FAILURE_RATE, null))
                .thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class)))
                .thenThrow(new DataIntegrityViolationException("ux_alert_threshold_indicator_course"));

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(BusinessConflictException.class, action);
    }

    private static AlertThreshold buildThreshold(final UUID id, final AlertIndicator indicator,
                                                 final String courseId, final BigDecimal minValue,
                                                 final BigDecimal maxValue, final boolean enabled,
                                                 final OffsetDateTime createdAt,
                                                 final OffsetDateTime updatedAt) {
        AlertThreshold threshold = new AlertThreshold();
        threshold.setId(id);
        threshold.setIndicator(indicator);
        threshold.setOrganizationId(ORGANIZATION);
        threshold.setCourseId(courseId);
        threshold.setMinValue(minValue);
        threshold.setMaxValue(maxValue);
        threshold.setEnabled(enabled);
        threshold.setCreatedAt(createdAt);
        threshold.setUpdatedAt(updatedAt);
        return threshold;
    }

    @Test
    @DisplayName("getThresholdById: threshold belonging to another organization throws ResourceNotFoundException")
    void getThresholdById_otherOrganization_throwsResourceNotFound() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID, BigDecimal.TEN, BigDecimal.valueOf(30),
                true, OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        threshold.setOrganizationId(UUID.fromString("99999999-9999-4999-8999-999999999999"));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(threshold));

        // WHEN / THEN
        assertThrows(ResourceNotFoundException.class, () -> alertThresholdService.getThresholdById(id));
    }

    @Test
    @DisplayName("updateThreshold: threshold belonging to another organization throws ResourceNotFoundException")
    void updateThreshold_otherOrganization_throwsResourceNotFound() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID, BigDecimal.TEN, BigDecimal.valueOf(30),
                true, OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        threshold.setOrganizationId(UUID.fromString("99999999-9999-4999-8999-999999999999"));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(threshold));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE_ID)
                .minValue(BigDecimal.valueOf(15))
                .maxValue(BigDecimal.valueOf(35))
                .build();

        // WHEN / THEN
        assertThrows(ResourceNotFoundException.class, () -> alertThresholdService.updateThreshold(id, request));
    }

    @Test
    @DisplayName("deleteThreshold: threshold belonging to another organization throws ResourceNotFoundException")
    void deleteThreshold_otherOrganization_throwsResourceNotFound() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold threshold = buildThreshold(
                id, AlertIndicator.FAILURE_RATE, COURSE_ID, BigDecimal.TEN, BigDecimal.valueOf(30),
                true, OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        threshold.setOrganizationId(UUID.fromString("99999999-9999-4999-8999-999999999999"));
        when(alertThresholdRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(threshold));

        // WHEN / THEN
        assertThrows(ResourceNotFoundException.class, () -> alertThresholdService.deleteThreshold(id));
    }
}
