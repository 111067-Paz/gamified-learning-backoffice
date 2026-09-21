package ar.edu.utn.frc.tup.p4.reporting.services;

/**
 * Idempotency registry for the reporting ingestion consumers (US-08 T3).
 */
public interface ProcessedEventRegistry {

    /**
     * Decides whether an event must be processed (discards duplicates).
     *
     * @param eventId the unique event identifier
     * @param consumer logical name of the consumer accepting the event
     *     (e.g. "challenge-events-consumer")
     * @return true to process the event, false if it is a duplicate
     */
    boolean shouldProcess(String eventId, String consumer);
}
