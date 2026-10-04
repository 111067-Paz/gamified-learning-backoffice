package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionOutcome;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionRecorder;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Ingests sources without an agreed payload schema (S7 7.5 and 08-T1: T05,
 * T07, T08 and T10).
 * Only the envelope is validated; the payload is stored as received.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RawEnvelopeIngestor {

    /** Envelope shape, payload kept as raw JSON. */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };

    /** JSON mapper used to parse the envelope. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events. */
    private final ProcessedEventRegistry processedEventRegistry;

    /** Dead Letter Topic publisher for malformed events. */
    private final DeadLetterPublisher deadLetterPublisher;

    /** Accepted events and per-team counters of the ingestion monitor. */
    private final IngestionRecorder ingestionRecorder;

    /**
     * Validates the envelope, discards duplicates and records the outcome.
     *
     * @param record the Kafka record (value = envelope)
     * @param sourceTeam team that publishes the topic, e.g. T08
     * @param consumerName logical consumer name for the idempotency registry
     */
    public void ingest(ConsumerRecord<String, String> record, String sourceTeam, String consumerName) {
        ingest(record, sourceTeam, consumerName, Set.of());
    }

    // A topic shared by several event types (llm.events) keeps only what the
    // Backoffice reads. The rest is dropped before its eventId is reserved and
    // is never stored: ATTEMPT_CLOSED, for one, carries a student transcript.
    /**
     * Same as {@link #ingest(ConsumerRecord, String, String)}, keeping only
     * the given event types.
     *
     * @param record the Kafka record (value = envelope)
     * @param sourceTeam team that publishes the topic, e.g. T07
     * @param consumerName logical consumer name for the idempotency registry
     * @param acceptedEventTypes event types to store; empty keeps every type
     */
    public void ingest(ConsumerRecord<String, String> record, String sourceTeam, String consumerName,
            Set<String> acceptedEventTypes) {
        EventEnvelope<JsonNode> envelope;
        try {
            envelope = objectMapper.readValue(record.value(), ENVELOPE_TYPE);
        } catch (JsonProcessingException e) {
            log.error("Malformed envelope on {} partition={} offset={}: {}",
                    record.topic(), record.partition(), record.offset(), e.getOriginalMessage());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope malformado: " + e.getOriginalMessage());
            ingestionRecorder.record(sourceTeam, record.topic(), null, IngestionOutcome.DEAD_LETTERED);
            return;
        }

        String eventId = envelope.eventId() == null ? null : envelope.eventId().toString();
        String eventType = envelope.eventType();
        if (eventId == null || eventType == null) {
            log.error("Envelope without eventId/eventType on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope sin eventId/eventType");
            ingestionRecorder.record(sourceTeam, record.topic(), envelope, IngestionOutcome.DEAD_LETTERED);
            return;
        }

        if (!acceptedEventTypes.isEmpty() && !acceptedEventTypes.contains(eventType)) {
            log.debug("Ignored {} eventType={} eventId={}: not read by the Backoffice",
                    record.topic(), eventType, eventId);
            return;
        }

        if (!processedEventRegistry.shouldProcess(eventId, eventType, record.topic(), consumerName)) {
            log.debug("Discarded duplicate {} eventId={}", record.topic(), eventId);
            ingestionRecorder.record(sourceTeam, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        log.info("Stored raw {} eventType={} eventId={} (schema not agreed yet)",
                record.topic(), eventType, eventId);
        ingestionRecorder.record(sourceTeam, record.topic(), envelope, IngestionOutcome.PROCESSED);
    }
}
