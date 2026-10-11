package ar.edu.utn.frc.tup.p4.administration.dtos.audit;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Generic event envelope conforming to cátedra EventoDTO
 * standard for Kafka publishing.
 *
 * @param <T> type of the payload carried in the event envelope
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class AuditKafkaEventDto<T> {

    /**
     * Unique event identifier (UUID).
     */
    @JsonProperty("event_id")
    private String eventId;

    /**
     * Name/type of the event, e.g. "PARAMETER_CHANGED".
     */
    @JsonProperty("event_type")
    private String eventType;

    /**
     * Version of the event contract.
     */
    @JsonProperty("event_version")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Builder.Default
    private Integer eventVersion = 1;

    /**
     * ISO-8601 UTC timestamp when the event occurred.
     */
    private String timestamp;

    /**
     * Producer microservice identifier, e.g. "tema-12-backoffice".
     */
    private String producer;

    /**
     * Specific event payload.
     */
    private T payload;
}
