package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Validates and sanitizes alert threshold payloads (HU14).
 */
@Component
@NoArgsConstructor
public class AlertThresholdValidator {

    /** Scope marker forbidden in course identifiers. */
    private static final String FORBIDDEN_SCOPE_MARKER = "ALL";

    /** Maximum character length for course identifiers. */
    private static final int COURSE_ID_MAX_LENGTH = 64;

    /** Minimum duration in minutes and interval step for alert thresholds. */
    private static final int MIN_DURATION_MINUTES = 15;

    /**
     * Validates input request for threshold creation.
     * @param request payload to validate
     */
    public void validateRequest(final AlertThresholdRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("Threshold request payload must not be null");
        }
        if (request.getIndicator() == null) {
            throw new IllegalArgumentException("Indicator is mandatory");
        }
        if (request.getMinValue() == null && request.getMaxValue() == null) {
            throw new IllegalArgumentException(
                    "At least one boundary (min_value or max_value) must be provided");
        }
        validateBoundaries(request.getMinValue(), request.getMaxValue());
        validateDuration(request.getDurationMinutes());
    }

    /**
     * Validates duration minutes if provided: must be >= 15 and multiple of 15.
     * @param durationMinutes duration in minutes
     */
    public void validateDuration(final Integer durationMinutes) {
        if (durationMinutes != null) {
            if (durationMinutes < MIN_DURATION_MINUTES
                    || durationMinutes % MIN_DURATION_MINUTES != 0) {
                throw new IllegalArgumentException(
                        "Duration minutes must be at least " + MIN_DURATION_MINUTES
                                + " and a multiple of " + MIN_DURATION_MINUTES);
            }
        }
    }

    /**
     * Validates min and max boundary values.
     * @param min minimum boundary
     * @param max maximum boundary
     */
    private void validateBoundaries(final BigDecimal min, final BigDecimal max) {
        if (min != null && min.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Minimum value cannot be negative");
        }
        if (max != null && max.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Maximum value cannot be negative");
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new IllegalArgumentException("Minimum value cannot be greater than maximum value");
        }
    }

    /**
     * Validates an update request against the existing threshold.
     * @param existing current threshold entity
     * @param request update payload
     * @param sanitizedCourseId sanitized course identifier
     */
    public void validateUpdate(final AlertThreshold existing,
                               final AlertThresholdRequestDto request,
                               final String sanitizedCourseId) {
        if (request.getIndicator() != null && request.getIndicator() != existing.getIndicator()) {
            throw new IllegalArgumentException(
                    "Cannot modify indicator of an existing threshold; create a new threshold instead");
        }
        if (request.getCourseId() != null && !Objects.equals(sanitizedCourseId, existing.getCourseId())) {
            throw new IllegalArgumentException(
                    "Cannot modify course_id of an existing threshold; create a new threshold instead");
        }
    }

    /**
     * Sanitizes course identifier string.
     * @param courseId raw course identifier
     * @return sanitized course ID or null if blank
     */
    public String sanitizeCourseId(final String courseId) {
        if (courseId == null) {
            return null;
        }
        final String trimmed = courseId.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (FORBIDDEN_SCOPE_MARKER.equalsIgnoreCase(trimmed)) {
            throw new IllegalArgumentException("Course ID cannot be the reserved scope marker 'ALL'");
        }
        if (trimmed.length() > COURSE_ID_MAX_LENGTH) {
            throw new IllegalArgumentException("Course ID must not exceed 64 characters");
        }
        return trimmed;
    }
}
