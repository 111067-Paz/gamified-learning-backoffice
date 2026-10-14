package ar.edu.utn.frc.tup.p4.administration.dtos.identity;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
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
 * Since FX-03 GET /audit fills it from the Backoffice's own parameter history.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AuditEntryDto {

    // Written in snake_case, like every body this service answers; the
    // camelCase aliases keep reading T01 until it ships its snake_case wire.
    /** Identificador unico del evento de auditoria. */
    @JsonProperty("event_id")
    @JsonAlias("eventId")
    private String eventId;

    /** Tipo de evento, por ejemplo ParameterChanged. */
    @JsonProperty("event_type")
    @JsonAlias("eventType")
    private String eventType;

    /** Marca temporal del evento en ISO 8601. */
    @JsonProperty("occurred_at")
    @JsonAlias("occurredAt")
    private String occurredAt;

    /** Identificador de correlacion de la operacion. */
    @JsonProperty("correlation_id")
    @JsonAlias("correlationId")
    private String correlationId;

    /** Identificador del actor que origino la operacion. */
    @JsonProperty("actor_id")
    @JsonAlias("actorId")
    private String actorId;

    /** Rol con el que actuo el actor. */
    private String role;

    /** Servicio que origino el evento. */
    private String source;

    /** Detalle especifico del evento (operacion, recurso, resultado). */
    private Map<String, Object> payload;
}
