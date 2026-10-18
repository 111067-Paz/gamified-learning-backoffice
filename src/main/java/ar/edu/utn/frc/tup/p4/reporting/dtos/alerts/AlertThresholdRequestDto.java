package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

    /** Maximum character length for course identifiers. */
    private static final int COURSE_ID_MAX_LENGTH = 64;

    /** Indicator monitored by this threshold. */
    @NotNull(message = "Indicator is mandatory")
    private AlertIndicator indicator;

    /** Course identifier, or null if threshold is global. */
    @Size(max = COURSE_ID_MAX_LENGTH,
            message = "Course ID must not exceed 64 characters")
    @JsonProperty("course_id")
    private String courseId;

    /** Minimum acceptable boundary value. */
    @DecimalMin(value = "0.00",
            message = "Minimum value must be greater than or equal to 0.00")
    @JsonProperty("min_value")
    private BigDecimal minValue;

    /** Maximum acceptable boundary value. */
    @DecimalMin(value = "0.00",
            message = "Maximum value must be greater than or equal to 0.00")
    @JsonProperty("max_value")
    private BigDecimal maxValue;

    /** Whether the threshold is enabled. Defaults to true if null. */
    @Builder.Default
    private Boolean enabled = true;

    /** Evaluation frequency or duration in minutes (>= 15 and multiple of 15) (S3-27). */
    @JsonProperty("duration_minutes")
    private Integer durationMinutes;
}
