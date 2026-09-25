package ar.edu.utn.frc.tup.p4.administration.dtos.identity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
    private String resource;

    /** Identificador del actor que origino la operacion. */
    private String actorId;

    /** Tipo de evento a filtrar. */
    private String eventType;

    /** Limite inferior del rango temporal. */
    private LocalDateTime from;

    /** Limite superior del rango temporal. */
    private LocalDateTime to;

    /** Cantidad de registros pedidos en la pagina. */
    private Integer limit;

    /** Desplazamiento inicial de la pagina. */
    private Integer offset;
}
