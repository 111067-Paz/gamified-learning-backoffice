package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

// Provisional: T02 has not answered contract C3, so the field names follow
// the plan (enrollments with enrolledAt) and both naming styles are accepted.
// Unenrollments are not projected: V19 has no column to mark them and rows
// are never hard deleted. Runs only with reporting.projection.t02-roster-enabled.
/**
 * Reads a T02 ROSTER_UPDATED event stored in {@code ingested_event} into a
 * {@link RosterEnrollment}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RosterEnrollmentParser {

    /** eventType of a roster change published by T02. */
    public static final String ROSTER_UPDATED = "ROSTER_UPDATED";

    /** Change values that mean the student left the course. */
    private static final Set<String> UNENROLL_CHANGES = Set.of("UNENROLLED", "REMOVED", "DROPPED");

    /** JSON mapper used to read the stored payload. */
    private final ObjectMapper objectMapper;

    /**
     * Normalizes a stored roster change.
     *
     * @param event a ROSTER_UPDATED event
     * @return the enrollment, empty for unenrollments and unreadable payloads
     */
    public Optional<RosterEnrollment> parse(IngestedEvent event) {
        if (event.getPayload() == null) {
            log.warn("Skipping {} eventId={}: no payload", ROSTER_UPDATED, event.getEventId());
            return Optional.empty();
        }
        JsonNode payload;
        try {
            payload = objectMapper.readTree(event.getPayload());
        } catch (JsonProcessingException e) {
            log.warn("Skipping {} eventId={}: unreadable payload", ROSTER_UPDATED, event.getEventId());
            return Optional.empty();
        }
        if (!payload.isObject()) {
            log.warn("Skipping {} eventId={}: payload is not an object", ROSTER_UPDATED, event.getEventId());
            return Optional.empty();
        }

        String change = firstText(payload, "change", "action");
        if (change != null && UNENROLL_CHANGES.contains(change.toUpperCase(Locale.ROOT))) {
            log.info("Unenrollment in eventId={} not projected yet (pending contract C3)", event.getEventId());
            return Optional.empty();
        }
        String courseId = firstText(payload, "courseId", "id_course");
        String studentId = firstText(payload, "studentId", "id_user");
        if (courseId == null || studentId == null) {
            log.warn("Skipping {} eventId={}: no course or student", ROSTER_UPDATED, event.getEventId());
            return Optional.empty();
        }
        return Optional.of(new RosterEnrollment(courseId, studentId,
                ChallengeOutcomeParser.instantOr(firstText(payload, "enrolledAt", "enrolled_at"),
                        event.getOccurredAt())));
    }

    /**
     * Text of the first field present among the given names.
     *
     * @param node the JSON object
     * @param fields candidate field names, in order
     * @return the text, null when none is present
     */
    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String text = ChallengeOutcomeParser.text(node, field);
            if (text != null) {
                return text;
            }
        }
        return null;
    }
}
