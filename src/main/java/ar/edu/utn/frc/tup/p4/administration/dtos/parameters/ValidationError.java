package ar.edu.utn.frc.tup.p4.administration.dtos.parameters;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Item describing a specific validation error on a parameter value (SL-02).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Validation error item")
public class ValidationError {

    /**
     * Name of the field or property that failed validation.
     */
    @Schema(description = "Field name that violated the rule", example = "value")
    private String field;

    /**
     * Stable error code (e.g. OUT_OF_RANGE, WRONG_TYPE, NOT_WHOLE_NUMBER).
     */
    @Schema(description = "Stable error code", example = "OUT_OF_RANGE")
    private String code;

    /**
     * Human-readable error message.
     */
    @Schema(description = "Human-readable explanation", example = "Value must be between 1 and 10")
    private String message;
}
