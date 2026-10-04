package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.repositories.CohortRosterRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.StudentActivitySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SurveySummaryRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AlertMetricCalculatorImpl}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for AlertMetricCalculatorImpl")
class AlertMetricCalculatorImplTest {

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    @Mock
    private SurveySummaryRepository surveySummaryRepository;

    @Mock
    private StudentActivitySummaryRepository studentActivitySummaryRepository;

    @Mock
    private CohortRosterRepository cohortRosterRepository;

    @InjectMocks
    private AlertMetricCalculatorImpl calculator;

    @Test
    @DisplayName("computeMetric: null indicator or blank courseId returns null")
    void computeMetric_nullInputs_returnsNull() {
        // GIVEN

        // WHEN
        final BigDecimal r1 = calculator.computeMetric(null, "CS-101");
        final BigDecimal r2 = calculator.computeMetric(AlertIndicator.FAILURE_RATE, null);
        final BigDecimal r3 = calculator.computeMetric(AlertIndicator.FAILURE_RATE, "  ");

        // THEN
        assertNull(r1);
        assertNull(r2);
        assertNull(r3);
    }

    @Test
    @DisplayName("computeMetric: HIGH_RISK_STUDENTS_RATE calculates correctly")
    void computeMetric_highRiskRate_calculatesCorrectly() {
        // GIVEN
        final String courseId = "CS-101";
        final StudentActivitySummaryDto s1 = StudentActivitySummaryDto.builder()
                .studentId("S1").riskLevel(RiskLevel.RED).build();
        final StudentActivitySummaryDto s2 = StudentActivitySummaryDto.builder()
                .studentId("S2").riskLevel(RiskLevel.GREEN).build();
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(s1, s2));

        // WHEN
        final BigDecimal rate = calculator.computeMetric(AlertIndicator.HIGH_RISK_STUDENTS_RATE, courseId);

