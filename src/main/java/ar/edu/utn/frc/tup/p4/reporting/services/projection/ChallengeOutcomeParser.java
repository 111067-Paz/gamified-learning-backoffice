package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

// T03 confirmed (C8) that result.status, id_user and id_course are final, but
// it still publishes resultado, studentId and courseId until its migration
// lands. Both shapes are read here; drop the legacy one once T03 announces it.
/**
 * Reads a T03 challenge event stored in {@code ingested_event} into a
 * {@link ChallengeOutcome}, accepting the contract format and the legacy one.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChallengeOutcomeParser {

    /** eventType of an attempt closed with a verdict. */
    public static final String CHALLENGE_COMPLETED = "CHALLENGE_COMPLETED";

    /** eventType of an attempt closed without a verdict. */
    public static final String CHALLENGE_ABORTED = "CHALLENGE_ABORTED";

    /** Statuses that count as a pass, contract value first. */
    private static final Set<String> APPROVED_STATUSES = Set.of("APPROVED", "APROBADO");

    /** Statuses that count as a failure; T03 spells the contract value DISAPPROVE. */
    private static final Set<String> DISAPPROVED_STATUSES =
            Set.of("DISAPPROVE", "DISAPPROVED", "DESAPROBADO", "REPROBADO");

    /** JSON mapper used to read the stored payload. */
    private final ObjectMapper objectMapper;

    /**
     * Normalizes a stored T03 event.
     *
     * @param event a CHALLENGE_COMPLETED or CHALLENGE_ABORTED event
     * @return the outcome, empty when the payload cannot be attributed to a
     *     course and a student
     */
    public Optional<ChallengeOutcome> parse(IngestedEvent event) {
        if (event.getPayload() == null) {
            log.warn("Skipping {} eventId={}: no payload", event.getEventType(), event.getEventId());
            return Optional.empty();
        }
        JsonNode payload;
        try {
            payload = objectMapper.readTree(event.getPayload());
        } catch (JsonProcessingException e) {
            log.warn("Skipping {} eventId={}: unreadable payload", event.getEventType(), event.getEventId());
            return Optional.empty();
        }
        if (!payload.isObject()) {
            log.warn("Skipping {} eventId={}: payload is not an object", event.getEventType(), event.getEventId());
            return Optional.empty();
        }

        JsonNode result = payload.path("result");
        boolean contractFormat = result.isObject();
        String courseId = contractFormat ? text(payload, "id_course") : text(payload, "courseId");
        String studentId = contractFormat ? text(payload, "id_user") : text(payload, "studentId");
        if (courseId == null || studentId == null) {
            log.warn("Skipping {} eventId={}: no course or student", event.getEventType(), event.getEventId());
            return Optional.empty();
        }

        String status = contractFormat ? text(result, "status") : text(payload, "resultado");
        OffsetDateTime completedAt = contractFormat
                ? instantOr(text(result, "completedAt"), event.getOccurredAt())
                : event.getOccurredAt();
        return Optional.of(new ChallengeOutcome(courseId, studentId, verdictOf(event, status), completedAt));
    }

    /**
     * Maps the status to a verdict; an aborted attempt never has one.
     *
     * @param event the stored event, for its type and id
     * @param status the status as sent, may be null
     * @return the verdict
     */
    static ChallengeVerdict verdictOf(IngestedEvent event, String status) {
        if (CHALLENGE_ABORTED.equals(event.getEventType()) || status == null) {
            return ChallengeVerdict.NONE;
        }
        String normalized = status.toUpperCase(Locale.ROOT);
        if (APPROVED_STATUSES.contains(normalized)) {
            return ChallengeVerdict.APPROVED;
        }
        if (DISAPPROVED_STATUSES.contains(normalized)) {
            return ChallengeVerdict.DISAPPROVED;
        }
        log.warn("Unknown challenge status '{}' in eventId={}, counted as activity only",
                status, event.getEventId());
        return ChallengeVerdict.NONE;
    }

    /**
     * Trimmed text of a field.
     *
     * @param node the JSON object
     * @param field the field name
     * @return the text, null when missing, not textual or blank
     */
    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isContainerNode()) {
            return null;
        }
        String text = value.asText().trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * Parses an ISO-8601 instant, falling back when it is missing or invalid.
     *
     * @param value the instant as sent, e.g. "2026-10-01T12:00:00Z"
     * @param fallback the instant to use otherwise
     * @return the parsed instant or the fallback
     */
    static OffsetDateTime instantOr(String value, OffsetDateTime fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }
}
