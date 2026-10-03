package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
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

    @InjectMocks
    private AlertThresholdServiceImpl alertThresholdService;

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
                id, AlertIndicator.FAILURE_RATE, "CS-101", BigDecimal.valueOf(10), BigDecimal.valueOf(30), true, now, now);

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
        verify(alertThresholdRepository).save(any(AlertThreshold.class));
    }

    @Test
    @DisplayName("createThreshold: null indicator throws IllegalArgumentException")
    void createThreshold_nullIndicator_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(null)
                .build();

        // WHEN & THEN
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> alertThresholdService.createThreshold(request));
        assertEquals("Indicator is mandatory", exception.getMessage());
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

        // WHEN & THEN
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> alertThresholdService.createThreshold(request));
        assertEquals("Minimum value cannot be greater than maximum value", exception.getMessage());
    }

    @Test
    @DisplayName("createThreshold: reserved scope ALL as courseId throws IllegalArgumentException")
    void createThreshold_reservedScopeAll_throwsIllegalArgumentException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("ALL")
                .build();

        // WHEN & THEN
        final IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> alertThresholdService.createThreshold(request));
        assertEquals("Course ID cannot be the reserved scope marker 'ALL'", exception.getMessage());
    }

    @Test
    @DisplayName("updateThreshold: existing threshold updates and returns DTO")
    void updateThreshold_existingId_updatesAndReturnsDto() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.FAILURE_RATE, "CS-101", BigDecimal.valueOf(10), BigDecimal.valueOf(30),
                true, OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));

        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId("CS-101")
                .minValue(BigDecimal.valueOf(15))
                .maxValue(BigDecimal.valueOf(35))
                .enabled(false)
                .build();

        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));
        when(alertThresholdRepository.save(existing)).thenReturn(existing);

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.updateThreshold(id, request);

        // THEN
        assertNotNull(response);
        assertEquals(BigDecimal.valueOf(15), response.getMinValue());
        assertEquals(BigDecimal.valueOf(35), response.getMaxValue());
        verify(alertThresholdRepository).save(existing);
    }

    @Test
    @DisplayName("updateThreshold: not found threshold throws ResourceNotFoundException")
    void updateThreshold_notFound_throwsResourceNotFoundException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .build();
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(ResourceNotFoundException.class, () -> alertThresholdService.updateThreshold(id, request));
    }

    @Test
    @DisplayName("deleteThreshold: existing threshold deletes successfully")
    void deleteThreshold_existingId_deletesSuccessfully() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold();
        existing.setId(id);
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));

        // WHEN
        alertThresholdService.deleteThreshold(id);

        // THEN
        verify(alertThresholdRepository).delete(existing);
    }

    @Test
    @DisplayName("deleteThreshold: not found threshold throws ResourceNotFoundException")
    void deleteThreshold_notFound_throwsResourceNotFoundException() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(ResourceNotFoundException.class, () -> alertThresholdService.deleteThreshold(id));
    }

    @Test
    @DisplayName("getThresholdById: existing ID returns response DTO")
    void getThresholdById_existingId_returnsDto() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        final AlertThreshold existing = new AlertThreshold(
                id, AlertIndicator.CSAT_SATISFACTION, null, BigDecimal.valueOf(70), null,
                true, OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findById(id)).thenReturn(Optional.of(existing));

        // WHEN
        final AlertThresholdResponseDto response = alertThresholdService.getThresholdById(id);

        // THEN
        assertNotNull(response);
        assertEquals(id, response.getId());
        assertEquals(AlertIndicator.CSAT_SATISFACTION, response.getIndicator());
    }

    @Test
    @DisplayName("getThresholds: filtered by course returns matching thresholds")
    void getThresholds_filteredByCourseId_returnsFilteredList() {
        // GIVEN
        final String courseId = "CS-101";
        final AlertThreshold threshold = new AlertThreshold(
                UUID.randomUUID(), AlertIndicator.HIGH_RISK_STUDENTS_RATE, courseId,
                BigDecimal.ZERO, BigDecimal.valueOf(20), true,
                OffsetDateTime.now(ZoneOffset.UTC), OffsetDateTime.now(ZoneOffset.UTC));
        when(alertThresholdRepository.findByCourseId(courseId)).thenReturn(List.of(threshold));

        // WHEN
        final List<AlertThresholdResponseDto> result = alertThresholdService.getThresholds(courseId);

        // THEN
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals(courseId, result.get(0).getCourseId());
    }

    @Test
    @DisplayName("getThresholds: empty repository returns empty list")
    void getThresholds_emptyList_returnsEmptyList() {
        // GIVEN
        when(alertThresholdRepository.findAll()).thenReturn(List.of());

        // WHEN
        final List<AlertThresholdResponseDto> result = alertThresholdService.getThresholds(null);

        // THEN
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }
}
