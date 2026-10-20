package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.entities.ProcessedEvent;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ProcessedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

// Replaces the temporary InMemoryProcessedEventRegistry now that
// reporting.processed_event exists (US-08 T1).
//
// Dedup by eventId only, on purpose. The version-ordering rule of US-02 belongs
// to the global parameters (payload.version per paramKey); here the envelope
// eventVersion is always 1 and the events are independent facts, so ordering
// them would drop real attempts. Keeping the latest T07 score per attemptId is
// a projection concern (docs/Contracts/CONTRATOS_LECTURA_US08.md §3).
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
    public boolean shouldProcess(UUID organizationId, String eventId, String eventType,
                                 String sourceTopic, String consumer) {
        if (eventId == null || eventId.isBlank() || consumer == null || consumer.isBlank()) {
            return false;
        }
        UUID resolvedOrganizationId = organizationId == null ? OrganizationContext.TUP_ORGANIZATION_ID : organizationId;
        if (processedEventRepository.existsByOrganizationIdAndConsumerAndEventId(
                resolvedOrganizationId, consumer, eventId)) {
            return false;
        }

        ProcessedEvent processedEvent = new ProcessedEvent();
        processedEvent.setOrganizationId(resolvedOrganizationId);
        processedEvent.setConsumer(consumer);
        processedEvent.setEventId(eventId);
        processedEvent.setEventType(eventType);
        processedEvent.setSourceTopic(sourceTopic);
        // Joins the consumer transaction, so a unique-constraint race surfaces
        // at commit, not here: the consumer fails, Kafka redelivers, and the
        // existsBy check above then discards the event as a duplicate.
        processedEventRepository.save(processedEvent);
        return true;
    }
}
