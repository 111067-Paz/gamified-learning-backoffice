package ar.edu.utn.frc.tup.p4.reporting.services.access;

/** Resolves report access from the caller's identity and roles. */
public interface ReportScopeResolver {

    /**
     * Resolves the caller's report scope. Professors need an assigned course.
     *
     * @param requestedCourseId requested course, or null for the organization
     * @return the scope the report may read
     */
    ReportScope resolve(String requestedCourseId);
}
