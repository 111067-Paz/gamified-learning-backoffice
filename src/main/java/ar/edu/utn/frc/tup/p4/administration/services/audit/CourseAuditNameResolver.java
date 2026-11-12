package ar.edu.utn.frc.tup.p4.administration.services.audit;

import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditActorNameLookup;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** Resolves historic audit names through existing best-effort adapters. */
@Component
@RequiredArgsConstructor
public class CourseAuditNameResolver {

    /** Organization-scoped batched person lookup. */
    private final AuditActorNameLookup actorNameLookup;

    /** Course lookup with the existing feature flag and HTTP timeouts. */
    private final ExportNameResolver exportNameResolver;

    /** Captures names independently; lookup failures never escape.
     * @param organizationId directory tenant
     * @param courseId course to label, possibly null
     * @param actorId event author, possibly blank
     * @param professorId professor, possibly blank
     * @return snapshot with null for every unavailable name */
    public CourseAuditNames resolve(UUID organizationId, UUID courseId, String actorId, String professorId) {
        Map<String, String> people = personNames(organizationId, actorId, professorId);
        return CourseAuditNames.builder()
                .courseName(courseName(courseId))
                .actorName(knownName(people, actorId))
                .professorName(knownName(people, professorId))
                .build();
    }

    /** Looks up distinct people once without retries or logging PII.
     * @param organizationId directory tenant
     * @param actorId event author
     * @param professorId professor
     * @return available directory names, or an empty map on failure */
    private Map<String, String> personNames(UUID organizationId, String actorId, String professorId) {
        List<String> ids = Stream.of(actorId, professorId).filter(StringUtils::hasText).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, String> names = actorNameLookup.namesOf(ids, organizationId);
            return names == null ? Map.of() : names;
        } catch (Exception exception) {
            return Map.of();
        }
    }

    /**
     * Resolves the course independently of directory availability.
     * @param courseId course to label
     * @return nonblank name, or null when unavailable
     */
    private String courseName(UUID courseId) {
        if (courseId == null) {
            return null;
        }
        try {
            return exportNameResolver.courseName(courseId.toString()).filter(StringUtils::hasText).orElse(null);
        } catch (Exception exception) {
            return null;
        }
    }

    /**
     * Reads an available person label without querying absent identifiers.
     * @param names resolved directory labels
     * @param personId requested person
     * @return nonblank name, or null when unavailable
     */
    private String knownName(Map<String, String> names, String personId) {
        if (!StringUtils.hasText(personId)) {
            return null;
        }
        String name = names.get(personId);
        return StringUtils.hasText(name) ? name : null;
    }
}
