package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link AlertThresholdValidator}.
 */
@Tag("unit")
@DisplayName("Unit tests for AlertThresholdValidator")
class AlertThresholdValidatorTest {

    private AlertThresholdValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AlertThresholdValidator();
    }

    @Test
    @DisplayName("validateRequest: null request throws IllegalArgumentException")
    void validateRequest_nullRequest_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = null;

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateRequest(request)
        );
        assertEquals("Threshold request payload must not be null", ex.getMessage());
    }

    @Test
    @DisplayName("validateRequest: null indicator throws IllegalArgumentException")
    void validateRequest_nullIndicator_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .minValue(BigDecimal.valueOf(10))
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateRequest(request)
        );
        assertEquals("Indicator is mandatory", ex.getMessage());
    }

    @Test
    @DisplayName("validateRequest: both boundaries null throws IllegalArgumentException")
    void validateRequest_bothBoundariesNull_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateRequest(request)
        );
        assertEquals("At least one boundary (minValue or maxValue) must be provided", ex.getMessage());
    }

    @Test
    @DisplayName("validateRequest: negative minValue throws IllegalArgumentException")
    void validateRequest_negativeMinValue_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .minValue(BigDecimal.valueOf(-1))
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateRequest(request)
        );
        assertEquals("Minimum value cannot be negative", ex.getMessage());
    }

    @Test
    @DisplayName("validateRequest: negative maxValue throws IllegalArgumentException")
    void validateRequest_negativeMaxValue_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .maxValue(BigDecimal.valueOf(-5))
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateRequest(request)
        );
        assertEquals("Maximum value cannot be negative", ex.getMessage());
    }

    @Test
    @DisplayName("validateRequest: min greater than max throws IllegalArgumentException")
    void validateRequest_minGreaterThanMax_throwsException() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .minValue(BigDecimal.valueOf(80))
                .maxValue(BigDecimal.valueOf(20))
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateRequest(request)
        );
        assertEquals("Minimum value cannot be greater than maximum value", ex.getMessage());
    }

    @Test
    @DisplayName("validateRequest: valid request passes successfully")
    void validateRequest_validRequest_doesNotThrow() {
        // GIVEN
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.CSAT_SATISFACTION)
                .minValue(BigDecimal.valueOf(10))
                .maxValue(BigDecimal.valueOf(90))
                .build();

        // WHEN
        validator.validateRequest(request);

        // THEN - no exception thrown
        assertNotNull(request);
    }

    @Test
    @DisplayName("validateUpdate: modifying indicator throws IllegalArgumentException")
    void validateUpdate_differentIndicator_throwsException() {
        // GIVEN
        final AlertThreshold existing = new AlertThreshold();
        existing.setIndicator(AlertIndicator.CSAT_SATISFACTION);
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.DROPOUT_RATE)
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateUpdate(existing, request, null)
        );
        assertEquals(
                "Cannot modify indicator of an existing threshold; create a new threshold instead",
                ex.getMessage()
        );
    }

    @Test
    @DisplayName("validateUpdate: modifying courseId throws IllegalArgumentException")
    void validateUpdate_differentCourseId_throwsException() {
        // GIVEN
        final AlertThreshold existing = new AlertThreshold();
        existing.setIndicator(AlertIndicator.CSAT_SATISFACTION);
        existing.setCourseId("COURSE-A");
        final AlertThresholdRequestDto request = AlertThresholdRequestDto.builder()
                .courseId("COURSE-B")
                .build();

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.validateUpdate(existing, request, "COURSE-B")
        );
        assertEquals(
                "Cannot modify courseId of an existing threshold; create a new threshold instead",
                ex.getMessage()
        );
    }

    @Test
    @DisplayName("sanitizeCourseId: null or blank returns null")
    void sanitizeCourseId_nullOrBlank_returnsNull() {
        // GIVEN & WHEN & THEN
        assertNull(validator.sanitizeCourseId(null));
        assertNull(validator.sanitizeCourseId(""));
        assertNull(validator.sanitizeCourseId("   "));
    }

    @Test
    @DisplayName("sanitizeCourseId: ALL scope marker throws IllegalArgumentException")
    void sanitizeCourseId_allMarker_throwsException() {
        // GIVEN & WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.sanitizeCourseId("ALL")
        );
        assertEquals("Course ID cannot be the reserved scope marker 'ALL'", ex.getMessage());

        assertThrows(
                IllegalArgumentException.class,
                () -> validator.sanitizeCourseId("all")
        );
    }

    @Test
    @DisplayName("sanitizeCourseId: length exceeding 64 characters throws IllegalArgumentException")
    void sanitizeCourseId_exceedingMaxLength_throwsException() {
        // GIVEN
        final String longCourseId = "A".repeat(65);

        // WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> validator.sanitizeCourseId(longCourseId)
        );
        assertEquals("Course ID must not exceed 64 characters", ex.getMessage());
    }

    @Test
    @DisplayName("sanitizeCourseId: valid course ID is trimmed and returned")
    void sanitizeCourseId_validCourse_returnsTrimmed() {
        // GIVEN
        final String raw = "  COURSE-101  ";

        // WHEN
        final String sanitized = validator.sanitizeCourseId(raw);

        // THEN
        assertEquals("COURSE-101", sanitized);
    }
}
