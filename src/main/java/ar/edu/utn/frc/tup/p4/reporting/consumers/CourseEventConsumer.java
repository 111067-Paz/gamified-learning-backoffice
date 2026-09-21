package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;

/**
 * Consumer of {@code course.events} (T02), US-08 T2a/T3.
 *
 * <p>T02's contract is unconfirmed (see CONTRATOS_LECTURA_US08.md §2):
 * only envelope-level fields are read until a schema is agreed.</p>
 *
 * <p>Not wired to Kafka yet, same reason as {@link ChallengeEventConsumer}.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CourseEventConsumer {

    /** Logical consumer name recorded in the idempotency registry. */
    private static final String CONSUMER_NAME = "course-events-consumer";

    /** JSON mapper used to parse the envelope. */
    private final ObjectMapper objectMapper;

    /** Idempotency registry used to discard duplicate events (US-08 T3). */
    private final ProcessedEventRegistry processedEventRegistry;

    /**
     * Handles a raw Kafka record from {@code course.events}.
     *
     * @param record the Kafka record (key = courseId, value = envelope)
     */
    public void onCourseEvent(ConsumerRecord<String, String> record) {
        JsonNode envelope;
        try {
            envelope = objectMapper.readTree(record.value());
        } catch (JsonProcessingException e) {
            log.error("Malformed envelope on course.events: {}", record.value(), e);
            return;
        }

        String eventId = envelope.path("eventId").asText(null);
        String eventType = envelope.path("eventType").asText(null);
        if (eventId == null || eventType == null) {
            log.error("course.events envelope missing eventId/eventType: {}", record.value());
            return;
        }

        if (!processedEventRegistry.shouldProcess(eventId, CONSUMER_NAME)) {
            log.debug("Discarded duplicate course.events eventId={}", eventId);
            return;
        }

        log.info("Received course.events eventType={} eventId={} (schema pending T02 confirmation, "
                + "see docs/Contracts/CONTRATOS_LECTURA_US08.md)", eventType, eventId);
    }
}
