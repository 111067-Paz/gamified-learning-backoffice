package ar.edu.utn.frc.tup.p4.reporting.services;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Port that tells how a student or a course is called, so the exports can show
 * names instead of identifiers. The reporting data holds only identifiers: the
 * names live in other services, behind adapters that are switched on by flags.
 */
public interface ExportNameResolver {

    /**
     * Looks up the names of several students in one call.
     *
     * @param studentIds identifiers of the students
     * @return the known names by identifier; an unknown student is absent
     */
    Map<String, String> studentNames(Collection<String> studentIds);

    /**
     * Looks up the name of a course.
     *
     * @param courseId identifier of the course
     * @return the name, or empty when it is not known
     */
    Optional<String> courseName(String courseId);

    /**
     * Looks up the names of several courses in one call.
     *
     * @param courseIds identifiers of the courses
     * @return the known names by identifier; an unknown course is absent
     */
    Map<String, String> courseNames(Collection<String> courseIds);
}
