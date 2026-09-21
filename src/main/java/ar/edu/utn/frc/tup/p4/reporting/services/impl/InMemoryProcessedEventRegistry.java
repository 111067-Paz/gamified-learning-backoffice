package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory idempotency registry for the ingestion consumers (US-08 T3).
 *
 * <p>The durable store used in production is {@code reporting.processed_event}
 * (US-08 T1, not started yet). This registry validates dedup by
 * {@code eventId} locally until that table exists; swap it for a
 * JPA-backed implementation once T1 lands.</p>
 */
@Component
public final class InMemoryProcessedEventRegistry implements ProcessedEventRegistry {

    /** Keys already accepted, as {@code consumer:eventId}. */
    private final Set<String> processedKeys;

    /**
     * Creates a new empty registry.
     */
    public InMemoryProcessedEventRegistry() {
        processedKeys = ConcurrentHashMap.newKeySet();
    }

    @Override
    public boolean shouldProcess(String eventId, String consumer) {
        if (eventId == null || eventId.isBlank() || consumer == null || consumer.isBlank()) {
            return false;
        }
        return processedKeys.add(consumer + ":" + eventId);
    }
}
