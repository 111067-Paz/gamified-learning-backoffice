package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;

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
 * Unit tests for {@link AlertThresholdServiceImpl}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for AlertThresholdServiceImpl")
class AlertThresholdServiceImplTest {

    @Mock
    private AlertThresholdRepository alertThresholdRepository;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private ReportScopeResolver reportScopeResolver;

    private ModelMapper modelMapper;

    private AlertThresholdServiceImpl alertThresholdService;

    @BeforeEach
    void setUp() {
        modelMapper = new ModelMapper();
        alertThresholdService = new AlertThresholdServiceImpl(
                alertThresholdRepository,
                alertRepository,
                Optional.of(reportScopeResolver),
                modelMapper,
                new AlertThresholdValidator()
        );
    }

    @Test
    @DisplayName("createThreshold: valid payload creates threshold and returns DTO")
    void createThreshold_validPayload_createsAndReturnsDto() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-101")
                .minValue(BigDecimal.valueOf(10))
                .maxValue(BigDecimal.valueOf(30))
                .enabled(true)
                .build();

        final UUID id = UUID.randomUUID();
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final AlertThreshold savedThreshold = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true, now, now);

        when(alertThresholdRepository.findByIndicatorAndCourseId(AlertIndicator.FAILURE_RATE, "CS-101"))
                .thenReturn(Optional.empty());
        when(alertThresholdRepository.save(any(AlertThreshold.class))).thenReturn(savedThreshold);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.createThreshold(request);

        // THEN
        assertNotNull(response);
        assertEquals(id, response.getId());
        assertEquals(AlertIndicator.FAILURE_RATE, response.getIndicator());
        assertEquals("CS-101", response.getCourseId());
        assertEquals(BigDecimal.valueOf(10), response.getMinValue());
        assertEquals(BigDecimal.valueOf(30), response.getMaxValue());
        assertTrue(response.isEnabled());
        verify(reportScopeResolver).resolve("CS-101");
        verify(alertThresholdRepository).save(any(AlertThreshold.class));
    }

    @Test
    @DisplayName("createThreshold: duplicate indicator and courseId throws IllegalArgumentException")
    void createThreshold_duplicateIndicatorCourse_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-101")
                .minValue(BigDecimal.valueOf(10))
                .build();
        when(alertThresholdRepository.findByIndicatorAndCourseId(AlertIndicator.FAILURE_RATE, "CS-101"))
                .thenReturn(Optional.of(new AlertThreshold()));

        // WHEN
        final Executable action = () -> alertThresholdService.createThreshold(request);

        // THEN
        assertThrows(IllegalArgumentException.class, action);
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
    @DisplayName("updateThreshold: valid update modifies boundaries and returns DTO")
    void updateThreshold_validPayload_updatesAndReturnsDto() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-101")
                .minValue(BigDecimal.valueOf(15))
                .maxValue(BigDecimal.valueOf(35))
                .enabled(true)
                .build();

        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNotNull(response);
        assertEquals(BigDecimal.valueOf(15), existing.getMinValue());
        assertEquals(BigDecimal.valueOf(35), existing.getMaxValue());
        verify(reportScopeResolver).resolve("CS-101");
        verify(alertThresholdRepository).save(existing);
    }

    @Test
    @DisplayName("updateThreshold: changing indicator throws IllegalArgumentException")
    void updateThreshold_changeIndicator_throwsException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .courseId("CS-101")
                .minValue(BigDecimal.valueOf(15))
                .build();

        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));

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
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-202")
                .minValue(BigDecimal.valueOf(15))
                .build();

        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));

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
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert activeAlert = new Alert();
        activeAlert.setId(UUID.randomUUID());
        activeAlert.setStatus(AlertStatus.ACTIVE);

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-101")
                .minValue(BigDecimal.valueOf(15))
                .enabled(false)
                .build();

        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));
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
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.empty());

        // WHEN
        final Executable action = () -> alertThresholdService.updateThreshold(id, request);

        // THEN
        assertThrows(ResourceNotFoundException.class, action);
    }

    @Test
    @DisplayName("deleteThreshold: soft-deletes and resolves active alerts")
    void deleteThreshold_existing_softDeletes() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final Alert activeAlert = new Alert();
        activeAlert.setId(UUID.randomUUID());
        activeAlert.setStatus(AlertStatus.ACTIVE);

        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));
        when(alertRepository.findByThresholdIdAndStatus(id, AlertStatus.ACTIVE))
                .thenReturn(List.of(activeAlert));

        // WHEN
        alertThresholdService.deleteThreshold(id);

        // THEN
        assertFalse(existing.isEnabled());
        assertEquals(AlertStatus.RESOLVED, activeAlert.getStatus());
        verify(reportScopeResolver).resolve("CS-101");
        verify(alertThresholdRepository).save(existing);
        verify(alertRepository).save(activeAlert);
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
    void getThresholdById_existing_returnsDto() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101",
                BigDecimal.valueOf(10), BigDecimal.valueOf(30), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.getThresholdById(id);

        // THEN
        assertNotNull(response);
        assertEquals(id, response.getId());
        verify(reportScopeResolver).resolve("CS-101");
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
    @DisplayName("getThresholds: courseId provided delegates to findByCourseId")
    void getThresholds_withCourseId_callsFindByCourseId() {
        // GIVEN
        when(alertThresholdRepository.findByCourseId("CS-101")).thenReturn(List.of());

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds("CS-101");

        // THEN
        assertNotNull(response);
        verify(alertThresholdRepository).findByCourseId("CS-101");
        verify(reportScopeResolver).resolve("CS-101");
    }

    @Test
    @DisplayName("getThresholds: courseId null delegates to findAll")
    void getThresholds_withoutCourseId_callsFindAll() {
        // GIVEN
        when(alertThresholdRepository.findAll()).thenReturn(List.of());

        // WHEN
        final List<AlertThresholdResponseDto> response = alertThresholdService.getThresholds(null);

        // THEN
        assertNotNull(response);
        verify(alertThresholdRepository).findAll();
        verify(reportScopeResolver).resolve(null);
    }
}
