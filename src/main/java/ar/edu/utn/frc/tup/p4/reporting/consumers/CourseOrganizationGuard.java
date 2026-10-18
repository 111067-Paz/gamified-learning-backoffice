package ar.edu.utn.frc.tup.p4.reporting.consumers;

import ar.edu.utn.frc.tup.p4.reporting.entities.CourseOrganization;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CourseOrganizationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Associates course identifiers with one organization and rejects known cross-organization events.
 */
@Component
@RequiredArgsConstructor
public class CourseOrganizationGuard {

    /** Course identifiers used by the Backoffice contracts. */
    private static final List<String> COURSE_FIELDS = List.of(
            "course_id", "course_cohort_id", "id_course", "courseId", "courseCohortId", "idCourse",
            "cohort_id", "cohortId");

    /** Stored associations learned from the Courses event stream. */
    private final CourseOrganizationRepository courseOrganizationRepository;

    /**
     * Establishes or validates a course organization association.
     *
     * @param courseId course identifier
     * @param organizationId trusted event organization
     * @return true if the association is new or already matches
     */
    @Transactional
    public boolean registerCourse(String courseId, UUID organizationId) {
        if (courseId == null || courseId.isBlank() || courseId.length() > 64 || organizationId == null) {
            return false;
        }
        courseOrganizationRepository.insertIfAbsent(courseId, organizationId);
        return courseOrganizationRepository.findById(courseId)
                .map(CourseOrganization::getOrganizationId)
                .filter(organizationId::equals)
                .isPresent();
    }

    /**
     * Validates a payload course reference when Courses has already reported its owner.
     *
     * @param payload event payload
     * @param organizationId trusted event organization
     * @return true when no known course conflicts with the event organization
     */
    @Transactional(readOnly = true)
    public boolean matchesKnownCourse(JsonNode payload, UUID organizationId) {
        String courseId = findCourseId(payload);
        if (courseId == null) {
            return true;
        }
        return courseOrganizationRepository.findById(courseId)
                .map(CourseOrganization::getOrganizationId)
                .map(organizationId::equals)
                .orElse(true);
    }

    private String findCourseId(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        for (String field : COURSE_FIELDS) {
            JsonNode value = node.get(field);
            if (value != null && value.isValueNode() && !value.asText().isBlank()) {
                return value.asText().trim();
            }
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            JsonNode nested = fields.next().getValue();
            if (nested.isObject()) {
                String courseId = findCourseId(nested);
                if (courseId != null) {
                    return courseId;
                }
            } else if (nested.isArray()) {
                for (JsonNode item : nested) {
                    String courseId = findCourseId(item);
                    if (courseId != null) {
                        return courseId;
                    }
                }
            }
        }
        return null;
    }
}
