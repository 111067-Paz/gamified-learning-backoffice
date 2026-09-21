package ar.edu.utn.frc.tup.p4.reporting.services;

/**
 * Publishes malformed events consumed from a reporting ingestion topic to
 * that topic's Dead Letter Topic (US-08 T4), instead of dropping them.
 */
public interface DeadLetterPublisher {

    /**
     * Sends the raw record that failed to parse or validate to the Dead
     * Letter Topic derived from {@code sourceTopic}, without blocking the
     * source partition.
     *
     * @param sourceTopic topic the malformed record was consumed from
     * @param key Kafka key of the original record (may be {@code null})
     * @param value raw Kafka value of the original record
     * @param reason short, human-readable description of why the record
     *     was rejected (parse failure, missing field, etc.)
     */
    void publish(String sourceTopic, String key, String value, String reason);
}
