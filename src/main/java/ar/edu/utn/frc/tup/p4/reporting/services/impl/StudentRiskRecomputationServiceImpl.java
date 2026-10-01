package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.events.StudentAtHighRiskEventPayload;
import ar.edu.utn.frc.tup.p4.reporting.entities.CohortRoster;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.entities.StudentActivitySummary;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CohortRosterRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.StudentActivitySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.StudentRiskRecomputationService;
import ar.edu.utn.frc.tup.p4.reporting.services.risk.AcademicRiskClassifier;
import ar.edu.utn.frc.tup.p4.reporting.services.risk.RiskEvaluationResult;
import ar.edu.utn.frc.tup.p4.reporting.services.risk.RiskProperties;
import ar.edu.utn.frc.tup.p4.reporting.services.risk.StudentRiskMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of {@link StudentRiskRecomputationService} orchestrating metric retrieval,
 * domain classification, state persistence and transactional outbox event publishing on RED transition.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudentRiskRecomputationServiceImpl implements StudentRiskRecomputationService {

    /** Event type emitted when a student enters high academic risk. */
    public static final String EVENT_TYPE_STUDENT_AT_HIGH_RISK = "STUDENT_AT_HIGH_RISK";

    /** Aggregate type for student risk domain events. */
    public static final String AGGREGATE_TYPE_STUDENT_RISK = "StudentRisk";

    /** Repository for student activity summaries. */
    private final StudentActivitySummaryRepository studentActivitySummaryRepository;

    /** Repository for cohort roster records. */
    private final CohortRosterRepository cohortRosterRepository;

    /** Domain engine for academic risk classification. */
    private final AcademicRiskClassifier academicRiskClassifier;

    /** Risk thresholds and properties. */
    private final RiskProperties riskProperties;

    /** Transactional outbox for publishing domain events. */
    private final DomainEventOutbox domainEventOutbox;

    /** ModelMapper bean for entity to DTO transformations. */
    private final ModelMapper modelMapper;

    @Override
    @Transactional
    public StudentActivitySummaryDto recomputeStudentRisk(String courseId, String studentId, OffsetDateTime now) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("Course ID must not be null or blank");
        }
        if (studentId == null || studentId.isBlank()) {
            throw new IllegalArgumentException("Student ID must not be null or blank");
        }

        OffsetDateTime evaluationTime = now != null ? now : OffsetDateTime.now(ZoneOffset.UTC);
        String trimmedCourseId = courseId.trim();
        String trimmedStudentId = studentId.trim();

        // 1. Retrieve or initialize StudentActivitySummary entity
        StudentActivitySummary entity = studentActivitySummaryRepository
                .findByCourseIdAndStudentId(trimmedCourseId, trimmedStudentId)
                .orElseGet(() -> createInitialSummary(trimmedCourseId, trimmedStudentId, evaluationTime));

        RiskLevel previousLevel = entity.getRiskLevel();

        // 2. Lookup enrollment info if available
        Optional<CohortRoster> rosterRecord = cohortRosterRepository
                .findByCourseIdAndStudentId(trimmedCourseId, trimmedStudentId);
        OffsetDateTime enrolledAt = rosterRecord.map(CohortRoster::getEnrolledAt).orElse(null);

        // 3. Map to domain metrics
        StudentRiskMetrics metrics = StudentRiskMetrics.builder()
                .attempts(entity.getAttempts())
                .passed(entity.getPassed())
                .failed(entity.getFailed())
                .livesExhausted(entity.getLivesExhausted())
                .lastActivityAt(entity.getLastActivityAt())
                .enrolledAt(enrolledAt)
                .build();

        // 4. Execute domain classification
        RiskEvaluationResult evaluation = academicRiskClassifier.classify(metrics, riskProperties, evaluationTime);

        // 5. Update state preserving previous level
        entity.setPreviousRiskLevel(previousLevel);
        entity.setRiskLevel(evaluation.getRiskLevel());
        entity.setRiskFactors(evaluation.getJoinedRiskFactors());
        entity.setRiskComputedAt(evaluationTime);

        // 6. Persist and return mapped DTO
        StudentActivitySummary saved = studentActivitySummaryRepository.save(entity);
        log.debug("Recomputed risk for student {} in course {}: level={}, factors={}",
                trimmedStudentId, trimmedCourseId, saved.getRiskLevel(), saved.getRiskFactors());

        // 7. Emit outbox event ONLY on transition to RED
        boolean isTransitionToRed = previousLevel != RiskLevel.RED && saved.getRiskLevel() == RiskLevel.RED;
        if (isTransitionToRed) {
            publishStudentAtHighRiskEvent(saved);
        }

        return modelMapper.map(saved, StudentActivitySummaryDto.class);
    }

    @Override
    @Transactional
    public List<StudentActivitySummaryDto> recomputeCourseRisk(String courseId, OffsetDateTime now) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("Course ID must not be null or blank");
        }

        OffsetDateTime evaluationTime = now != null ? now : OffsetDateTime.now(ZoneOffset.UTC);
        String trimmedCourseId = courseId.trim();

        // Collect all distinct student IDs from roster and existing activity summaries
        Set<String> studentIds = new HashSet<>();
        cohortRosterRepository.findByCourseId(trimmedCourseId).forEach(r -> studentIds.add(r.getStudentId()));
        studentActivitySummaryRepository.findByCourseId(trimmedCourseId).forEach(s -> studentIds.add(s.getStudentId()));

        List<StudentActivitySummaryDto> results = new ArrayList<>();
        for (String studentId : studentIds) {
            results.add(recomputeStudentRisk(trimmedCourseId, studentId, evaluationTime));
        }

        return results;
    }

    /**
     * Publishes a {@code STUDENT_AT_HIGH_RISK} domain event to the Transactional Outbox.
     */
    private void publishStudentAtHighRiskEvent(StudentActivitySummary summary) {
        StudentAtHighRiskEventPayload payload = StudentAtHighRiskEventPayload.builder()
                .courseId(summary.getCourseId())
                .studentId(summary.getStudentId())
                .riskLevel(summary.getRiskLevel().name())
                .riskFactors(summary.getRiskFactors())
                .occurredAt(summary.getRiskComputedAt())
                .build();

        OutboxEventRequestDto outboxEvent = OutboxEventRequestDto.builder()
                .aggregateType(AGGREGATE_TYPE_STUDENT_RISK)
                .aggregateId(summary.getCourseId() + ":" + summary.getStudentId())
                .partitionKey(summary.getCourseId())
                .eventType(EVENT_TYPE_STUDENT_AT_HIGH_RISK)
                .topic(riskProperties.getNotificationEventsTopic())
                .payload(payload)
                .build();

        domainEventOutbox.append(outboxEvent);
        log.info("Emitted {} outbox event for student {} in course {}",
                EVENT_TYPE_STUDENT_AT_HIGH_RISK, summary.getStudentId(), summary.getCourseId());
    }

    /**
     * Creates an initial default activity summary for an enrolled student.
     */
    private StudentActivitySummary createInitialSummary(String courseId, String studentId, OffsetDateTime now) {
        StudentActivitySummary summary = new StudentActivitySummary();
        summary.setCourseId(courseId);
        summary.setStudentId(studentId);
        summary.setAttempts(0);
        summary.setPassed(0);
        summary.setFailed(0);
        summary.setLivesExhausted(0);
        summary.setRiskLevel(null);
        summary.setRiskComputedAt(now);
        return summary;
    }
}
