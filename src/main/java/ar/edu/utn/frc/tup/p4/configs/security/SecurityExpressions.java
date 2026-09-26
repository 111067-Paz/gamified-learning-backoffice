package ar.edu.utn.frc.tup.p4.configs.security;

/**
 * Shared authorization expressions for {@code @PreAuthorize}. Every slice uses
 * these constants instead of writing its own SpEL, so the role matrix of the
 * Backoffice stays in one place. Service callers arrive with ROLE_MS plus their
 * scopes, as translated by the Gateway authentication filter.
 */
public final class SecurityExpressions {

    /** Only platform administrators. */
    public static final String ADMIN = "hasRole('ADMIN')";

    /** Administrators and teachers (read-only use cases). */
    public static final String ADMIN_OR_PROFESOR = "hasAnyRole('ADMIN','PROFESOR')";

    /**
     * Readers of the global parameters registry: panel users and services with
     * READ_PARAMS.
     */
    public static final String PARAMETER_READERS =
            "hasAnyRole('ADMIN','PROFESOR') or hasAuthority('SCOPE_READ_PARAMS')";

    /**
     * Readers of the active LLM configuration: administrators and services with
     * READ_PARAMS.
     */
    public static final String LLM_CONFIG_READERS =
            "hasRole('ADMIN') or hasAuthority('SCOPE_READ_PARAMS')";

    /** Constants holder: it must not be instantiated. */
    private SecurityExpressions() {
    }
}
