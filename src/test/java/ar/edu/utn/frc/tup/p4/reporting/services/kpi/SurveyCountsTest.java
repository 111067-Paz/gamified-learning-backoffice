package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Specification of the survey aggregate received from T02: counts only, never
 * an individual answer (RF-ENC-04).
 */
class SurveyCountsTest {

    @Test
    @DisplayName("The number of answers is the sum of the five star counts")
    void responses_fiveStarCounts_returnsTheirSum() {
        // GIVEN
        SurveyCounts survey = new SurveyCounts(1, 2, 3, 4, 5, 0, true);

        // WHEN / THEN
        assertEquals(15, survey.responses());
    }

    @Test
    @DisplayName("Abstentions are not answers")
    void responses_withAbstentions_ignoresThem() {
        // GIVEN
        SurveyCounts survey = new SurveyCounts(0, 0, 0, 2, 3, 40, true);

        // WHEN / THEN
        assertEquals(5, survey.responses());
    }

    @Test
    @DisplayName("A count cannot be negative")
    void constructor_negativeStarCount_isRejected() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> new SurveyCounts(-1, 0, 0, 0, 0, 0, true));
        assertThrows(IllegalArgumentException.class, () -> new SurveyCounts(0, 0, 0, 0, -1, 0, true));
    }

    @Test
    @DisplayName("The abstentions cannot be negative")
    void constructor_negativeAbstentions_isRejected() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> new SurveyCounts(0, 0, 0, 0, 0, -1, true));
    }
}
