package ar.edu.utn.frc.tup.p4.administration.dtos.parameters;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request body to modify a global parameter: new value and reason for the change.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "New parameter value and change justification.")
public class UpdateParameterRequestDto {

    /**
     * Minimum length of the change reason.
     */
    public static final int REASON_MIN_LENGTH = 10;

    /**
     * New value. Free JSON (number, text, array or object); it cannot be null.
     */
    @NotNull(message = "Value is mandatory")
    @Schema(description = "New value. Free JSON shape; cannot be null", example = "3")
    private Object value;

    /**
     * Reason for the change. Mandatory and not blank, with a minimum length.
     */
    @NotBlank(message = "Reason is mandatory")
    @Size(min = REASON_MIN_LENGTH, message = "Reason must contain at least {min} characters")
    @Schema(description = "Reason for change. Mandatory, minimum " + REASON_MIN_LENGTH + " characters",
            example = "Adjusted after sprint 1 faculty meeting")
    private String reason;
}
