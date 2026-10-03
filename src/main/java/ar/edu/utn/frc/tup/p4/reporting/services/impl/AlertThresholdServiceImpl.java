package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertThresholdService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Implementation of {@link AlertThresholdService} managing threshold configuration (HU14).
 */
@Service
@Slf4j
@RequiredArgsConstructor
@SuppressWarnings("checkstyle:DesignForExtension")
public class AlertThresholdServiceImpl implements AlertThresholdService {

    /** Scope marker forbidden in course identifiers. */
    private static final String FORBIDDEN_SCOPE_MARKER = "ALL";

    /** Repository managing alert thresholds. */
    private final AlertThresholdRepository alertThresholdRepository;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public AlertThresholdResponseDto createThreshold(final AlertThresholdRequestDto request) {
        validateRequest(request);
        final String sanitizedCourseId = sanitizeCourseId(request.getCourseId());

        final AlertThreshold threshold = new AlertThreshold();
        threshold.setIndicator(request.getIndicator());
        threshold.setCourseId(sanitizedCourseId);
        threshold.setMinValue(request.getMinValue());
        threshold.setMaxValue(request.getMaxValue());
        threshold.setEnabled(request.getEnabled() != null ? request.getEnabled() : true);

        final AlertThreshold saved = alertThresholdRepository.save(threshold);
        log.info("Created alert threshold: id={}, indicator={}, courseId={}",
                saved.getId(), saved.getIndicator(), saved.getCourseId());
        return mapToResponse(saved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public AlertThresholdResponseDto updateThreshold(final UUID id, final AlertThresholdRequestDto request) {
        if (id == null) {
            throw new IllegalArgumentException("Threshold ID must not be null");
        }
        validateRequest(request);

        final AlertThreshold threshold = alertThresholdRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert threshold not found with ID: " + id));

        final String sanitizedCourseId = sanitizeCourseId(request.getCourseId());
        threshold.setIndicator(request.getIndicator());
        threshold.setCourseId(sanitizedCourseId);
        threshold.setMinValue(request.getMinValue());
        threshold.setMaxValue(request.getMaxValue());
        if (request.getEnabled() != null) {
            threshold.setEnabled(request.getEnabled());
        }

        final AlertThreshold updated = alertThresholdRepository.save(threshold);
        log.info("Updated alert threshold: id={}, indicator={}, courseId={}",
                updated.getId(), updated.getIndicator(), updated.getCourseId());
        return mapToResponse(updated);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void deleteThreshold(final UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Threshold ID must not be null");
        }
        final AlertThreshold threshold = alertThresholdRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert threshold not found with ID: " + id));
        alertThresholdRepository.delete(threshold);
        log.info("Deleted alert threshold: id={}", id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public AlertThresholdResponseDto getThresholdById(final UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Threshold ID must not be null");
        }
        final AlertThreshold threshold = alertThresholdRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert threshold not found with ID: " + id));
        return mapToResponse(threshold);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<AlertThresholdResponseDto> getThresholds(final String courseId) {
        final List<AlertThreshold> entities;
        if (courseId != null && !courseId.isBlank()) {
            final String cleanCourseId = sanitizeCourseId(courseId);
            entities = alertThresholdRepository.findByCourseId(cleanCourseId);
        } else {
            entities = alertThresholdRepository.findAll();
        }

        if (entities == null || entities.isEmpty()) {
            return List.of();
        }

        return entities.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    private void validateRequest(final AlertThresholdRequestDto request) {
        if (request == null) {
            throw new IllegalArgumentException("Threshold request payload must not be null");
        }
        if (request.getIndicator() == null) {
            throw new IllegalArgumentException("Indicator is mandatory");
        }
        final BigDecimal min = request.getMinValue();
        final BigDecimal max = request.getMaxValue();
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new IllegalArgumentException("Minimum value cannot be greater than maximum value");
        }
    }

    private String sanitizeCourseId(final String courseId) {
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
        return trimmed;
    }

    private AlertThresholdResponseDto mapToResponse(final AlertThreshold entity) {
        return AlertThresholdResponseDto.builder()
                .id(entity.getId())
                .indicator(entity.getIndicator())
                .courseId(entity.getCourseId())
                .minValue(entity.getMinValue())
                .maxValue(entity.getMaxValue())
                .enabled(entity.isEnabled())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
