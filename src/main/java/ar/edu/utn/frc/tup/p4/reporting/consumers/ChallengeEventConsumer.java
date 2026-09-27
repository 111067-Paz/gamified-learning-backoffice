package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.ChallengeCompletedPayload;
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
 * Consumer of {@code challenges.results} (T03), US-08 T2a/T3/T4. The
 * {@code @KafkaListener} wiring is added by S7 (task 7.1).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChallengeEventConsumer {

    /** Only eventType handled so far; others are logged as unhandled. */
    private static final String EVENT_TYPE_CHALLENGE_COMPLETED = "CHALLENGE_COMPLETED";

    /** Logical consumer name recorded in the idempotency registry. */
    private static final String CONSUMER_NAME = "challenges-results-consumer";

    /** Envelope shape, payload left as {@link JsonNode} until eventType is known. */
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() { };

    /** JSON mapper used to parse the typed envelope and the payload. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /** Dead Letter Topic publisher for malformed events (US-08 T4). */
    private final DeadLetterPublisher deadLetterPublisher;

    // One transaction for the dedup row and the handling: if the DLT publish or
    // the processing fails, the eventId is rolled back with it and the
    // redelivery is handled again instead of being discarded as a duplicate.
    /**
     * Handles a raw Kafka record from {@code challenges.results}.
     *
     * @param record the Kafka record (key = studentId, value = envelope)
     */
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
            log.debug("Discarded duplicate challenges.results eventId={}", eventId);
            return;
        }

        if (EVENT_TYPE_CHALLENGE_COMPLETED.equals(eventType)) {
            handleChallengeCompleted(record, eventId, envelope.eventVersion(), envelope.payload());
        } else {
            log.warn("Unhandled challenges.results eventType '{}' (eventId={})", eventType, eventId);
        }
    }

    private void handleChallengeCompleted(ConsumerRecord<String, String> record, String eventId,
            int eventVersion, JsonNode payloadNode) {
        try {
            ChallengeCompletedPayload payload =
                    objectMapper.treeToValue(payloadNode, ChallengeCompletedPayload.class);
            log.info("Accepted {} eventId={} eventVersion={} courseId={} xpGanada={}",
                    EVENT_TYPE_CHALLENGE_COMPLETED, eventId, eventVersion, payload.courseId(),
                    payload.xpGanada());
        } catch (JsonProcessingException e) {
            log.error("Malformed payload for {} eventId={}: {}", EVENT_TYPE_CHALLENGE_COMPLETED, eventId,
                    e.getOriginalMessage());
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "payload malformado para eventId=" + eventId + ": " + e.getOriginalMessage());
        }
    }
}
