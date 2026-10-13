package ar.edu.utn.frc.tup.p4.administration.dtos.events;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

/**
 * Payload of the event that announces the change of a global parameter.
 * It follows section 4.10 of contratos-kafka v8 (SkillHub) field by field.
 */
@Getter
@Builder
public final class GlobalConfigurationChangedPayloadDto {

    /**
     * Parameter identifier in the registry, e.g. "PAR-01". It is also the
     * Kafka partition key.
     */
    @JsonProperty("param_key")
    private final String paramKey;

    /**
     * Value before the change, as a string, or null when there was none
     * (first version).
     */
    @JsonProperty("old_value")
    private final String oldValue;

    /**
     * Value after the change, as a string. Consumers convert it to the type
     * they expect.
     */
    @JsonProperty("new_value")
    private final String newValue;

    /**
     * Identifier of the user who made the change.
     */
    @JsonProperty("changed_by")
    private final String changedBy;

    /**
     * Instant of the change, in ISO-8601 UTC.
     */
    @JsonProperty("changed_at")
    private final String changedAt;
}
