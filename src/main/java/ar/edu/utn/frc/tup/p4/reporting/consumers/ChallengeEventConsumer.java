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

/**
 * Consumer of {@code challenges.results} (T03), US-08 T2a/T3/T4. Not wired
 * to Kafka yet ({@code @EnableKafka} only exists on
 * {@code feature/us-02-reliability}); add {@code @KafkaListener} on
 * {@link #onChallengeEvent} once it lands.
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

    /**
     * Handles a raw Kafka record from {@code challenges.results}.
     *
     * @param record the Kafka record (key = studentId, value = envelope)
     */
    public void onChallengeEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> envelope;
        try {
            envelope = objectMapper.readValue(record.value(), ENVELOPE_TYPE);
        } catch (JsonProcessingException e) {
            log.error("Malformed envelope on challenges.results: {}", record.value(), e);
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "envelope malformado: " + e.getMessage());
            return;
        }

        String eventId = envelope.eventId() == null ? null : envelope.eventId().toString();
        String eventType = envelope.eventType();
        if (eventId == null || eventType == null) {
            log.error("challenges.results envelope missing eventId/eventType: {}", record.value());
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
            Integer eventVersion, JsonNode payloadNode) {
        try {
            ChallengeCompletedPayload payload =
                    objectMapper.treeToValue(payloadNode, ChallengeCompletedPayload.class);
            log.info("Accepted {} eventId={} eventVersion={} courseId={} studentId={} xpGanada={}",
                    EVENT_TYPE_CHALLENGE_COMPLETED, eventId, eventVersion, payload.courseId(),
                    payload.studentId(), payload.xpGanada());
        } catch (JsonProcessingException e) {
            log.error("Malformed payload for {} eventId={}: {}", EVENT_TYPE_CHALLENGE_COMPLETED, eventId,
                    payloadNode, e);
            deadLetterPublisher.publish(record.topic(), record.key(), record.value(),
                    "payload malformado para eventId=" + eventId + ": " + e.getMessage());
        }
    }
}
