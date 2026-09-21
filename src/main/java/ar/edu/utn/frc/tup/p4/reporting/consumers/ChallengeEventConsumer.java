package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.ChallengeCompletedPayload;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;

/**
 * Consumer of {@code challenge.events} (T03), US-08 T2a/T3. Not wired to
 * Kafka yet ({@code @EnableKafka} only exists on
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
    private static final String CONSUMER_NAME = "challenge-events-consumer";

    /** JSON mapper used to parse the envelope and the payload. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /**
     * Handles a raw Kafka record from {@code challenge.events}.
     *
     * @param record the Kafka record (key = studentId, value = envelope)
     */
    public void onChallengeEvent(ConsumerRecord<String, String> record) {
        JsonNode envelope;
        try {
            envelope = objectMapper.readTree(record.value());
        } catch (JsonProcessingException e) {
            log.error("Malformed envelope on challenge.events: {}", record.value(), e);
            return;
        }

        String eventId = envelope.path("eventId").asText(null);
        String eventType = envelope.path("eventType").asText(null);
        if (eventId == null || eventType == null) {
            log.error("challenge.events envelope missing eventId/eventType: {}", record.value());
            return;
        }

        if (!processedEventRegistry.shouldProcess(eventId, CONSUMER_NAME)) {
            log.debug("Discarded duplicate challenge.events eventId={}", eventId);
            return;
        }

        if (EVENT_TYPE_CHALLENGE_COMPLETED.equals(eventType)) {
            handleChallengeCompleted(eventId, envelope.path("payload"));
        } else {
            log.warn("Unhandled challenge.events eventType '{}' (eventId={})", eventType, eventId);
        }
    }

    private void handleChallengeCompleted(String eventId, JsonNode payloadNode) {
        try {
            ChallengeCompletedPayload payload =
                    objectMapper.treeToValue(payloadNode, ChallengeCompletedPayload.class);
            log.info("Accepted {} eventId={} courseId={} studentId={} xpGanada={}",
                    EVENT_TYPE_CHALLENGE_COMPLETED, eventId, payload.courseId(), payload.studentId(),
                    payload.xpGanada());
        } catch (JsonProcessingException e) {
            log.error("Malformed payload for {} eventId={}: {}", EVENT_TYPE_CHALLENGE_COMPLETED, eventId,
                    payloadNode, e);
        }
    }
}
