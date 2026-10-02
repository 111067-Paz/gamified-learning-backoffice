package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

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

    /**
     * Computes the KPIs of one course for an ADMIN, who sees every course.
     * @param counts survey aggregate, or null when T02 sent none
     * @return the KPIs, with the progress even before the first answer
     */
    public static CsatKpiResult forAdmin(SurveyCounts counts) {
        if (counts == null) {
            return hidden(KpiStatus.NO_DATA, 0);
        }
        return available(counts);
    }

    // Throws IllegalArgumentException when the minimum is not positive. The
    // closing is checked after the sample, so a small open survey is not
    // promised for later when closing it would not show anything.
    /**
     * Computes the KPIs of one course for a PROFESSOR.
     * @param counts survey aggregate, or null when T02 sent none
     * @param minResponses minimum answers to show values (PAR-18)
     * @return the KPIs, or why they are hidden
     */
    public static CsatKpiResult forProfessor(SurveyCounts counts, int minResponses) {
        requirePositiveMinimum(minResponses);
        if (counts == null) {
            return hidden(KpiStatus.NO_DATA, 0);
        }
        int responses = counts.responses();
        if (responses < minResponses) {
            return hidden(KpiStatus.INSUFFICIENT_SAMPLE, responses);
        }
        if (!counts.courseClosed()) {
            return hidden(KpiStatus.AVAILABLE_AFTER_COURSE_CLOSE, responses);
        }
        return available(counts);
    }

    /**
     * Requires PAR-18 to be a positive integer.
     *
     * @param minResponses minimum answers to show values
     */
    private static void requirePositiveMinimum(int minResponses) {
        if (minResponses < LOWEST_MINIMUM) {
            throw new IllegalArgumentException("PAR-18 must be a positive integer, got " + minResponses);
        }
    }

    /**
     * Builds the KPIs of a sample that can be shown. Without answers there is
     * nothing to divide, so both percentages stay null.
     *
     * @param counts survey aggregate
     * @return the visible KPIs
     */
    private static CsatKpiResult available(SurveyCounts counts) {
        int responses = counts.responses();
        List<Integer> distribution = List.of(counts.oneStar(), counts.twoStars(), counts.threeStars(),
                counts.fourStars(), counts.fiveStars());
        BigDecimal satisfaction = null;
        BigDecimal detractors = null;
        if (responses > 0) {
            satisfaction = percent(counts.fourStars() + counts.fiveStars(), responses);
            detractors = percent(counts.oneStar() + counts.twoStars(), responses);
        }
        return new CsatKpiResult(KpiStatus.AVAILABLE, responses, counts.abstentions(), distribution,
                satisfaction, detractors, SATISFACTION_TARGET, DETRACTORS_TARGET);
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
