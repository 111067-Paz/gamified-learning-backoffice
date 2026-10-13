package ar.edu.utn.frc.tup.p4.administration.dtos.parameters;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of a parameter update: a new value and an optional change reason.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "New parameter value and optional change justification.")
public class UpdateParameterRequestDto {

    /**
     * New value. Free JSON (number, text, array or object); it cannot be null.
     */
    @NotNull(message = "Value is mandatory")
    @Schema(description = "New value. Free JSON shape; cannot be null", example = "3")
    private Object value;

    /**
     * Reason for the change. Optional: the admin decides whether to type one.
     */
    @Schema(description = "Reason for the change. Optional; stored as an empty string when omitted",
            example = "Adjusted after sprint 1 faculty meeting")
    private String reason;
}
