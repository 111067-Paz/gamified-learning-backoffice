package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A course aggregate must always say which course it is and carry its counts:
 * the platform view sorts and filters on both.
 */
class CourseSurveyCountsTest {

    @Test
    @DisplayName("The course id is required")
    void constructor_nullCourseId_isRejected() {
        // GIVEN
        SurveyCounts survey = new SurveyCounts(0, 0, 0, 1, 1, 0, true);

        // WHEN / THEN
        assertThrows(NullPointerException.class, () -> new CourseSurveyCounts(null, survey));
    }

    @Test
    @DisplayName("The survey counts are required")
    void constructor_nullCounts_isRejected() {
        // WHEN / THEN
        assertThrows(NullPointerException.class, () -> new CourseSurveyCounts("C-1", null));
    }
}
