package ar.edu.utn.frc.tup.p4.reporting.services.access;

/**
 * Port to T02 for checking a professor's course membership.
 */
public interface TeacherMembershipPort {

    /**
     * Returns whether a professor teaches a course; failures deny access.
     *
     * @param courseId course identifier
     * @param teacherId professor identifier
     * @param organizationId organization identifier
     * @return true only when T02 confirms the membership
     */
    boolean isMember(String courseId, String teacherId, String organizationId);

    /**
     * Legacy TUP membership call.
     *
     * @param courseId course identifier
     * @param teacherId professor identifier
     * @return true only when the owner confirms the membership
     */
    default boolean isMember(String courseId, String teacherId) {
        return isMember(courseId, teacherId, null);
    }
}
