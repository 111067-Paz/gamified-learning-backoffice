package ar.edu.utn.frc.tup.p4.reporting.services.access;

/**
 * Port to the course membership of a professor, owned by T02. The adapter
 * calls T02 through the Gateway with the service token.
 */
public interface TeacherMembershipPort {

    /**
     * Tells whether a professor teaches a course. It fails closed: when the
     * T02 integration is disabled or unavailable the answer is false.
     *
     * @param courseId course identifier
     * @param teacherId professor identifier
     * @return true only when T02 confirms the membership
     */
    boolean isMember(String courseId, String teacherId, String organizationId);

    /**
     * Legacy call retained for clients that have not yet supplied organization context.
     *
     * @param courseId course identifier
     * @param teacherId professor identifier
     * @return true only when the owner confirms the membership
     */
    default boolean isMember(String courseId, String teacherId) {
        return isMember(courseId, teacherId, null);
    }
}
