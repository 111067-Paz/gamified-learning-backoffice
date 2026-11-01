package ar.edu.utn.frc.tup.p4.reporting.services.access;

import java.util.UUID;

/**
 * Registers which organization owns a course when the Backoffice learns it from
 * somewhere other than the Courses event stream.
 */
public interface CourseOrganizationRegistrar {

    /**
     * Stores the first owner of a course and tells whether it is the given one.
     * It runs in its own transaction, so a caller inside a read-only
     * transaction (the report requests) can still register a course.
     *
     * @param courseId course identifier
     * @param organizationId organization that owns the course
     * @return true when the course now belongs to that organization; false when
     *         another organization already owns it or the arguments are unusable
     */
    boolean register(String courseId, UUID organizationId);
}
