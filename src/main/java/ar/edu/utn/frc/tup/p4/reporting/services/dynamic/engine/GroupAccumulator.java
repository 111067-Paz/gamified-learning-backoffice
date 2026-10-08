package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;

/**
 * Counters of one group of a dynamic report (US-15). It only gives back
 * counts, sums and rates: no student id ever leaves the group.
 */
@NoArgsConstructor
final class GroupAccumulator {

    /** Factor that turns a ratio into a percentage. */
    private static final BigDecimal PERCENT = BigDecimal.valueOf(100);

    /** Decimal places of rates and averages. */
    private static final int SCALE = 2;

    /** Enrolments (course, student) with a closed attempt in the group. */
    private final Set<StudentSnapshot> activeStudents = new HashSet<>();

    /** Enrolments of the population that belong to the group today. */
    private long students;

    /** Closed attempts, completed or aborted. */
    private long attempts;

    /** Attempts that passed. */
    private long approved;

    /** Attempts that failed. */
    private long disapproved;

    /** Sum of the resolution times that were informed, in seconds. */
    private BigDecimal resolutionTotal = BigDecimal.ZERO;

    /** Attempts that informed their resolution time. */
    private long resolutionCount;

    /** Sum of the XP that was informed. */
    private BigDecimal xpTotal = BigDecimal.ZERO;

    /** Attempts that informed their XP. */
    private long xpCount;

    void addStudent() {
        students++;
    }

    // The student is the enrolment already resolved for the attempt, so active
    // students use the same unit as the risk distribution and the read model.
    void addAttempt(StudentSnapshot student, AttemptFact fact) {
        attempts++;
        activeStudents.add(student);
        if (fact.verdict() == AttemptFact.Verdict.APPROVED) {
            approved++;
        } else if (fact.verdict() == AttemptFact.Verdict.DISAPPROVED) {
            disapproved++;
        }
        if (fact.resolutionSeconds() != null) {
            resolutionTotal = resolutionTotal.add(fact.resolutionSeconds());
            resolutionCount++;
        }
        if (fact.xp() != null) {
            xpTotal = xpTotal.add(fact.xp());
            xpCount++;
        }
    }

    BigDecimal studentCount() {
        return BigDecimal.valueOf(students);
    }

    // Null means there is no data to compute the metric from.
    BigDecimal valueOf(ReportMetric metric) {
        return switch (metric) {
            case ACTIVE_STUDENTS -> BigDecimal.valueOf(activeStudents.size());
            case WEEKLY_ACTIVITY -> BigDecimal.valueOf(attempts);
            case APPROVAL_RATE -> rateOf(approved);
            case FAILURE_RATE -> rateOf(disapproved);
            case AVG_RESOLUTION_TIME -> ratio(resolutionTotal, resolutionCount);
            case XP_EARNED -> xpCount == 0 ? null : xpTotal;
            default -> null;
        };
    }

    // Percentage over the attempts with a verdict: aborted ones do not count.
    private BigDecimal rateOf(long part) {
        return ratio(BigDecimal.valueOf(part).multiply(PERCENT), approved + disapproved);
    }

    private static BigDecimal ratio(BigDecimal total, long count) {
        if (count == 0) {
            return null;
        }
        return total.divide(BigDecimal.valueOf(count), SCALE, RoundingMode.HALF_UP);
    }
}
