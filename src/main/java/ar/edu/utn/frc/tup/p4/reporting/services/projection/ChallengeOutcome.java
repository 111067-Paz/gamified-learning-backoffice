package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import java.time.OffsetDateTime;

/**
 * A closed T03 challenge attempt, normalized from either payload format.
 *
 * @param courseId course/cohort of the attempt
 * @param studentId student who made the attempt
 * @param verdict how the attempt counts
 * @param completedAt when the attempt closed
 */
public record ChallengeOutcome(
        String courseId,
        String studentId,
        ChallengeVerdict verdict,
        OffsetDateTime completedAt
) {
}
