package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import ar.edu.utn.frc.tup.p4.administration.repositories.AuditEntryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorKind;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecorder;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditSources;
import ar.edu.utn.frc.tup.p4.administration.services.audit.CourseAuditNameResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.CourseAuditNames;
import ar.edu.utn.frc.tup.p4.reporting.configs.CourseAuditProperties;
import ar.edu.utn.frc.tup.p4.reporting.services.ProcessedEventRegistry;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.CourseAuditEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Projects course facts within the consumer's read-write transaction. */
@Component
@RequiredArgsConstructor
public class CourseAuditProjector {

    /** Independent identity that lifecycle counters cannot suppress. */
    private static final String CONSUMER = "courses-audit-consumer";

    /** Source topic recorded by the shared processed-event mechanism. */
    private static final String TOPIC = "courses.events";

    /** Historical professor label added only to professor action snapshots. */
    private static final String PROFESSOR_NAME = "professor_name";

    /** Transactional deduplication store. */
    private final ProcessedEventRegistry registry;

    /** Durable replay protection even when processed-event history is lost. */
    private final AuditEntryRepository repository;

    /** Names captured once, only after both deduplication checks. */
    private final CourseAuditNameResolver nameResolver;

    /** Append-only audit boundary sharing the caller's transaction. */
    private final AuditRecorder recorder;

    /** Independent audit kill switch. */
    private final CourseAuditProperties properties;

    /** Projects without starting a transaction; failures escape for rollback.
     * @param event parsed course governance facts
     * @param eventId trusted event identity resolved by the consumer
     * @param organizationId trusted organization resolved by the consumer
     * @return recorded, duplicate or disabled outcome */
    public CourseAuditProjectionOutcome project(CourseAuditEvent event, String eventId, UUID organizationId) {
        if (!properties.isEnabled()) {
            return CourseAuditProjectionOutcome.DISABLED;
        }
        if (!registry.shouldProcess(organizationId, eventId, event.getEventType(), TOPIC, CONSUMER)) {
            return CourseAuditProjectionOutcome.DUPLICATE;
        }
        if (repository.existsBySourceAndSourceEventId(AuditSources.COURSE_SERVICE, eventId)) {
            return CourseAuditProjectionOutcome.DUPLICATE;
        }
        CourseAuditNames names = nameResolver.resolve(organizationId, event.getCohortId(),
                event.getActorId(), event.getProfessorId());
        boolean person = event.getActorId() != null;
        boolean professorEvent = AuditActions.PROFESSOR_ASSIGNED.equals(event.getEventType())
                || AuditActions.PROFESSOR_UNASSIGNED.equals(event.getEventType());
        recorder.record(AuditRecord.builder()
                .organizationId(organizationId)
                .occurredAt(event.getOccurredAt() == null ? Instant.now() : event.getOccurredAt())
                .eventType(event.getEventType()).entityType(AuditEntityTypes.COURSE_COHORT)
                .entityKey(event.getEntityKey())
                .entityLabel(StringUtils.hasText(names.getCourseName()) ? names.getCourseName() : event.getEntityKey())
                .courseId(event.getCohortId()).actorId(event.getActorId())
                .actorName(person ? names.getActorName() : null)
                .actorKind(person ? AuditActorKind.PERSON : AuditActorKind.SYSTEM)
                .oldValue(snapshot(event.getOldValue(), professorEvent, names.getProfessorName()))
                .newValue(snapshot(event.getNewValue(), professorEvent, names.getProfessorName()))
                .correlationId(event.getCorrelationId())
                .source(AuditSources.COURSE_SERVICE).sourceEventId(eventId).build());
        return CourseAuditProjectionOutcome.RECORDED;
    }

    /** Copies professor snapshots without mutating the parser's facts.
     * @param values nullable reported snapshot
     * @param professorEvent whether this is a professor governance action
     * @param professorName nullable historical name
     * @return original snapshot or enriched copy; null means no reported facts */
    private Object snapshot(Map<String, Object> values, boolean professorEvent, String professorName) {
        if (values == null || !professorEvent) {
            return values;
        }
        Map<String, Object> enriched = new LinkedHashMap<>(values);
        enriched.put(PROFESSOR_NAME, professorName);
        return enriched;
    }
}
