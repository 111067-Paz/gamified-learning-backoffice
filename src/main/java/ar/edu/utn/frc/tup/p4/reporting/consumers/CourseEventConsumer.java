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
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer of {@code courses.lifecycle} (T02), US-08 T2a/T3/T4 and S7 7.1.
 *
 * <p>T02's contract is unconfirmed (see CONTRATOS_LECTURA_US08.md §2):
 * only envelope-level fields are read until a schema is agreed.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CourseEventConsumer {

    /** Logical consumer name recorded in the idempotency registry. */
    private static final String CONSUMER_NAME = "courses-lifecycle-consumer";

    /** Source team code recorded in the ingestion counters (courses). */
    private static final String SOURCE_TEAM = "T02";

    /** Envelope shape, payload left as {@link JsonNode} (schema unconfirmed). */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };

    /** JSON mapper used to parse the typed envelope. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /** Dead Letter Topic publisher for malformed events (US-08 T4). */
    private final DeadLetterPublisher deadLetterPublisher;

    /** Accepted events and per-team counters of the ingestion monitor. */
    private final IngestionRecorder ingestionRecorder;

    // Same single transaction as ChallengeEventConsumer#onChallengeEvent.
    /**
     * Handles a raw Kafka record from {@code courses.lifecycle}.
     *
     * @param record the Kafka record (key = courseId, value = envelope)
     */
    @KafkaListener(
            topics = "${ingestion.topics.courses-lifecycle}",
            groupId = "${ingestion.consumer.group-id}")
    @Transactional
    public void onCourseEvent(ConsumerRecord<String, String> record) {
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
            log.debug("Discarded duplicate courses.lifecycle eventId={}", eventId);
            ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.DUPLICATE);
            return;
        }

        log.info("Received courses.lifecycle eventType={} eventId={} eventVersion={} "
                        + "(schema pending T02 confirmation, see docs/Contracts/CONTRATOS_LECTURA_US08.md)",
                eventType, eventId, envelope.eventVersion());
        ingestionRecorder.record(SOURCE_TEAM, record.topic(), envelope, IngestionOutcome.PROCESSED);
    }
}
