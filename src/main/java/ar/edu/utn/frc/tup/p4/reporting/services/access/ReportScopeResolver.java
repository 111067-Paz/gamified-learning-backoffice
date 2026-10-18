package ar.edu.utn.frc.tup.p4.reporting.services.access;

/**
 * Decides which data the caller of a report may read. It reads the caller
 * identity and roles from the security context, so every report endpoint
 * resolves its scope here before querying.
 */
public interface ReportScopeResolver {

    /**
     * Resolves the scope of the caller: an ADMIN needs an active organization
     * and may read that organization's data or one of its courses; a PROFESSOR
     * needs an assigned course in that organization (see {@link TeacherMembershipPort}).
     * Unscoped or foreign resources are hidden; unauthorized roles receive 403.
     *
     * @param requestedCourseId course asked for, or null for all resources in the active organization
     * @return the scope the report may read
     */
    ReportScope resolve(String requestedCourseId);
}
