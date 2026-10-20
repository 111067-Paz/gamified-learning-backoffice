package ar.edu.utn.frc.tup.p4.administration.dtos.identity;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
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

    // The fields below give the front a Before / After view without reading
    // the payload (HU20, S3-13). T01 does not send them, so they have no alias.
    /** Kind of entity the entry is about. */
    @JsonProperty("entity_type")
    @Schema(description = "Kind of audited entity",
            allowableValues = {AuditEntityTypes.GLOBAL_PARAMETER, AuditEntityTypes.PARAMETER_DEFINITION,
                    AuditEntityTypes.SYSTEM_SETTING},
            example = AuditEntityTypes.GLOBAL_PARAMETER)
    private String entityType;

    /** Readable key of the entity, never a UUID. */
    @JsonProperty("entity_key")
    @Schema(description = "Readable key of the audited entity, never a UUID", example = "PAR-12")
    private String entityKey;

    /** Current name of the entity (not the historical one), else its key. */
    @JsonProperty("summary_label")
    @Schema(description = "Current name of the audited entity, not the one it had at that version; "
            + "its key when it has none",
            example = "Vidas del alumno")
    private String summaryLabel;

    /** Value before the change, as structured JSON; null when the entity was created. */
    @JsonProperty("old_value")
    @Schema(description = "Value before the change as JSON (number, text, object or list); "
            + "null when the action created the entity", example = "{\"initial_lives\": 3, \"max_lives\": 3}")
    private Object oldValue;

    /** Value after the change, as structured JSON. */
    @JsonProperty("new_value")
    @Schema(description = "Value after the change as JSON (number, text, object or list)",
            example = "{\"initial_lives\": 5, \"max_lives\": 5}")
    private Object newValue;
}
