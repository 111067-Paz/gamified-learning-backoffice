package ar.edu.utn.frc.tup.p4.administration.dtos.parameters;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Historical version entry of a global parameter (US-01 / S1).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Registro historico de una version de un parametro global")
public class ParameterHistoryResponseDto {

    /**
     * Version number of this historical entry.
     */
    @Schema(description = "Numero de version", example = "2")
    private Integer version;

    /**
     * Value in this version.
     */
    @Schema(description = "Valor en esta version", example = "4")
    private Object value;

    /**
     * Value in the immediate previous version, or null if it is version 1.
     */
    @Schema(description = "Valor en la version inmediatamente anterior", example = "3")
    private Object previousValue;

    /**
     * Reason provided by the administrator for this change.
     */
    @Schema(description = "Motivo del cambio de configuracion", example = "Adjusted after teacher feedback")
    private String reason;

    /**
     * Identifier of the user who performed the change.
     */
    @Schema(description = "Identificador del usuario que realizo la modificacion", example = "admin-001")
    private String changedBy;

    /**
     * Timestamp when the change was applied.
     */
    @Schema(description = "Fecha y hora en que se aplico el cambio")
    private LocalDateTime changedAt;
}
