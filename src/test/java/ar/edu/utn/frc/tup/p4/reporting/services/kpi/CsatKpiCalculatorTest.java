package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Specification of the CSAT KPIs of HU13: formulas (KPI-01/02), abstentions
 * outside the denominator (RF-ENC-10), the PAR-18 minimum sample and the
 * course-closed cut for the PROFESSOR (RF-ENC-13).
 */
class CsatKpiCalculatorTest {

    /** PAR-18 value used by the BDD scenarios of HU13. */
    private static final int MIN_RESPONSES = 5;

    private static SurveyCounts counts(int oneStar, int twoStars, int threeStars, int fourStars, int fiveStars,
                                       int abstentions, boolean courseClosed) {
        return new SurveyCounts(oneStar, twoStars, threeStars, fourStars, fiveStars, abstentions, courseClosed);
    }

    private static void assertPercent(String expected, BigDecimal actual) {
        assertNotNull(actual, "Expected a percentage but the value is hidden");
        assertEquals(expected, actual.toPlainString());
    }

    private static void assertValuesHidden(CsatKpiResult result) {
        assertNull(result.satisfactionPercent());
        assertNull(result.detractorsPercent());
        assertNull(result.abstentions());
        assertTrue(result.distribution().isEmpty());
    }

    // ---------------------------------------------------------------- formulas

    @Test
    @DisplayName("Satisfaction is the share of 4 and 5 stars and detractors the share of 1 and 2 stars")
    void calculate_mixedAnswers_returnsSatisfactionAndDetractorsShares() {
        // GIVEN: 2 detractors, 2 neutral and 6 satisfied answers
        SurveyCounts survey = counts(1, 1, 2, 3, 3, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.status());
        assertEquals(10, result.responses());
        assertPercent("60.0", result.satisfactionPercent());
        assertPercent("20.0", result.detractorsPercent());
    }

