package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.List;

/**
 * Filters of a PARAMETERS_AUDIT export: the same ones GET /audit takes, so the
 * file holds the rows the audit screen shows. Every field is optional.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Filtros de la exportación de auditoría; los mismos que GET /audit")
public class AuditExportFiltersDto {

    /** Parameter key to match, e.g. PAR-13. */
    @Schema(description = "Clave del parámetro", example = "PAR-13")
    private String resource;

    /** Author of the change, as GET /audit reads it. */
    @JsonProperty("actor_id")
    @Schema(description = "Autor del cambio", example = "5b1f0a52-7c1e-4d0a-9a55-0d6f6c2b7a10")
    private String actorId;

    /** Event types; only PARAMETER_CHANGED and PARAMETER_DEFINITION_CREATED match rows. */
    @JsonProperty("event_type")
    @Schema(description = "Tipos de evento; solo PARAMETER_CHANGED y PARAMETER_DEFINITION_CREATED "
            + "devuelven filas", example = "[\"PARAMETER_CHANGED\"]")
    private List<String> eventType;

    /** First instant, inclusive. */
    @Schema(description = "Desde (ISO-8601, inclusive)", example = "2026-10-15T03:00:00Z")
    private Instant from;

    /** Last instant, inclusive. */
    @Schema(description = "Hasta (ISO-8601, inclusive)", example = "2026-10-23T02:59:00Z")
    private Instant to;
}
