package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Specification of the ADMIN platform view of HU13: consolidated KPIs plus a
 * per-course breakdown, with no ranking and without letting a hidden small
 * course be inferred by subtraction.
 */
class PlatformCsatAggregatorTest {

    /** PAR-18 value used by the BDD scenarios of HU13. */
    private static final int MIN_RESPONSES = 5;

    private static CourseSurveyCounts course(String courseId, int oneStar, int twoStars, int threeStars,
                                             int fourStars, int fiveStars, int abstentions,
                                             boolean courseClosed) {
        return new CourseSurveyCounts(courseId, new SurveyCounts(
                oneStar, twoStars, threeStars, fourStars, fiveStars, abstentions, courseClosed));
    }

    private static CourseCsatKpi breakdownOf(PlatformCsatResult result, String courseId) {
        return result.byCourse().stream()
                .filter(entry -> entry.courseId().equals(courseId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Course missing from the breakdown: " + courseId));
    }

    @Test
    @DisplayName("The consolidated KPI sums the distributions and abstentions of the courses")
    void aggregate_severalCourses_consolidatesDistributionAndAbstentions() {
        // GIVEN
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 3, 2, 4, true),
                course("C-2", 2, 0, 0, 0, 3, 6, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses, MIN_RESPONSES);

        // THEN
        CsatKpiResult consolidated = result.consolidated();
        assertEquals(KpiStatus.AVAILABLE, consolidated.status());
        assertEquals(10, consolidated.responses());
        assertEquals(List.of(2, 0, 0, 3, 5), consolidated.distribution());
        assertEquals(10, consolidated.abstentions());
        assertEquals("80.0", consolidated.satisfactionPercent().toPlainString());
        assertEquals("20.0", consolidated.detractorsPercent().toPlainString());
    }

    @Test
    @DisplayName("Each course is computed with its own sample, so a small course is shown as insufficient")
    void aggregate_smallCourse_isInsufficientInTheBreakdown() {
        // GIVEN: C-2 has 3 answers and PAR-18 = 5 (scenario 2 of HU13)
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 5, 5, 0, true),
                course("C-2", 0, 0, 0, 3, 0, 0, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses, MIN_RESPONSES);

        // THEN
        CsatKpiResult small = breakdownOf(result, "C-2").kpi();
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, small.status());
        assertEquals(3, small.responses());
        assertTrue(small.distribution().isEmpty());
        assertEquals(KpiStatus.AVAILABLE, breakdownOf(result, "C-1").kpi().status());
    }

    @Test
    @DisplayName("A hidden small course cannot be recovered by subtracting from the consolidated")
    void aggregate_smallCourse_isLeftOutOfTheConsolidated() {
        // GIVEN: a visible course of 10 answers and a hidden one of 3
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 5, 5, 2, true),
                course("C-2", 0, 0, 0, 3, 0, 9, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses, MIN_RESPONSES);

        // THEN: consolidated minus the visible course would reveal C-2 if it were included
        CsatKpiResult consolidated = result.consolidated();
        assertEquals(10, consolidated.responses());
        assertEquals(List.of(0, 0, 0, 5, 5), consolidated.distribution());
        assertEquals(2, consolidated.abstentions());
    }

    @Test
    @DisplayName("When no course reaches the minimum the consolidated is insufficient, not no data")
    void aggregate_everyCourseSmall_consolidatedIsInsufficient() {
        // GIVEN: two courses of 3 answers each
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 3, 0, 0, true),
                course("C-2", 0, 0, 0, 0, 3, 0, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses, MIN_RESPONSES);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, result.consolidated().status());
        assertEquals(0, result.consolidated().responses());
        assertTrue(result.consolidated().distribution().isEmpty());
        assertEquals(2, result.byCourse().size());
    }

    @Test
    @DisplayName("The ADMIN consolidated includes courses that have not closed yet")
    void aggregate_openCourse_contributesToTheAdminConsolidated() {
        // GIVEN
        List<CourseSurveyCounts> courses = List.of(course("C-1", 0, 0, 0, 5, 5, 0, false));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses, MIN_RESPONSES);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.consolidated().status());
        assertEquals(10, result.consolidated().responses());
        assertEquals(KpiStatus.AVAILABLE, breakdownOf(result, "C-1").kpi().status());
    }

    @Test
    @DisplayName("The breakdown is sorted by course id, never by a metric: there is no ranking")
    void aggregate_anyOrder_sortsByCourseIdAndNotByValue() {
        // GIVEN: the best course comes first and the worst second, in reverse id order
        List<CourseSurveyCounts> courses = List.of(
                course("C-3", 0, 0, 0, 0, 10, 0, true),
                course("C-1", 10, 0, 0, 0, 0, 0, true),
                course("C-2", 0, 0, 10, 0, 0, 0, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses, MIN_RESPONSES);

        // THEN
        assertEquals(List.of("C-1", "C-2", "C-3"),
                result.byCourse().stream().map(CourseCsatKpi::courseId).toList());
    }

    @Test
    @DisplayName("Without courses the consolidated answers no data and the breakdown is empty")
    void aggregate_noCourses_returnsNoData() {
        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(List.of(), MIN_RESPONSES);

        // THEN
        assertEquals(KpiStatus.NO_DATA, result.consolidated().status());
        assertTrue(result.byCourse().isEmpty());
    }

    @Test
    @DisplayName("PAR-18 must be a positive integer")
    void aggregate_nonPositiveMinimum_isRejected() {
        // GIVEN
        List<CourseSurveyCounts> courses = List.of(course("C-1", 0, 0, 0, 5, 5, 0, true));

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> PlatformCsatAggregator.aggregate(courses, 0));
    }

    @Test
    @DisplayName("The list of courses is required")
    void aggregate_nullCourses_isRejected() {
        // WHEN / THEN
        assertThrows(NullPointerException.class, () -> PlatformCsatAggregator.aggregate(null, MIN_RESPONSES));
    }
}
