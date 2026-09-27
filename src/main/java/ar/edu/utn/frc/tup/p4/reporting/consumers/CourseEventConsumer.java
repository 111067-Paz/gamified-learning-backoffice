package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.EventEnvelope;
import ar.edu.utn.frc.tup.p4.reporting.services.DeadLetterPublisher;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer of {@code courses.lifecycle} (T02), US-08 T2a/T3/T4.
 *
 * <p>T02's contract is unconfirmed (see CONTRATOS_LECTURA_US08.md §2):
 * only envelope-level fields are read until a schema is agreed. The
 * {@code @KafkaListener} wiring is added by S7 (task 7.1).</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CourseEventConsumer {

    /** Logical consumer name recorded in the idempotency registry. */
    private static final String CONSUMER_NAME = "courses-lifecycle-consumer";

    /** Envelope shape, payload left as {@link JsonNode} (schema unconfirmed). */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };

    /** JSON mapper used to parse the typed envelope. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /** Dead Letter Topic publisher for malformed events (US-08 T4). */
    private final DeadLetterPublisher deadLetterPublisher;

    // Same single transaction as ChallengeEventConsumer#onChallengeEvent.
    /**
     * Handles a raw Kafka record from {@code courses.lifecycle}.
     *
     * @param record the Kafka record (key = courseId, value = envelope)
     */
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
            return;
        }

        String eventId = envelope.eventId() == null ? null : envelope.eventId().toString();
        String eventType = envelope.eventType();
        if (eventId == null || eventType == null) {
            log.error("Envelope without eventId/eventType on {} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope sin eventId/eventType");
            return;
        }

        if (!processedEventRegistry.shouldProcess(eventId, eventType, record.topic(), CONSUMER_NAME)) {
            log.debug("Discarded duplicate courses.lifecycle eventId={}", eventId);
            return;
        }

        log.info("Received courses.lifecycle eventType={} eventId={} eventVersion={} "
                        + "(schema pending T02 confirmation, see docs/Contracts/CONTRATOS_LECTURA_US08.md)",
                eventType, eventId, envelope.eventVersion());
    }
}
