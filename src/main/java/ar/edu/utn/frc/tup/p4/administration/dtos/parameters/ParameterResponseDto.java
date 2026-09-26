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
     * Parameter identifier in the registry, e.g. "PAR-01".
     */
    @Schema(description = "Identificador del parametro en el registro (PAR-XX)", example = "PAR-13")
    private String key;

    /**
     * Human-readable name of the parameter.
     */
    @Schema(description = "Nombre legible del parametro", example = "Máximo de reintentos")
    private String name;

    /**
     * Technical description of what the parameter controls.
     */
    @Schema(description = "Descripcion tecnica del parametro")
    private String description;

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

    /**
     * Status of the parameter (CONFIRMED or CANDIDATE).
     */
    @Schema(description = "Estado del parametro: CONFIRMED o CANDIDATE", example = "CONFIRMED")
    private String status;

    /**
     * Consumer microservices of this parameter.
     */
    @Schema(description = "Microservicios consumidores del parametro")
    private java.util.List<String> consumers;

    /**
     * Timestamp of the last update.
     */
    @Schema(description = "Fecha y hora de ultima actualizacion")
    private java.time.LocalDateTime updatedAt;
}
