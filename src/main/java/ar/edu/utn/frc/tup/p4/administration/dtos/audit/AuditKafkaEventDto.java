package ar.edu.utn.frc.tup.p4.administration.dtos.audit;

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
public class AuditKafkaEventDto<T> {

    /**
     * Unique event identifier (UUID).
     */
    private String eventId;

    /**
     * Name/type of the event, e.g. "ParameterChanged".
     */
    private String eventType;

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
