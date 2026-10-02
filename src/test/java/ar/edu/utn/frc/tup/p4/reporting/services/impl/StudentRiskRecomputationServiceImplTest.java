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
import ar.edu.utn.frc.tup.p4.reporting.services.risk.AcademicRiskClassifier;
import ar.edu.utn.frc.tup.p4.reporting.services.risk.RiskEvaluationResult;
import ar.edu.utn.frc.tup.p4.reporting.services.risk.RiskProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StudentRiskRecomputationServiceImplTest {

    private static final String COURSE_ID = "course-101";
    private static final String STUDENT_ID = "student-202";
    private static final OffsetDateTime FIXED_NOW = OffsetDateTime.of(2026, 10, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    @Mock
    private StudentActivitySummaryRepository studentActivitySummaryRepository;

    @Mock
    private CohortRosterRepository cohortRosterRepository;

    @Mock
    private AcademicRiskClassifier academicRiskClassifier;

    @Mock
    private DomainEventOutbox domainEventOutbox;

    private RiskProperties riskProperties;
    private StudentRiskRecomputationServiceImpl service;

    @BeforeEach
    void setUp() {
        riskProperties = new RiskProperties();
        service = new StudentRiskRecomputationServiceImpl(
                studentActivitySummaryRepository,
                cohortRosterRepository,
                academicRiskClassifier,
                riskProperties,
                domainEventOutbox,
                new ModelMapper()
        );
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given transition GREEN -> RED, emits STUDENT_AT_HIGH_RISK with full enriched payload")
    void recomputeStudentRisk_transitionGreenToRed_emitsOutboxEvent() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(14), 10, 2, 8, 0, RiskLevel.GREEN, null, FIXED_NOW.minusDays(5), null);

        CohortRoster roster = new CohortRoster(COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(30), "T02_SYNC");

        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(existing));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(roster));

        RiskEvaluationResult evaluation = RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.RED)
                .riskFactors(List.of("INACTIVITY_GT_10_DAYS", "FAILURE_RATE_GT_60"))
                .build();

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(evaluation);
        when(academicRiskClassifier.calculateInactivity(any(), eq(FIXED_NOW)))
                .thenReturn(Duration.ofDays(14));

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW);

        // THEN
        assertNotNull(result);
        assertEquals(RiskLevel.RED, result.getRiskLevel());
        assertEquals(RiskLevel.GREEN, result.getPreviousRiskLevel());

        ArgumentCaptor<OutboxEventRequestDto> outboxCaptor = ArgumentCaptor.forClass(OutboxEventRequestDto.class);
        verify(domainEventOutbox).append(outboxCaptor.capture());

        OutboxEventRequestDto event = outboxCaptor.getValue();
        assertEquals("STUDENT_AT_HIGH_RISK", event.getEventType());
        assertEquals("StudentRisk", event.getAggregateType());
        assertEquals(COURSE_ID + ":" + STUDENT_ID, event.getAggregateId());
        assertEquals(COURSE_ID, event.getPartitionKey());
        assertEquals("notifications.events", event.getTopic());

        assertInstanceOf(StudentAtHighRiskEventPayload.class, event.getPayload());
        StudentAtHighRiskEventPayload payload = (StudentAtHighRiskEventPayload) event.getPayload();
        assertEquals(COURSE_ID, payload.getCourseId());
        assertEquals(STUDENT_ID, payload.getStudentId());
        assertEquals("CRITICO_ROJO", payload.getRiskLevel());
        assertEquals(14L, payload.getInactivityDays());
        assertEquals(0.8, payload.getFailedAttemptsRate());
        assertEquals("INACTIVITY_GT_10_DAYS,FAILURE_RATE_GT_60", payload.getRiskFactors());
        assertEquals("Intervencion docente recomendada", payload.getSuggestedAction());
        assertEquals(FIXED_NOW, payload.getOccurredAt());
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given transition YELLOW -> RED, emits STUDENT_AT_HIGH_RISK outbox event")
    void recomputeStudentRisk_transitionYellowToRed_emitsOutboxEvent() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(12), 5, 2, 3, 0, RiskLevel.YELLOW, "INACTIVITY_5_TO_10_DAYS", FIXED_NOW.minusDays(2), RiskLevel.GREEN);

        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(existing));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());

        RiskEvaluationResult evaluation = RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.RED)
                .riskFactors(List.of("INACTIVITY_GT_10_DAYS"))
                .build();

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(evaluation);
        when(academicRiskClassifier.calculateInactivity(any(), eq(FIXED_NOW)))
                .thenReturn(Duration.ofDays(12));

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW);

        // THEN
        assertNotNull(result);
        assertEquals(RiskLevel.RED, result.getRiskLevel());
        assertEquals(RiskLevel.YELLOW, result.getPreviousRiskLevel());
        verify(domainEventOutbox).append(any(OutboxEventRequestDto.class));
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given initial calculation evaluating to RED (previous == null), does NOT emit event to prevent avalanche")
    void recomputeStudentRisk_initialToRed_doesNotEmitOutboxEvent() {
        // GIVEN
        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());

        RiskEvaluationResult evaluation = RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.RED)
                .riskFactors(List.of("FAILURE_RATE_GT_60"))
                .build();

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(evaluation);

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW);

        // THEN
        assertNotNull(result);
        assertEquals(RiskLevel.RED, result.getRiskLevel());
        // Because previous level was null, it's an initial backfill / calculation, not a transition -> NO outbox event
        verify(domainEventOutbox, never()).append(any(OutboxEventRequestDto.class));
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given student already in RED, does NOT emit outbox event to avoid notification spam")
    void recomputeStudentRisk_alreadyRed_doesNotEmitOutboxEvent() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(15), 10, 2, 8, 0, RiskLevel.RED, "INACTIVITY_GT_10_DAYS", FIXED_NOW.minusDays(1), RiskLevel.YELLOW);

        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(existing));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());

        RiskEvaluationResult evaluation = RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.RED)
                .riskFactors(List.of("INACTIVITY_GT_10_DAYS"))
                .build();

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(evaluation);

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW);

        // THEN
        assertNotNull(result);
        assertEquals(RiskLevel.RED, result.getRiskLevel());
        assertEquals(RiskLevel.RED, result.getPreviousRiskLevel());
        verify(domainEventOutbox, never()).append(any(OutboxEventRequestDto.class));
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given a summary the projector just created (default GREEN), its first RED is not a transition")
    void recomputeStudentRisk_firstEvaluationOfProjectedSummary_doesNotEmitOutboxEvent() {
        // GIVEN: the projector saved the counters before the first evaluation
        StudentActivitySummary projected = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(20), 3, 0, 3, 0, RiskLevel.GREEN, null, FIXED_NOW, null);
        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(projected));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());
        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(RiskEvaluationResult.builder()
                        .riskLevel(RiskLevel.RED)
                        .riskFactors(List.of("INACTIVITY_GT_10_DAYS"))
                        .build());
        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW, true);

        // THEN
        assertEquals(RiskLevel.RED, result.getRiskLevel());
        assertNull(result.getPreviousRiskLevel());
        verify(domainEventOutbox, never()).append(any(OutboxEventRequestDto.class));
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given the same summary without the first-evaluation flag, GREEN -> RED still alerts")
    void recomputeStudentRisk_storedSummaryWithoutFlag_emitsOutboxEvent() {
        // GIVEN
        StudentActivitySummary stored = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(20), 3, 0, 3, 0, RiskLevel.GREEN, null, FIXED_NOW, null);
        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(stored));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());
        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(RiskEvaluationResult.builder()
                        .riskLevel(RiskLevel.RED)
                        .riskFactors(List.of("INACTIVITY_GT_10_DAYS"))
                        .build());
        when(academicRiskClassifier.calculateInactivity(any(), eq(FIXED_NOW))).thenReturn(Duration.ofDays(20));
        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW, false);

        // THEN
        verify(domainEventOutbox).append(any(OutboxEventRequestDto.class));
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given transition to YELLOW or GREEN, does NOT emit high risk outbox event")
    void recomputeStudentRisk_transitionToYellowOrGreen_doesNotEmitOutboxEvent() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(2), 10, 8, 2, 0, RiskLevel.GREEN, null, FIXED_NOW.minusDays(1), null);

        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(existing));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());

        RiskEvaluationResult evaluation = RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.YELLOW)
                .riskFactors(List.of("INACTIVITY_5_TO_10_DAYS"))
                .build();

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(evaluation);

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW);

        // THEN
        assertNotNull(result);
        assertEquals(RiskLevel.YELLOW, result.getRiskLevel());
        verify(domainEventOutbox, never()).append(any(OutboxEventRequestDto.class));
    }

    @Test
    @DisplayName("recomputeCourseRisk - Recomputes all distinct students in course")
    void recomputeCourseRisk_validCourse_recomputesAllStudents() {
        // GIVEN
        CohortRoster r1 = new CohortRoster(COURSE_ID, "student-1", FIXED_NOW.minusDays(20), "T02_SYNC");
        CohortRoster r2 = new CohortRoster(COURSE_ID, "student-2", FIXED_NOW.minusDays(20), "T02_SYNC");

        StudentActivitySummary s2 = new StudentActivitySummary(
                COURSE_ID, "student-2", FIXED_NOW, 5, 4, 1, 0, RiskLevel.GREEN, null, FIXED_NOW, null);
        StudentActivitySummary s3 = new StudentActivitySummary(
                COURSE_ID, "student-3", FIXED_NOW, 1, 0, 1, 0, RiskLevel.GREEN, null, FIXED_NOW, null);

        when(cohortRosterRepository.findByCourseId(COURSE_ID)).thenReturn(List.of(r1, r2));
        when(studentActivitySummaryRepository.findByCourseId(COURSE_ID)).thenReturn(List.of(s2, s3));

        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(eq(COURSE_ID), any()))
                .thenReturn(Optional.empty());
        when(cohortRosterRepository.findByCourseIdAndStudentId(eq(COURSE_ID), any()))
                .thenReturn(Optional.empty());

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(RiskEvaluationResult.builder().riskLevel(RiskLevel.GREEN).build());

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        List<StudentActivitySummaryDto> results = service.recomputeCourseRisk(COURSE_ID, FIXED_NOW);

        // THEN
        assertNotNull(results);
        assertEquals(3, results.size());
        verify(studentActivitySummaryRepository, times(3)).save(any(StudentActivitySummary.class));
    }

    @Test
    @DisplayName("recomputeMethods - Invalid arguments throw IllegalArgumentException")
    void recomputeMethods_invalidArguments_throwExceptions() {
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk(null, STUDENT_ID, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk("  ", STUDENT_ID, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk(COURSE_ID, null, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk(COURSE_ID, "  ", FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeCourseRisk(null, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeCourseRisk("   ", FIXED_NOW));
    }
}
