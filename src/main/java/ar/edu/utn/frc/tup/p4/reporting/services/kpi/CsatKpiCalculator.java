package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * Computes the CSAT KPIs of HU13 applying the anonymity rules.
 * Pure: no Spring, no I/O.
 */
public final class CsatKpiCalculator {

    /** Lowest valid PAR-18: it is a positive integer. */
    private static final int LOWEST_MINIMUM = 1;

    /** Reference target of the satisfaction KPI, in percent. */
    private static final BigDecimal SATISFACTION_TARGET = BigDecimal.valueOf(80);

    /** Reference target of the detractors KPI, in percent. */
    private static final BigDecimal DETRACTORS_TARGET = BigDecimal.TEN;

    /** Factor that turns a ratio into a percentage. */
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    /** Decimals of a percentage. */
    private static final int PERCENT_SCALE = 1;

    /** Static rules only: it must not be instantiated. */
    private CsatKpiCalculator() {
    }

    // Throws IllegalArgumentException when the minimum is not positive and
    // NullPointerException when the viewer is null.
    /**
     * Computes the KPIs of one course.
     * @param counts survey aggregate, or null when T02 sent none
     * @param minResponses minimum answers to show values (PAR-18)
     * @param viewer who is looking at the KPIs
     * @return the KPIs, or why they are hidden
     */
    public static CsatKpiResult calculate(SurveyCounts counts, int minResponses, KpiViewer viewer) {
        Objects.requireNonNull(viewer, "viewer");
        requirePositiveMinimum(minResponses);
        if (counts == null) {
            return hidden(KpiStatus.NO_DATA, 0);
        }
        int responses = counts.responses();
        if (responses < minResponses) {
            return hidden(KpiStatus.INSUFFICIENT_SAMPLE, responses);
        }
        // Closing the course only matters to the teacher (RF-ENC-13); it is checked
        // after the sample so a small open course is not promised for later.
        if (viewer == KpiViewer.PROFESSOR && !counts.courseClosed()) {
            return hidden(KpiStatus.AVAILABLE_AFTER_COURSE_CLOSE, responses);
        }
        return available(counts, responses);
    }

    /**
     * Requires PAR-18 to be a positive integer.
     *
     * @param minResponses minimum answers to show values
     * @throws IllegalArgumentException if it is not positive
     */
    static void requirePositiveMinimum(int minResponses) {
        if (minResponses < LOWEST_MINIMUM) {
            throw new IllegalArgumentException("PAR-18 must be a positive integer, got " + minResponses);
        }
    }

    /**
     * Builds the KPIs of a sample that can be shown.
     *
     * @param counts survey aggregate
     * @param responses emitted answers, at least the minimum so never zero
     * @return the visible KPIs
     */
    private static CsatKpiResult available(SurveyCounts counts, int responses) {
        List<Integer> distribution = List.of(counts.oneStar(), counts.twoStars(), counts.threeStars(),
                counts.fourStars(), counts.fiveStars());
        return new CsatKpiResult(KpiStatus.AVAILABLE, responses, counts.abstentions(), distribution,
                percent(counts.fourStars() + counts.fiveStars(), responses),
                percent(counts.oneStar() + counts.twoStars(), responses),
                SATISFACTION_TARGET, DETRACTORS_TARGET);
    }

    /**
     * Builds KPIs with hidden values: only status and answers count remain.
     *
     * @param status why the values are hidden
     * @param responses emitted answers
     * @return the hidden KPIs
     */
    private static CsatKpiResult hidden(KpiStatus status, int responses) {
        return new CsatKpiResult(status, responses, null, List.of(), null, null,
                SATISFACTION_TARGET, DETRACTORS_TARGET);
    }

    /**
     * Share of a count over the answers, rounded half up to one decimal.
     *
     * @param count answers in the group
     * @param responses emitted answers, greater than zero
     * @return the percentage
     */
    private static BigDecimal percent(int count, int responses) {
        return BigDecimal.valueOf(count).multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(responses), PERCENT_SCALE, RoundingMode.HALF_UP);
    }
}
