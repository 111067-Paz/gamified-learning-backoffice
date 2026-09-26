package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.ProcessedEvent;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ProcessedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// Replaces the temporary InMemoryProcessedEventRegistry now that
// reporting.processed_event exists (US-08 T1).
//
// Only implements eventId-based dedup, the same scope the in-memory registry
// had. The version-ordering check (aggregate_key/event_version, second rule
// of US-02's CA) is out of scope here and still has no owner (see
// docs/Contracts/CONTRATOS_LECTURA_US08.md §5).
/**
 * JPA-backed idempotency registry for the ingestion consumers (US-08 T1/T3).
 *
 * <p>The {@code consumer} + {@code eventId} unique constraint is what makes a
 * redelivery a no-op, across app instances and restarts.</p>
 */
@Component
@RequiredArgsConstructor
public class JpaProcessedEventRegistry implements ProcessedEventRegistry {

    /** Durable store of the processed events. */
    private final ProcessedEventRepository processedEventRepository;

    /**
     * Decides whether an event must be processed, recording it when it is new.
     * @param eventId the unique event identifier
     * @param eventType eventType carried by the envelope
     * @param sourceTopic Kafka topic the event was read from
     * @param consumer logical name of the consumer accepting the event
     * @return true to process the event, false if it is a duplicate
     */
    @Override
    @Transactional
    public boolean shouldProcess(String eventId, String eventType, String sourceTopic, String consumer) {
        if (eventId == null || eventId.isBlank() || consumer == null || consumer.isBlank()) {
            return false;
        }
        if (processedEventRepository.existsByConsumerAndEventId(consumer, eventId)) {
            return false;
        }

        ProcessedEvent processedEvent = new ProcessedEvent();
        processedEvent.setConsumer(consumer);
        processedEvent.setEventId(eventId);
        processedEvent.setEventType(eventType);
        processedEvent.setSourceTopic(sourceTopic);
        try {
            processedEventRepository.save(processedEvent);
            return true;
        } catch (DataIntegrityViolationException raceOnUniqueConstraint) {
            // Another thread/instance inserted the same (consumer, eventId) first.
            return false;
        }
    }
}
