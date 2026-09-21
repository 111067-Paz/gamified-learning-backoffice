package ar.edu.utn.frc.tup.p4.reporting.services;

/**
 * Idempotency registry for the reporting ingestion consumers (US-08 T1/T3).
 */
public interface ProcessedEventRegistry {

    /**
     * Decides whether an event must be processed (discards duplicates), and
     * records it as processed when it is not.
     *
     * @param eventId the unique event identifier
     * @param eventType eventType carried by the envelope, stored for audit
     * @param sourceTopic Kafka topic the event was read from, stored for audit
     * @param consumer logical name of the consumer accepting the event
     *     (e.g. "challenges-results-consumer")
     * @return true to process the event, false if it is a duplicate
     */
    boolean shouldProcess(String eventId, String eventType, String sourceTopic, String consumer);
}
