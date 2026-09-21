package ar.edu.utn.frc.tup.p4.administration.dtos.events;

import lombok.Builder;
import lombok.Getter;

/**
 * Payload of the event that announces the change of a global parameter (US-01 T4).
 * PROVISIONAL: the field names and the extra fields are still to be confirmed with the
 * consumers and registered with T11 (G1/G4).
 */
@Getter
@Builder
public class GlobalConfigurationChangedPayloadDto {

    /**
     * Parameter identifier in the registry, e.g. "PAR-01".
     */
    private final String key;

    /**
     * New value. Free JSON (number, text, array or object); its shape depends on each parameter.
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
}
