package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;

import java.util.UUID;

/** Idempotency registry for reporting ingestion consumers. */
@SuppressWarnings("PMD.CommentSize")
public interface ProcessedEventRegistry {

    /**
     * Checks whether an event is new and records it when accepted.
     * @param organizationId organization identifier
     * @param eventId the unique event identifier
     * @param eventType eventType carried by the envelope
     * @param sourceTopic Kafka topic the event was read from
     * @param consumer logical name of the consumer accepting the event
     * @return true to process the event, false if it is a duplicate
     */
    boolean shouldProcess(UUID organizationId, String eventId, String eventType, String sourceTopic, String consumer);

    /**
     * @param eventId event identifier
     * @param eventType event type
     * @param sourceTopic source topic
     * @param consumer logical consumer
     * @return true when this is the first accepted event
     */
    default boolean shouldProcess(String eventId, String eventType, String sourceTopic, String consumer) {
        return shouldProcess(OrganizationContext.TUP_ORGANIZATION_ID, eventId, eventType, sourceTopic, consumer);
    }
}
