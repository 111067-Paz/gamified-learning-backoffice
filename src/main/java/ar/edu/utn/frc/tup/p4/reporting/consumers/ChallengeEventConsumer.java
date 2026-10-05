package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.ChallengeCompletedPayload;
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
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer of {@code challenges.events} (T03), US-08 T2a/T3/T4 and S7 7.1.
 * Topic and group come from the {@code ingestion.*} properties. Records of
 * practice-service (T05) go to {@link PracticeChallengeIngestor}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChallengeEventConsumer {

    /** Only eventType handled so far; others are logged as unhandled. */
    private static final String EVENT_TYPE_CHALLENGE_COMPLETED = "CHALLENGE_COMPLETED";

    /** Logical consumer name recorded in the idempotency registry. */
    private static final String CONSUMER_NAME = "challenges-results-consumer";

    /** Source team code recorded in the ingestion counters (challenges). */
    private static final String SOURCE_TEAM = "T03";

    /** Envelope shape, payload left as {@link JsonNode} until eventType is known. */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };

    /** JSON mapper used to parse the typed envelope and the payload. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /** Dead Letter Topic publisher for malformed events (US-08 T4). */
    private final DeadLetterPublisher deadLetterPublisher;

    /** Accepted events and per-team counters of the ingestion monitor. */
    private final IngestionRecorder ingestionRecorder;

    /** Ingestion of the practical challenge (T05) records found on this topic (08-T1). */
    private final PracticeChallengeIngestor practiceChallengeIngestor;

    // One transaction for the dedup row, the handling and the ingestion
    // counters: if the DLT publish, the processing or the recorder fails, the
    // eventId is rolled back with them and the redelivery is handled again
    // instead of being discarded as a duplicate.
    /**
     * Handles a raw Kafka record from {@code challenges.events}.
     *
     * @param record the Kafka record (key = studentId, value = envelope)
     */
    @KafkaListener(
            topics = "${ingestion.topics.challenges-events}",
            groupId = "${ingestion.consumer.group-id}")
    @Transactional
    public void onChallengeEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> envelope;
        try {
            envelope = objectMapper.readValue(record.value(), ENVELOPE_TYPE);
        } catch (JsonProcessingException e) {
            log.error("Malformed envelope on {} partition={} offset={}: {}",
                    record.topic(), record.partition(), record.offset(), e.getOriginalMessage());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope malformado: " + e.getOriginalMessage());
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), null, IngestionOutcome.DEAD_LETTERED);
            return;
        }

        // practice-service (T05) publishes on this topic too: its records are
        // not challenge engine results and must not be counted as T03.
        if (practiceChallengeIngestor.isPracticeProducer(envelope.producer())) {
            practiceChallengeIngestor.ingest(record);
            return;
        }

        String eventId = envelope.eventId() == null ? null : envelope.eventId().toString();
        String eventType = envelope.eventType();
        if (eventId == null || eventType == null) {
            log.error("Envelope without eventId/eventType on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope sin eventId/eventType");
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DEAD_LETTERED);
            return;
        }

        if (!processedEventRegistry.shouldProcess(eventId, eventType, record.topic(), CONSUMER_NAME)) {
            log.debug("Discarded duplicate challenges.events eventId={}", eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        if (EVENT_TYPE_CHALLENGE_COMPLETED.equals(eventType)) {
            handleChallengeCompleted(record, envelope);
        } else {
            log.warn("Unhandled challenges.events eventType '{}' (eventId={})", eventType, eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
        }
    }

    private void handleChallengeCompleted(ConsumerRecord<String, String> record,
            EventEnvelope<JsonNode> envelope) {
        String eventId = envelope.eventId().toString();
        try {
            ChallengeCompletedPayload payload =
                    objectMapper.treeToValue(envelope.payload(), ChallengeCompletedPayload.class);
            log.info("Accepted {} eventId={} eventVersion={} courseId={} xpGanada={}",
                    EVENT_TYPE_CHALLENGE_COMPLETED, eventId, envelope.eventVersion(), payload.courseId(),
                    payload.xpGanada());
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
        } catch (JsonProcessingException e) {
            log.error("Malformed payload for {} eventId={}: {}", EVENT_TYPE_CHALLENGE_COMPLETED, eventId,
                    e.getOriginalMessage());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "payload malformado para eventId=" + eventId + ": " + e.getOriginalMessage());
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DEAD_LETTERED);
        }
    }
}
