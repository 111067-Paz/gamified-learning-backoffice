package ar.edu.utn.frc.tup.p4.reporting.services.access;

/**
 * Decides which data the caller of a report may read. It reads the caller
 * identity and roles from the security context, so every report endpoint
 * resolves its scope here before querying.
 */
public interface ReportScopeResolver {

    /**
     * Resolves the scope of the caller: ADMIN gets the platform or a course;
     * PROFESSOR needs a course they teach (see {@link TeacherMembershipPort}).
     * Otherwise it throws {@code AccessDeniedException} (403).
     *
     * @param requestedCourseId course asked for, or null for the platform
     * @return the scope the report may read
     */
    ReportScope resolve(String requestedCourseId);
}
