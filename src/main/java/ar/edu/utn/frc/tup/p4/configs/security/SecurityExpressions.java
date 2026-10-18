package ar.edu.utn.frc.tup.p4.configs.security;

/**
 * Shared authorization expressions for {@code @PreAuthorize}. Roles follow
 * the API Gateway contract of Identity (ADMIN, GESTOR, PROFESSOR, STUDENT
 * and MS for service tokens only); only the roles this service needs appear.
 */
public final class SecurityExpressions {

    /** Only platform administrators. */
    public static final String ADMIN = "hasRole('ADMIN')";

    /** Administrators and teachers (read-only use cases). */
    public static final String ADMIN_OR_PROFESSOR = "hasAnyRole('ADMIN','PROFESSOR')";

    /**
     * Readers of the global parameters: panel users, or another microservice
     * (role MS) holding the parameters read scope, either the platform bare
     * authority or the legacy SCOPE_READ_PARAMS kept while callers migrate.
     */
    public static final String PARAMETER_READERS = "hasAnyRole('ADMIN','PROFESSOR')"
            + " or (hasRole('MS') and hasAnyAuthority('backoffice.parameters.read','SCOPE_READ_PARAMS'))";

    /**
     * Calling microservices only (role MS) holding the parameters read scope.
     * Panel users are excluded: this guards the override validation that
     * Courses (T02) calls before persisting a cohort override.
     */
    public static final String PARAMETER_READER_SERVICES = "hasRole('MS')"
            + " and hasAnyAuthority('backoffice.parameters.read','SCOPE_READ_PARAMS')";

    /**
     * Practicos resolving the global Git integration: a service (role MS) holding
     * the platform bare scope. The audience is validated by the Gateway.
     */
    public static final String GIT_GLOBAL_REPOSITORY_READER =
            "hasRole('MS') and hasAuthority('backoffice.git.global-repository.read')";

    /** Constants holder: it must not be instantiated. */
    private SecurityExpressions() {
    }
}
