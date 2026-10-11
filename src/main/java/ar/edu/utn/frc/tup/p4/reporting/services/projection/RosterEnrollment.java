package ar.edu.utn.frc.tup.p4.reporting.services.projection;

import java.time.OffsetDateTime;

/**
 * A student roster change in a course cohort, taken from T02 events
 * ({@code STUDENT_ENROLLED}, {@code STUDENT_UNENROLLED}, or {@code ROSTER_UPDATED}).
 *
 * @param courseId course or cohort identifier
 * @param studentId student identifier
 * @param enrolledAt when the enrollment or unenrollment happened
 * @param action whether the student is enrolled or unenrolled
 */
public record RosterEnrollment(
        String courseId,
        String studentId,
        OffsetDateTime enrolledAt,
        RosterAction action
) {

    /**
     * Backward-compatible constructor defaulting to {@link RosterAction#ENROLL}.
     *
     * @param courseId course/cohort identifier
     * @param studentId enrolled student identifier
     * @param enrolledAt when the enrollment happened
     */
    public RosterEnrollment(String courseId, String studentId, OffsetDateTime enrolledAt) {
        this(courseId, studentId, enrolledAt, RosterAction.ENROLL);
    }
}
