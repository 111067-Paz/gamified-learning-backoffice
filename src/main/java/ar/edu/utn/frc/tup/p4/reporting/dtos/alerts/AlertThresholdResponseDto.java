package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Response payload representing an alert threshold (HU14).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertThresholdResponseDto {

    /** Unique identifier of the threshold. */
    private UUID id;

    /** Indicator monitored by this threshold. */
    private AlertIndicator indicator;

    /** Course identifier, or null if threshold is global. */
    private String courseId;

    /** Minimum acceptable boundary value. */
    private BigDecimal minValue;

    /** Maximum acceptable boundary value. */
    private BigDecimal maxValue;

    /** Whether the threshold is enabled. */
    private boolean enabled;

    /** Timestamp of creation. */
    private OffsetDateTime createdAt;

    /** Timestamp of last update. */
    private OffsetDateTime updatedAt;
}