        // THEN
        assertNotNull(rate);
        assertEquals(new BigDecimal("50.00"), rate);
    }

    @Test
    @DisplayName("computeMetric: HIGH_RISK_STUDENTS_RATE with empty summaries returns null")
    void computeMetric_highRiskRateEmpty_returnsNull() {
        // GIVEN
        final String courseId = "CS-101";
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of());

        // WHEN
        final BigDecimal rate = calculator.computeMetric(AlertIndicator.HIGH_RISK_STUDENTS_RATE, courseId);

        // THEN
        assertNull(rate);
    }

    @Test
    @DisplayName("computeMetric: FAILURE_RATE calculates correctly")
    void computeMetric_failureRate_calculatesCorrectly() {
        // GIVEN
        final String courseId = "CS-101";
        final StudentActivitySummaryDto s1 = StudentActivitySummaryDto.builder()
                .studentId("S1").attempts(10).failed(3).build();
        final StudentActivitySummaryDto s2 = StudentActivitySummaryDto.builder()
                .studentId("S2").attempts(10).failed(1).build();
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(s1, s2));

        // WHEN
        final BigDecimal rate = calculator.computeMetric(AlertIndicator.FAILURE_RATE, courseId);

        // THEN
        assertNotNull(rate);
        assertEquals(new BigDecimal("20.00"), rate);
    }

    @Test
    @DisplayName("computeMetric: FAILURE_RATE with zero total attempts returns zero")
    void computeMetric_failureRateZeroAttempts_returnsZero() {
        // GIVEN
        final String courseId = "CS-101";
        final StudentActivitySummaryDto s1 = StudentActivitySummaryDto.builder()
                .studentId("S1").attempts(0).failed(0).build();
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(s1));

        // WHEN
        final BigDecimal rate = calculator.computeMetric(AlertIndicator.FAILURE_RATE, courseId);

        // THEN
        assertNotNull(rate);
        assertEquals(new BigDecimal("0.00"), rate);
    }

    @Test
    @DisplayName("computeMetric: INACTIVITY_DAYS calculates max days correctly")
    void computeMetric_inactivityDays_calculatesCorrectly() {
        // GIVEN
        final String courseId = "CS-101";
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final StudentActivitySummaryDto s1 = StudentActivitySummaryDto.builder()
                .studentId("S1").lastActivityAt(now.minusDays(5)).build();
        final StudentActivitySummaryDto s2 = StudentActivitySummaryDto.builder()
                .studentId("S2").lastActivityAt(now.minusDays(12)).build();
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(s1, s2));

        // WHEN
        final BigDecimal days = calculator.computeMetric(AlertIndicator.INACTIVITY_DAYS, courseId);

        // THEN
        assertNotNull(days);
        assertTrue(days.compareTo(BigDecimal.valueOf(11)) >= 0);
    }

    @Test
    @DisplayName("computeMetric: INACTIVITY_DAYS without activity record returns zero")
    void computeMetric_inactivityDaysNoActivity_returnsZero() {
        // GIVEN
        final String courseId = "CS-101";
        final StudentActivitySummaryDto s1 = StudentActivitySummaryDto.builder()
                .studentId("S1").lastActivityAt(null).build();
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(s1));

        // WHEN
        final BigDecimal days = calculator.computeMetric(AlertIndicator.INACTIVITY_DAYS, courseId);

        // THEN
        assertNotNull(days);
        assertEquals(new BigDecimal("0.00"), days);
    }

    @Test
    @DisplayName("computeMetric: DROPOUT_RATE calculates percentage of students with 0 attempts")
    void computeMetric_dropoutRate_calculatesCorrectly() {
        // GIVEN
        final String courseId = "CS-101";
        final StudentActivitySummaryDto s1 = StudentActivitySummaryDto.builder()
                .studentId("S1").attempts(0).build();
        final StudentActivitySummaryDto s2 = StudentActivitySummaryDto.builder()
                .studentId("S2").attempts(5).build();
        when(cohortSummaryQuery.getCohortSummary(courseId)).thenReturn(List.of(s1, s2));

        // WHEN
        final BigDecimal rate = calculator.computeMetric(AlertIndicator.DROPOUT_RATE, courseId);

        // THEN
        assertNotNull(rate);
        assertEquals(new BigDecimal("50.00"), rate);
    }

    @Test
    @DisplayName("computeMetric: CSAT_SATISFACTION calculates from survey summary")
    void computeMetric_csatSatisfaction_calculatesCorrectly() {
        // GIVEN
        final String courseId = "CS-101";
        final SurveySummary summary = new SurveySummary(
                courseId, SurveyDimension.COURSE, 0, 0, 0, 8, 12, 0, true);
        when(surveySummaryRepository.findByCourseIdAndDimension(courseId, SurveyDimension.COURSE))
                .thenReturn(Optional.of(summary));

        // WHEN
        final BigDecimal csat = calculator.computeMetric(AlertIndicator.CSAT_SATISFACTION, courseId);

        // THEN
        assertNotNull(csat);
        assertEquals(new BigDecimal("100.00"), csat);
    }

    @Test
    @DisplayName("computeMetric: CSAT_DETRACTORS calculates from content dimension fallback")
    void computeMetric_csatDetractors_calculatesFromFallback() {
        // GIVEN
        final String courseId = "CS-101";
        when(surveySummaryRepository.findByCourseIdAndDimension(courseId, SurveyDimension.COURSE))
                .thenReturn(Optional.empty());
        final SurveySummary summary = new SurveySummary(
                courseId, SurveyDimension.CONTENT, 5, 5, 0, 0, 10, 0, true);
        when(surveySummaryRepository.findByCourseIdAndDimension(courseId, SurveyDimension.CONTENT))
                .thenReturn(Optional.of(summary));

        // WHEN
        final BigDecimal detractors = calculator.computeMetric(AlertIndicator.CSAT_DETRACTORS, courseId);

        // THEN
        assertNotNull(detractors);
        assertEquals(new BigDecimal("50.00"), detractors);
    }

    @Test
    @DisplayName("computeMetric: CSAT with no survey summary returns null")
    void computeMetric_csatNotFound_returnsNull() {
        // GIVEN
        final String courseId = "CS-101";
        when(surveySummaryRepository.findByCourseIdAndDimension(courseId, SurveyDimension.COURSE))
                .thenReturn(Optional.empty());
        when(surveySummaryRepository.findByCourseIdAndDimension(courseId, SurveyDimension.CONTENT))
                .thenReturn(Optional.empty());

        // WHEN
        final BigDecimal csat = calculator.computeMetric(AlertIndicator.CSAT_SATISFACTION, courseId);

        // THEN
        assertNull(csat);
    }

    @Test
    @DisplayName("getAvailableCourses: merges distinct courses from activity and roster")
    void getAvailableCourses_mergesCourses() {
        // GIVEN
        when(studentActivitySummaryRepository.findDistinctCourseIds()).thenReturn(List.of("CS-101", "CS-102"));
        when(cohortRosterRepository.findDistinctCourseIds()).thenReturn(List.of("CS-102", "CS-103"));

        // WHEN
        final List<String> courses = calculator.getAvailableCourses();

        // THEN
        assertNotNull(courses);
        assertEquals(3, courses.size());
        assertTrue(courses.contains("CS-101"));
        assertTrue(courses.contains("CS-102"));
        assertTrue(courses.contains("CS-103"));
    }
}
