package ar.edu.utn.frc.tup.p4.administration.dtos.events;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

/**
 * Payload of the event that announces the change of a global parameter (US-01 T4).
 * Conforms to contratos-kafka v8 §4.10 while preserving T12 version causality.
 */
@Getter
@Builder
public final class GlobalConfigurationChangedPayloadDto {

    /**
     * Parameter identifier in the registry, e.g. "PAR-01". Serialized as
     * "param_key", conforming to the contratos-kafka v8 standard.
     */
    @JsonProperty("param_key")
    private final String paramKey;

    /**
     * New value. Free JSON (number, text, array or object) whose shape
     * depends on each parameter. Serialized as "new_value" (§4.10).
     */
    @JsonProperty("new_value")
    private final Object newValue;

    /**
     * Old value before the change, or null if unknown or first version (§4.10).
     */
    @JsonProperty("old_value")
    private final Object oldValue;

    /**
     * Identifier of the user who made the change. Serialized as "changed_by" (§4.10).
     */
    @JsonProperty("changed_by")
    private final String changedBy;

    /**
     * Instant when the change took place. Serialized as "changed_at" (§4.10).
     */
    @JsonProperty("changed_at")
    private final String changedAt;

    /**
     * Legacy/internal value alias.
     */
    @JsonProperty("value")
    private final Object value;

    /**
     * New version number of the parameter (T12 version causality).
     */
    private final Integer version;

    /**
     * Version before the change, or null when the parameter had no previous version.
     */
    @JsonProperty("previous_version")
    private final Integer previousVersion;

    /**
     * Identifier of the user who made the change (T12 internal field).
     */
    @JsonProperty("actor_id")
    private final String actorId;

    /**
     * Role of the user who made the change.
     */
    private final String role;

    /**
     * Identifier that correlates the event with the HTTP request that produced it,
     * or null when the change was not made through a request.
     */
    @JsonProperty("correlation_id")
    private final String correlationId;
}
