package ar.edu.utn.frc.tup.p4.administration.dtos.parameters;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Current state of a global parameter.
 * It never exposes who modified the parameter nor its history (RF-CFG-05).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Estado vigente de un parametro. No expone quien lo modifico ni el historial.")
public class ParameterResponseDto {

    /**
     * Parameter identifier, e.g. "PAR-01" (provisional format, to be confirmed with the seed owner).
     */
    @Schema(description = "Identificador del parametro (PAR-XX, provisional)", example = "PAR-13")
    private String key;

    /**
     * Current value. Free JSON (number, text, array or object); its shape depends on each parameter.
     */
    @Schema(description = "Valor vigente. JSON libre cuya forma depende de cada parametro", example = "3")
    private Object value;

    /**
     * Current version number, incremented on every change.
     */
    @Schema(description = "Numero de version vigente; se incrementa en cada cambio", example = "2")
    private Integer version;
}
