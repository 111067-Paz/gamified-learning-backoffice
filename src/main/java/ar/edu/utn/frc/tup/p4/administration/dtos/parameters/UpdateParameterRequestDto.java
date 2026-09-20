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
@Schema(description = "Nuevo valor del parametro y motivo del cambio.")
public class UpdateParameterRequestDto {

    /**
     * Minimum length of the change reason.
     * PROVISIONAL: the final value must be confirmed with the parameter registry owner.
     */
    public static final int REASON_MIN_LENGTH = 10;

    /**
     * New value. Free JSON (number, text, array or object); it cannot be null.
     */
    @NotNull(message = "El valor es obligatorio")
    @Schema(description = "Nuevo valor. JSON libre; no puede ser nulo", example = "3")
    private Object value;

    /**
     * Reason for the change. Mandatory and not blank, with a minimum length.
     */
    @NotBlank(message = "El motivo es obligatorio")
    @Size(min = REASON_MIN_LENGTH, message = "El motivo debe tener al menos {min} caracteres")
    @Schema(description = "Motivo del cambio. Obligatorio; longitud minima pendiente de confirmar",
            example = "Ajuste acordado en la reunion de catedra del sprint 1")
    private String reason;
}
