package ar.edu.utn.frc.tup.p4.reporting.services.risk;

import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure domain classification engine that evaluates academic risk levels according
 * to canonical precedence rules, exact inactivity duration criteria and attempt volume criteria.
 */
@Component
public class AcademicRiskClassifier {

    /** Factor descriptor for inactivity exceeding 10 days. */
    public static final String FACTOR_INACTIVITY_RED = "INACTIVITY_GT_10_DAYS";

    /** Factor descriptor for inactivity between 5 and 10 days. */
    public static final String FACTOR_INACTIVITY_YELLOW = "INACTIVITY_5_TO_10_DAYS";

    /** Factor descriptor for failure rate strictly greater than 60%. */
    public static final String FACTOR_FAILURE_RATE_RED = "FAILURE_RATE_GT_60";

    /** Factor descriptor for failure rate between 40% and 60%. */
    public static final String FACTOR_FAILURE_RATE_YELLOW = "FAILURE_RATE_40_TO_60";

    /** Factor descriptor for approval rate greater than or equal to 70%. */
    public static final String FACTOR_APPROVAL_RATE_GREEN = "APPROVAL_RATE_GE_70";

    /** Factor descriptor when attempt count is below the evaluation minimum. */
    public static final String FACTOR_INSUFFICIENT_SAMPLE = "INSUFFICIENT_SAMPLE";

    /** Factor descriptor when lives exhausted flag condition is met (T08 Bank domain). */
    public static final String FACTOR_LIVES_EXHAUSTED = "LIVES_EXHAUSTED";

    /** Factor descriptor for unclassified intermediate performance gaps (Rule R-1). */
    public static final String FACTOR_MODERATE_GAP = "MODERATE_PERFORMANCE_GAP";

    /**
     * Evaluates student metrics against risk properties and returns the risk level with explaining factors.
     *
     * @param metrics student activity metrics
     * @param properties threshold configuration
     * @param now reference evaluation instant
     * @return evaluation result with assigned risk level and factor descriptors
     */
    public RiskEvaluationResult classify(StudentRiskMetrics metrics, RiskProperties properties, OffsetDateTime now) {
        if (metrics == null) {
            throw new IllegalArgumentException("Metrics must not be null");
        }
        if (properties == null) {
            throw new IllegalArgumentException("Properties must not be null");
        }
        if (now == null) {
            throw new IllegalArgumentException("Reference instant 'now' must not be null");
        }

        Duration inactivity = calculateInactivity(metrics, now);
        Duration redInactivityThreshold = Duration.ofDays(properties.getRedInactivityDays());
        Duration yellowInactivityThreshold = Duration.ofDays(properties.getYellowInactivityDays());

        boolean isRedInactivity = inactivity.compareTo(redInactivityThreshold) > 0;
        boolean isYellowInactivity = inactivity.compareTo(yellowInactivityThreshold) >= 0
                && inactivity.compareTo(redInactivityThreshold) <= 0;

        int attempts = metrics.getAttempts() != null ? metrics.getAttempts() : 0;
        int passed = metrics.getPassed() != null ? metrics.getPassed() : 0;
        int failed = metrics.getFailed() != null ? metrics.getFailed() : 0;
        int livesExhausted = metrics.getLivesExhausted() != null ? metrics.getLivesExhausted() : 0;

        boolean hasMinAttempts = attempts >= properties.getMinAttempts();
        double failureRate = hasMinAttempts && attempts > 0 ? (failed * 100.0) / attempts : 0.0;
        double approvalRate = hasMinAttempts && attempts > 0 ? (passed * 100.0) / attempts : 0.0;

        // -------------------------------------------------------------------------
        // ORDER 1: Evaluate RED conditions
        // -------------------------------------------------------------------------
        List<String> redFactors = new ArrayList<>();
        if (isRedInactivity) {
            redFactors.add(FACTOR_INACTIVITY_RED);
        }
        if (hasMinAttempts && failureRate > properties.getRedFailureRate()) {
            redFactors.add(FACTOR_FAILURE_RATE_RED);
        }
        if (properties.isLivesExhaustedEnabled() && livesExhausted > 0) {
            redFactors.add(FACTOR_LIVES_EXHAUSTED);
        }

        if (!redFactors.isEmpty()) {
            return RiskEvaluationResult.builder()
                    .riskLevel(RiskLevel.RED)
                    .riskFactors(redFactors)
                    .build();
        }

        // -------------------------------------------------------------------------
        // ORDER 2: Evaluate YELLOW conditions
        // -------------------------------------------------------------------------
        List<String> yellowFactors = new ArrayList<>();
        if (isYellowInactivity) {
            yellowFactors.add(FACTOR_INACTIVITY_YELLOW);
        }
        if (hasMinAttempts && failureRate >= properties.getYellowFailureRate() && failureRate <= properties.getRedFailureRate()) {
            yellowFactors.add(FACTOR_FAILURE_RATE_YELLOW);
        }

        if (!yellowFactors.isEmpty()) {
            if (!hasMinAttempts) {
                yellowFactors.add(FACTOR_INSUFFICIENT_SAMPLE);
            }
            return RiskEvaluationResult.builder()
                    .riskLevel(RiskLevel.YELLOW)
                    .riskFactors(yellowFactors)
                    .build();
        }

        // -------------------------------------------------------------------------
        // ORDER 3: Evaluate GREEN conditions
        // -------------------------------------------------------------------------
        if (hasMinAttempts && approvalRate >= properties.getGreenApprovalRate()) {
            return RiskEvaluationResult.builder()
                    .riskLevel(RiskLevel.GREEN)
                    .riskFactors(List.of(FACTOR_APPROVAL_RATE_GREEN))
                    .build();
        }

        if (!hasMinAttempts) {
            // Rule R-2: below min attempts with normal activity (< 5 days inactivity) defaults to GREEN
            return RiskEvaluationResult.builder()
                    .riskLevel(RiskLevel.GREEN)
                    .riskFactors(List.of(FACTOR_INSUFFICIENT_SAMPLE))
                    .build();
        }

        // -------------------------------------------------------------------------
        // ORDER 4: Rule R-1 fallback for intermediate gaps (e.g. 60-70% approval)
        // -------------------------------------------------------------------------
        return RiskEvaluationResult.builder()
                .riskLevel(RiskLevel.YELLOW)
                .riskFactors(List.of(FACTOR_MODERATE_GAP))
                .build();
    }

    /**
     * Calculates the exact elapsed duration of inactivity relative to the reference instant.
     *
     * @param metrics student metrics
     * @param now current instant
     * @return duration of inactivity (minimum zero)
     */
    public Duration calculateInactivity(StudentRiskMetrics metrics, OffsetDateTime now) {
        OffsetDateTime baseline = metrics.getLastActivityAt();
        if (baseline == null) {
            baseline = metrics.getEnrolledAt();
        }
        if (baseline == null) {
            return Duration.ZERO;
        }
        Duration duration = Duration.between(baseline, now);
        return duration.isNegative() ? Duration.ZERO : duration;
    }
}
