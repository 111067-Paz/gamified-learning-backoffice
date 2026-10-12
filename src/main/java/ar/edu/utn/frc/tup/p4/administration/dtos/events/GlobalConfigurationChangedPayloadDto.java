package ar.edu.utn.frc.tup.p4.administration.dtos.events;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

/**
 * Payload of the event that announces the change of a global parameter (US-01 T4).
 * It carries exactly the fields agreed with its consumers (issue #164): each
 * piece of information travels under one name only.
 */
@Getter
@Builder
public final class GlobalConfigurationChangedPayloadDto {

    /**
     * Parameter identifier in the registry, e.g. "PAR-01". Serialized as "param_key".
     */
    @JsonProperty("param_key")
    private final String paramKey;

    /**
     * New value. Free JSON (number, text, array or object) whose shape
     * depends on each parameter.
     */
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
     * Identifier of the user who made the change.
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
