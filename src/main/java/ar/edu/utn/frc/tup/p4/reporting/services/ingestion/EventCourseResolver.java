package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import ar.edu.utn.frc.tup.p4.reporting.services.challengeformat.ChallengeField;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Stream;

/**
 * Finds the course (cohort) of an ingested event in its stored payload
 * (HU21, S3-19). An event without one belongs to the platform. It never
 * throws: a missing, blank or unreadable payload is a platform event too.
 */
@Component
@RequiredArgsConstructor
public class EventCourseResolver {

    /** Where the courses events write the cohort, read after the challenge pointers. */
    private static final List<String> COHORT_POINTERS = List.of("/course_cohort_id", "/courseCohortId");

    /**
     * Where each team writes the course: the pointers of ChallengeField.COURSE
     * (contratos-kafka v8 first, then the older names the parsers still accept),
     * so a name added there is read here too, and then the cohort of the
     * courses events.
     */
    private static final List<String> COURSE_POINTERS = Stream.concat(
            ChallengeField.COURSE.paths(true).stream(), COHORT_POINTERS.stream()).toList();

    /** Reader of the stored payload. */
    private final ObjectMapper objectMapper;

    /**
     * Course of an event, or null when it has none.
     *
     * @param payload the stored payload of the event, JSON text or null
     * @return the course id, trimmed; null for a platform event
     */
    public String courseIdOf(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (JsonProcessingException unreadable) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        for (String pointer : COURSE_POINTERS) {
            JsonNode value = root.at(pointer);
            if (value.isValueNode() && !value.isNull()) {
                String text = value.asText().trim();
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        return null;
    }
}
