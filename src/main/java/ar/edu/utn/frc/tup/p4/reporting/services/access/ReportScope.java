package ar.edu.utn.frc.tup.p4.reporting.services.access;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Data scope a report is allowed to read, resolved from the caller's role.
 * It is either the whole platform or exactly one course.
 */
@Getter
@EqualsAndHashCode
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ReportScope {

    /** True for the whole platform, false for a single course. */
    private final boolean allCourses;

    /** Course the scope is limited to, or null for the whole platform. */
    private final String courseId;

    /**
     * Creates the platform-wide scope, reserved to ADMIN.
     *
     * @return the scope covering every course
     */
    public static ReportScope all() {
        return new ReportScope(true, null);
    }

    /**
     * Creates a scope limited to one course.
     *
     * @param courseId course identifier, not blank
     * @return the scope covering only that course
     * @throws IllegalArgumentException when the course id is null or blank
     */
    public static ReportScope ofCourse(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException("courseId must not be blank");
        }
        return new ReportScope(false, courseId);
    }
}
