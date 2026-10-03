package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Request payload to create or update an alert threshold (HU14).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertThresholdRequestDto {

    /** Indicator monitored by this threshold. */
    @NotNull(message = "Indicator is mandatory")
    private AlertIndicator indicator;

    /** Course identifier, or null if threshold is global. */
    private String courseId;

    /** Minimum acceptable boundary value. */
    private BigDecimal minValue;

    /** Maximum acceptable boundary value. */
    private BigDecimal maxValue;

    /** Whether the threshold is enabled. Defaults to true if null. */
    @Builder.Default
    private Boolean enabled = true;
}
