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
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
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

    /** Counter of the records dropped without being stored, by team and reason. */
    static final String DROPPED_METRIC = "backoffice.ingestion.dropped";

    /** Description of {@value #DROPPED_METRIC}, shared by every source. */
    static final String DROPPED_DESCRIPTION = "Records dropped without being stored";

    /** Reason tag of an unreadable record of a source filtered by type. */
    static final String REASON_UNREADABLE = "unreadable";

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

    /** Registry of the dropped-records counter. */
    private final MeterRegistry meterRegistry;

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

    // Same as the method above, keeping only the given event types. A topic
    // shared by several types (llm.events) keeps only what the Backoffice
    // reads: the rest is dropped before its eventId is reserved and is never
    // stored (ATTEMPT_CLOSED, for one, carries a student transcript).
    /**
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
            rejectUnreadable(record, sourceTeam, null, acceptedEventTypes,
                    "malformed envelope: " + e.getOriginalMessage());
            return;
        }

        String eventId = envelope.eventId() == null ? null : envelope.eventId().toString();
        String eventType = envelope.eventType();
        if (eventId == null || eventType == null) {
            log.error("Envelope without eventId/eventType on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            rejectUnreadable(record, sourceTeam, envelope, acceptedEventTypes, "envelope without eventId/eventType");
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

    // A source filtered by type shares its topic with types the Backoffice must
    // not keep (llm.events: ATTEMPT_CLOSED carries a student transcript). A
    // record we cannot read may be one of those, and the topic DLT belongs to
    // its owner and is read by other groups, so it is only logged and dropped.
    // The drop is still counted in DROPPED_METRIC, metadata only, so a producer
    // that starts publishing unreadable records shows up in Prometheus. A
    // source without filter keeps the DLT, as before. The envelope is null when
    // it could not be read, and the reason goes to the DLT header.
    private void rejectUnreadable(ConsumerRecord<String, String> record, String sourceTeam,
            EventEnvelope<JsonNode> envelope, Set<String> acceptedEventTypes, String reason) {
        if (!acceptedEventTypes.isEmpty()) {
            log.warn("Dropped unreadable {} record partition={} offset={} without dead-lettering: {}",
                    record.topic(), record.partition(), record.offset(), reason);
            Counter.builder(DROPPED_METRIC)
                    .description(DROPPED_DESCRIPTION)
                    .tag("source", sourceTeam)
                    .tag("reason", REASON_UNREADABLE)
                    .register(meterRegistry)
                    .increment();
            return;
        }
        deadLetterPublisher.publish(record.topic(), record.key(), record.value(), reason);
        ingestionRecorder.record(sourceTeam, record.topic(), envelope, IngestionOutcome.DEAD_LETTERED);
    }
}
