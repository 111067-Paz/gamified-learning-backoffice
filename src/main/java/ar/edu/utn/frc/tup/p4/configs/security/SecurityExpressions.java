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
     * (role MS) holding the parameters read scope.
     */
    public static final String PARAMETER_READERS = "hasAnyRole('ADMIN','PROFESSOR')"
            + " or (hasRole('MS') and hasAuthority('SCOPE_READ_PARAMS'))";

    /** Constants holder: it must not be instantiated. */
    private SecurityExpressions() {
    }
}
