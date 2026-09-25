package ar.edu.utn.frc.tup.p4.administration.dtos.identity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Registro de auditoria devuelto por el Tema 01.
 * Refleja el envelope acordado para los eventos que el Backoffice emite
 * hacia audit.events. Ignora propiedades desconocidas para tolerar
 * cambios de forma del lado de T01 sin romper la lectura.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AuditEntryDto {

    /** Identificador unico del evento de auditoria. */
    private String eventId;

    /** Tipo de evento, por ejemplo ParameterChanged. */
    private String eventType;

    /** Marca temporal del evento en ISO 8601. */
    private String occurredAt;

    /** Identificador de correlacion de la operacion. */
    private String correlationId;

    /** Identificador del actor que origino la operacion. */
    private String actorId;

    /** Rol con el que actuo el actor. */
    private String role;

    /** Servicio que origino el evento. */
    private String source;

    /** Detalle especifico del evento (operacion, recurso, resultado). */
    private Map<String, Object> payload;
}
