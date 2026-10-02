package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Specification of the ADMIN platform view of HU13: consolidated KPIs plus a
 * per-course breakdown. The ADMIN sees every course, so the consolidated adds
 * them all, and the breakdown is never ordered by a metric (no ranking).
 */
class PlatformCsatAggregatorTest {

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
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses);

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
    @DisplayName("A course with few answers is shown in the breakdown: the ADMIN sees every course")
    void aggregate_smallCourse_isVisibleInTheBreakdown() {
        // GIVEN: C-2 has 3 answers, below the PAR-18 minimum a PROFESSOR needs
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 5, 5, 0, true),
                course("C-2", 0, 0, 0, 3, 0, 0, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses);

        // THEN
        CsatKpiResult small = breakdownOf(result, "C-2").kpi();
        assertEquals(KpiStatus.AVAILABLE, small.status());
        assertEquals(3, small.responses());
        assertEquals(List.of(0, 0, 0, 3, 0), small.distribution());
        assertEquals("100.0", small.satisfactionPercent().toPlainString());
    }

    @Test
    @DisplayName("A course with few answers also counts in the consolidated")
    void aggregate_smallCourse_isIncludedInTheConsolidated() {
        // GIVEN: a course of 10 answers and another of 3
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 5, 5, 2, true),
                course("C-2", 0, 0, 0, 3, 0, 9, true));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses);

        // THEN
        CsatKpiResult consolidated = result.consolidated();
        assertEquals(13, consolidated.responses());
        assertEquals(List.of(0, 0, 0, 8, 5), consolidated.distribution());
        assertEquals(11, consolidated.abstentions());
    }

    @Test
    @DisplayName("A survey that has not closed contributes to the ADMIN consolidated and breakdown")
    void aggregate_openCourse_isIncluded() {
        // GIVEN
        List<CourseSurveyCounts> courses = List.of(course("C-1", 0, 0, 0, 5, 5, 0, false));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.consolidated().status());
        assertEquals(10, result.consolidated().responses());
        assertEquals(KpiStatus.AVAILABLE, breakdownOf(result, "C-1").kpi().status());
    }

    @Test
    @DisplayName("Courses without answers yet give a consolidated with the progress but no percentage")
    void aggregate_coursesWithoutAnswers_showsProgressWithoutPercentages() {
        // GIVEN: surveys just opened, only abstentions so far
        List<CourseSurveyCounts> courses = List.of(
                course("C-1", 0, 0, 0, 0, 0, 2, false),
                course("C-2", 0, 0, 0, 0, 0, 3, false));

        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses);

        // THEN
        CsatKpiResult consolidated = result.consolidated();
        assertEquals(KpiStatus.AVAILABLE, consolidated.status());
        assertEquals(0, consolidated.responses());
        assertEquals(5, consolidated.abstentions());
        assertNull(consolidated.satisfactionPercent());
        assertNull(consolidated.detractorsPercent());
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
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(courses);

        // THEN
        assertEquals(List.of("C-1", "C-2", "C-3"),
                result.byCourse().stream().map(CourseCsatKpi::courseId).toList());
    }

    @Test
    @DisplayName("Without courses the consolidated answers no data and the breakdown is empty")
    void aggregate_noCourses_returnsNoData() {
        // WHEN
        PlatformCsatResult result = PlatformCsatAggregator.aggregate(List.of());

        // THEN
        assertEquals(KpiStatus.NO_DATA, result.consolidated().status());
        assertTrue(result.byCourse().isEmpty());
    }

    @Test
    @DisplayName("The list of courses is required")
    void aggregate_nullCourses_isRejected() {
        // WHEN / THEN
        assertThrows(NullPointerException.class, () -> PlatformCsatAggregator.aggregate(null));
    }
}