    @Test
    @DisplayName("Neutral 3 star answers count in the denominator but are neither satisfied nor detractors")
    void calculate_onlyNeutralAnswers_returnsZeroPercentForBothKpis() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 10, 0, 0, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(10, result.responses());
        assertPercent("0.0", result.satisfactionPercent());
        assertPercent("0.0", result.detractorsPercent());
    }

    @Test
    @DisplayName("Abstentions stay out of the denominator but are reported apart (RF-ENC-10)")
    void calculate_withAbstentions_excludesThemFromDenominatorAndReportsThem() {
        // GIVEN: 10 answers (8 satisfied) and 10 abstentions
        SurveyCounts survey = counts(0, 0, 2, 4, 4, 10, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(10, result.responses());
        assertEquals(10, result.abstentions());
        assertPercent("80.0", result.satisfactionPercent());
    }

    @Test
    @DisplayName("Every answer 5 stars gives 100 percent satisfaction and 0 percent detractors")
    void calculate_allFiveStars_returnsFullSatisfaction() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 0, 10, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertPercent("100.0", result.satisfactionPercent());
        assertPercent("0.0", result.detractorsPercent());
    }

    @Test
    @DisplayName("Percentages are rounded to one decimal")
    void calculate_nonExactShare_roundsToOneDecimal() {
        // GIVEN: 4 of 6 satisfied (66.666...) and 2 of 6 detractors (33.333...)
        SurveyCounts survey = counts(2, 0, 0, 0, 4, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertPercent("66.7", result.satisfactionPercent());
        assertPercent("33.3", result.detractorsPercent());
    }

    @Test
    @DisplayName("Rounding is half up: 1 of 16 is 6.25 and becomes 6.3, not 6.2")
    void calculate_exactHalf_roundsHalfUp() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 15, 0, 1, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertPercent("6.3", result.satisfactionPercent());
    }

    @Test
    @DisplayName("The distribution lists the counts from 1 to 5 stars in order")
    void calculate_available_returnsDistributionOneToFiveStars() {
        // GIVEN
        SurveyCounts survey = counts(1, 2, 3, 4, 5, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(List.of(1, 2, 3, 4, 5), result.distribution());
        assertEquals(15, result.responses());
    }

    @Test
    @DisplayName("The reference targets are 80 percent satisfaction and 10 percent detractors")
    void calculate_available_carriesTheReferenceTargets() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 5, 5, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertPercent("80", result.satisfactionTarget());
        assertPercent("10", result.detractorsTarget());
    }

    // ------------------------------------------------- PAR-18 minimum sample

    @Test
    @DisplayName("With 4 answers and PAR-18 = 5 the sample is insufficient and every value is hidden")
    void calculate_belowMinimum_hidesEveryValueButKeepsTheCount() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 2, 2, 3, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, result.status());
        assertEquals(4, result.responses());
        assertValuesHidden(result);
    }

    @Test
    @DisplayName("With exactly 5 answers and PAR-18 = 5 the values are shown")
    void calculate_exactlyAtMinimum_isAvailable() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 2, 3, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.status());
        assertPercent("100.0", result.satisfactionPercent());
    }

    @Test
    @DisplayName("With 6 answers and PAR-18 = 5 the values are shown")
    void calculate_aboveMinimum_isAvailable() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 3, 3, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.status());
    }

    @Test
    @DisplayName("Abstentions never count towards the minimum sample")
    void calculate_fewAnswersManyAbstentions_isInsufficient() {
        // GIVEN: 3 answers and 20 abstentions
        SurveyCounts survey = counts(0, 0, 0, 2, 1, 20, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, result.status());
        assertEquals(3, result.responses());
        assertValuesHidden(result);
    }

    @Test
    @DisplayName("A different PAR-18 moves the threshold")
    void calculate_customMinimum_usesThatMinimum() {
        // GIVEN: 8 answers
        SurveyCounts survey = counts(0, 0, 0, 4, 4, 0, true);

        // WHEN
        CsatKpiResult belowTen = CsatKpiCalculator.calculate(survey, 10, KpiViewer.ADMIN);
        CsatKpiResult belowEight = CsatKpiCalculator.calculate(survey, 8, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, belowTen.status());
        assertEquals(KpiStatus.AVAILABLE, belowEight.status());
    }

    // ---------------------------------------- course closed (RF-ENC-13)

    @Test
    @DisplayName("A PROFESSOR sees no scores while the course is open, only the number of answers")
    void calculate_professorOpenCourseEnoughAnswers_isAvailableAfterCourseClose() {
        // GIVEN: 20 answers and the course has not closed yet
        SurveyCounts survey = counts(0, 0, 0, 10, 10, 2, false);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.PROFESSOR);

        // THEN
        assertEquals(KpiStatus.AVAILABLE_AFTER_COURSE_CLOSE, result.status());
        assertEquals(20, result.responses());
        assertValuesHidden(result);
    }

    @Test
    @DisplayName("A PROFESSOR sees the scores once the course closed and the sample is enough")
    void calculate_professorClosedCourseEnoughAnswers_isAvailable() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 10, 10, 2, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.PROFESSOR);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.status());
        assertPercent("100.0", result.satisfactionPercent());
        assertEquals(2, result.abstentions());
    }

    @Test
    @DisplayName("A PROFESSOR with a closed course but a small sample still sees nothing")
    void calculate_professorClosedCourseSmallSample_isInsufficient() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 2, 1, 0, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.PROFESSOR);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, result.status());
        assertValuesHidden(result);
    }

    @Test
    @DisplayName("An open course with a small sample is insufficient, not available after close")
    void calculate_professorOpenCourseSmallSample_isInsufficientNotAfterClose() {
        // GIVEN: closing the course would not make it visible
        SurveyCounts survey = counts(0, 0, 0, 2, 1, 0, false);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.PROFESSOR);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, result.status());
    }

    @Test
    @DisplayName("The course-closed cut applies to the PROFESSOR only: an ADMIN sees an open course")
    void calculate_adminOpenCourseEnoughAnswers_isAvailable() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 10, 10, 0, false);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.AVAILABLE, result.status());
        assertPercent("100.0", result.satisfactionPercent());
    }

    // ------------------------------------------------- no data and guards

    @Test
    @DisplayName("Without a survey summary the KPI answers no data")
    void calculate_noSummary_returnsNoData() {
        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(null, MIN_RESPONSES, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.NO_DATA, result.status());
        assertEquals(0, result.responses());
        assertValuesHidden(result);
    }

    @Test
    @DisplayName("Zero answers never divide by zero: the sample is just insufficient")
    void calculate_zeroAnswers_isInsufficientWithoutDividingByZero() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 0, 0, 7, true);

        // WHEN
        CsatKpiResult result = CsatKpiCalculator.calculate(survey, 1, KpiViewer.ADMIN);

        // THEN
        assertEquals(KpiStatus.INSUFFICIENT_SAMPLE, result.status());
        assertEquals(0, result.responses());
        assertValuesHidden(result);
    }

    @Test
    @DisplayName("PAR-18 must be a positive integer")
    void calculate_nonPositiveMinimum_isRejected() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 5, 5, 0, true);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class,
                () -> CsatKpiCalculator.calculate(survey, 0, KpiViewer.ADMIN));
        assertThrows(IllegalArgumentException.class,
                () -> CsatKpiCalculator.calculate(survey, -3, KpiViewer.ADMIN));
    }

    @Test
    @DisplayName("The viewer is required")
    void calculate_nullViewer_isRejected() {
        // GIVEN
        SurveyCounts survey = counts(0, 0, 0, 5, 5, 0, true);

        // WHEN / THEN
        assertThrows(NullPointerException.class,
                () -> CsatKpiCalculator.calculate(survey, MIN_RESPONSES, null));
    }
}
