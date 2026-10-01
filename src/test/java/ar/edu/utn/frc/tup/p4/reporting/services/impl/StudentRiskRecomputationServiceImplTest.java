package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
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

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
                new ModelMapper()
        );
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given existing summary, updates risk and preserves previous level")
    void recomputeStudentRisk_existingSummary_updatesAndPreservesPreviousRisk() {
        // GIVEN
        StudentActivitySummary existing = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(2), 10, 8, 2, 0, RiskLevel.GREEN, null, FIXED_NOW.minusDays(1), null);

        CohortRoster roster = new CohortRoster(COURSE_ID, STUDENT_ID, FIXED_NOW.minusDays(30), "T02_SYNC");

        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(existing));
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(roster));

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
        assertEquals(RiskLevel.GREEN, result.getPreviousRiskLevel());
        assertEquals("INACTIVITY_5_TO_10_DAYS", result.getRiskFactors());
        assertEquals(FIXED_NOW, result.getRiskComputedAt());

        ArgumentCaptor<StudentActivitySummary> captor = ArgumentCaptor.forClass(StudentActivitySummary.class);
        verify(studentActivitySummaryRepository).save(captor.capture());
        StudentActivitySummary savedEntity = captor.getValue();
        assertEquals(RiskLevel.YELLOW, savedEntity.getRiskLevel());
        assertEquals(RiskLevel.GREEN, savedEntity.getPreviousRiskLevel());
    }

    @Test
    @DisplayName("recomputeStudentRisk - Given non-existing summary, initializes default and classifies")
    void recomputeStudentRisk_nonExistingSummary_initializesAndClassifies() {
        // GIVEN
        when(studentActivitySummaryRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());
        when(cohortRosterRepository.findByCourseIdAndStudentId(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.empty());

        RiskEvaluationResult evaluation = RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.GREEN)
                .riskFactors(List.of("INSUFFICIENT_SAMPLE"))
                .build();

        when(academicRiskClassifier.classify(any(), eq(riskProperties), eq(FIXED_NOW)))
                .thenReturn(evaluation);

        when(studentActivitySummaryRepository.save(any(StudentActivitySummary.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        StudentActivitySummaryDto result = service.recomputeStudentRisk(COURSE_ID, STUDENT_ID, FIXED_NOW);

        // THEN
        assertNotNull(result);
        assertEquals(RiskLevel.GREEN, result.getRiskLevel());
        assertEquals(RiskLevel.GREEN, result.getPreviousRiskLevel());
        assertEquals("INSUFFICIENT_SAMPLE", result.getRiskFactors());
        verify(studentActivitySummaryRepository).save(any(StudentActivitySummary.class));
    }

    @Test
    @DisplayName("recomputeCourseRisk - Given course with students in roster and summaries, recomputes all distinct students")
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
        // student-1, student-2, student-3 -> 3 distinct students
        assertEquals(3, results.size());
        verify(studentActivitySummaryRepository, times(3)).save(any(StudentActivitySummary.class));
    }

    @Test
    @DisplayName("recomputeStudentRisk & recomputeCourseRisk - Null and blank arguments validation")
    void recomputeMethods_invalidArguments_throwExceptions() {
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk(null, STUDENT_ID, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk("  ", STUDENT_ID, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk(COURSE_ID, null, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeStudentRisk(COURSE_ID, "  ", FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeCourseRisk(null, FIXED_NOW));
        assertThrows(IllegalArgumentException.class, () -> service.recomputeCourseRisk("   ", FIXED_NOW));
    }
}
