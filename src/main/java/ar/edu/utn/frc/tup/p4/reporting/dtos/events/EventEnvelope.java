package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Generic envelope wrapping every event this service consumes. Source:
 * {@code CONTRATOS_JSON.md} §0.
 *
 * @param eventId unique event identifier, used for idempotency
 * @param eventType SCREAMING_SNAKE_CASE event name
 * @param eventVersion envelope schema version; {@code null} on the legacy
 *     5-field envelope some producers may still emit
 * @param timestamp ISO-8601 UTC instant the event was produced
 * @param producer logical name of the producing service
 * @param payload event-specific data
 * @param <T> payload type
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope<T>(
        String eventId,
        String eventType,
        Integer eventVersion,
        String timestamp,
        String producer,
        T payload
) {
}
