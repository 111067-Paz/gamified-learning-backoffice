package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import java.time.OffsetDateTime;

/**
 * A student enrolled in a course, taken from T02 ROSTER_UPDATED.
 *
 * @param courseId course/cohort
 * @param studentId enrolled student
 * @param enrolledAt when the enrollment happened
 */
public record RosterEnrollment(
        String courseId,
        String studentId,
        OffsetDateTime enrolledAt
) {
}
