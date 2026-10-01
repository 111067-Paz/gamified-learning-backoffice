package ar.edu.utn.frc.tup.p4.administration.dtos.events;

import lombok.Builder;
import lombok.Getter;

/**
 * Payload of the event that announces the change of a global parameter (US-01 T4).
 * The actor and the correlation travel inside the payload, as agreed with T11.
 * PROVISIONAL: the parameter field names are still to be confirmed with
 * the consumers.
 */
@Getter
@Builder
public class GlobalConfigurationChangedPayloadDto {

    /**
     * Parameter identifier in the registry, e.g. "PAR-01". Serialized as
     * "paramKey", the field name fixed in the PAR-12 contract with T11.
     */
    private final String paramKey;

    /**
     * New value. Free JSON (number, text, array or object) whose shape
     * depends on each parameter.
     */
    private final Object value;

    /**
     * New version number of the parameter.
     */
    private final Integer version;

    /**
     * Version before the change, or null when the parameter had no previous version.
     */
    private final Integer previousVersion;

    /**
     * Identifier of the user who made the change.
     */
    private final String actorId;

    /**
     * Role of the user who made the change.
     */
    private final String role;

    /**
     * Identifier that correlates the event with the HTTP request that produced it,
     * or null when the change was not made through a request.
     */
    private final String correlationId;
}
