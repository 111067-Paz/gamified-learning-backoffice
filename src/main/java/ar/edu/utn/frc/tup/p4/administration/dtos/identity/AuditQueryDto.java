package ar.edu.utn.frc.tup.p4.administration.dtos.identity;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * Filtros de consulta del historial de auditoria de T01.
 * Todos los campos son opcionales; el cliente aplica los limites de
 * paginacion acordados en el contrato.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditQueryDto {

    /** Recurso auditado, por ejemplo PAR-01. */
    @Schema(description = "Recurso auditado", example = "PAR-13")
    private String resource;

    /** Identificador del actor que origino la operacion. */
    @Schema(description = "Identificador del actor que origino la operacion")
    private String actorId;

    /** Tipo de evento a filtrar. */
    @Schema(description = "Tipo de evento a filtrar", example = "PARAMETER_CHANGED")
    private String eventType;

    /** Limite inferior del rango temporal. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    @Schema(description = "Inicio del rango temporal (ISO-8601)", example = "2026-09-26T00:00:00")
    private LocalDateTime from;

    /** Limite superior del rango temporal. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    @Schema(description = "Fin del rango temporal (ISO-8601)", example = "2026-09-27T23:59:59")
    private LocalDateTime to;

    /** Cantidad de registros pedidos en la pagina. */
    @Schema(description = "Tamano de pagina: 1 a 100, 50 por defecto", example = "50")
    private Integer limit;

    /** Desplazamiento inicial de la pagina. */
    @Schema(description = "Desplazamiento inicial, 0 por defecto", example = "0")
    private Integer offset;
}
