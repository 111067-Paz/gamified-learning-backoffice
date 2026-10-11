package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Reads T02 course roster events stored in {@code ingested_event} into a
 * {@link RosterEnrollment}.
 *
 * <p>Supports official {@code STUDENT_ENROLLED} and {@code STUDENT_UNENROLLED} events from T02,
 * as well as legacy {@code ROSTER_UPDATED} events with attribute tolerance (Alternative 2).</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RosterEnrollmentParser {

    /** Legacy event type for roster changes. */
    public static final String ROSTER_UPDATED = "ROSTER_UPDATED";

    /** Official event type for validated student enrollment published by T02. */
    public static final String STUDENT_ENROLLED = "STUDENT_ENROLLED";

    /** Official event type for student unenrollment / withdrawal published by T02. */
    public static final String STUDENT_UNENROLLED = "STUDENT_UNENROLLED";

    /** Change values that mean the student left the course. */
    private static final Set<String> UNENROLL_CHANGES = Set.of("UNENROLLED", "REMOVED", "DROPPED", "WITHDRAWAL");

    /** JSON mapper used to read the stored payload. */
    private final ObjectMapper objectMapper;

    /**
     * Normalizes a stored roster change event.
     *
     * @param event an ingested event from T02
     * @return the normalized roster enrollment action, or empty if unreadable or not applicable
     */
    public Optional<RosterEnrollment> parse(IngestedEvent event) {
        if (event == null || event.getPayload() == null) {
            log.warn("Skipping roster event: null event or payload");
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

        String eventType = event.getEventType();
        RosterAction action;

        if (STUDENT_UNENROLLED.equalsIgnoreCase(eventType)) {
            action = RosterAction.UNENROLL;
        } else if (STUDENT_ENROLLED.equalsIgnoreCase(eventType)) {
            action = RosterAction.ENROLL;
        } else if (ROSTER_UPDATED.equalsIgnoreCase(eventType)) {
            String change = ChallengeOutcomeParser.firstText(payload, "change", "action", "status");
            if (change != null && UNENROLL_CHANGES.contains(change.toUpperCase(Locale.ROOT))) {
                action = RosterAction.UNENROLL;
            } else {
                action = RosterAction.ENROLL;
            }
        } else {
            log.debug("Event {} is not a recognized roster event type", eventType);
            return Optional.empty();
        }

        // Alternative 2: Attribute name tolerance
        String courseId = ChallengeOutcomeParser.firstText(payload, "courseCohortId", "courseId", "id_course");
        String studentId = ChallengeOutcomeParser.firstText(payload, "studentId", "id_user", "userId");
        if (courseId == null || studentId == null) {
            log.warn("Skipping {} eventId={}: missing course or student identifier", eventType, event.getEventId());
            return Optional.empty();
        }

        String timestampText = ChallengeOutcomeParser.firstText(payload,
                "enrolledAt", "enrolled_at", "unenrolledAt", "unenrolled_at", "changedAt", "changed_at");
        OffsetDateTime effectiveTime = ChallengeOutcomeParser.instantOr(timestampText, event.getOccurredAt());

        return Optional.of(new RosterEnrollment(courseId, studentId, effectiveTime, action));
    }
}
