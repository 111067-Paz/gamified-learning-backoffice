package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.ProcessedEvent;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ProcessedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * JPA-backed idempotency registry for the ingestion consumers (US-08 T1/T3).
 *
 * <p>Replaces the temporary {@code InMemoryProcessedEventRegistry} now that
 * {@code reporting.processed_event} exists (US-08 T1): the {@code consumer}
 * + {@code eventId} unique constraint on the table is what makes a
 * redelivery a no-op, across app instances and restarts.</p>
 *
 * <p>Only implements eventId-based dedup, the same scope
 * {@code InMemoryProcessedEventRegistry} had. The version-ordering check
 * ({@code aggregate_key}/{@code event_version}, second rule of US-02's CA)
 * is out of scope here and still has no owner (see
 * {@code docs/Contracts/CONTRATOS_LECTURA_US08.md} §5).</p>
 */
@Component
@RequiredArgsConstructor
public class JpaProcessedEventRegistry implements ProcessedEventRegistry {

    private final ProcessedEventRepository processedEventRepository;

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
