package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;

import java.util.UUID;

/**
 * Idempotency registry for the reporting ingestion consumers (US-08 T1/T3).
 */
public interface ProcessedEventRegistry {

    // Discards duplicates and records the event as processed when it is new.
    // eventType and sourceTopic are only stored for audit; consumer is the
    // logical consumer name, e.g. "challenges-results-consumer".
    /**
     * Decides whether an event must be processed, recording it when it is new.
     * @param eventId the unique event identifier
     * @param eventType eventType carried by the envelope
     * @param sourceTopic Kafka topic the event was read from
     * @param consumer logical name of the consumer accepting the event
     * @return true to process the event, false if it is a duplicate
     */
    boolean shouldProcess(UUID organizationId, String eventId, String eventType, String sourceTopic, String consumer);

    /**
     * Legacy TUP-only registration retained for callers that have no organization metadata.
     *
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
